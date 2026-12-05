/**
 * Copyright (c) 2003-2017 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *             http://opensource.org/licenses/ecl2
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sakaiproject.assignment.impl;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.SessionFactory;
import org.sakaiproject.api.app.scheduler.ScheduledInvocationManager;
import org.sakaiproject.assignment.api.AssignmentConstants;
import org.sakaiproject.assignment.api.AssignmentPeerAssessmentService;
import org.sakaiproject.assignment.api.AssignmentReferenceReckoner;
import org.sakaiproject.assignment.api.AssignmentService;
import org.sakaiproject.assignment.api.AssignmentServiceConstants;
import org.sakaiproject.assignment.api.model.AssessorSubmissionId;
import org.sakaiproject.assignment.api.model.Assignment;
import org.sakaiproject.assignment.api.model.AssignmentSubmission;
import org.sakaiproject.assignment.api.model.AssignmentSubmissionSubmitter;
import org.sakaiproject.assignment.api.model.PeerAssessmentAttachment;
import org.sakaiproject.assignment.api.model.PeerAssessmentItem;
import org.sakaiproject.authz.api.SecurityAdvisor;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.event.api.EventTrackingService;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.PermissionException;
import org.sakaiproject.grading.api.GradingAuthz;
import org.sakaiproject.grading.api.GradingService;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;
import org.springframework.transaction.annotation.Transactional;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Getter
@Setter
@Slf4j
@Transactional
public class AssignmentPeerAssessmentServiceImpl implements AssignmentPeerAssessmentService {

    private static final String PEER_ASSESSMENT_RETRY_COUNT_PROP = "peerAssessmentRetryCount";
    private static final String PEER_ASSESSMENT_LAST_ATTEMPT_KEY = "peerAssessmentLastAttempt";

    @Setter private SessionFactory sessionFactory;
    private ScheduledInvocationManager scheduledInvocationManager;
    protected AssignmentService assignmentService;
    private SecurityService securityService = null;
    private SessionManager sessionManager;
    private SiteService siteService;
    private EventTrackingService eventTrackingService;
    private GradingService gradingService;

    @Override
    public void schedulePeerReview(String assignmentId) {
        //first remove any previously scheduled reviews:
        removeScheduledPeerReview(assignmentId);
        //now schedule a time for the review to be setup
        Assignment assignment;
        try {
            assignment = assignmentService.getAssignment(assignmentId);
            if (!assignment.getDraft() && assignment.getAllowPeerAssessment()) {
                Instant openTime = assignment.getCloseDate();
                // Schedule the new notification
                if (openTime != null) {
                    scheduledInvocationManager.createDelayedInvocation(openTime, "org.sakaiproject.assignment.api.AssignmentPeerAssessmentService", assignmentId);
                }
            }
        } catch (Exception e) {
            log.error("Error scheduling peer review", e);
        }
    }

    @Override
    public void removeScheduledPeerReview(String assignmentId) {
        // Remove any existing notifications for this area
        scheduledInvocationManager.deleteDelayedInvocation("org.sakaiproject.assignment.api.AssignmentPeerAssessmentService", assignmentId);
    }

    /**
     * Method called by the scheduledInvocationManager
     */
    public void execute(String opaqueContext) {
        log.info("Starting peer assessment assignment process for assignment: {}", opaqueContext);
        Session session = sessionManager.getCurrentSession();
        session.setUserEid("admin");
        session.setUserId("admin");

        boolean success = false;
        int totalReviewsAssigned = 0;
        int totalSubmissions = 0;

        try {
            if (StringUtils.isBlank(opaqueContext)) {
                log.error("Peer assessment job called with null or empty assignment ID");
                return;
            }

            //for group assignments, we need to have a user ID, otherwise, an exception is thrown:
            Assignment assignment = assignmentService.getAssignment(opaqueContext);
            if (assignment == null) {
                log.error("Assignment not found with ID: {}", opaqueContext);
                return;
            }

            if (assignment.getAllowPeerAssessment() && !assignment.getDraft()) {
                int numOfReviews = assignment.getPeerAssessmentNumberReviews();
                if (numOfReviews <= 0) {
                    log.error("Invalid number of reviews configured: {} for assignment {}", numOfReviews, opaqueContext);
                    return;
                }
                log.debug("Number of reviews per submission: {}", numOfReviews);

                Set<AssignmentSubmission> submissions = assignmentService.getSubmissions(assignment);
                if (submissions == null || submissions.isEmpty()) {
                    log.warn("No submissions found for assignment: {}", opaqueContext);
                    return;
                }
                log.debug("Total submissions found: {}", submissions.size());

                //keep a map of submission ids to look up possible existing peer assessments
                Map<String, AssignmentSubmission> submissionIdMap = new HashMap<>();
                //keep track of who has been assigned an assessment
                Map<String, Map<String, PeerAssessmentItem>> assignedAssessmentsMap = new HashMap<>();
                //keep track of how many assessor's each student has
                Map<String, Integer> studentAssessorsMap = new HashMap<>();
                String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();

                // this list is either a list of user id's or group id's for an assignment
                Set<String> submitterIdsList = assignmentService.allowAddSubmissionUsers(assignmentReference).stream()
                        .map(u -> assignmentService.getSubmitterIdForAssignment(assignment, u.getId()))
                        .filter(Objects::nonNull)
                        .collect(Collectors.toUnmodifiableSet());

                // loop through the assignment submissions and setup the maps and lists
                for (AssignmentSubmission s : submissions) {
                    List<String> submitterIds = new ArrayList<>();
                    if (assignment.getIsGroup()) {
                        submitterIds.add(s.getGroupId());
                    } else {
                        submitterIds = s.getSubmitters().stream()
                                .map(AssignmentSubmissionSubmitter::getSubmitter)
                                .filter(Objects::nonNull)
                                .collect(Collectors.toList());
                    }

                    // check if the submission is submitted, if not, see if there is any submission data to review (i.e. draft was auto submitted)
                    if (s.getDateSubmitted() != null
                            && (s.getSubmitted() || (StringUtils.isNotBlank(s.getSubmittedText()) || (CollectionUtils.isNotEmpty(s.getAttachments() ))))
                            && (CollectionUtils.containsAny(submitterIdsList, submitterIds))) {
                        submissionIdMap.put(s.getId(), s);
                        submitterIds.forEach(submitterId -> assignedAssessmentsMap.computeIfAbsent(submitterId, k -> new HashMap<>()));
                        totalSubmissions++;
                        log.debug("Added submission {} for review assignment", s.getId());
                    }
                }

                // this could be an update to an existing assessment... just make sure to grab any existing review items first
                List<PeerAssessmentItem> existingItems = getPeerAssessmentItems(submissionIdMap.keySet(), assignment.getScaleFactor());
                List<PeerAssessmentItem> removeItems = new ArrayList<>();
                // screen existing items which have no score or comments
                existingItems.stream()
                        .filter(item -> item.getScore() == null && (StringUtils.isBlank(item.getComment())))
                        .forEach(removeItems::add);
                existingItems.removeAll(removeItems);

                // loop through the items and update the map values
                for (PeerAssessmentItem p : existingItems) {
                    String submissionId = p.getId().getSubmissionId();
                    if (submissionIdMap.containsKey(submissionId)) {
                        // first, add this assessment to the AssignedAssessmentsMap
                        AssignmentSubmission s = submissionIdMap.get(submissionId);
                        String submitterId;
                        if (assignment.getIsGroup()) {
                            submitterId = s.getGroupId();
                        } else {
                            Optional<AssignmentSubmissionSubmitter> submittee =  assignmentService.getSubmissionSubmittee(s);
                            if (submittee.isPresent()) {
                                submitterId = submittee.get().getSubmitter();
                            } else {
                                log.warn("submitter is missing for submission [{}]", s.getId());
                                removeItems.add(p);
                                continue;
                            }
                        }

                        // next, increment the count for studentAssessorsMap
                        Integer count = studentAssessorsMap.computeIfAbsent(submitterId, k -> 0);

                        //check if the count is less than num of reviews before added another one,
                        //otherwise, we need to delete this one (if it's empty)
                        if (count < numOfReviews || p.getScore() != null || StringUtils.isNotBlank(p.getComment())) {
                            count++;
                            studentAssessorsMap.put(submitterId, count);
                            Map<String, PeerAssessmentItem> peerAssessments = assignedAssessmentsMap.computeIfAbsent(p.getId().getAssessorUserId(), k -> new HashMap<>());
                            peerAssessments.put(p.getId().getSubmissionId(), p);
                            assignedAssessmentsMap.put(p.getId().getAssessorUserId(), peerAssessments);
                        } else {
                            // this should never arrive here since code above removes all empty assessments, but just in case
                            removeItems.add(p);
                        }
                    } else {
                        //this isn't realy possible since we looked up the peer assessments by submission id
                        log.error("AssignmentPeerAssessmentServiceImpl: found a peer assessment with an invalid submission id: {}", p.getId().getSubmissionId());
                    }
                }

                // remove items
                if (!removeItems.isEmpty()) {
                    removeItems.forEach(sessionFactory.getCurrentSession()::remove);
                    sessionFactory.getCurrentSession().flush();
                    existingItems.removeAll(removeItems);
                }

                // now that existing assigned reviews are accounted for
                // ensure that the number of reviews are set up properly, creating any that are needed

                // randomize the submission id's in order to have a random assigning algorithm
                List<String> randomSubmissionIds = new ArrayList<>(submissionIdMap.keySet());
                Collections.shuffle(randomSubmissionIds);
                List<PeerAssessmentItem> newItems = new ArrayList<>();
                int i = 0;
                for (String submissionId : randomSubmissionIds) {
                    AssignmentSubmission s = submissionIdMap.get(submissionId);

                    String submitterId = null;
                    if (assignment.getIsGroup()) {
                        submitterId = s.getGroupId();
                    } else {
                       Optional<AssignmentSubmissionSubmitter> submittee = assignmentService.getSubmissionSubmittee(s);
                       if (submittee.isPresent()) {
                           submitterId = submittee.get().getSubmitter();
                       }
                    }
                    Integer assignedCount = studentAssessorsMap.computeIfAbsent(submitterId, k -> 0);

                    // by creating a tailing list (snake style), we eliminate the issue where you can be stuck with
                    // a submission and the same submission user left, making for uneven distributions of submission reviews
                    List<String> snakeSubmissionList = new ArrayList<>(randomSubmissionIds.subList(i, randomSubmissionIds.size()));
                    if (i > 0) {
                        snakeSubmissionList.addAll(new ArrayList<>(randomSubmissionIds.subList(0, i)));
                    }
                    while (assignedCount < numOfReviews) {
                        // need to add more reviewers for this user's submission
                        String lowestAssignedAssessor = findLowestAssignedAssessor(assignedAssessmentsMap, submitterId, submissionId, snakeSubmissionList, submissionIdMap);
                        if (lowestAssignedAssessor != null) {
                            Map<String, PeerAssessmentItem> assessorsAssessmentMap = assignedAssessmentsMap.computeIfAbsent(lowestAssignedAssessor, k -> new HashMap<>());
                            PeerAssessmentItem newItem = new PeerAssessmentItem();
                            newItem.setId(new AssessorSubmissionId(submissionId, lowestAssignedAssessor));
                            newItem.setAssignmentId(assignment.getId());
                            newItems.add(newItem);
                            assessorsAssessmentMap.put(submissionId, newItem);
                            assignedAssessmentsMap.put(lowestAssignedAssessor, assessorsAssessmentMap);
                            //update this submission user's count:
                            assignedCount++;
                            studentAssessorsMap.put(submitterId, assignedCount);
                            totalReviewsAssigned++;
                            log.debug("Assigned reviewer {} to submission {} (review count: {})", lowestAssignedAssessor, submissionId, assignedCount);
                        } else {
                            log.debug("Could not find available reviewer for submission {} (submitter: {})", submissionId, submitterId);
                            break;
                        }
                    }
                    i++;
                }
                if (!newItems.isEmpty()) {
                    for (PeerAssessmentItem item : newItems) {
                        sessionFactory.getCurrentSession().saveOrUpdate(item);
                    }
                    success = true;
                    clearRetryCounters(assignment);
                } else {
                    log.debug("No new peer assessment items to save");
                    // Check if existing items cover all submissions
                    success = validatePeerAssessmentCoverage(assignment, submissionIdMap, numOfReviews);
                    if (success) {
                        clearRetryCounters(assignment);
                    }
                }

                log.info("Peer assessment assignment completed for {}: {} submissions processed, {} reviews assigned, success: {}", opaqueContext, totalSubmissions, totalReviewsAssigned, success);
                if (!success && totalReviewsAssigned == 0 && totalSubmissions > 0) {
                    if (shouldScheduleRetry(assignment)) {
                        log.warn("No reviews were assigned for assignment {} with {} submissions. Scheduling retry.", opaqueContext, totalSubmissions);
                        scheduleRetry(assignment);
                    } else {
                        log.error("Maximum retry attempts reached for assignment {}. Stopping retries.", opaqueContext);
                    }
                }
            } else {
                log.warn("Assignment {} does not allow peer assessment or is in draft mode, skipping", opaqueContext);
            }
        } catch (Exception e) {
            log.error("Error during peer assessment assignment process for assignment {}: {}", opaqueContext, e.getMessage(), e);

            try {
                if (StringUtils.isNotBlank(opaqueContext)) {
                    Assignment assignment = assignmentService.getAssignment(opaqueContext);
                    if (assignment != null && assignment.getAllowPeerAssessment() && !assignment.getDraft()) {
                        if (shouldScheduleRetry(assignment)) {
                            log.debug("Scheduling retry for failed peer assessment assignment: {}", opaqueContext);
                            scheduleRetry(assignment);
                        }
                    }
                }
            } catch (Exception retryException) {
                log.error("Failed to schedule retry for assignment {}: {}", opaqueContext, retryException.getMessage());
            }
        } finally {
            session.clear();
            session.setUserEid(null);
            session.setUserId(null);
        }
    }

    private String findLowestAssignedAssessor(Map<String, Map<String, PeerAssessmentItem>> peerAssessments, String assesseeId, String assesseeSubmissionId, List<String> snakeSubmissionList,
                                              Map<String, AssignmentSubmission> submissionIdMap) {//find the lowest count of assigned submissions
        String lowestAssignedAssessor = null;
        Integer lowestAssignedAssessorCount = null;
        for (String sId : snakeSubmissionList) {
            AssignmentSubmission s = submissionIdMap.get(sId);
            Optional<AssignmentSubmissionSubmitter> ass = assignmentService.getSubmissionSubmittee(s);//do not include assesseeId (aka the user being assessed)
            if (ass.isPresent()) {
                String submitter = assignmentService.getSubmitterIdForAssignment(s.getAssignment(), ass.get().getSubmitter());
                if (!assesseeId.equals(submitter) &&
                        (lowestAssignedAssessorCount == null || peerAssessments.get(submitter).keySet().size() < lowestAssignedAssessorCount)) {
                    //check if this user already has a peer assessment for this assessee
                    boolean found = false;
                    for (PeerAssessmentItem p : peerAssessments.get(submitter).values()) {
                        if (p.getId().getSubmissionId().equals(assesseeSubmissionId)) {
                            found = true;
                            break;
                        }
                    }
                    if (!found) {
                        lowestAssignedAssessorCount = peerAssessments.get(submitter).keySet().size();
                        lowestAssignedAssessor = submitter;
                    }
                }
            }
        }
        return lowestAssignedAssessor;
    }

    public List<PeerAssessmentItem> getPeerAssessmentItems(final Collection<String> submissionsIds, Integer scaledFactor) {
        List<PeerAssessmentItem> listPeerAssessmentItem = new ArrayList<>();
        if (submissionsIds == null || submissionsIds.size() == 0) {
            //return an empty list
            return listPeerAssessmentItem;
        }
        CriteriaBuilder cb = sessionFactory.getCurrentSession().getCriteriaBuilder();
        CriteriaQuery<PeerAssessmentItem> cq = cb.createQuery(PeerAssessmentItem.class);
        Root<PeerAssessmentItem> root = cq.from(PeerAssessmentItem.class);
        cq.select(root).where(root.get("id").get("submissionId").in(submissionsIds))
            .orderBy(cb.asc(root.get("assignmentId")), cb.asc(root.get("id").get("submissionId")), cb.asc(root.get("id").get("assessorUserId")));
        listPeerAssessmentItem = sessionFactory.getCurrentSession().createQuery(cq).getResultList();

        for (PeerAssessmentItem item : listPeerAssessmentItem) {
            item.setScaledFactor(scaledFactor);
        }

        return listPeerAssessmentItem;
    }

    public List<PeerAssessmentItem> getPeerAssessmentItems(final String assignmentId, final String assessorUserId, Integer scaledFactor) {
        List<PeerAssessmentItem> listPeerAssessmentItem = new ArrayList<>();
        if (assignmentId == null || assessorUserId == null) {
            //return an empty list
            return listPeerAssessmentItem;
        }
        CriteriaBuilder cb = sessionFactory.getCurrentSession().getCriteriaBuilder();
        CriteriaQuery<PeerAssessmentItem> cq = cb.createQuery(PeerAssessmentItem.class);
        Root<PeerAssessmentItem> root = cq.from(PeerAssessmentItem.class);
        cq.select(root).where(cb.equal(root.get("id").get("assessorUserId"), assessorUserId),
            cb.equal(root.get("assignmentId"), assignmentId))
            .orderBy(cb.asc(root.get("assignmentId")), cb.asc(root.get("id").get("submissionId")), cb.asc(root.get("id").get("assessorUserId")));
        listPeerAssessmentItem = sessionFactory.getCurrentSession().createQuery(cq).getResultList();

        for (PeerAssessmentItem item : listPeerAssessmentItem) {
            item.setScaledFactor(scaledFactor);
        }

        return listPeerAssessmentItem;
    }

    public List<PeerAssessmentItem> getPeerAssessmentItems(final String submissionId, Integer scaledFactor) {
        List<PeerAssessmentItem> listPeerAssessmentItem = new ArrayList<>();
        if (submissionId == null || "".equals(submissionId)) {
            //return an empty list
            return listPeerAssessmentItem;
        }
        CriteriaBuilder cb = sessionFactory.getCurrentSession().getCriteriaBuilder();
        CriteriaQuery<PeerAssessmentItem> cq = cb.createQuery(PeerAssessmentItem.class);
        Root<PeerAssessmentItem> root = cq.from(PeerAssessmentItem.class);
        cq.select(root).where(cb.equal(root.get("id").get("submissionId"), submissionId))
            .orderBy(cb.asc(root.get("assignmentId")), cb.asc(root.get("id").get("submissionId")), cb.asc(root.get("id").get("assessorUserId")));
        listPeerAssessmentItem = sessionFactory.getCurrentSession().createQuery(cq).getResultList();

        for (PeerAssessmentItem item : listPeerAssessmentItem) {
            item.setScaledFactor(scaledFactor);
        }

        return listPeerAssessmentItem;
    }

    public List<PeerAssessmentItem> getPeerAssessmentItemsByAssignmentId(final String assignmentId, Integer scaledFactor) {
        List<PeerAssessmentItem> listPeerAssessmentItem = new ArrayList<>();
        if (assignmentId == null || "".equals(assignmentId)) {
            //return an empty list
            return listPeerAssessmentItem;
        }
        CriteriaBuilder cb = sessionFactory.getCurrentSession().getCriteriaBuilder();
        CriteriaQuery<PeerAssessmentItem> cq = cb.createQuery(PeerAssessmentItem.class);
        Root<PeerAssessmentItem> root = cq.from(PeerAssessmentItem.class);
        cq.select(root).where(cb.equal(root.get("assignmentId"), assignmentId))
            .orderBy(cb.asc(root.get("assignmentId")), cb.asc(root.get("id").get("submissionId")), cb.asc(root.get("id").get("assessorUserId")));
        listPeerAssessmentItem = sessionFactory.getCurrentSession().createQuery(cq).getResultList();

        for (PeerAssessmentItem item : listPeerAssessmentItem) {
            item.setScaledFactor(scaledFactor);
        }

        return listPeerAssessmentItem;
    }

    public PeerAssessmentItem getPeerAssessmentItem(final String submissionId, final String assessorUserId) {
        if (submissionId == null || assessorUserId == null) {
            //return an empty list
            return null;
        }
        CriteriaBuilder cb = sessionFactory.getCurrentSession().getCriteriaBuilder();
        CriteriaQuery<PeerAssessmentItem> cq = cb.createQuery(PeerAssessmentItem.class);
        Root<PeerAssessmentItem> root = cq.from(PeerAssessmentItem.class);
        cq.select(root).where(cb.equal(root.get("id").get("assessorUserId"), assessorUserId),
            cb.equal(root.get("id").get("submissionId"), submissionId))
            .orderBy(cb.asc(root.get("assignmentId")), cb.asc(root.get("id").get("submissionId")), cb.asc(root.get("id").get("assessorUserId")));
        List<PeerAssessmentItem> results = sessionFactory.getCurrentSession().createQuery(cq).getResultList();
        if (results != null && results.size() == 1) {
            return results.get(0);
        } else {
            return null;
        }
    }

    public List<PeerAssessmentAttachment> getPeerAssessmentAttachments(final String submissionId, final String assessorUserId) {
        if (submissionId == null || "".equals(submissionId) || assessorUserId == null || "".equals(assessorUserId)) {
            //return an empty list
            return new ArrayList<>();
        }
        CriteriaBuilder cb = sessionFactory.getCurrentSession().getCriteriaBuilder();
        CriteriaQuery<PeerAssessmentAttachment> cq = cb.createQuery(PeerAssessmentAttachment.class);
        Root<PeerAssessmentAttachment> root = cq.from(PeerAssessmentAttachment.class);
        cq.select(root).where(cb.equal(root.get("assessorUserId"), assessorUserId),
            cb.equal(root.get("submissionId"), submissionId))
            .orderBy(cb.asc(root.get("resourceId")), cb.asc(root.get("submissionId")), cb.asc(root.get("assessorUserId")));
        return sessionFactory.getCurrentSession().createQuery(cq).getResultList();
    }

    public PeerAssessmentAttachment getPeerAssessmentAttachment(final String submissionId, final String assessorUserId, final String resourceId) {
        CriteriaBuilder cb = sessionFactory.getCurrentSession().getCriteriaBuilder();
        CriteriaQuery<PeerAssessmentAttachment> cq = cb.createQuery(PeerAssessmentAttachment.class);
        Root<PeerAssessmentAttachment> root = cq.from(PeerAssessmentAttachment.class);
        cq.where(
            cb.equal(root.get("submissionId"), submissionId),
            cb.equal(root.get("assessorUserId"), assessorUserId),
            cb.equal(root.get("resourceId"), resourceId)
        );
        List<PeerAssessmentAttachment> attachments = sessionFactory.getCurrentSession().createQuery(cq).getResultList();
        if (attachments == null || attachments.isEmpty()) {
            return null;
        } else {
            return (PeerAssessmentAttachment) attachments.get(0);
        }
    }

    @Override
    public void savePeerAssessmentItem(PeerAssessmentItem item, String siteId, String event) {
        savePeerAssessmentItem(item, siteId, event, false);
    }

    @Override
    public void savePeerAssessmentItem(PeerAssessmentItem item, String siteId, String event, boolean recalculateScore) {
        savePeerAssessmentItem(item, siteId, event, recalculateScore, null);
    }

    @Override
    public void savePeerAssessmentItem(PeerAssessmentItem item, String siteId, String event, boolean recalculateScore,
            List<PeerAssessmentAttachment> attachmentsToRemove) {
        if (item != null && item.getId().getAssessorUserId() != null && item.getId().getSubmissionId() != null) {
            sessionFactory.getCurrentSession().saveOrUpdate(item);
            sessionFactory.getCurrentSession().flush();
            if (attachmentsToRemove != null) {
                savePeerAssessmentAttachments(item, attachmentsToRemove);
            }
            if (recalculateScore) {
                updateScore(item.getId().getSubmissionId(), item.getId().getAssessorUserId());
            }
            String reference = AssignmentReferenceReckoner.reckoner().peerAssessmentItem(item).context(siteId).reckon().getReference();
            eventTrackingService.post(eventTrackingService.newEvent(event, reference, true));
        }
    }

    @Override
    public void savePeerAssessmentAttachments(PeerAssessmentItem item) {
        savePeerAssessmentAttachments(item, List.of());
    }

    @Override
    public void savePeerAssessmentAttachments(PeerAssessmentItem item, List<PeerAssessmentAttachment> attachmentsToRemove) {
        if (item != null && item.getAttachmentList() != null) {
            attachmentsToRemove.forEach(this::removePeerAttachment);
            for (PeerAssessmentAttachment element : item.getAttachmentList()) {
                sessionFactory.getCurrentSession().saveOrUpdate(element);
            }
            sessionFactory.getCurrentSession().flush();
        }
    }

    public void removePeerAttachment(PeerAssessmentAttachment peerAssessmentAttachment) {
        sessionFactory.getCurrentSession().remove(sessionFactory.getCurrentSession().merge(peerAssessmentAttachment));
        sessionFactory.getCurrentSession().flush();
    }

    @Override
    public boolean updateScore(String submissionId, String assessorId) {
        AssignmentSubmission updatedSubmission = null;
        SecurityAdvisor sa = new SecurityAdvisor() {
            public SecurityAdvice isAllowed(String userId, String function, String reference) {
                if (AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION.equals(function)
                        || AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT.equals(function)
                        || AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT.equals(function)
                        || AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION.equals(function)
                        || GradingAuthz.PERMISSION_GRADE_ALL.equals(function)
                        || GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS.equals(function)) {
                    return SecurityAdvice.ALLOWED;
                } else {
                    return SecurityAdvice.PASS;
                }
            }
        };
        try {
            securityService.pushAdvisor(sa);
            //first check that submission exists and that it can be graded/override score
            AssignmentSubmission submission = assignmentService.getSubmission(submissionId);
            //only override grades that have never been graded or was last graded by this service
            //this prevents this service from overriding instructor set grades, which take precedent.
            if (submission != null && (!submission.getGraded() || StringUtils.isBlank(submission.getGradedBy()))) {
                List<PeerAssessmentItem> items = getPeerAssessmentItems(submissionId, submission.getAssignment().getScaleFactor());
                if (items != null) {
                    //scores are stored w/o decimal points, so a score of 3.4 is stored as 34 in the DB
                    //add all the scores together and divide it by the number of scores added.  Then round.
                    Integer totalScore = 0;
                    int denominator = 0;
                    for (PeerAssessmentItem item : items) {
                        if (!item.getRemoved() && item.getScore() != null) {
                            totalScore += item.getScore();
                            denominator++;
                        }
                    }
                    if (denominator > 0) {
                        totalScore = Math.round(totalScore.floatValue() / denominator);
                    } else {
                        totalScore = null;
                    }
                    String totleScoreStr = null;
                    if (totalScore != null) {
                        totleScoreStr = totalScore.toString();
                    }
                    boolean changed = false;
                    if ((totleScoreStr == null || "".equals(totleScoreStr)) && (submission.getGrade() == null || "".equals(submission.getGrade()))) {
                        //scores are both null, nothing changed
                    } else if ((totleScoreStr != null && !"".equals(totleScoreStr)) && (submission.getGrade() == null || "".equals(submission.getGrade()))) {
                        //one score changed, update
                        changed = true;
                    } else if ((totleScoreStr == null || "".equals(totleScoreStr)) && (submission.getGrade() != null && !"".equals(submission.getGrade()))) {
                        //one score changed, update
                        changed = true;
                    } else if (!totleScoreStr.equals(submission.getGrade())) {
                        changed = true;
                    }
                    if (changed) {
                        // don't set gradedBy since grading is done by peers
                        submission.setGrade(totleScoreStr);
                        submission.setGraded(true);
                        submission.setGradeReleased(false);
                        assignmentService.updateSubmission(submission);
                        updatedSubmission = submission;
                    }
                }
            }
        } catch (IdUnusedException | PermissionException e) {
            throw new IllegalStateException("Could not recalculate peer score for submission " + submissionId, e);
        } finally {
            // remove advisor
            securityService.popAdvisor(sa);
        }
        if (updatedSubmission == null) {
            return false;
        }

        Assignment assignment = updatedSubmission.getAssignment();
        String assignmentRef = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        if (StringUtils.isNotBlank(assignment.getProperties().get(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT))
                && assignmentService.allowGradeSubmission(assignmentRef)
                && gradingService.currentUserHasGradingPerm(assignment.getContext())) {
            try {
                assignmentService.syncSubmissionToGradebook(updatedSubmission);
            } catch (PermissionException e) {
                throw new IllegalStateException("Could not sync peer score to Gradebook for submission " + submissionId, e);
            }
        }
        return true;
    }

    /**
     * Validates that peer assessments have been properly assigned
     */
    private boolean validatePeerAssessmentCoverage(Assignment assignment, Map<String, AssignmentSubmission> submissionIdMap, int numOfReviews) {
        try {
            int totalSubmissions = submissionIdMap.size();
            if (totalSubmissions <= 1) {
                log.info("Only {} submission(s) available for assignment {}. Peer review not feasible, accepting as valid", totalSubmissions, assignment.getId());
                return true;
            }

            // Maximum possible reviews per submission is (totalSubmissions - 1) since a student can't review themselves
            int maxPossibleReviews = totalSubmissions - 1;
            if (numOfReviews > maxPossibleReviews) {
                log.info("Requested {} reviews per submission exceeds maximum possible {} for assignment {} - accepting partial coverage", numOfReviews, maxPossibleReviews, assignment.getId());
                numOfReviews = maxPossibleReviews;
            }

            List<PeerAssessmentItem> allItems = getPeerAssessmentItemsByAssignmentId(assignment.getId(), assignment.getScaleFactor());
            Map<String, Integer> submissionReviewCounts = new HashMap<>();

            // Count reviews per submission
            for (PeerAssessmentItem item : allItems) {
                if (!item.getRemoved()) {
                    submissionReviewCounts.merge(item.getId().getSubmissionId(), 1, Integer::sum);
                }
            }

            // Check if all submissions have adequate reviews
            int underReviewedSubmissions = 0;
            for (String submissionId : submissionIdMap.keySet()) {
                int reviewCount = submissionReviewCounts.getOrDefault(submissionId, 0);
                if (reviewCount < numOfReviews) {
                    underReviewedSubmissions++;
                    log.warn("Submission {} has only {} reviews (expected: {})", submissionId, reviewCount, numOfReviews);
                }
            }

            if (underReviewedSubmissions > 0) {
                log.error("{} submissions are under-reviewed for assignment {}", underReviewedSubmissions, assignment.getId());
                return false;
            }
            return true;
        } catch (Exception e) {
            log.error("Error validating peer assessment coverage for assignment [{}]", assignment.getId(), e);
            return false;
        }
    }

    /**
     * Checks if a retry should be scheduled based on retry count limit
     */
    private boolean shouldScheduleRetry(Assignment assignment) {
        try {
            // Get current retry count from assignment properties
            String retryCountStr = assignment.getProperties().get(PEER_ASSESSMENT_RETRY_COUNT_PROP);
            int retryCount = retryCountStr != null ? Integer.parseInt(retryCountStr) : 0;
            int maxRetries = 5;
            if (retryCount >= maxRetries) {
                log.warn("Assignment {} has reached maximum retry attempts ({}), stopping retries", assignment.getId(), maxRetries);
                return false;
            }

            // Increment retry count
            assignment.getProperties().put(PEER_ASSESSMENT_RETRY_COUNT_PROP, String.valueOf(retryCount + 1));
            assignment.getProperties().put(PEER_ASSESSMENT_LAST_ATTEMPT_KEY, String.valueOf(System.currentTimeMillis()));

            // Save the updated assignment properties
            try {
                assignmentService.updateAssignment(assignment);
            } catch (Exception e) {
                log.error("Could not update assignment properties for retry tracking: {}", e.toString());
                return false;
            }

            return true;

        } catch (Exception e) {
            log.error("Error checking retry eligibility for assignment [{}]", assignment.getId(), e);
            return false;
        }
    }

    /**
     * Schedules a retry of the peer assessment assignment after a delay
     */
    private void scheduleRetry(Assignment assignment) {
        try {
            // Get current retry count for exponential backoff
            String retryCountStr = assignment.getProperties().get(PEER_ASSESSMENT_RETRY_COUNT_PROP);
            int retryCount = retryCountStr != null ? Integer.parseInt(retryCountStr) : 1;

            // Exponential backoff: 30 seconds * 2^(retryCount-1), max 10 minutes
            int baseDelay = 30;
            int delay = Math.min(baseDelay * (int) Math.pow(2, retryCount - 1), 600);

            Instant retryTime = Instant.now().plusSeconds(delay);
            log.info("Scheduling peer assessment retry #{} for assignment {} in {} seconds (at {})", retryCount, assignment.getId(), delay, retryTime);
            removeScheduledPeerReview(assignment.getId());
            scheduledInvocationManager.createDelayedInvocation(retryTime, "org.sakaiproject.assignment.api.AssignmentPeerAssessmentService", assignment.getId());

        } catch (Exception e) {
            log.error("Failed to schedule retry for assignment [{}]", assignment.getId(), e);
        }
    }

    /**
     * Clears retry counters when peer assessment assignment is successful
     */
    private void clearRetryCounters(Assignment assignment) {
        try {
            boolean needsUpdate = false;

            if (assignment.getProperties().get(PEER_ASSESSMENT_RETRY_COUNT_PROP) != null) {
                assignment.getProperties().remove(PEER_ASSESSMENT_RETRY_COUNT_PROP);
                needsUpdate = true;
            }

            if (assignment.getProperties().get(PEER_ASSESSMENT_LAST_ATTEMPT_KEY) != null) {
                assignment.getProperties().remove(PEER_ASSESSMENT_LAST_ATTEMPT_KEY);
                needsUpdate = true;
            }

            if (needsUpdate) {
                assignmentService.updateAssignment(assignment);
                log.debug("Cleared retry counters for successful assignment {}", assignment.getId());
            }

        } catch (Exception e) {
            log.warn("Could not clear retry counters for assignment {}: {}", assignment.getId(), e.getMessage());
        }
    }
}
