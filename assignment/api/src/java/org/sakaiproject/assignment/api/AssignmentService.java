/**********************************************************************************
 * $URL$
 * $Id$
 ***********************************************************************************
 *
 * Copyright (c) 2003, 2004, 2005, 2006, 2007, 2008 The Sakai Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *       http://www.opensource.org/licenses/ECL-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 **********************************************************************************/

package org.sakaiproject.assignment.api;

import java.io.OutputStream;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.sakaiproject.assignment.api.model.Assignment;
import org.sakaiproject.assignment.api.model.AssignmentSubmission;
import org.sakaiproject.assignment.api.model.AssignmentSubmissionSubmitter;
import org.sakaiproject.content.api.ContentResource;
import org.sakaiproject.entity.api.Entity;
import org.sakaiproject.entity.api.EntityProducer;
import org.sakaiproject.entity.api.Reference;
import org.sakaiproject.exception.IdInvalidException;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.IdUsedException;
import org.sakaiproject.exception.PermissionException;
import org.sakaiproject.site.api.Group;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.timesheet.api.TimeSheetEntry;
import org.sakaiproject.user.api.User;
import org.sakaiproject.util.api.FormattedText;

/**
 * <p>
 * AssignmentService is the service that handles assignments.
 * </p>
 * <p>
 * Each Assignment has an associated AssignmentContent (an AssignmentContent can belong to more the one Assignment) and a list of AssignmentSubmission (the student responses to the Assignment).
 * </p>
 */

public interface AssignmentService extends EntityProducer {

    public enum OpenDateNotification {
        NONE,
        OPTIONAL,
        REQUIRED;

        public static OpenDateNotification fromProperty(String value) {
            if (AssignmentConstants.ASSIGNMENT_OPENDATE_NOTIFICATION_LOW.equals(value)) {
                return OPTIONAL;
            } else if (AssignmentConstants.ASSIGNMENT_OPENDATE_NOTIFICATION_HIGH.equals(value)) {
                return REQUIRED;
            }
            return NONE;
        }
    }

    Entity createAssignmentEntity(String assignmentId);

    /**
     * Check permissions for receiving assignment submission notification email
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return True if the current User is allowed to receive the email, false if not.
     */
    public boolean allowReceiveSubmissionNotification(String context);

    /**
     * Get the List of Users who can add assignment
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return the List (User) of users who are allowed to receive the email, false if not.
     */
    public List<User> allowReceiveSubmissionNotificationUsers(String context);

    /**
     * @param context
     * @return
     */
    public Collection<Group> getGroupsAllowRemoveAssignment(String context);

    /**
     * Check permissions for adding an Assignment.
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return True if the current User is allowed to add an Assignment, false if not.
     */
    public boolean allowAddAssignment(String context);

    /**
     * Check permissions for adding an Assignment.
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @param user -
     *             The user for which the permission will be checked
     * @return True if the provided User is allowed to add an Assignment, false if not.
     */
    public boolean allowAddAssignment(String context, String userId);

    /**
     * Check permissions for updating an Assignment based on context.
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return True if the current User is allowed to update assignments, false if not.
     */
    public boolean allowUpdateAssignmentInContext(String context);

    /**
     * Check if the user has permission to add a site-wide (not grouped) assignment.
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return true if the user has permission to add a channel-wide (not grouped) assignment.
     */
    boolean allowAddSiteAssignment(String context);

    /**
     * Check permissions for removing an Assignment.
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return True if the current User is allowed to remove an Assignment, false if not.
     */
    public boolean allowRemoveAssignmentInContext(String context);

    /**
     * Check permissions for all.groups.
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return True if the current User is allowed all.groups, false if not.
     */
    public boolean allowAllGroups(String context);

    /**
     * Check permissions for reading an Assignment.
     *
     * @param assignmentReference -
     *                            The Assignment's reference.
     * @return True if the current User is allowed to get the Assignment, false if not.
     */
    public boolean allowGetAssignment(String assignmentReference);

    /**
     * Get the collection of Groups defined for the context of this site that the end user has add assignment permissions in.
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return The Collection (Group) of groups defined for the context of this site that the end user has add assignment permissions in, empty if none.
     */
    public Collection<Group> getGroupsAllowAddAssignment(String context);

