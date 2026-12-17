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
package org.sakaiproject.samigo.impl.messaging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Before;
import org.junit.Test;
import org.sakaiproject.authz.api.AuthzGroupService;
import org.sakaiproject.messaging.api.UserNotificationData;
import org.sakaiproject.samigo.util.SamigoConstants;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.tool.assessment.data.dao.assessment.ExtendedTime;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentAccessControlIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.PublishedAssessmentIfc;
import org.sakaiproject.tool.assessment.facade.ExtendedTimeFacade;
import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacade;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;

public class SamigoLateJoinNotificationProviderTest {

    private AuthzGroupService authzGroupService;
    private SiteService siteService;
    private UserDirectoryService userDirectoryService;
    private PublishedAssessmentLookup publishedAssessmentLookup;
    private ExtendedTimeFacade extendedTimeFacade;
    private SamigoLateJoinNotificationProvider provider;
    private Site site;

    @Before
    public void setUp() throws Exception {
        authzGroupService = mock(AuthzGroupService.class);
        siteService = mock(SiteService.class);
        userDirectoryService = mock(UserDirectoryService.class);
        publishedAssessmentLookup = mock(PublishedAssessmentLookup.class);
        extendedTimeFacade = mock(ExtendedTimeFacade.class);
        site = mock(Site.class);

        provider = new SamigoLateJoinNotificationProvider();
        provider.setAuthzGroupService(authzGroupService);
        provider.setSiteService(siteService);
        provider.setUserDirectoryService(userDirectoryService);
        provider.setPublishedAssessmentLookup(publishedAssessmentLookup);
        provider.setExtendedTimeFacade(extendedTimeFacade);

        when(site.getId()).thenReturn("site-1");
        when(site.getTitle()).thenReturn("Course 1");
        when(site.getUrl()).thenReturn("https://sakai.example/site/site-1");

        ToolConfiguration toolConfig = mock(ToolConfiguration.class);
        when(toolConfig.getId()).thenReturn("tool-samigo-1");
        when(site.getToolForCommonId(SamigoConstants.TOOL_ID)).thenReturn(toolConfig);

        when(siteService.getSite("site-1")).thenReturn(site);
        when(userDirectoryService.getUser("student-1")).thenReturn(mock(User.class));
    }

    @Test
    public void returnsNotificationOnlyForOpenEligibleUnsubmittedAssessment() {
        Instant now = Instant.now();

        PublishedAssessmentFacade anonymous = mockAssessment(
                10L, 100L, "Anon", "instructor-1", AssessmentAccessControlIfc.ANONYMOUS_USERS,
                null, Date.from(now.minus(1, ChronoUnit.DAYS)), Date.from(now.plus(2, ChronoUnit.DAYS)), null, 0);

        PublishedAssessmentFacade future = mockAssessment(
                11L, 101L, "Future", "instructor-1", "Course 1",
                null, Date.from(now.plus(1, ChronoUnit.DAYS)), Date.from(now.plus(3, ChronoUnit.DAYS)), null, 0);

        PublishedAssessmentFacade expired = mockAssessment(
                12L, 102L, "Expired", "instructor-1", "Course 1",
                null, Date.from(now.minus(3, ChronoUnit.DAYS)), Date.from(now.minus(1, ChronoUnit.HOURS)), null, 0);

        PublishedAssessmentFacade retracted = mockAssessment(
                13L, 103L, "Retracted", "instructor-1", "Course 1",
                null, Date.from(now.minus(2, ChronoUnit.DAYS)), Date.from(now.plus(2, ChronoUnit.DAYS)),
                Date.from(now.minus(30, ChronoUnit.MINUTES)), 0);

        PublishedAssessmentFacade submitted = mockAssessment(
                14L, 104L, "Submitted", "instructor-1", "Course 1",
                null, Date.from(now.minus(1, ChronoUnit.DAYS)), Date.from(now.plus(2, ChronoUnit.DAYS)), null, 1);

        PublishedAssessmentFacade groupRestricted = mockAssessment(
                15L, 105L, "Group Quiz", "instructor-2", AssessmentAccessControlIfc.RELEASE_TO_SELECTED_GROUPS,
                Map.of("grp-1", "Group 1"), Date.from(now.minus(1, ChronoUnit.DAYS)),
                Date.from(now.plus(2, ChronoUnit.DAYS)), null, 0);
        when(authzGroupService.getAuthzUsersInGroups(Set.of("/site/site-1/group/grp-1")))
                .thenReturn(Set.of("student-1"));

        when(publishedAssessmentLookup.getBasicInfoOfAllActivePublishedAssessmentsByAgentId("title", true, "site-1"))
                .thenReturn(List.of(anonymous, future, expired, retracted, submitted, groupRestricted));

        List<UserNotificationData> notifications = provider.getOpenItemNotificationsForUser("site-1", "student-1");

        assertEquals(1, notifications.size());
        UserNotificationData und = notifications.get(0);
        assertEquals("instructor-2", und.getFrom());
        assertEquals("student-1", und.getTo());
        assertEquals("site-1", und.getSiteId());
        assertEquals("Group Quiz", und.getTitle());
        assertEquals("https://sakai.example/site/site-1/tool/tool-samigo-1", und.getUrl());
        assertEquals("siteId=site-1, assessmentId=105, publishedAssessmentId=15", und.getRef());
        assertEquals(SamigoConstants.TOOL_ID, und.getCommonToolId());
        assertEquals(SamigoConstants.EVENT_ASSESSMENT_AVAILABLE, und.getEvent());
        assertTrue(und.isSkipIfUnread());
    }

