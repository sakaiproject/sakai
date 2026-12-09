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
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.sakaiproject.assignment.api.AssignmentReferenceReckoner;
import org.sakaiproject.assignment.api.AssignmentService;
import org.sakaiproject.assignment.api.model.Assignment;
import org.sakaiproject.assignment.api.model.AssignmentSubmission;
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

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class AssignmentEventObserver implements Observer {

    @Setter private AssignmentService assignmentService;
    @Setter private EventTrackingService eventTrackingService;
    @Setter private GradingService gradingService;
    @Setter private TaskService taskService;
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
                        String[] parts = StringUtils.split(event.getResource(), '/');
                        if (parts.length >= 5) {
                            final String source = parts[0];
                            final String gradebookId = parts[1]; // the gradebook's numeric id, not its uid
                            final String itemId = parts[2];
                            final String studentId = parts[3];
                            log.debug("Gradebook score changed for user {} on item {} in gradebook {} by {}", studentId, itemId, gradebookId, source);

                            if ("gradebookng".equals(source)) {
                                updateSubmissionsFromGradebook(event, itemId, studentId);
                            } else {
                                log.debug("Score update not supported for event with source of {}", source);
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
        if (StringUtils.isNotBlank(gradebookItem.getName()) && !NumberUtils.isDigits(gradebookItem.getName())
                && !gradingService.isGradebookGroupEnabled(siteId)) {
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

        final Optional<BigDecimal> points;
        try {
            points = getGradebookPoints(gradebookItem, siteId, itemId, studentId);
        } catch (IllegalStateException | NumberFormatException | AssessmentNotFoundException | GradingSecurityException e) {
            log.debug("Not copying gradebook score for item {} and student {}: {}", itemId, studentId, e.getMessage());
            return;
        }

        for (Assignment assignment : linkedAssignments.values()) {
            try {
                updateSubmissionGrade(assignment, user, studentId, points, event.getUserId());
            } catch (Exception e) {
                log.warn("Can't update submission for assignment {} and user {}, {}", assignment.getId(), studentId, e.toString());
            }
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

    /**
     * Returns the points the student now has in Gradebook, or empty if the score was removed.
     * Throws IllegalStateException when the score can't be expressed as points (letter-grade gradebooks).
     */
    private Optional<BigDecimal> getGradebookPoints(org.sakaiproject.grading.api.Assignment gradebookItem, String siteId, long itemId, String studentId) {
        GradeDefinition definition = gradingService.getGradeDefinitionForStudentForItem(gradebookItem.getContext(), siteId, itemId, studentId);
        if (definition == null || StringUtils.isBlank(definition.getGrade())) {
            return Optional.empty();
        }
        Integer entryType = definition.getGradeEntryType();
        BigDecimal value = new BigDecimal(definition.getGrade().trim());
        if (entryType == null || GradingConstants.GRADE_TYPE_POINTS.equals(entryType)) {
            return Optional.of(value);
        }
        if (GradingConstants.GRADE_TYPE_PERCENTAGE.equals(entryType) && gradebookItem.getPoints() != null) {
            return Optional.of(value.multiply(BigDecimal.valueOf(gradebookItem.getPoints())).divide(BigDecimal.valueOf(100)));
        }
        throw new IllegalStateException("gradebook grade type " + entryType + " has no point value");
    }

    private void updateSubmissionGrade(Assignment assignment, User user, String studentId, Optional<BigDecimal> points, String graderId)
            throws IdUnusedException, PermissionException {
        if (!Assignment.GradeType.SCORE_GRADE_TYPE.equals(assignment.getTypeOfGrade())) {
            log.debug("Assignment {} is not points-graded, not copying the gradebook score", assignment.getId());
            return;
        }

        AssignmentSubmission submission = assignmentService.getSubmission(assignment.getId(), user.getId());
        if (submission == null) {
            if (points.isEmpty()) {
                return; // nothing to clear
            }
            submission = assignmentService.addSubmission(assignment.getId(), assignmentService.getSubmitterIdForAssignment(assignment, user.getId()));
            if (submission == null) {
                log.warn("Submission not found for assignment {} and student {}", assignment.getId(), studentId);
                return;
            }
        }

        // Assignments stores point grades as integers scaled by the assignment's scale factor, e.g. 8.5 with factor 100 is "850"
        final String grade = points
                .map(p -> p.multiply(BigDecimal.valueOf(assignment.getScaleFactor())).setScale(0, RoundingMode.HALF_UP).toPlainString())
                .orElse(null);

        if (assignment.getIsGroup()) {
            // grades show up as overrides for group assignments
            submission.getSubmitters().stream()
                    .filter(s -> studentId.equals(s.getSubmitter()))
                    .findAny()
                    .ifPresent(s -> s.setGrade(grade));
        } else {
            submission.setGrade(grade);
        }
        submission.setGraded(grade != null);
        submission.setGradedBy(grade != null ? graderId : null);
        assignmentService.updateSubmission(submission);
        log.debug("Updated grade for user {} on submission {} to {}", studentId, submission.getId(), grade);
    }
}