    /**
     * Get the collection of Groups defined for the context of this site that the end user has add assignment permissions in.
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @param userId -
     *               The user for which the permission will be checked
     * @return The Collection (Group) of groups defined for the context of this site that the end user has add assignment permissions in, empty if none.
     */
    public Collection<Group> getGroupsAllowAddAssignment(String context, String userId);

    /**
     * Get the collection of Groups defined for the context of this site that the end user has update assignment permissions in.
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return The Collection (Group) of groups defined for the context of this site that the end user has update assignment permissions in, empty if none.
     */
    public Collection<Group> getGroupsAllowUpdateAssignment(String context);

    /**
     * Get the collection of Groups defined for the context of this site that the end user has grade assignment permissions in.
     *
     * @return The Collection (Group) of groups defined for the context of this site that the end user has grade assignment permissions in, empty if none.
     */
    public Collection<Group> getGroupsAllowGradeAssignment(String assignmentReference);

    /**
     * Check permissions for updating an Assignment.
     *
     * @param assignmentReference -
     *                            The Assignment's reference.
     * @return True if the current User is allowed to update the Assignment, false if not.
     */
    public boolean allowUpdateAssignment(String assignmentReference);

    /**
     * Check permissions for removing an Assignment.
     *
     * @param assignmentReference -
     *                            The Assignment's reference.
     * @return True if the current User is allowed to remove the Assignment, false if not.
     */
    public boolean allowRemoveAssignment(String assignmentReference);

    /**
     * Check permissions for add AssignmentSubmission
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return True if the current User is allowed to add an AssignmentSubmission, false if not.
     */
    public boolean allowAddSubmission(String context);

    /**
     * @param assignment - An Assignment object. Needed for the groups to be checked.
     * @return
     */
    public boolean allowAddSubmissionCheckGroups(Assignment assignment);

    /**
     * Get the List of Users who can addSubmission() for this assignment.
     *
     * @param assignmentReference -
     *                            a reference to an assignment
     * @return the List (User) of users who can addSubmission() for this assignment.
     */
    public List<User> allowAddSubmissionUsers(String assignmentReference);

    /* Get the List of Users who can grade submission for this assignment.
    *
    * @param assignmentReference -
    *        a reference to an assignment
    * @return the List (User) of users who can grade submission for this assignment.
    */
    public List<User> allowGradeAssignmentUsers(String assignmentReference);

    /**
     * Get the list of users who can add submission for at lease one assignment within the context
     *
     * @param context the context string
     * @return the list of user (ids)
     */
    public List<String> allowAddAnySubmissionUsers(String context);

    /**
     * Get the List of Users who can add assignment
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return the List (User) of users who can add assignment
     */
    public List<User> allowAddAssignmentUsers(String context);

    /**
     * Check permissions for reading a Submission.
     *
     * @param submissionReference -
     *                            The Submission's reference.
     * @return True if the current User is allowed to get the AssignmentSubmission, false if not.
     */
    public boolean allowGetSubmission(String submissionReference);

    /**
     * Check permissions for updating Submission.
     *
     * @param submissionReference -
     *                            The Submission's reference.
     * @return True if the current User is allowed to update the AssignmentSubmission, false if not.
     */
    public boolean allowUpdateSubmission(String submissionReference);

    /**
     * Check permissions for remove Submission
     *
     * @param submissionReference -
     *                            The Submission's reference.
     * @return True if the current User is allowed to remove the AssignmentSubmission, false if not.
     */
    public boolean allowRemoveSubmission(String submissionReference);

    boolean allowReviewService(Site site);

    /**
     * Check permissions for grading submissions on an assignment
     *
     * @param assignmentReference The assignment's reference.
     * @return true if the current user is allowed to grade submissions for the assignment.
     */
    public boolean allowGradeSubmission(String assignmentReference);

    /**
     * Creates and adds a new Assignment to the service.
     *
     * @param context The site id for this assignment
     * @return Assignment The new Assignment object, ready for editing.
     * @throws IdInvalidException  if the id contains prohibited characers.
     * @throws IdUsedException     if the id is already used in the service.
     * @throws PermissionException if current User does not have permission to do this.
     */
    public Assignment addAssignment(String context) throws PermissionException;

    /**
     * Creates and adds a new Assignment to the service which is a copy of an existing Assignment.
     *
     * @param context The context for the new assignment
     * @param assignmentId The id of the Assignment to be duplicated.
     * @return The new Assignment object, or null if the original Assignment does not exist.
     * @throws PermissionException if current User does not have permission to do this.
     */
    public Assignment addDuplicateAssignment(String context, String assignmentId) throws IdInvalidException, PermissionException, IdUsedException, IdUnusedException;

