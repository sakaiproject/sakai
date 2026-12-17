/*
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
package org.sakaiproject.assignment.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.Before;
import org.junit.Test;
import org.sakaiproject.assignment.api.AssignmentConstants;
import org.sakaiproject.assignment.api.AssignmentService;
import org.sakaiproject.assignment.api.model.Assignment;
import org.sakaiproject.assignment.api.model.AssignmentSubmission;
import org.sakaiproject.assignment.impl.messaging.AssignmentLateJoinNotificationProvider;
import org.sakaiproject.messaging.api.UserNotificationData;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;

public class AssignmentLateJoinNotificationProviderTest {

    private AssignmentService assignmentService;
    private UserDirectoryService userDirectoryService;
    private AssignmentLateJoinNotificationProvider provider;
    private User student;

    @Before
    public void setUp() throws Exception {
        assignmentService = mock(AssignmentService.class);
        userDirectoryService = mock(UserDirectoryService.class);
        student = mock(User.class);

        provider = new AssignmentLateJoinNotificationProvider();
        provider.setAssignmentService(assignmentService);
        provider.setUserDirectoryService(userDirectoryService);

        when(userDirectoryService.getUser("student-1")).thenReturn(student);
    }

    @Test
    public void returnsNotificationOnlyForOpenUnsubmittedAssignment() throws Exception {
        String siteId = "site-1";
        Instant now = Instant.now();

        Assignment draft = mockAssignment("a-draft", "Draft", "instructor-1", true,
                now.minus(1, ChronoUnit.DAYS), true);
        Assignment future = mockAssignment("a-future", "Future", "instructor-1", false,
                now.plus(1, ChronoUnit.DAYS), true);
        Assignment noSubmit = mockAssignment("a-nosubmit", "No Submit", "instructor-1", false,
                now.minus(1, ChronoUnit.DAYS), false);
        Assignment submitted = mockAssignment("a-submitted", "Submitted", "instructor-1", false,
                now.minus(1, ChronoUnit.DAYS), true);
        Assignment pastDueStillOpen = mockAssignment("a-pastdue", "Past Due Open", "instructor-2", false,
                now.minus(5, ChronoUnit.DAYS), true);
        Assignment open = mockAssignment("a-open", "Open Quiz", "instructor-2", false,
                now.minus(1, ChronoUnit.DAYS), true);

        when(assignmentService.getAssignmentsForContext(siteId))
                .thenReturn(List.of(draft, future, noSubmit, submitted, pastDueStillOpen, open));
        when(assignmentService.getSubmission("a-submitted", student))
                .thenReturn(mock(AssignmentSubmission.class));
        when(assignmentService.getSubmission("a-pastdue", student)).thenReturn(null);
        when(assignmentService.getSubmission("a-open", student)).thenReturn(null);
        when(assignmentService.getDeepLink(siteId, "a-pastdue", "student-1"))
                .thenReturn("https://sakai.example/direct/a-pastdue");
        when(assignmentService.getDeepLink(siteId, "a-open", "student-1"))
                .thenReturn("https://sakai.example/direct/a-open");

        List<UserNotificationData> notifications =
                provider.getOpenItemNotificationsForUser(siteId, "student-1");

        assertEquals(2, notifications.size());
        UserNotificationData und = notifications.stream()
                .filter(n -> "Open Quiz".equals(n.getTitle()))
                .findFirst()
                .orElseThrow();
        assertEquals("instructor-2", und.getFrom());
        assertEquals("student-1", und.getTo());
        assertEquals(siteId, und.getSiteId());
        assertEquals("https://sakai.example/direct/a-open", und.getUrl());
        assertEquals(AssignmentConstants.TOOL_ID, und.getCommonToolId());
        assertEquals(AssignmentConstants.EVENT_AVAILABLE_ASSIGNMENT, und.getEvent());
        assertTrue(und.getRef().contains("a-open"));
        assertTrue(und.isSkipIfUnread());
    }

    @Test
    public void returnsEmptyListWhenUserDoesNotExist() throws Exception {
        when(userDirectoryService.getUser("missing-user"))
                .thenThrow(new UserNotDefinedException("missing-user"));

        List<UserNotificationData> notifications =
                provider.getOpenItemNotificationsForUser("site-1", "missing-user");

        assertTrue(notifications.isEmpty());
    }

    @Test
    public void skipsAssignmentWhenDeepLinkThrowsException() throws Exception {
        String siteId = "site-1";
        Instant now = Instant.now();
        Assignment open = mockAssignment("a-open", "Open", "instructor-1", false,
                now.minus(1, ChronoUnit.DAYS), true);

        when(assignmentService.getAssignmentsForContext(siteId)).thenReturn(List.of(open));
        when(assignmentService.getSubmission(eq("a-open"), any(User.class))).thenReturn(null);
        when(assignmentService.getDeepLink(siteId, "a-open", "student-1"))
                .thenThrow(new RuntimeException("link error"));

        List<UserNotificationData> notifications =
                provider.getOpenItemNotificationsForUser(siteId, "student-1");

        assertTrue(notifications.isEmpty());
    }

    private Assignment mockAssignment(String id, String title, String author, boolean draft,
            Instant openDate, boolean canSubmit) {
        Assignment assignment = mock(Assignment.class);
        when(assignment.getId()).thenReturn(id);
        when(assignment.getContext()).thenReturn("site-1");
        when(assignment.getTitle()).thenReturn(title);
        when(assignment.getAuthor()).thenReturn(author);
        when(assignment.getDraft()).thenReturn(draft);
        when(assignment.getOpenDate()).thenReturn(openDate);
        when(assignmentService.canSubmit(assignment, "student-1")).thenReturn(canSubmit);
        return assignment;
    }
}
