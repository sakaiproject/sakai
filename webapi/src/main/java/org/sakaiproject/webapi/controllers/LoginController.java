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

import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.event.api.UsageSessionService;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.Authentication;
import org.sakaiproject.user.api.AuthenticationException;
import org.sakaiproject.user.api.Evidence;
import org.sakaiproject.util.IdPwEvidence;
import org.sakaiproject.util.RequestFilter;
import org.sakaiproject.user.api.AuthenticationManager;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.webapi.beans.LoginRestBean;
import org.sakaiproject.webapi.security.PublicApi;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import jakarta.annotation.Resource;

@Slf4j
@Setter
@RestController
public class LoginController extends AbstractSakaiApiController {

	@Resource
	private SessionManager sessionManager;

	@Resource
	private UsageSessionService usageSessionService;

	@Resource
	private UserDirectoryService userDirectoryService;

    @Resource
    private ServerConfigurationService serverConfigurationService;

    @Resource
    private AuthenticationManager authenticationManager;

	@PublicApi("Login establishes a Sakai session.")
    @PostMapping("/login")
    public ResponseEntity<String> login(LoginRestBean loginBean, HttpServletRequest request, HttpServletResponse response) throws AuthenticationException {

        String username = loginBean.getUsername();
        String password = loginBean.getPassword();

        if (StringUtils.isAnyBlank(username, password)) {
            return ResponseEntity.badRequest().body("username and password are required");
        }

        String cookieName = "JSESSIONID";
        boolean displayModJkWarning = true;

        String ipAddress = request.getRemoteAddr();

        Evidence e = new IdPwEvidence(username, password, ipAddress);
        Authentication a = authenticationManager.authenticate(e);

        Session s = sessionManager.startSession();

        if (s == null) {
            log.warn("/api/login failed to establish session for username={} ip={}", username, ipAddress);
            return new ResponseEntity<>("Unable to establish session", HttpStatus.INTERNAL_SERVER_ERROR);
        } else {
            // We do not care too much on the off-chance that this fails - folks simply won't show up in presence
            // and events won't be trackable back to people / IP Addresses - but if it fails - there is nothing
            // we can do anyway.

            sessionManager.setCurrentSession(s);

            usageSessionService.login(a.getUid(), username, ipAddress, "/api/login", UsageSessionService.EVENT_LOGIN_WS);

            log.debug("/api/login username={} ip={}", username, ipAddress);

            // retrieve the configured cookie name, if any
            if (System.getProperty(RequestFilter.SAKAI_COOKIE_PROP) != null) {
                cookieName = System.getProperty(RequestFilter.SAKAI_COOKIE_PROP);
            }

            // retrieve the configured cookie domain, if any

            // compute the session cookie suffix, based on this configured server id
            String suffix = System.getProperty(RequestFilter.SAKAI_SERVERID);
            if (StringUtils.isEmpty(suffix)) {
                if (displayModJkWarning) {
                    log.warn("no sakai.serverId system property set - mod_jk load balancing will not function properly");
                }
                displayModJkWarning = false;
                suffix = "sakai";
            }

            Cookie c = new Cookie(cookieName, s.getId() + "." + suffix);
            c.setPath("/");
            c.setHttpOnly(serverConfigurationService.getBoolean(RequestFilter.SAKAI_COOKIE_HTTP_ONLY, true));
            c.setMaxAge(-1);
            if (System.getProperty(RequestFilter.SAKAI_COOKIE_DOMAIN) != null) {
                c.setDomain(System.getProperty(RequestFilter.SAKAI_COOKIE_DOMAIN));
            }
            if (request.isSecure() == true) {
                c.setSecure(true);
            }

            if (response != null) {
                response.addCookie(c);
            }

            log.debug("/api/login username={} ip={}", username, ipAddress);
            return ResponseEntity.ok(s.getId());
        }
	}
}