    /**
     * Delete this Assignment
     *
     * @param assignment - The Assignment to delete.
     * @throws PermissionException if current User does not have permission to do this.
     */
    public void deleteAssignment(Assignment assignment) throws PermissionException;

    /**
     * Softly delete this Assignment
     *
     * @param assignment - The Assignment to softly delete.
     * @throws PermissionException if current User does not have permission to do this.
     */
    public void softDeleteAssignment(Assignment assignment) throws PermissionException;

    /**
     * Whether deleting this group assignment can release its locks. Student work and grading
     * keep the locks in place; empty grading placeholders do not, unless linked to a rubric.
     */
    boolean canReleaseGroupLocks(Assignment assignment);

    /**
     * Whether a submission contains student work or saved grading data, including a zero score.
     * Empty grading placeholders and inherited resubmission defaults do not count as work.
     */
    boolean hasSubmissionWork(AssignmentSubmission submission);

    /**
     * Restore an assignment from Trash. Empty group assignments return as drafts so that
     * instructors can review current groups before publishing. Missing groups are removed.
     */
    Assignment restoreAssignment(String assignmentId) throws IdUnusedException, PermissionException;

    /**
     * Softly delete this Assignment and remove all references to it.
     *
     * @param assignment - The Assignment to softly delete.
     * @throws PermissionException if current User does not have permission to do this.
     */
    public void deleteAssignmentAndAllReferences(Assignment assignment) throws PermissionException;

    /**
     * Adds a new submission to an Assignment
     *
     * @param assignmentId The assignment's id the submission will be added to
     * @param submitter    The submitter's id of who is submitting this submission, can also be a group id for a group submission
     * @return new {@link AssignmentSubmission}, or null if the submission could not be created
     * @throws PermissionException if the current User does not have permission to do this.
     */
    public AssignmentSubmission addSubmission(String assignmentId, String submitter) throws PermissionException;

    /**
     * Removes an AssignmentSubmission and all references to it
     *
     * @param submission -
     *                   the AssignmentSubmission to remove.
     * @throws PermissionException if current User does not have permission to do this.
     */
    public void removeSubmission(AssignmentSubmission submission) throws PermissionException;

    /**
     * @param assignment
     * @throws PermissionException
     */
    public void updateAssignment(Assignment assignment) throws PermissionException;

    /** Synchronize one saved submission's score and feedback, clearing them when its grade is withdrawn. */
    void syncSubmissionToGradebook(AssignmentSubmission submission) throws PermissionException;

    /** Publish all released submissions for the assignment to its linked Gradebook items. */
    void syncReleasedGradesToGradebook(String assignmentId) throws IdUnusedException, PermissionException;

    /** Establish or validate Gradebook destinations before saving a published Assignment and its association. */
    void updateAssignmentWithGradebook(Assignment assignment, String integration,
            Map<String, Long> categories, Map<String, String> items) throws PermissionException;


    /**
     * Publishes an assignment, synchronizes its peer review schedule, and performs first-publish integrations.
     *
     * @param assignment the Assignment to publish.
     * @throws PermissionException if current User does not have permission to update the assignment.
     */
    public void publishAssignment(Assignment assignment) throws PermissionException;

    /**
     * Returns an assignment to draft and removes its scheduled peer review.
     *
     * @param assignment the Assignment to unpublish.
     * @throws PermissionException if the current user cannot update the assignment.
     */
    public void unpublishAssignment(Assignment assignment) throws PermissionException;

    /**
     * Integrates assignment availability and due dates with Announcement and Calendar tools.
     * Caller must ensure the current user is allowed to update the assignment; assignment property persistence
     * re-checks update permission through {@link #updateAssignment(Assignment)}.
     *
     * @param assignment the Assignment to integrate.
     * @param title the assignment title.
     * @param openTime the assignment open date.
     * @param dueTime the assignment due date.
     * @param oldOpenTime the previous assignment open date.
     * @param oldDueTime the previous assignment due date.
     * @param checkAddDueTime true to add the due date to calendar.
     * @param checkAutoAnnounce true to announce the open date.
     * @param openDateNotification open date notification level.
     */
    public void integrateAssignmentWithCalendarAndAnnouncement(Assignment assignment, String title, Instant openTime, Instant dueTime,
            Instant oldOpenTime, Instant oldDueTime, boolean checkAddDueTime, boolean checkAutoAnnounce,
            OpenDateNotification openDateNotification);

