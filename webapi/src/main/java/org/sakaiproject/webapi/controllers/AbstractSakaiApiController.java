/******************************************************************************
 * Copyright 2015 sakaiproject.org Licensed under the Educational
 * Community License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License at
 *
 * http://opensource.org/licenses/ECL-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 ******************************************************************************/
package org.sakaiproject.webapi.controllers;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.entity.api.ResourceProperties;
import org.sakaiproject.portal.api.PortalService;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.Preferences;
import org.sakaiproject.user.api.PreferencesService;
import org.sakaiproject.webapi.exception.MissingSessionException;
import org.sakaiproject.webapi.exception.UnknownSiteException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Setter
abstract class AbstractSakaiApiController {

    @Autowired
    @Qualifier("org.sakaiproject.tool.api.SessionManager")
    private SessionManager sessionManager;

    @Autowired
    protected SiteService siteService;

    @Autowired
    protected PortalService portalService;

    @Autowired
    protected PreferencesService preferencesService;

    /**
     * Check for a valid session. If not valid a 403 Forbidden will be returned.
     */
    Session checkSakaiSession() {

        try {
            Session session = sessionManager.getCurrentSession();
            if (StringUtils.isBlank(session.getUserId())) {
                log.error("Sakai user session is invalid");
                throw new MissingSessionException();
            }
            return session;
        } catch (IllegalStateException e) {
            log.error("Could not retrieve the sakai session");
            throw new MissingSessionException(e.getCause());
        }
    }

    /**
     * Checks for a valid site Id and returns site.
     * If not valid a 400 Bad Request will be returned.
     */
    Site checkSite(String siteId) {

        return siteService.getOptionalSite(siteId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No site for id: " + siteId));
    }

    /**
     * Returns the list of site IDs hidden by the current user in Preferences > Sites.
     */
    protected List<String> getHiddenSites() {

        String userId = sessionManager.getCurrentSessionUserId();
        if (StringUtils.isBlank(userId)) {
            return List.of();
        }
        Preferences prefs = preferencesService.getPreferences(userId);
        if (prefs == null) {
            return List.of();
        }
        ResourceProperties props = prefs.getProperties(PreferencesService.SITENAV_PREFS_KEY);
        if (props == null) {
            return List.of();
        }
        List<String> hidden = props.getPropertyList("exclude");
        return hidden != null ? hidden : List.of();
    }

    /**
     * Returns the current user's pinned site IDs excluding any sites hidden in preferences.
     */
    protected List<String> getVisiblePinnedSites() {

        List<String> hiddenSites = getHiddenSites();
        return portalService.getPinnedSites().stream()
            .filter(siteId -> !hiddenSites.contains(siteId))
            .collect(Collectors.toList());
    }

    protected List<Map<String, String>> getPinnedSiteList() {

        return getVisiblePinnedSites().stream().map(siteId -> {

            return siteService.getOptionalSite(siteId).map(site -> Map.of("siteId", siteId, "title", site.getTitle()))
                .orElse(Map.of("siteId", siteId, "title", siteId));
        }).collect(Collectors.toList());
    }
}
