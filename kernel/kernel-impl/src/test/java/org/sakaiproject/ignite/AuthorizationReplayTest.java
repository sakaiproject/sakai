/**
 * Copyright (c) 2026 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 *             http://opensource.org/licenses/ecl2
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sakaiproject.ignite;

import java.util.Map;
import java.util.Set;

import org.apache.ignite.IgniteException;
import org.junit.BeforeClass;
import org.junit.Test;
import org.sakaiproject.authz.api.AuthzGroupService;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.db.api.SqlService;
import org.sakaiproject.entity.api.EntityManager;
import org.sakaiproject.event.api.EventTrackingService;
import org.sakaiproject.event.api.UsageSessionService;
import org.sakaiproject.event.impl.ClusterEventTracking;
import org.sakaiproject.event.impl.ClusterEventTrackingServiceSqlHSql;
import org.sakaiproject.test.SakaiKernelTestBase;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.tool.api.ToolManager;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class AuthorizationReplayTest extends SakaiKernelTestBase {
    @BeforeClass
    public static void setupKernel() throws Exception {
        oneTimeSetup();
    }

    @Test
    public void peerReplaysRealmChangeAfterFailedAcknowledgement() {
        ClusterEventTracking peer = (ClusterEventTracking) getService(EventTrackingService.class);
        ClusterEventTracking origin = new ClusterEventTracking();
        ServerConfigurationService configuration = mock(ServerConfigurationService.class);
        when(configuration.getServerId()).thenReturn("origin");
        when(configuration.getServerIdInstance()).thenReturn("origin-1");
        origin.setServerConfigurationService(configuration);
        origin.setDatabaseBeans(Map.of("default", new ClusterEventTrackingServiceSqlHSql()));
        origin.setSqlService(getService(SqlService.class));
        origin.setEntityManager(getService(EntityManager.class));
        origin.setUsageSessionService(getService(UsageSessionService.class));
        origin.setSessionManager(getService(SessionManager.class));
        origin.setToolManager(getService(ToolManager.class));
        origin.init();
        String realm = "/site/!admin";
        // HSQL starts its sequence at zero, the initial polling cursor on an empty database.
        origin.post(origin.newEvent("test.start", "/site/start", false));
        origin.addLocalObserver((source, event) -> {
            throw new IgniteException("Missing peer acknowledgement");
        });

        SakaiCacheManager manager = getService(SakaiCacheManager.class);
        for (AuthorizationCache type : AuthorizationCache.values()) {
            type.get(manager).put(realm, type == AuthorizationCache.GROUPS
                    ? Map.of(Set.of(realm), Set.of(realm)) : Boolean.TRUE);
        }
        origin.post(origin.newEvent(AuthzGroupService.SECURE_UPDATE_AUTHZ_GROUP, "/realm/" + realm, true));
        String threadName = Thread.currentThread().getName();
        try {
            origin.run();
            for (AuthorizationCache type : AuthorizationCache.values()) {
                assertNotNull(type.name, type.get(manager).get(realm));
            }
            peer.run();
        } finally {
            Thread.currentThread().setName(threadName);
        }
        for (AuthorizationCache type : AuthorizationCache.values()) {
            assertNull(type.name, type.get(manager).get(realm));
        }
    }
}