    /**
     * @param submission
     * @throws PermissionException
     */
    public void updateSubmission(AssignmentSubmission submission) throws PermissionException;

    /**
     * Update a submission, optionally allowing student-submission events and notifications.
     * Pass false when saving only grades, feedback, or release state. Grade-release
     * notifications are unaffected.
     *
     * @param submission the submission to update
     * @param notifySubmission whether the update may generate a student-submission event and notifications
     * @throws PermissionException if the current user cannot update or grade the submission
     */
    void updateSubmission(AssignmentSubmission submission, boolean notifySubmission) throws PermissionException;

    /**
     * Update a submission, optionally without the grade-release side effects.
     *
     * @param submission the submission to update
     * @param notifySubmission whether a student's submission and draft notifications may be sent
     * @param notifyGradeRelease whether grade-release events and emails may be sent for a returned submission.
     *                           Pass false for saves that don't release anything, such as syncing a score from Gradebook.
     * @throws PermissionException if the current user may not update the submission
     */
    void updateSubmission(AssignmentSubmission submission, boolean notifySubmission, boolean notifyGradeRelease) throws PermissionException;

    /**
     * Archives the current feedback text and visible submitted attachments in the existing HTML history.
     * Call before changing the submission's submitted flag, date, feedback, or attachments, including
     * when saving the first draft of a resubmission. Draft attachments are not archived.
     * This only changes the supplied submission; the caller remains responsible for saving it through
     * {@link #updateSubmission(AssignmentSubmission)} and its permission checks.
     *
     * @param submission the existing submission before the resubmission changes
     */
    void archiveSubmissionHistory(AssignmentSubmission submission);

    /**
     * @param reference
     * @return
     * @throws IdUnusedException
     * @throws PermissionException
     */
    public Assignment getAssignment(Reference reference) throws IdUnusedException, PermissionException;

    /**
     * Access the Assignment with the specified id.
     *
     * @param assignmentId -
     *                     The id of the Assignment.
     * @return The Assignment corresponding to the id, or null if it does not exist.
     * @throws IdUnusedException   if there is no object with this id.
     * @throws PermissionException if the current user is not allowed to read this.
     */
    public Assignment getAssignment(String assignmentId) throws IdUnusedException, PermissionException;

    /**
     * Retrieves the current status of the specified assignment.
     *
     * @return
     * @throws IdUnusedException
     * @throws PermissionException
     */
    public AssignmentConstants.Status getAssignmentCannonicalStatus(String assignmentId) throws IdUnusedException, PermissionException;

    /**
     * Access the AssignmentSubmission with the specified id.
     *
     * @param submissionId -
     *                     The id of the AssignmentSubmission.
     * @return The AssignmentSubmission corresponding to the id, or null if it does not exist.
     * @throws IdUnusedException   if there is no object with this id.
     * @throws PermissionException if the current user is not allowed to read this.
     */
    public AssignmentSubmission getSubmission(String submissionId) throws IdUnusedException, PermissionException;

    /**
     * Reads a submission under its active peer-review assignment rather than general submission-read permission.
     * The current user must be the assigned assessor or a member of the assigned assessor group,
     * and the review must be open and not removed. Returns null for a missing submission.
     *
     * @throws PermissionException if the current user is not authorized for this peer review
     */
    AssignmentSubmission getSubmissionForPeerAssessment(String submissionId, String assessorId) throws PermissionException;

    /**
     * Access all the Assignemnts that are not deleted and self-drafted ones
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return List All the Assignments will be listed
     */
    public Collection<Assignment> getAssignmentsForContext(String context);

    /**
     * Access all the Assignments that are deleted
     *
     * @param context -
     *                Describes the portlet context - generated with DefaultId.getChannel().
     * @return List All the deleted assignments will be listed
     */
    public Collection<Assignment> getDeletedAssignmentsForContext(String context);

    /**
     * Retrieve a map of Assignments to a list of User IDs of those who
     * may submit each assignment. This map is filtered to only those
     * assignments that can be viewed by the current user.
     *
     * @param context the Site ID to search
     * @return All submittable Assignments in the site mapped to the User IDs of those who can submit them.
     */
    public Map<Assignment, List<String>> getSubmittableAssignmentsForContext(String context);

