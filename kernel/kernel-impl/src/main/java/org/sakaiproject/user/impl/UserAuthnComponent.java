/**********************************************************************************
 * $URL$
 * $Id$
 ***********************************************************************************
 *
 * Copyright (c) 2005, 2006, 2007, 2008 Sakai Foundation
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

package org.sakaiproject.user.impl;

import java.util.Locale;

import org.apache.commons.codec.digest.DigestUtils;
import org.sakaiproject.user.api.Authentication;
import org.sakaiproject.user.api.AuthenticationException;
import org.sakaiproject.user.api.AuthenticationManager;
import org.sakaiproject.user.api.AuthenticationMissingException;
import org.sakaiproject.user.api.AuthenticationUnknownException;
import org.sakaiproject.user.api.Evidence;
import org.sakaiproject.user.api.ExternalTrustedEvidence;
import org.sakaiproject.user.api.IdPwEvidence;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;
import org.sakaiproject.util.IPAddrUtil;
import org.sakaiproject.util.WebDavEvidence;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * <p>
 * An Authentication component working with the UserDirectoryService.
 * </p>
 */
@Slf4j
public class UserAuthnComponent implements AuthenticationManager {

    @Setter protected UserDirectoryService userDirectoryService;
    @Setter protected AuthenticationCache authenticationCache;
    @Setter protected PasswordLoginBackoff passwordLoginBackoff;


    public void init() {
        log.info("init()");
    }

    public void destroy() {
        log.info("destroy()");
    }

    public Authentication authenticate(Evidence e) throws AuthenticationException {
        if (e instanceof IdPwEvidence) {
            IdPwEvidence evidence = (IdPwEvidence) e;

            // reject null or blank
            if ((evidence.getPassword() == null) || (evidence.getPassword().trim().length() == 0)
                    || (evidence.getIdentifier() == null) || (evidence.getIdentifier().trim().length() == 0)) {
                throw new AuthenticationException("Invalid Login: Either identifier or password empty.");
            }

            String accountKey = passwordLoginKey(evidence.getIdentifier());
            passwordLoginBackoff.check(accountKey);
            boolean webDav = evidence instanceof WebDavEvidence;
            Authentication cached = null;
            if (webDav) {
                try {
                    cached = authenticationCache.getAuthentication(evidence.getIdentifier(), evidence.getPassword());
                } catch (AuthenticationException ex) {
                    // Repeated cached failures consume the same allowance as new guesses.
                    passwordLoginBackoff.reserve(accountKey);
                    throw ex;
                }
            }
            User user;
            if (cached == null) {
                passwordLoginBackoff.reserve(accountKey);
                user = userDirectoryService.authenticate(evidence.getIdentifier(), evidence.getPassword());
                if (user == null) {
                    if (webDav) {
                        authenticationCache.putAuthenticationFailure(evidence.getIdentifier(), evidence.getPassword());
                    }
                    throw new AuthenticationException("Invalid Login: Either user not found or password incorrect.");
                }
            } else {
                try {
                    user = userDirectoryService.getUser(cached.getUid());
                } catch (UserNotDefinedException ex) {
                    authenticationCache.removeAuthentification(evidence.getIdentifier());
                    throw new AuthenticationException("Invalid Login: User no longer exists.", ex);
                }
            }

            // Check to see if the user account is disabled
            String disabled = user.getProperties().getProperty("disabled");
            if (disabled != null && "true".equals(disabled)) {
                throw new AuthenticationException("Account Disabled: The user's authentication has been disabled");
            }

            // Check optional whitelist for this account
            String whitelist = user.getProperties().getProperty("ip-whitelist");
            if (whitelist != null && !whitelist.isEmpty() && !IPAddrUtil.matchIPList(whitelist, evidence.getRemoteAddr())) {
                throw new AuthenticationException("Authentication refused: The user may only authenticate from whitelisted addresses");
            }

            Authentication rv = new org.sakaiproject.util.Authentication(user.getId(), user.getEid());

            if (webDav) {
                authenticationCache.putAuthentication(evidence.getIdentifier(), evidence.getPassword(), rv);
            }

            if (cached == null) {
                // Only verified passwords clear history; cached WebDAV hits would reset it on every request.
                passwordLoginBackoff.clear(accountKey);
            }
            return rv;
        } else if (e instanceof ExternalTrustedEvidence) {
            ExternalTrustedEvidence evidence = (ExternalTrustedEvidence) e;

            // reject null or blank
            if ((evidence.getIdentifier() == null) || (evidence.getIdentifier().trim().length() == 0)) {
                throw new AuthenticationException("Invalid Login: Identifier empty.");
            }

            // accept, so now lookup the user in our database.
            try {
                User user = userDirectoryService.getUserByAid(evidence.getIdentifier());
                String disabled = user.getProperties().getProperty("disabled");
                if (disabled != null && "true".equals(disabled)) {
                    throw new AuthenticationException("Account Disabled: The user's authentication has been disabled");
                }
                Authentication rv = new org.sakaiproject.util.Authentication(user.getId(), user.getEid());
                return rv;
            } catch (UserNotDefinedException ex) {
                // reject if the user is not defined
                // TODO: create the user record here?
                throw new AuthenticationMissingException("User '" + evidence.getIdentifier() + "' not defined", e);
            }
        } else {
            throw new AuthenticationUnknownException(e.toString());
        }
    }

    private String passwordLoginKey(String identifier) {
        String key;
        try {
            // Local account spelling/case variants must share the same allowance.
            key = "user:" + userDirectoryService.getUserIdForAuthentication(identifier);
        } catch (UserNotDefinedException e) {
            // Unknown identifiers receive the same policy; hash keys to bound their size.
            key = "login:" + identifier.trim().toLowerCase(Locale.ROOT);
        }
        return DigestUtils.sha256Hex(key);
    }
}
