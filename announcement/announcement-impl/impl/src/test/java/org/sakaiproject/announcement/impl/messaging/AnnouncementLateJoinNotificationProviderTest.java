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
package org.sakaiproject.announcement.impl.messaging;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.sakaiproject.announcement.api.AnnouncementChannelEdit;
import org.sakaiproject.announcement.api.AnnouncementMessage;
import org.sakaiproject.announcement.api.AnnouncementMessageHeader;
import org.sakaiproject.announcement.api.AnnouncementService;
import org.sakaiproject.authz.api.Member;
import org.sakaiproject.authz.api.Role;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.entity.api.ResourceProperties;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.messaging.api.UserMessagingService;
import org.sakaiproject.messaging.api.UserNotificationData;
import org.sakaiproject.site.api.Group;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;

@RunWith(MockitoJUnitRunner.class)
public class AnnouncementLateJoinNotificationProviderTest {

    private static final String SITE_ID = "site-1";
    private static final String USER_ID = "student-1";
    private static final String CHANNEL_REF = "/announcement/channel/site-1/main";

    @Mock private AnnouncementService announcementService;
    @Mock private ServerConfigurationService serverConfigurationService;
    @Mock private SiteService siteService;
    @Mock private UserDirectoryService userDirectoryService;
    @Mock private SecurityService securityService;
    @Mock private UserMessagingService userMessagingService;
    @Mock private Site site;
    @Mock private User user;
    @Mock private ToolConfiguration toolConfig;
    @Mock private AnnouncementChannelEdit channel;

    private AnnouncementLateJoinNotificationProvider provider;

    @Before
    public void setUp() throws Exception {
        provider = new AnnouncementLateJoinNotificationProvider();
        provider.setAnnouncementService(announcementService);
        provider.setServerConfigurationService(serverConfigurationService);
        provider.setSiteService(siteService);
        provider.setUserDirectoryService(userDirectoryService);
        provider.setSecurityService(securityService);
        provider.setUserMessagingService(userMessagingService);

        when(user.getId()).thenReturn(USER_ID);
        when(toolConfig.getId()).thenReturn("tool-annc-1");
        when(serverConfigurationService.getPortalUrl()).thenReturn("https://sakai.example/portal");

        when(siteService.getSite(SITE_ID)).thenReturn(site);
        when(userDirectoryService.getUser(USER_ID)).thenReturn(user);
        when(site.getToolForCommonId(AnnouncementService.SAKAI_ANNOUNCEMENT_TOOL_ID)).thenReturn(toolConfig);
        when(announcementService.channelReference(SITE_ID, SiteService.MAIN_CONTAINER)).thenReturn(CHANNEL_REF);
        when(announcementService.getAnnouncementChannel(CHANNEL_REF)).thenReturn(channel);
    }

