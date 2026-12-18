/**
 * Copyright (c) 2026 The Apereo Foundation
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
package org.sakaiproject.assignment.impl.messaging;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.lang3.StringUtils;
import org.sakaiproject.assignment.api.AssignmentConstants;
import org.sakaiproject.assignment.api.AssignmentReferenceReckoner;
import org.sakaiproject.assignment.api.AssignmentService;
import org.sakaiproject.assignment.api.model.Assignment;
import org.sakaiproject.messaging.api.AbstractLateJoinNotificationProvider;
import org.sakaiproject.messaging.api.UserNotificationData;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.springframework.beans.factory.annotation.Autowired;

@Slf4j
public class AssignmentLateJoinNotificationProvider extends AbstractLateJoinNotificationProvider {

    @Setter @Autowired private AssignmentService assignmentService;
    @Setter @Autowired private UserDirectoryService userDirectoryService;

    @Override
    public List<UserNotificationData> getOpenItemNotificationsForUser(String siteId, String userId) {
        List<UserNotificationData> result = new ArrayList<>();
        Instant now = Instant.now();

        User user;
        try {
            user = userDirectoryService.getUser(userId);
        } catch (Exception e) {
            log.warn("Could not load user {} for Assignment late join notifications", userId, e);
            return result;
        }

        for (Assignment assignment : assignmentService.getAssignmentsForContext(siteId)) {
            if (assignment == null || Boolean.TRUE.equals(assignment.getDraft())) {
                continue;
            }
            Instant openDate = assignment.getOpenDate();
            if (openDate != null && openDate.isAfter(now)) {
                continue;
            }
            if (!assignmentService.canSubmit(assignment, userId)) {
                continue;
            }
            try {
                if (assignmentService.getSubmission(assignment.getId(), user) != null) {
                    continue;
                }
                String url = assignmentService.getDeepLink(siteId, assignment.getId(), userId);
                String ref = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
                String from = StringUtils.isNotBlank(assignment.getAuthor()) ? assignment.getAuthor() : userId;
                UserNotificationData und = new UserNotificationData(
                        from, userId, siteId, assignment.getTitle(),
                        url, AssignmentConstants.TOOL_ID, false, null);
                und.setEvent(AssignmentConstants.EVENT_AVAILABLE_ASSIGNMENT);
                und.setRef(ref);
                und.setSkipIfUnread(true);
                result.add(und);
            } catch (Exception ex) {
                log.warn("Failed to build late join notification for siteId={}, userId={}, assignmentId={}",
                        siteId, userId, assignment.getId(), ex);
            }
        }
        return result;
    }
}
