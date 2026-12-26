/*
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

import java.util.Set;

import org.apache.ignite.IgniteCache;
import org.apache.ignite.IgniteException;
import org.apache.ignite.IgniteSpringBean;
import org.apache.ignite.cache.CacheMetrics;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.sakaiproject.entitybroker.DeveloperHelperService;
import org.sakaiproject.entitybroker.EntityView;
import org.sakaiproject.entitybroker.config.EntityRestTestConfiguration;
import org.sakaiproject.entitybroker.entityprovider.EntityProviderManager;
import org.sakaiproject.entitybroker.entityprovider.extension.ActionReturn;
import org.sakaiproject.entitybroker.rest.EntityHandlerImpl;
import org.sakaiproject.entitybroker.util.http.EntityHttpServletRequest;
import org.sakaiproject.entitybroker.util.http.EntityHttpServletResponse;
import org.sakaiproject.ignite.api.CacheAdminService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = EntityRestTestConfiguration.class)
public class IgniteEntityProviderTest {

    @Autowired private EntityHandlerImpl handler;
    @Autowired private EntityProviderManager providers;

    @Test
    public void igniteAdministrationSurvivesUnavailableLocalRegistry() {
        IgniteEntityProvider provider = new IgniteEntityProvider();
        DeveloperHelperService helper = mock(DeveloperHelperService.class);
        when(helper.getCurrentUserReference()).thenReturn("/user/admin");
        when(helper.isUserAdmin("/user/admin")).thenReturn(true);
        provider.setDeveloperHelperService(helper);

        IgniteSpringBean ignite = mock(IgniteSpringBean.class);
        IgniteCache<Object, Object> cache = mock(IgniteCache.class);
        CacheMetrics metrics = mock(CacheMetrics.class);
        when(ignite.cacheNames()).thenReturn(Set.of("shared"));
        when(ignite.cache("shared")).thenReturn(cache);
        when(cache.metrics()).thenReturn(metrics);
        provider.setIgnite(ignite);
        CacheAdminService admin = mock(CacheAdminService.class);
        when(admin.getLocalCacheSizes()).thenThrow(new IgniteException("Registry unavailable"));
        when(admin.clearLocalCache("shared")).thenThrow(new IgniteException("Registry unavailable"));
        when(admin.clearLocalCache("local")).thenThrow(new IgniteException("Registry unavailable"));
        provider.setCacheAdminService(admin);

        EntityView view = new EntityView("/ignite/shared");
        ActionReturn inventory = provider.cacheNames(view);
        assertEquals(Set.of("shared"), inventory.getEntityData().getData());
        assertEquals("ignite-only", inventory.getHeaders().get("X-Sakai-Cache-Inventory"));
        ActionReturn details = provider.cacheMetrics(view);
        assertSame(metrics, details.getEntityData().getData());
        assertEquals("Ignite", details.getHeaders().get("X-Sakai-Cache-Provider"));

        doThrow(new CacheAdminService.LocalResetException(new IgniteException("Registry unavailable")))
                .when(admin).clearAllCaches();
        providers.registerEntityProvider(provider);
        try {
            assertResetUnavailable("shared/clearCache", "Cleared Ignite cache [shared]");
            verify(cache).clear();
            assertResetUnavailable("local/clearCache", "Local cache reset could not be confirmed");
            assertResetUnavailable("clearAllCaches", "Ignite caches cleared");
        } finally {
            providers.unregisterEntityProvider(provider);
        }
    }

    private void assertResetUnavailable(String action, String message) {
        EntityHttpServletRequest request = new EntityHttpServletRequest("GET", "/direct/ignite/" + action + ".json");
        EntityHttpServletResponse response = new EntityHttpServletResponse();
        handler.handleEntityAccess(request, response, null);
        assertEquals(503, response.getStatus());
        assertTrue(response.getContentAsString().contains(message));
    }
}
