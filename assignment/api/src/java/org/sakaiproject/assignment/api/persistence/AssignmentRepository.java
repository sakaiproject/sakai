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
package org.sakaiproject.assignment.api.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.sakaiproject.assignment.api.model.Assignment;
import org.sakaiproject.assignment.api.model.AssignmentSubmission;
import org.sakaiproject.assignment.api.model.AssignmentSubmissionSubmitter;
import org.sakaiproject.serialization.SerializableRepository;

/**
 * Created by enietzel on 4/12/17.
 */

public interface AssignmentRepository extends SerializableRepository<Assignment, String> {

    Assignment findAssignment(String id);

    /** Lock the assignment until transaction completion and read its current deleted flag. */
    Assignment findAssignmentForUpdate(String id);

    /** Lock the assignment and read its deleted flag without flushing pending submission edits. */
    boolean lockAssignmentAndCheckDeleted(String assignmentId);

    /**
     * Lock the submission until transaction completion and reload its current state. Pending changes in the
     * session are flushed first so the reload doesn't discard them.
     *
     * @return the locked submission, or null if there is none with this id
     */
    AssignmentSubmission findSubmissionForUpdate(String submissionId);

    List<Assignment> findAssignmentsBySite(String siteId);

    List<Assignment> findDeletedAssignmentsBySite(String siteId);

    List<String> findAllAssignmentIds();

    void newAssignment(Assignment assignment);

    boolean existsAssignment(String assignmentId);

    void deleteAssignment(String assignmentId);

    void deleteSubmission(String submissionId);

    void softDeleteAssignment(String assignmentId);

    AssignmentSubmission findSubmission(String submissionId);

    void updateSubmission(AssignmentSubmission submission);

    boolean existsSubmission(String submissionId);

    boolean existsSubmissionSubmitter(Long submissionSubmitterId);

    AssignmentSubmission newSubmission(String assignmentId,
                       Optional<String> groupId,
                       Optional<Set<AssignmentSubmissionSubmitter>> submitters,
                       Optional<Set<String>> feedbackAttachments,
                       Optional<Set<String>> submittedAttachments,
                       Optional<Map<String, String>> properties);

    AssignmentSubmission findSubmissionForUser(String assignmentId, String userId);

    List<AssignmentSubmission> findSubmissionForUsers(String assignmentId, List<String> userIds);

    /**
     * Load submissions for several assignments in one query.
     * Blank ids are ignored. Missing assignment ids produce no rows.
     */
    List<AssignmentSubmission> findSubmissions(Collection<String> assignmentIds);

    AssignmentSubmission findSubmissionForGroup(String assignmentId, String groupId);

    long countAssignmentsBySite(String siteId);

    /**
     * Count submissions for a given assignment.
     * If any of the parameters are null they are not included in the query.
     * @param assignmentId the assignment id whose submissions should be counted
     * @param graded if not null adds the requirement that the submission's graded field matches this value
     * @param hasSubmissionDate if not null adds the requirement of whether the submitted date can be null or not
     * @param userSubmission if not null adds the requirement that the submission's userSubmission field matches this value
     * @return
     */
    long countAssignmentSubmissions(String assignmentId, Boolean graded, Boolean hasSubmissionDate, Boolean userSubmission, List<String> userIds);

    void resetAssignment(Assignment assignment);

    /**
     * Find assignments that are linked with to a gradebook item
     * @param context the context the assignment is in
     * @param linkId the linked id or name of the gradebook item
     * @return the assignment id or empty if none is found
     */
    List<Assignment> findAssignmentsForGradebookLink(String context, String linkId);

    Collection<String> findGroupsForAssignmentById(String assignmentId);

}