    @Test
    public void usesExtendedTimeWhenPresentForUser() {
        Instant now = Instant.now();
        PublishedAssessmentFacade baseClosed = mockAssessment(
                20L, 200L, "Extended Open", "instructor-1", "Course 1",
                null, Date.from(now.plus(2, ChronoUnit.DAYS)), Date.from(now.plus(5, ChronoUnit.DAYS)), null, 0);

        ExtendedTime extended = new ExtendedTime();
        extended.setUser("student-1");
        extended.setStartDate(Date.from(now.minus(1, ChronoUnit.HOURS)));
        extended.setDueDate(Date.from(now.plus(3, ChronoUnit.DAYS)));
        when(extendedTimeFacade.getEntriesForPub(baseClosed.getData())).thenReturn(List.of(extended));

        when(publishedAssessmentLookup.getBasicInfoOfAllActivePublishedAssessmentsByAgentId("title", true, "site-1"))
                .thenReturn(List.of(baseClosed));

        List<UserNotificationData> notifications = provider.getOpenItemNotificationsForUser("site-1", "student-1");

        assertEquals(1, notifications.size());
        assertEquals("Extended Open", notifications.get(0).getTitle());
    }

    @Test
    public void excludesGroupRestrictedAssessmentWhenUserNotInGroup() {
        Instant now = Instant.now();

        PublishedAssessmentFacade groupQuiz = mockAssessment(
                20L, 200L, "Restricted", "instructor-1", AssessmentAccessControlIfc.RELEASE_TO_SELECTED_GROUPS,
                Map.of("grp-2", "Group 2"), Date.from(now.minus(1, ChronoUnit.DAYS)),
                Date.from(now.plus(2, ChronoUnit.DAYS)), null, 0);
        when(authzGroupService.getAuthzUsersInGroups(Set.of("/site/site-1/group/grp-2")))
                .thenReturn(Set.of("other-student"));

        when(publishedAssessmentLookup.getBasicInfoOfAllActivePublishedAssessmentsByAgentId("title", true, "site-1"))
                .thenReturn(List.of(groupQuiz));

        List<UserNotificationData> notifications = provider.getOpenItemNotificationsForUser("site-1", "student-1");

        assertTrue(notifications.isEmpty());
    }

    @Test
    public void returnsEmptyWhenSiteOrToolMissing() {
        when(site.getToolForCommonId(SamigoConstants.TOOL_ID)).thenReturn(null);

        assertTrue(provider.getOpenItemNotificationsForUser("site-1", "student-1").isEmpty());
        assertTrue(provider.getOpenItemNotificationsForUser("", "student-1").isEmpty());
        assertTrue(provider.getOpenItemNotificationsForUser("site-1", " ").isEmpty());
    }

    @Test
    public void returnsEmptyWhenUserDoesNotExist() throws Exception {
        when(userDirectoryService.getUser("missing")).thenThrow(new UserNotDefinedException("missing"));

        assertTrue(provider.getOpenItemNotificationsForUser("site-1", "missing").isEmpty());
    }

    private PublishedAssessmentFacade mockAssessment(
            Long id, Long assessmentId, String title, String createdBy, String releaseTo,
            Map<String, String> releaseToGroups, Date startDate, Date dueDate,
            Date retractDate, int submissions) {
        PublishedAssessmentFacade facade = mock(PublishedAssessmentFacade.class);
        AssessmentAccessControlIfc access = mock(AssessmentAccessControlIfc.class);
        PublishedAssessmentIfc data = mock(PublishedAssessmentIfc.class);

        when(facade.getPublishedAssessmentId()).thenReturn(id);
        when(facade.getAssessmentId()).thenReturn(assessmentId);
        when(facade.getTitle()).thenReturn(title);
        when(facade.getCreatedBy()).thenReturn(createdBy);
        when(facade.getReleaseTo()).thenReturn(releaseTo);
        when(facade.getReleaseToGroups()).thenReturn(releaseToGroups);
        when(facade.getStartDate()).thenReturn(startDate);
        when(facade.getDueDate()).thenReturn(dueDate);
        when(facade.getRetractDate()).thenReturn(retractDate);
        when(facade.getData()).thenReturn(data);

        when(access.getReleaseTo()).thenReturn(releaseTo);
        when(facade.getAssessmentAccessControl()).thenReturn(access);

        when(publishedAssessmentLookup.getPublishedAssessment(String.valueOf(id), true)).thenReturn(facade);
        when(publishedAssessmentLookup.getTotalSubmission("student-1", String.valueOf(id))).thenReturn(submissions);
        when(extendedTimeFacade.getEntriesForPub(data)).thenReturn(List.of());
        return facade;
    }
}