    /**
     * Get eligible submitters visible to the current user and their gradable,
     * non-anonymous assignments. Applies the site/group visibility rules and
     * configured non-submitter permissions.
     *
     * @param context the site ID
     * @param groupReference a group reference, or {@link AssignmentConstants#ALL} for all visible groups
     * @return visible students mapped to their assignments; a student's list may be empty
     */
    Map<User, List<Assignment>> getAssignmentsByStudent(String context, String groupReference);

    /**
     * Access a User's AssignmentSubmission to a particular Assignment.
     *
     * @param assignmentId -
     *                     The id of the assignment.
     * @param person       -
     *                     The User who's Submission you would like.
     * @return AssignmentSubmission The user's submission for that Assignment, or null if one does not exist.
     */
    public AssignmentSubmission getSubmission(String assignmentId, User person) throws PermissionException;

    /**
     * Access a User or Group's AssignmentSubmission to a particular Assignment.
     *
     * @param assignmentReference -
     *                            The id of the assignment.
     * @param submitterId         -
     *                            The string id of the person or group who's Submission you would like.
     * @return AssignmentSubmission The user's submission for that Assignment, or null if one does not exist.
     */
    public AssignmentSubmission getSubmission(String assignmentReference, String submitterId) throws PermissionException;

    /**
     * Access a User's AssignmentSubmission inside a list of AssignmentSubmission object.
     *
     * @param -      submissions
     *               The list of submissions
     * @param person -
     *               The User who's Submission you would like.
     * @return AssignmentSubmission The user's submission for that Assignment, or null if one does not exist.
     */
    @Deprecated
    public AssignmentSubmission getSubmission(List<AssignmentSubmission> submissions, User person);

    /**
     * Get the submissions for an assignment.
     *
     * @param assignment -
     *                   the Assignment who's submissions you would like.
     * @return List over all the submissions for an Assignment.
     */
    public Set<AssignmentSubmission> getSubmissions(Assignment assignment);

    /**
     * Get the submissions for several assignments in one query.
     * Missing assignment ids are present in the result with an empty set.
     *
     * @param assignmentIds assignment ids to load; blank ids are ignored
     * @return submissions grouped by assignment id, never null
     */
    public Map<String, Set<AssignmentSubmission>> getSubmissions(Collection<String> assignmentIds);

    /**
     * @param assignmentId
     * @return
     */
    public String getAssignmentStatus(String assignmentId);

    /**
     * @param submissionId
     * @return
     */
    public String getSubmissionStatus(String submissionId, boolean returnFormattedDate);

    /**
     * @param submissionId
     * @return
     */
    AssignmentConstants.SubmissionStatus getSubmissionCanonicalStatus(AssignmentSubmission submission, boolean canGrade);

    /**
     * Return a sorted list of users representing a group.
     */
    public List<User> getSortedGroupUsers(Group g);

    /**
     * Count the number of submissions for a given assignment.
     *
     * @param assignmentRef the assignment reference of the submissions to count.
     * @param graded count the number of submissions which have been submitted and are graded
     *               respectively graded is true and ungraded is false or null for both.
     * @return int count of submissions for the specified assignment.
     */
    public int countSubmissions(String assignmentRef, Boolean graded);

    /**
     * Access the grades spreadsheet for the reference, either for an assignment or all assignments in a context.
     *
     * @param ref The reference, either to a specific assignment, or just to an assignment context.
     * @return The grades spreadsheet bytes.
     * @throws IdUnusedException   if there is no object with this id.
     * @throws PermissionException if the current user is not allowed to access this.
     */
    public byte[] getGradesSpreadsheet(String ref) throws IdUnusedException, PermissionException;

    /**
     * Access the submissions zip for the assignment reference.
     *
     * @param ref The assignment reference.
     * @param out The outputStream to stream the zip file into
     * @return The submissions zip bytes.
     * @throws IdUnusedException   if there is no object with this id.
     * @throws PermissionException if the current user is not allowed to access this.
     */
    public void getSubmissionsZip(OutputStream out, String ref, String queryString) throws IdUnusedException, PermissionException;

    public boolean permissionCheck(String permission, String resource, String user);

    public boolean permissionCheckInGroups(String permission, Assignment assignment, String user);
    /**
     * Access the internal reference which can be used to assess security clearance.
     *
     * @param id The assignment id string.
     * @return The the internal reference which can be used to access the resource from within the system.
     */
    public String assignmentReference(String context, String id);

