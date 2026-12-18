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
package org.sakaiproject.samigo.impl.messaging;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.sakaiproject.authz.api.AuthzGroupService;
import org.sakaiproject.messaging.api.AbstractLateJoinNotificationProvider;
import org.sakaiproject.messaging.api.UserNotificationData;
import org.sakaiproject.samigo.util.SamigoConstants;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.tool.assessment.data.dao.assessment.ExtendedTime;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentAccessControlIfc;
import org.sakaiproject.tool.assessment.facade.ExtendedTimeFacade;
import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacade;
import org.sakaiproject.user.api.UserDirectoryService;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class SamigoLateJoinNotificationProvider extends AbstractLateJoinNotificationProvider {

    @Setter private AuthzGroupService authzGroupService;
    @Setter private SiteService siteService;
    @Setter private UserDirectoryService userDirectoryService;
    @Setter private ExtendedTimeFacade extendedTimeFacade;
    @Setter private PublishedAssessmentLookup publishedAssessmentLookup;

    @Override
    public List<UserNotificationData> getOpenItemNotificationsForUser(String siteId, String userId) {
        List<UserNotificationData> result = new ArrayList<>();
        if (StringUtils.isBlank(siteId) || StringUtils.isBlank(userId)) {
            return result;
        }

        Instant now = Instant.now();
        PublishedAssessmentLookup assessmentLookup = assessmentLookup();

        Site site;
        try {
            site = siteService.getSite(siteId);
            userDirectoryService.getUser(userId);
        } catch (Exception e) {
            log.warn("Could not load site {} or user {} for Samigo late join notifications", siteId, userId, e);
            return result;
        }

        ToolConfiguration samigoTool = site.getToolForCommonId(SamigoConstants.TOOL_ID);
        if (samigoTool == null) {
            return result;
        }
        String url = site.getUrl() + "/tool/" + samigoTool.getId();

        List<PublishedAssessmentFacade> assessments =
                assessmentLookup.getBasicInfoOfAllActivePublishedAssessmentsByAgentId("title", true, siteId);
        if (assessments == null || assessments.isEmpty()) {
            return result;
        }

        for (PublishedAssessmentFacade pub : assessments) {
            if (pub == null || pub.getPublishedAssessmentId() == null) {
                continue;
            }
            try {
                PublishedAssessmentFacade detailed =
                        assessmentLookup.getPublishedAssessment(String.valueOf(pub.getPublishedAssessmentId()), true);
                PublishedAssessmentFacade target = detailed != null ? detailed : pub;

                AssessmentAccessControlIfc access = target.getAssessmentAccessControl();
                String releaseTo = access != null ? access.getReleaseTo() : target.getReleaseTo();
                if (AssessmentAccessControlIfc.ANONYMOUS_USERS.equals(releaseTo)) {
                    continue;
                }

                if (!isUserEligibleForRelease(site, target, releaseTo, userId)) {
                    continue;
                }

                List<ExtendedTime> extendedTimes = extendedTimeFacade != null
                        ? extendedTimeFacade.getEntriesForPub(target.getData())
                        : List.of();
                if (!isOpenForUser(target, extendedTimes, userId, siteId, now)) {
                    continue;
                }

                Integer submissions = assessmentLookup.getTotalSubmission(userId, String.valueOf(target.getPublishedAssessmentId()));
                if (submissions != null && submissions > 0) {
                    continue;
                }

                String from = StringUtils.isNotBlank(target.getCreatedBy()) ? target.getCreatedBy() : userId;
                String ref = "siteId=" + siteId
                        + ", assessmentId=" + target.getAssessmentId()
                        + ", publishedAssessmentId=" + target.getPublishedAssessmentId();
                UserNotificationData und = new UserNotificationData(
                        from, userId, siteId, target.getTitle(),
                        url, SamigoConstants.TOOL_ID, false, null);
                und.setEvent(SamigoConstants.EVENT_ASSESSMENT_AVAILABLE);
                und.setRef(ref);
                und.setSkipIfUnread(true);
                result.add(und);
            } catch (Exception ex) {
                log.warn("Failed to build Samigo late join notification for siteId={}, userId={}, pubId={}",
                        siteId, userId, pub.getPublishedAssessmentId(), ex);
            }
        }

        return result;
    }

    private PublishedAssessmentLookup assessmentLookup() {
        if (publishedAssessmentLookup == null) {
            publishedAssessmentLookup = PublishedAssessmentLookup.createDefault();
        }
        return publishedAssessmentLookup;
    }

    private boolean isUserEligibleForRelease(Site site, PublishedAssessmentFacade pub, String releaseTo, String userId) {
        if (StringUtils.isBlank(releaseTo) || releaseTo.equals(site.getTitle()) || releaseTo.equals(site.getId())) {
            return true;
        }
        if (AssessmentAccessControlIfc.RELEASE_TO_SELECTED_GROUPS.equals(releaseTo)) {
            Map<String, String> selectedGroups = pub.getReleaseToGroups();
            if (selectedGroups == null || selectedGroups.isEmpty()) {
                return false;
            }
            Set<String> groupRefs = new HashSet<>();
            for (String groupId : selectedGroups.keySet()) {
                groupRefs.add("/site/" + site.getId() + "/group/" + groupId);
            }
            Collection<String> groupUsers = authzGroupService.getAuthzUsersInGroups(groupRefs);
            return groupUsers != null && groupUsers.contains(userId);
        }
        return true;
    }

    /**
     * Applies base dates plus any matching user/group extended time, mirroring
     * {@link SamigoUserNotificationHandler} start-window behaviour and also checking due/retract.
     */
    private boolean isOpenForUser(PublishedAssessmentFacade target, List<ExtendedTime> extendedTimes,
            String userId, String siteId, Instant now) {
        Instant start = target.getStartDate() != null ? target.getStartDate().toInstant() : null;
        Instant due = target.getDueDate() != null ? target.getDueDate().toInstant() : null;
        Instant retract = target.getRetractDate() != null ? target.getRetractDate().toInstant() : null;

        ExtendedTime match = findExtendedTimeForUser(extendedTimes, userId, siteId);
        if (match != null) {
            if (match.getStartDate() != null) {
                start = match.getStartDate().toInstant();
            }
            if (match.getDueDate() != null) {
                due = match.getDueDate().toInstant();
            }
            if (match.getRetractDate() != null) {
                retract = match.getRetractDate().toInstant();
            }
        }

        if (start != null && start.isAfter(now)) {
            return false;
        }
        if (due != null && due.isBefore(now)) {
            return false;
        }
        if (retract != null && retract.isBefore(now)) {
            return false;
        }
        return true;
    }

    private ExtendedTime findExtendedTimeForUser(List<ExtendedTime> extendedTimes, String userId, String siteId) {
        if (extendedTimes == null || extendedTimes.isEmpty()) {
            return null;
        }
        ExtendedTime userMatch = null;
        ExtendedTime groupMatch = null;
        ListIterator<ExtendedTime> times = extendedTimes.listIterator();
        while (times.hasNext()) {
            ExtendedTime exTime = times.next();
            String user = exTime.getUser();
            if (StringUtils.isNotEmpty(user) && user.equals(userId)) {
                userMatch = exTime;
                break;
            }
            if (StringUtils.isNotEmpty(exTime.getGroup())) {
                Set<String> set = new HashSet<>();
                set.add("/site/" + siteId + "/group/" + exTime.getGroup());
                Collection<String> groupUsers = authzGroupService.getAuthzUsersInGroups(set);
                if (groupUsers != null && groupUsers.contains(userId)) {
                    groupMatch = exTime;
                }
            }
        }
        return userMatch != null ? userMatch : groupMatch;
    }
}
