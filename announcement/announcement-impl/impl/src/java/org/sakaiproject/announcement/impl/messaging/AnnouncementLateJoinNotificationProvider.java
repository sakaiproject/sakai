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
package org.sakaiproject.announcement.impl.messaging;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.sakaiproject.announcement.api.AnnouncementChannel;
import org.sakaiproject.announcement.api.AnnouncementChannelEdit;
import org.sakaiproject.announcement.api.AnnouncementMessage;
import org.sakaiproject.announcement.api.AnnouncementService;
import org.sakaiproject.authz.api.Member;
import org.sakaiproject.authz.api.SecurityAdvisor;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.messaging.api.AbstractLateJoinNotificationProvider;
import org.sakaiproject.messaging.api.UserNotificationData;
import org.sakaiproject.site.api.Group;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class AnnouncementLateJoinNotificationProvider extends AbstractLateJoinNotificationProvider {

    private static final String SELECTED_ROLES_PROPERTY = "selectedRoles";

    @Setter private AnnouncementService announcementService;
    @Setter private ServerConfigurationService serverConfigurationService;
    @Setter private SiteService siteService;
    @Setter private UserDirectoryService userDirectoryService;

    @Override
    public List<UserNotificationData> getOpenItemNotificationsForUser(String siteId, String userId) {
        List<UserNotificationData> result = new ArrayList<>();
        if (StringUtils.isBlank(siteId) || StringUtils.isBlank(userId)) {
            return result;
        }

        Site site;
        User user;
        try {
            site = siteService.getSite(siteId);
            user = userDirectoryService.getUser(userId);
        } catch (Exception e) {
            log.warn("Could not load site {} or user {} for Announcement late join notifications", siteId, userId, e);
            return result;
        }

        ToolConfiguration toolConfig = site.getToolForCommonId(AnnouncementService.SAKAI_ANNOUNCEMENT_TOOL_ID);
        if (toolConfig == null) {
            return result;
        }

        String channelRef = announcementService.channelReference(siteId, SiteService.MAIN_CONTAINER);
        if (StringUtils.isBlank(channelRef)) {
            return result;
        }

        List<AnnouncementMessage> messages = loadChannelMessages(channelRef, siteId);
        if (messages.isEmpty()) {
            return result;
        }

        Instant now = Instant.now();
        Member member = site.getMember(user.getId());
        String memberRoleId = (member != null && member.getRole() != null) ? member.getRole().getId() : null;

        for (AnnouncementMessage message : messages) {
            if (message == null || message.getHeader() == null) {
                continue;
            }
            if (Boolean.TRUE.equals(message.getHeader().getDraft())) {
                continue;
            }
            if (!announcementService.isMessageViewable(message)) {
                continue;
            }
            if (message.getHeader().getInstant() != null && now.isBefore(message.getHeader().getInstant())) {
                continue;
            }
            if (!isUserAllowedForMessage(site, message, userId, memberRoleId)) {
                continue;
            }

            String messageRef = message.getReference();
            String url = serverConfigurationService.getPortalUrl()
                    + "/directtool/"
                    + toolConfig.getId()
                    + "?itemReference="
                    + messageRef
                    + "&sakai_action=doShowmetadata";

            String title = message.getHeader().getSubject();
            User headerFrom = message.getHeader().getFrom();
            String from = (headerFrom != null && StringUtils.isNotBlank(headerFrom.getId())) ? headerFrom.getId() : userId;

            UserNotificationData und = new UserNotificationData(
                    from, userId, siteId, title, url, AnnouncementService.SAKAI_ANNOUNCEMENT_TOOL_ID, false, null);
            und.setEvent(AnnouncementService.EVENT_AVAILABLE_ANNC);
            und.setRef(messageRef);
            und.setSkipIfUnread(true);
            result.add(und);
        }

        return result;
    }

    /**
     * Load all stored channel messages without filtering by the current session user's role,
     * then eligibility for the late-joining user is applied separately.
     */
    private List<AnnouncementMessage> loadChannelMessages(String channelRef, String siteId) {
        SecurityAdvisor sa = unlock(new String[] {
                AnnouncementService.SECURE_ANNC_READ,
                AnnouncementService.SECURE_ANNC_READ_DRAFT,
                AnnouncementService.SECURE_ANNC_UPDATE_ANY
        });
        try {
            AnnouncementChannel channel = announcementService.getAnnouncementChannel(channelRef);
            if (channel instanceof AnnouncementChannelEdit) {
                return ((AnnouncementChannelEdit) channel).getMessagesForInstructors(null, false);
            }
            return channel.getMessages(null, false);
        } catch (IdUnusedException e) {
            log.debug("No announcement channel {} found for site {}", channelRef, siteId);
            return Collections.emptyList();
        } catch (Exception e) {
            log.warn("Could not read announcements for site {} channel {}", siteId, channelRef, e);
            return Collections.emptyList();
        } finally {
            lock(sa);
        }
    }

    private boolean isUserAllowedForMessage(Site site, AnnouncementMessage message, String userId, String memberRoleId) {
        Collection<String> groups = message.getHeader().getGroups();
        if (groups != null && !groups.isEmpty()) {
            boolean groupOk = false;
            for (String groupId : groups) {
                try {
                    Group group = site.getGroup(groupId);
                    if (group != null
                            && group.getUsersIsAllowed(AnnouncementService.SECURE_ANNC_READ).contains(userId)) {
                        groupOk = true;
                        break;
                    }
                } catch (Exception e) {
                    log.warn("Could not evaluate group {} for announcement late join in site {}", groupId, site.getId(), e);
                }
            }
            if (!groupOk) {
                return false;
            }
        }

        if (message.getProperties() != null) {
            List<String> selectedRoles = message.getProperties().getPropertyList(SELECTED_ROLES_PROPERTY);
            if (selectedRoles != null && !selectedRoles.isEmpty()) {
                return memberRoleId != null && selectedRoles.contains(memberRoleId);
            }
        }
        return true;
    }
}