    /**
     * Access the internal reference which can be used to assess security clearance.
     * This will make a database call, so might not be the best choice in every situation.
     * But, if you don't have the context (site id) and need the reference, it's the only way to get it.
     *
     * @param id The assignment id string.
     * @return The the internal reference which can be used to access the resource from within the system.
     */
    public String assignmentReference(String id);

    /**
     * Access the internal reference which can be used to access the resource from within the system.
     *
     * @param id The submission id string.
     * @return The the internal reference which can be used to access the resource from within the system.
     */
    public String submissionReference(String context, String id, String assignmentId);

    /**
     * Whether a specific user can submit to this assignment thereby creating a submission
     * <p>
     * Of particular importance is whether <b>userId</b> is <b>blank</b> or <b>not</b>,
     * a blank userId will perform all security checks against the current user
     * while a non blank userId will perform all security checks against the specified user.
     *
     * @param assignment the Assignment to check for allowing to submit to
     * @param userId the specified user is checked vs the current user
     * @return true if the specified user or the current user can submit to the assignment, otherwise false
     */
    public boolean canSubmit(Assignment assignment, String userId);

    /**
     * Whether the current user can submit to this assignment thereby creating a submission
     *
     * @param assignment the Assignment to check for allowing to submit to
     * @return true if the current user can submit to the assignment, otherwise false
     */
    public boolean canSubmit(Assignment assignment);


    /**
     * @param searchFilterOnly
     * @param allOrOneGroup
     * @param searchString
     * @param aRef
     * @param contextString
     * @return
     */
    public Collection<Group> getSubmitterGroupList(String searchFilterOnly, String allOrOneGroup, String searchString, String aRef, String contextString);

    /**
     * Allow that the instructor can submit an assignment on behalf of student
     */
    public boolean getAllowSubmitByInstructor();

    /**
     * get appropriate submitter id list with group choice and site id
     *
     * @param searchFilterOnly If true, return only those ids that matches the group filter and search criteria
     * @param allOrOneGroup    "all" or specific group reference
     * @param aRef             Assignment Reference
     * @param search           The search string
     * @param contextString    Site id
     * @return
     */
    public List<String> getSubmitterIdList(String searchFilterOnly, String allOrOneGroup, String search, String aRef, String contextString);

    /**
     * Alternative to getSubmittedIdList which returns full user and submissions, since submitterIdList retrieves them anyway
     *
     * @param searchFilterOnly If true, return only those ids that matches the group filter and search criteria
     * @param allOrOneGroup    "all" or specific group reference
     * @param aRef             Assignment Reference
     * @param search           The search string
     * @param contextString    Site id
     * @return
     */
    public Map<User, AssignmentSubmission> getSubmitterMap(String searchFilterOnly, String allOrOneGroup, String search, String aRef, String contextString);

    /**
     * Given an Assignment and a User, rationalize who the submitter should be taking into account the assignment configuration
     * Will check the assignments access and group configuration to determine the submitter id
     * @param assignment The assignment
     * @param userId The user id
     * @return the correct submitter id to use for creating a submission or null if one can't be determined
     */
    String getSubmitterIdForAssignment(Assignment assignment, String userId);

    /**
     * Retrieves the selected group users based on the given parameters.
     *
     * @param allOrOneGroup           Determines if all groups or a specific group should be considered.
     * @param assignment              The assignment object for which the users are selected.
     * @param allowAddSubmissionUsers The list of users allowed to submit the assignment.
     * @return The list of selected group users based on the specified criteria.
     */
    List<User> getSelectedGroupUsers(String allOrOneGroup, Assignment assignment, List<User> allowAddSubmissionUsers);
    
    /**
     * @param accentedString
     * @return
     */
    public String escapeInvalidCharsEntry(String accentedString);

    /**
     * If the assignment uses anonymous grading returns true, else false
     *
     * Params: AssignmentSubmission s
     */
    public boolean assignmentUsesAnonymousGrading(Assignment a);

    /**
     * Get Scale Factor from the property assignment.grading.decimals
     *
     * @return
     */
    public Integer getScaleFactor();

