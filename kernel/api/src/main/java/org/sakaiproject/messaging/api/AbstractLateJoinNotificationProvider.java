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
package org.sakaiproject.messaging.api;

import java.util.Arrays;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.sakaiproject.authz.api.SecurityAdvisor;
import org.sakaiproject.authz.api.SecurityService;
import org.springframework.beans.factory.annotation.Autowired;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public abstract class AbstractLateJoinNotificationProvider implements LateJoinNotificationProvider {

    @Setter @Autowired protected SecurityService securityService;
    @Setter @Autowired protected UserMessagingService userMessagingService;

    @PostConstruct
    protected void registerProvider() {
        log.info("Registering late join notification provider: {}", getClass().getSimpleName());
        userMessagingService.registerLateJoinProvider(this);
    }

    @PreDestroy
    protected void unregisterProvider() {
        log.info("Unregistering late join notification provider: {}", getClass().getSimpleName());
        userMessagingService.unregisterLateJoinProvider(this);
    }

    protected SecurityAdvisor unlock(final String[] functions) {
        SecurityAdvisor securityAdvisor = (String userId, String function, String reference) -> {
            if (functions != null && Arrays.asList(functions).contains(function)) {
                return SecurityAdvisor.SecurityAdvice.ALLOWED;
            }
            return functions == null ? SecurityAdvisor.SecurityAdvice.ALLOWED : SecurityAdvisor.SecurityAdvice.PASS;
        };
        securityService.pushAdvisor(securityAdvisor);
        return securityAdvisor;
    }

    protected void lock(SecurityAdvisor sa) {
        securityService.popAdvisor(sa);
    }
}
