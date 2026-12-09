/**
 * Copyright (c) 2003-2020 The Apereo Foundation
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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Observable;
import java.util.Observer;
import java.util.Optional;
import java.util.Set;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.sakaiproject.assignment.api.AssignmentConstants;
import org.sakaiproject.assignment.api.AssignmentReferenceReckoner;
import org.sakaiproject.assignment.api.AssignmentService;
import org.sakaiproject.assignment.api.model.Assignment;
import org.sakaiproject.assignment.api.model.AssignmentSubmission;
import org.sakaiproject.assignment.api.model.AssignmentSubmissionSubmitter;
import org.sakaiproject.assignment.api.persistence.AssignmentRepository;
import org.sakaiproject.entity.api.Entity;
import org.sakaiproject.event.api.Event;
import org.sakaiproject.event.api.EventTrackingService;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.PermissionException;
import org.sakaiproject.grading.api.AssessmentNotFoundException;
import org.sakaiproject.grading.api.GradeDefinition;
import org.sakaiproject.grading.api.GradingConstants;
import org.sakaiproject.grading.api.GradingSecurityException;
import org.sakaiproject.grading.api.GradingService;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.tasks.api.Priorities;
import org.sakaiproject.tasks.api.TaskService;
import org.sakaiproject.tasks.api.UserTaskAdapterBean;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class AssignmentEventObserver implements Observer {

    /** GradebookNG save results for which the score was stored. OVER_LIMIT is a warning: the score is still saved. */
    private static final Set<String> SAVED_RESULTS = Set.of("OK", "OVER_LIMIT");

    @Setter private AssignmentRepository assignmentRepository;
    @Setter private AssignmentService assignmentService;
    @Setter private EventTrackingService eventTrackingService;
    @Setter private GradingService gradingService;
    @Setter private TaskService taskService;
    @Setter private TransactionTemplate transactionTemplate;
    @Setter private UserDirectoryService userDirectoryService;

    public void init() {
        eventTrackingService.addLocalObserver(this);
    }

    public void destroy() {
        eventTrackingService.deleteObserver(this);
    }

    @Override
    public void update(Observable o, Object arg) {
        if (arg instanceof Event) {
            Event event = (Event) arg;
            if (event.getModify() && StringUtils.isNoneBlank(event.getEvent(), event.getContext())) {
                switch (event.getEvent()) {
                    case "gradebook.updateItemScore": // grade updated in gradebook lets attempt to update the submission
                        // /gradebookng/<gradebook id>/<item id>/<student>/<grade>/<save result>/<role>. The grade is empty when a
                        // score is removed, so keep empty fields to leave the save result in its place.
                        String[] parts = StringUtils.splitPreserveAllTokens(StringUtils.removeStart(event.getResource(), "/"), '/');
                        if (parts.length >= 6) {
                            final String source = parts[0];
                            final String gradebookId = parts[1]; // the gradebook's numeric id, not its uid
                            final String itemId = parts[2];
                            final String studentId = parts[3];
                            final String saveResult = parts[5];
                            log.debug("Gradebook score changed for user {} on item {} in gradebook {} by {} with result {}",
                                    studentId, itemId, gradebookId, source, saveResult);

                            if (!"gradebookng".equals(source)) {
                                log.debug("Score update not supported for event with source of {}", source);
                            } else if (!SAVED_RESULTS.contains(saveResult)) {
                                // Gradebook didn't save this edit (an error, a concurrent edit or no change), so the score
                                // it holds isn't the one entered; copying it could overwrite a grade in Assignments.
                                log.debug("Gradebook didn't save the score for user {} on item {}: {}", studentId, itemId, saveResult);
                            } else {
                                updateSubmissionsFromGradebook(event, itemId, studentId);
                            }
                        }
                        break;
                    case SiteService.EVENT_USER_SITE_MEMBERSHIP_ADD:

                        // A user has been added to a site. Lets make sure any current assignments
                        // for that site have a corresponding task for the new user.
                        String userId = userDirectoryService.idFromReference(event.getResource());
                        String siteId = event.getContext();
                        assignmentService.getAssignmentsForContext(siteId).forEach(ass -> {


                            String ref = AssignmentReferenceReckoner.reckoner().assignment(ass).reckon().getReference();
                            taskService.getTask(ref).ifPresent(task -> {

                                UserTaskAdapterBean userTaskBean = new UserTaskAdapterBean();
                                userTaskBean.setTaskId(task.getId());
                                userTaskBean.setUserId(userId);
                                userTaskBean.setPriority(Priorities.HIGH);

                                taskService.createUserTask(task, userTaskBean);
                            });
                        });
                    default:
                        log.debug("This observer is not interested in event [{}]", event);
                        break;
                }
            }
        }
    }

    /**
     * Copies a score entered in Gradebook into the submissions of every assignment associated with that gradebook item.
     * Assignments reference an existing gradebook item by its id; older data referenced it by its title, which is still matched.
     * The score is read back from Gradebook rather than taken from the event, whose value is the grader's raw input.
     */
    private void updateSubmissionsFromGradebook(Event event, String itemIdValue, String studentId) {
        final String siteId = event.getContext();
        final long itemId = NumberUtils.toLong(itemIdValue, -1L);
        if (itemId < 0) {
            log.debug("Ignoring gradebook score event with a non-numeric item id: {}", event.getResource());
            return;
        }

        final org.sakaiproject.grading.api.Assignment gradebookItem;
        try {
            gradebookItem = gradingService.getAssignmentById(siteId, itemId);
        } catch (AssessmentNotFoundException | GradingSecurityException e) {
            log.debug("Can't retrieve gradebook item {} in site {}, {}", itemId, siteId, e.toString());
            return;
        }

        final Map<String, Assignment> linkedAssignments = new LinkedHashMap<>();
        addAssignmentsForGradebookLink(siteId, Long.toString(itemId), linkedAssignments);
        // Legacy links hold the item's title. A purely numeric title can't be told apart from another item's id, and with
        // gradebookng.multipleGroupInstances each group's gradebook may have an item with the same title, so a title link
        // can't say which group's item it means. Titles are only matched for a single site gradebook.
        final boolean titleLinksAllowed = StringUtils.isNotBlank(gradebookItem.getName()) && !NumberUtils.isDigits(gradebookItem.getName())
                && !gradingService.isGradebookGroupEnabled(siteId);
        if (titleLinksAllowed) {
            addAssignmentsForGradebookLink(siteId, gradebookItem.getName(), linkedAssignments);
        }
        if (linkedAssignments.isEmpty()) {
            log.debug("No assignment is associated with gradebook item {} in site {}", itemId, siteId);
            return;
        }

        final User user;
        try {
            user = userDirectoryService.getUser(studentId);
        } catch (UserNotDefinedException e) {
            log.warn("Can't retrieve user {}, {}", studentId, e.toString());
            return;
        }

        for (Assignment assignment : linkedAssignments.values()) {
            // Lock the assignment, then read the score and write it in that one transaction. Concurrent events for the
            // same assignment wait on the lock, so each reads the score Gradebook holds at that moment and an earlier,
            // slower event can't write an older score over a newer one.
            transactionTemplate.executeWithoutResult(status -> {
                try {
                    if (assignmentRepository.lockAssignmentAndCheckDeleted(assignment.getId())) {
                        log.debug("Assignment {} is deleted, not copying the gradebook score", assignment.getId());
                        return;
                    }
                    // The link may have changed between finding the assignment and locking it: re-read it under the lock
                    Assignment current = assignmentRepository.findAssignment(assignment.getId());
                    if (current == null || !isLinkedToItem(current, itemId, titleLinksAllowed ? gradebookItem.getName() : null)) {
                        log.debug("Assignment {} is no longer linked to gradebook item {}, not copying the score", assignment.getId(), itemId);
                        return;
                    }
                    final GradebookScore score;
                    try {
                        score = getGradebookScore(gradebookItem, siteId, itemId, studentId);
                    } catch (IllegalStateException | NumberFormatException | AssessmentNotFoundException | GradingSecurityException e) {
                        log.debug("Not copying gradebook score for item {} and student {}: {}", itemId, studentId, e.getMessage());
                        return;
                    }
                    // credit whoever recorded the score being copied, which may be a later edit than this event's
                    String graderId = StringUtils.defaultIfBlank(score.graderId, event.getUserId());
                    updateSubmissionGrade(current, siteId, gradebookItem.getContext(), user, studentId, score.points, graderId);
                } catch (Exception e) {
                    status.setRollbackOnly();
                    log.warn("Can't update submission for assignment {} and user {}, {}", assignment.getId(), studentId, e.toString());
                }
            });
        }
    }

    private void addAssignmentsForGradebookLink(String siteId, String link, Map<String, Assignment> found) {
        try {
            List<Assignment> assignments = assignmentService.getAssignmentsForGradebookLink(siteId, link);
            if (assignments != null) {
                assignments.forEach(a -> found.putIfAbsent(a.getId(), a));
            }
        } catch (IdUnusedException | PermissionException e) {
            log.warn("Can't look up assignments for gradebook link {} in site {}, {}", link, siteId, e.toString());
        }
    }

    /** A score read from Gradebook together with who recorded it. */
    private static final class GradebookScore {
        private final Optional<BigDecimal> points;
        private final String graderId;

        private GradebookScore(Optional<BigDecimal> points, String graderId) {
            this.points = points;
            this.graderId = graderId;
        }
    }

    /**
     * Whether the assignment's Gradebook link still names this item: its id in the (possibly comma-separated) link, or,
     * when legacy title links are allowed, its title.
     */
    private boolean isLinkedToItem(Assignment assignment, long itemId, String allowedTitle) {
        String link = StringUtils.trimToNull(assignment.getProperties().get(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT));
        if (link == null) {
            return false;
        }
        String id = Long.toString(itemId);
        for (String part : StringUtils.split(link, ',')) {
            if (id.equals(part.trim())) {
                return true;
            }
        }
        return allowedTitle != null && allowedTitle.equals(link);
    }

    /**
     * Returns the points the student now has in Gradebook (empty if the score was removed) and who recorded them.
     * Throws IllegalStateException when the score can't be expressed as points (letter-grade gradebooks).
     */
    private GradebookScore getGradebookScore(org.sakaiproject.grading.api.Assignment gradebookItem, String siteId, long itemId, String studentId) {
        GradeDefinition definition = gradingService.getGradeDefinitionForStudentForItem(gradebookItem.getContext(), siteId, itemId, studentId);
        if (definition == null || StringUtils.isBlank(definition.getGrade())) {
            return new GradebookScore(Optional.empty(), definition != null ? definition.getGraderUid() : null);
        }
        Integer entryType = definition.getGradeEntryType();
        BigDecimal value = new BigDecimal(definition.getGrade().trim());
        if (entryType == null || GradingConstants.GRADE_TYPE_POINTS.equals(entryType)) {
            return new GradebookScore(Optional.of(value), definition.getGraderUid());
        }
        if (GradingConstants.GRADE_TYPE_PERCENTAGE.equals(entryType) && gradebookItem.getPoints() != null) {
            return new GradebookScore(Optional.of(value.multiply(BigDecimal.valueOf(gradebookItem.getPoints())).divide(BigDecimal.valueOf(100))),
                    definition.getGraderUid());
        }
        throw new IllegalStateException("gradebook grade type " + entryType + " has no point value");
    }

    private void updateSubmissionGrade(Assignment assignment, String siteId, String gradebookUid, User user, String studentId,
            Optional<BigDecimal> points, String graderId) throws IdUnusedException, PermissionException {
        if (!Assignment.GradeType.SCORE_GRADE_TYPE.equals(assignment.getTypeOfGrade())) {
            log.debug("Assignment {} is not points-graded, not copying the gradebook score", assignment.getId());
            return;
        }

        // Assignments stores point grades as integers scaled by the assignment's scale factor, e.g. 8.5 with factor 100 is
        // "850". Gradebook allows scores above an item's maximum, so a score can scale past what that integer holds.
        final String grade;
        if (points.isPresent()) {
            BigDecimal scaled = points.get().multiply(BigDecimal.valueOf(assignment.getScaleFactor())).setScale(0, RoundingMode.HALF_UP);
            try {
                grade = Integer.toString(scaled.intValueExact());
            } catch (ArithmeticException e) {
                log.warn("Gradebook score {} for student {} is too large for assignment {}, not copying it",
                        points.get().toPlainString(), studentId, assignment.getId());
                return;
            }
        } else {
            grade = null;
        }

        // With gradebookng.multipleGroupInstances a group's gradebook has the group's id as its uid. For a group assignment
        // that group owns the submission; looking it up by student could pick another group's submission for a student
        // who is in several groups. A site gradebook (uid == site id) has no group, so the student decides.
        final boolean groupGradebook = StringUtils.isNotBlank(gradebookUid) && !gradebookUid.equals(siteId);
        final String submitterId;
        if (assignment.getIsGroup() && groupGradebook) {
            if (assignment.getGroups().stream().noneMatch(ref -> ref.endsWith(Entity.SEPARATOR + gradebookUid))) {
                log.debug("Gradebook group {} is not one of assignment {}'s groups, not copying the score", gradebookUid, assignment.getId());
                return;
            }
            submitterId = gradebookUid;
        } else {
            submitterId = user.getId();
        }

        AssignmentSubmission submission = assignmentService.getSubmission(assignment.getId(), submitterId);
        if (submission == null) {
            if (grade == null) {
                return; // nothing to clear
            }
            String newSubmitter = assignment.getIsGroup() && groupGradebook
                    ? submitterId
                    : assignmentService.getSubmitterIdForAssignment(assignment, user.getId());
            submission = assignmentService.addSubmission(assignment.getId(), newSubmitter);
            if (submission == null) {
                log.warn("Submission not found for assignment {} and student {}", assignment.getId(), studentId);
                return;
            }
        }

        if (assignment.getIsGroup()) {
            Optional<AssignmentSubmissionSubmitter> member = submission.getSubmitters().stream()
                    .filter(s -> studentId.equals(s.getSubmitter()))
                    .findAny();
            if (member.isEmpty()) {
                log.debug("Student {} is not a submitter on group submission {}, not copying the score", studentId, submission.getId());
                return;
            }
            final String clearedKey = AssignmentConstants.PROP_SUBMISSION_SUBMITTER_GRADE_CLEARED + studentId;
            if (grade != null) {
                // grades show up as overrides for group assignments
                member.get().setGrade(grade);
                submission.getProperties().remove(clearedKey);
            } else {
                // Clear only this member. Members without an override keep inheriting the shared grade; this member is
                // marked so they don't inherit it either.
                member.get().setGrade(null);
                if (StringUtils.isNotBlank(submission.getGrade())) {
                    submission.getProperties().put(clearedKey, Boolean.TRUE.toString());
                } else {
                    submission.getProperties().remove(clearedKey);
                }
            }
            // the submission stays graded while any member still has a grade
            final AssignmentSubmission groupSubmission = submission;
            boolean stillGraded = groupSubmission.getSubmitters().stream()
                    .anyMatch(s -> StringUtils.isNotBlank(s.getGrade())
                            || (StringUtils.isNotBlank(groupSubmission.getGrade())
                                && !groupSubmission.getProperties().containsKey(AssignmentConstants.PROP_SUBMISSION_SUBMITTER_GRADE_CLEARED + s.getSubmitter())));
            submission.setGraded(stillGraded);
            if (grade != null) {
                submission.setGradedBy(graderId);
            } else if (!stillGraded) {
                submission.setGradedBy(null);
            }
        } else {
            submission.setGrade(grade);
            submission.setGraded(grade != null);
            submission.setGradedBy(grade != null ? graderId : null);
        }
        // A score copied from Gradebook is neither a student's submission nor a grade release: send no notifications
        assignmentService.updateSubmission(submission, false, false);
        log.debug("Updated grade for user {} on submission {} to {}", studentId, submission.getId(), grade);
    }
}