    /**
     * Get a link directly into an assignment itself, supplying the permissions to use when
     * generating the link. Depending on your status, you get a different view on the assignment.
     *
     * @param context               The site id
     * @param assignmentId          The assignment id
     * @param allowReadAssignment   Is the current user allowed to read?
     * @param allowAddAssignment    Is the current user allowed to add assignments?
     * @param allowSubmitAssignment Is the current user allowed to submit assignments?
     * @param allowGradeAssignment Is the current user allowed to grade assignments?
     * @return The url as a String
     */
    public String getDeepLinkWithPermissions(String context, String assignmentId, boolean allowReadAssignment
            , boolean allowAddAssignment, boolean allowSubmitAssignment, boolean allowGradeAssignment) throws Exception;

    /**
     * Get a link directly into an assignment itself. Depending on your status, you
     * get a different view on the assignment.
     *
     * @param context      The site id
     * @param assignmentId The assignment id
     * @param userId       The user id
     * @return The url as a String
     */
    public String getDeepLink(String context, String assignmentId, String userId) throws Exception;

    /**
     * get csv separator for exporting to CSV. It can be a comma or point configured through
     * csv.separator sakai property
     *
     * @return
     */
    public String getCsvSeparator();

    /**
     * @param assignment
     * @return
     */
    public String getXmlAssignment(Assignment assignment);

    /**
     * Gets the effective grade for the submitter on this submission. If there is an
     * override, that is the grade returned. Otherwise, the main submission grade is
     * returned
     *
     * @param submissionId The id of the overall submission
     * @param submitter The individual submitter we're interested in
     */
    String getGradeForSubmitter(String submissionId, String submitter);

    /**
     * Gets the effective grade for the submitter on this submission. If there is an
     * override, that is the grade returned. Otherwise, the main submission grade is
     * returned
     *
     * @param submission The overall submission
     * @param submitter The individual submitter we're interested in
     */
    String getGradeForSubmitter(AssignmentSubmission submission, String submitter);

    /**
     * Returns true if this submitter has an overridden grade. This is useful as it avoids
     * bug prone comparisons of the submission grade and individual submitter grades
     *
     * @param submission The overall submission (must be on a group assignment)
     * @param submitter The individual submitter we're interested in
     * @return true if overridden, false if not a group assignment or not overridden.
     */
    boolean isGradeOverridden(AssignmentSubmission submission, String submitter);

    /**
     * Whether a group member's grade was removed while the group keeps its shared grade for other members.
     * Such a member has no grade: they don't inherit the shared grade until they are given a grade again.
     *
     * @param submission the group submission
     * @param submitter the member's user id
     * @return true when the member has no grade of their own and is marked as cleared
     */
    boolean isSubmitterGradeCleared(AssignmentSubmission submission, String submitter);

    /**
     * Reset a submission's grading for a new attempt: the shared grade, graded and released state, every group
     * member's own grade and any cleared-grade markers. Grades from the previous attempt then can't be released
     * or shown as the new attempt's grades. The caller saves the submission.
     *
     * @param submission the submission being resubmitted
     */
    void resetGradesForNewAttempt(AssignmentSubmission submission);

    /**
     * @param grade
     * @param typeOfGrade
     * @param scaleFactor
     * @return The grade, formatted for display
     */
    public String getGradeDisplay(String grade, Assignment.GradeType typeOfGrade, Integer scaleFactor);

    /**
     * @param factor
     * @param maxGradePoint
     * @return
     */
    public String getMaxPointGradeDisplay(int factor, int maxGradePoint);

    /**
     * Finds the submitter for this submission. This will check the submittee field if there are multiple submitters
     * in the case of groups submissions.
     *
     * @param submission to check
     * @return an Optional that contains the submitter if one exists
     */
    public Optional<AssignmentSubmissionSubmitter> getSubmissionSubmittee(AssignmentSubmission submission);

    /**
     * @param submission
     * @return
     */
    public Collection<User> getSubmissionSubmittersAsUsers(AssignmentSubmission submission);

    /**
     * peer assessment is set for this assignment and the current time
     * falls between the assignment close time and the peer asseessment period time
     *
     * @return
     */
    public boolean isPeerAssessmentOpen(Assignment assignment);

    /**
     * peer assessment is set for this assignment but the close time hasn't passed
     *
     * @return
     */
    public boolean isPeerAssessmentPending(Assignment assignment);

    /**
     * peer assessment is set for this assignment but the current time is passed
     * the peer assessment period
     *
     * @return
     */
    public boolean isPeerAssessmentClosed(Assignment assignment);

    /**
     * @param assignment
     */
    public void resetAssignment(Assignment assignment);

    /**
     * @param submissionId
     */
    public void postReviewableSubmissionAttachments(AssignmentSubmission submission);