    @Test
    public void returnsNotificationOnlyForVisibleEligibleAnnouncements() throws Exception {
        Instant now = Instant.now();

        AnnouncementMessage draft = mockMessage(
                "/announcement/msg/draft", "Draft", "instructor-1", true, true,
                now.minus(1, ChronoUnit.DAYS), Collections.emptyList(), null);

        AnnouncementMessage hidden = mockMessage(
                "/announcement/msg/hidden", "Hidden", "instructor-1", false, false,
                now.minus(1, ChronoUnit.DAYS), Collections.emptyList(), null);

        AnnouncementMessage future = mockMessage(
                "/announcement/msg/future", "Future", "instructor-1", false, true,
                now.plus(2, ChronoUnit.DAYS), Collections.emptyList(), null);

        AnnouncementMessage wrongGroup = mockMessage(
                "/announcement/msg/group-no", "Group No", "instructor-1", false, true,
                now.minus(1, ChronoUnit.DAYS), List.of("grp-other"), null);
        Group otherGroup = mock(Group.class);
        when(otherGroup.getUsersIsAllowed(AnnouncementService.SECURE_ANNC_READ)).thenReturn(Set.of("student-2"));
        when(site.getGroup("grp-other")).thenReturn(otherGroup);

        AnnouncementMessage wrongRole = mockMessage(
                "/announcement/msg/role-no", "Role No", "instructor-1", false, true,
                now.minus(1, ChronoUnit.DAYS), Collections.emptyList(), List.of("Instructor"));

        AnnouncementMessage valid = mockMessage(
                "/announcement/msg/valid", "Welcome", "instructor-2", false, true,
                now.minus(1, ChronoUnit.DAYS), List.of("grp-1"), List.of("Student"));
        Group allowedGroup = mock(Group.class);
        when(allowedGroup.getUsersIsAllowed(AnnouncementService.SECURE_ANNC_READ)).thenReturn(Set.of(USER_ID));
        when(site.getGroup("grp-1")).thenReturn(allowedGroup);

        Member member = mock(Member.class);
        Role role = mock(Role.class);
        when(role.getId()).thenReturn("Student");
        when(member.getRole()).thenReturn(role);
        when(site.getMember(USER_ID)).thenReturn(member);

        when(channel.getMessagesForInstructors(null, false))
                .thenReturn(List.of(draft, hidden, future, wrongGroup, wrongRole, valid));

        List<UserNotificationData> notifications = provider.getOpenItemNotificationsForUser(SITE_ID, USER_ID);

        assertEquals(1, notifications.size());
        UserNotificationData und = notifications.get(0);
        assertEquals("instructor-2", und.getFrom());
        assertEquals(USER_ID, und.getTo());
        assertEquals(SITE_ID, und.getSiteId());
        assertEquals("Welcome", und.getTitle());
        assertEquals("/announcement/msg/valid", und.getRef());
        assertEquals(
                "https://sakai.example/portal/directtool/tool-annc-1?itemReference=/announcement/msg/valid&sakai_action=doShowmetadata",
                und.getUrl());
        assertEquals(AnnouncementService.SAKAI_ANNOUNCEMENT_TOOL_ID, und.getCommonToolId());
        assertEquals(AnnouncementService.EVENT_AVAILABLE_ANNC, und.getEvent());
        assertTrue(und.isSkipIfUnread());
    }

    @Test
    public void returnsEmptyWhenChannelDoesNotExist() throws Exception {
        when(announcementService.getAnnouncementChannel(CHANNEL_REF))
                .thenThrow(new IdUnusedException(CHANNEL_REF));

        assertTrue(provider.getOpenItemNotificationsForUser(SITE_ID, USER_ID).isEmpty());
    }

    @Test
    public void returnsEmptyWhenToolMissingOrInputsBlank() {
        when(site.getToolForCommonId(AnnouncementService.SAKAI_ANNOUNCEMENT_TOOL_ID)).thenReturn(null);
        assertTrue(provider.getOpenItemNotificationsForUser(SITE_ID, USER_ID).isEmpty());

        assertTrue(provider.getOpenItemNotificationsForUser("", USER_ID).isEmpty());
        assertTrue(provider.getOpenItemNotificationsForUser(SITE_ID, " ").isEmpty());
    }

    @Test
    public void returnsEmptyWhenUserDoesNotExist() throws Exception {
        when(userDirectoryService.getUser("missing")).thenThrow(new UserNotDefinedException("missing"));

        assertTrue(provider.getOpenItemNotificationsForUser(SITE_ID, "missing").isEmpty());
    }

    private AnnouncementMessage mockMessage(
            String reference, String subject, String senderId, boolean draft, boolean viewable,
            Instant instant, List<String> groups, List<String> selectedRoles) {
        AnnouncementMessage message = mock(AnnouncementMessage.class);
        AnnouncementMessageHeader header = mock(AnnouncementMessageHeader.class);
        ResourceProperties props = mock(ResourceProperties.class);
        User sender = mock(User.class);

        lenient().when(sender.getId()).thenReturn(senderId);
        when(header.getDraft()).thenReturn(draft);
        lenient().when(header.getInstant()).thenReturn(instant);
        lenient().when(header.getGroups()).thenReturn(groups);
        lenient().when(header.getSubject()).thenReturn(subject);
        lenient().when(header.getFrom()).thenReturn(sender);

        when(message.getHeader()).thenReturn(header);
        lenient().when(message.getReference()).thenReturn(reference);
        lenient().when(message.getProperties()).thenReturn(props);
        lenient().when(props.getPropertyList("selectedRoles")).thenReturn(selectedRoles);
        lenient().when(announcementService.isMessageViewable(message)).thenReturn(viewable);

        return message;
    }
}
