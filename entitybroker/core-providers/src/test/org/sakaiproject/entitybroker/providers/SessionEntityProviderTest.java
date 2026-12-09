/**
 * Copyright (c) 2003-2021 The Apereo Foundation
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
package org.sakaiproject.entitybroker.providers;

import org.junit.Before;
import org.junit.Test;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.entitybroker.EntityReference;
import org.sakaiproject.entitybroker.providers.model.EntitySession;
import org.sakaiproject.tool.api.SessionManager;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class SessionEntityProviderTest {

    private static final String OWNER = "session-owner";
    private static final EntityReference SESSION = new EntityReference("session", "test-session");

    private final SessionEntityProvider provider = new SessionEntityProvider();
    private final SessionManager sessionManager = mock(SessionManager.class);
    private final SecurityService securityService = mock(SecurityService.class);

    @Before
    public void setUp() {
        provider.setSessionManager(sessionManager);
        provider.setSecurityService(securityService);
        EntitySession session = new EntitySession();
        session.setId(SESSION.getId());
        session.setUserId(OWNER);
        when(sessionManager.getSession(SESSION.getId())).thenReturn(session);
    }

    @Test
    public void ownerCanReadSession() {
        when(sessionManager.getCurrentSessionUserId()).thenReturn(OWNER);

        assertEquals(OWNER, ((EntitySession) provider.getEntity(SESSION)).getUserId());
    }

    @Test
    public void administratorCanReadSession() {
        when(sessionManager.getCurrentSessionUserId()).thenReturn("admin");
        when(securityService.isSuperUser("admin")).thenReturn(true);

        assertEquals(OWNER, ((EntitySession) provider.getEntity(SESSION)).getUserId());
    }

    @Test
    public void otherUsersCannotReadSession() {
        when(sessionManager.getCurrentSessionUserId()).thenReturn("other-user");

        assertThrows(SecurityException.class, () -> provider.getEntity(SESSION));
    }

    @Test
    public void anonymousUsersCannotReadSession() {
        assertThrows(SecurityException.class, () -> provider.getEntity(SESSION));
    }
}