    /**
     * This will return the assignment tool id.
     * This is used when creating a new gradebook item.
     */
    public String getToolId();

    /**
     * This will return the reference removing from it the auxiliar prefix.
     * This is used when interacting with the ContentHostingService.
     */
    public String removeReferencePrefix(String referenceId);

    String getUsersLocalDateTimeString(Instant date);

    String getUsersLocalDateTimeStringFromProperties(String date);

    public List<ContentReviewResult> getContentReviewResults(AssignmentSubmission submission);

    public List<ContentReviewResult> getSortedContentReviewResults(AssignmentSubmission submission);

    /**
     * Determines whether it is appropriate to display the content review results for a submission. For instance, this will be false if the submission is a draft or if the user doesn't have permission
     * Note: this doesn't check if content review is enabled in the site / if the associated assignment has content review enabled; it is assumed that this has been handled by the caller.
     * @param submission
     * @return true if content review results for the given submission can be displayed.
     */
    public boolean isContentReviewVisibleForSubmission(AssignmentSubmission submission);

    /**
     * Gets all attachments in the submission that are acceptable to the content review service
     */
    public List<ContentResource> getAllAcceptableAttachments(AssignmentSubmission submission);

    /**
     * Get assignments that are linked with a gradebook item
     * @param context the context (site id)
     * @param linkId the link id of the gradebook item, usually the gradebook item name or id
     * @return the matching assignments if found or null if none
     * @throws IdUnusedException if the assignment doesn't exist
     * @throws PermissionException if the current user is not allowed to access the assignment
     */
    List<Assignment> getAssignmentsForGradebookLink(String context, String linkId) throws IdUnusedException, PermissionException;

    /**
     * Returns a list of users that belong to multiple groups, if the user is considered a "student" in the group
     * by the standards of the Assignments tool.
     * @param siteId the site id
     * @param asnGroups the assignment groups to check membership in
     * @return list of users with multiple group memberships and the groups they belong to
     */
    public List<MultiGroupRecord> checkAssignmentForUsersInMultipleGroups(String siteId, Collection<Group> asnGroups);

    /**
     * Returns a list of users in the submission group that also belong to other assignment groups, if the user is considered
     * a "student" in the group by the standards of the Assignments tool.
     * @param siteId the site id
     * @param submissionGroup the group the submission is from
     * @param asnGroups the assignment groups to check membership in
     * @return list of submission group users with multiple group memberships and the groups they belong to
     */
    public List<MultiGroupRecord> checkSubmissionForUsersInMultipleGroups(String siteId, Group submissionGroup, Collection<Group> asnGroups);

    public boolean isValidTimeSheetTime(String timeSheet);

    public List<TimeSheetEntry> getTimeSheetEntries(AssignmentSubmissionSubmitter submissionSubmitter);
	
    public void saveTimeSheetEntry(AssignmentSubmissionSubmitter submissionSubmitter, TimeSheetEntry timeSheet) throws PermissionException;

    public void deleteTimeSheetEntry(Long timeSheetId) throws PermissionException;

    public String getTimeSpent(AssignmentSubmission submission);

    /**
     * Returns true if the content review implementation successfully created the assignment
     * @param a
     * @param assignmentRef
     * @param openTime
     * @param dueTime
     * @param closeTime
     * @return
     */
    public String createContentReviewAssignment(Assignment a, String assignmentRef, Instant openTime, Instant dueTime, Instant closeTime);

    public String getTotalTimeSheet(AssignmentSubmissionSubmitter asnSubmissionSubmiter);

    public Integer timeToInt(String time);

    public String intToTime(int time);

    public boolean isTimeSheetEnabled(String siteId);

    /**
     * The name of the content review service being used e.g. Turnitin
     * @return A String containing the name of the content review service
     */
    public String getContentReviewServiceName();
    
    public String getAssignmentModifier(String modifier);

    public boolean allowAddTags(String context);

    public FormattedText getFormattedText();

    /**
     * Returns true if the submission contains instructor feedback, whether as comment text (inline) or attachments.
     */
    public boolean doesSubmissionHaveInstructorFeedback(AssignmentSubmission submission);

    /**
     * Returns whether an unreleased submission has a grade or feedback eligible for bulk release.
     * This checks submission state only; updating the submission still requires permission.
     */
    public boolean isSubmissionEligibleForRelease(AssignmentSubmission submission);
}
