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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.apache.ignite.IgniteCache;
import org.junit.BeforeClass;
import org.junit.Test;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.component.impl.SpringCompMgr;
import org.sakaiproject.ignite.api.CacheAdminService;
import org.sakaiproject.test.SakaiKernelTestBase;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import com.github.benmanes.caffeine.cache.Policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Integration tests verifying the Spring-wired {@link SakaiCacheManager} routing,
 * Caffeine L1 semantics, and {@link CacheAdminService} integration.
 */
public class SakaiCacheManagerTest extends SakaiKernelTestBase {

    @BeforeClass
    public static void beforeClass() throws Exception {
        oneTimeSetup(null);
    }

    @Test
    public void routesAllowlistedCachesToIgniteAndDefaultCachesToCaffeineL1() {
        SpringCompMgr components = (SpringCompMgr) testComponentManagerContainer.getComponentManager();
        CacheManager cacheManager = components.getApplicationContext().getBean(CacheManager.class);
        assertTrue(cacheManager instanceof SakaiCacheManager);

        Cache authCache = cacheManager.getCache("org.sakaiproject.user.api.AuthenticationManager");
        assertNotNull(authCache);
        assertTrue("AuthenticationManager should remain Ignite-backed",
                authCache.getNativeCache() instanceof IgniteCache<?, ?>);

        for (String name : new String[] {
                "org.sakaiproject.event.api.ActivityService.userActivityCache",
                "org.sakaiproject.sitestats.impl.view.SiteStatsReportPreviewServiceImpl",
                "org.sakaiproject.delegatedaccess.logic.ProjectLogic.restrictedAuthToolsCache",
                "org.sakaiproject.delegatedaccess.logic.ProjectLogic.restrictedPublicToolsCache",
                "org.sakaiproject.unboundid.UnboundidDirectoryProvider.negativeCache",
                "org.sakaiproject.microsoft.impl.MicrosoftAuthorizationServiceImpl_cache",
                "org.sakaiproject.microsoft.impl.MicrosoftCommonServiceImpl_cache" }) {
            assertTrue(name, cacheManager.getCache(name).getNativeCache() instanceof IgniteCache<?, ?>);
        }

        for (String name : new String[] {
                "org.sakaiproject.authz.api.SecurityService.cache",
                "org.sakaiproject.authz.api.SecurityService.contentCache",
                "org.sakaiproject.authz.api.SecurityService.superCache",
                "org.sakaiproject.authz.impl.DbAuthzGroupService.realmRoleGroupCache",
                "org.sakaiproject.authz.impl.DbAuthzGroupService.realmLocksCache",
                "org.sakaiproject.authz.impl.DbAuthzGroupService.authzUserGroupIdsCache" }) {
            assertTrue(name, cacheManager.getCache(name) instanceof InvalidatingCaffeineCache);
        }

        Cache siteCache = cacheManager.getCache("org.sakaiproject.site.impl.SiteCacheImpl.cache");
        assertNotNull(siteCache);
        assertTrue("Site cache should use local Caffeine L1",
                siteCache.getNativeCache() instanceof com.github.benmanes.caffeine.cache.Cache<?, ?>);
    }

    @Test
    public void directoryUpdatesRequireAnExplicitPut() {
        CacheManager manager = (CacheManager) getService("org.sakaiproject.ignite.SakaiCacheManager");
        Cache directory = manager.getCache("org.sakaiproject.microsoft.impl.MicrosoftCommonServiceImpl_cache");
        Map<String, String> teams = new HashMap<>();
        teams.put("team", "Original");
        directory.put("teams", teams);
        teams.clear();
        directory.get("teams", Map.class).clear();
        assertEquals("Original", directory.get("teams", Map.class).get("team"));
    }

    @Test
    public void caffeineL1SupportsSpringCacheContractIncludingNullValues() {
        CacheManager cacheManager = (CacheManager) getService("org.sakaiproject.ignite.SakaiCacheManager");
        Cache cache = cacheManager.getCache("org.sakaiproject.ignite.test.contract." + UUID.randomUUID());
        assertNotNull(cache);

        // Cache miss vs cached null value
        assertNull(cache.get("missing"));
        cache.put("null-key", null);
        Cache.ValueWrapper nullWrapper = cache.get("null-key");
        assertNotNull("Cached null must return a non-null ValueWrapper", nullWrapper);
        assertNull(nullWrapper.get());

        // putIfAbsent and typed get
        assertNull(cache.putIfAbsent("k1", "value-1"));
        Cache.ValueWrapper existing = cache.putIfAbsent("k1", "value-2");
        assertNotNull(existing);
        assertEquals("value-1", existing.get());
        assertEquals("value-1", cache.get("k1", String.class));

        try {
            cache.get("k1", Integer.class);
            fail("Expected IllegalStateException on mismatched type");
        } catch (IllegalStateException expected) {
            // expected per Spring Cache contract
        }

        // Callable loader
        String loaded = cache.get("loaded", () -> "computed");
        assertEquals("computed", loaded);
        assertEquals("computed", cache.get("loaded", String.class));

        // evictIfPresent and clear
        assertTrue(cache.evictIfPresent("k1"));
        assertFalse(cache.evictIfPresent("k1"));
        assertNull(cache.get("k1"));

        cache.clear();
        assertNull(cache.get("null-key"));
        assertNull(cache.get("loaded"));
    }

    @Test
    public void cacheAdminServiceReportsAndClearsLocalL1Caches() {
        CacheManager cacheManager = (CacheManager) getService("org.sakaiproject.ignite.SakaiCacheManager");
        CacheAdminService adminService = getService(CacheAdminService.class);
        String cacheName = "org.sakaiproject.ignite.test.admin." + UUID.randomUUID();
        Cache cache = cacheManager.getCache(cacheName);
        assertNotNull(cache);

        cache.put("k", "v");
        assertEquals("v", cache.get("k", String.class));

        String status = adminService.getStatus();
        assertTrue(status.contains("Local L1 Caches"));
        assertTrue(status.contains(cacheName));
        assertTrue(status.contains("remoteInvalidations="));

        adminService.clearAllCaches();
        assertNull(cache.get("k"));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void honorsLegacyMemoryCacheConfigAndAllowsNewPropertyOverrides() {
        Map<String, String> props = new HashMap<>();
        String legacyName = "org.sakaiproject.test.legacy." + UUID.randomUUID();
        props.put("memory." + legacyName,
                "timeToLiveSeconds=3600,timeToIdleSeconds=900,maxElementsInMemory=20000");

        String eternalName = "org.sakaiproject.test.eternal." + UUID.randomUUID();
        props.put("memory." + eternalName, "eternal=true,maxElementsInMemory=1234");

        String overriddenName = "org.sakaiproject.test.override." + UUID.randomUUID();
        props.put("memory." + overriddenName, "timeToLiveSeconds=300,maxElementsInMemory=500");
        props.put("cache." + overriddenName + ".maxSize", "2500");
        props.put("cache." + overriddenName + ".ttlSeconds", "600");

        ServerConfigurationService config = mock(ServerConfigurationService.class);
        when(config.getBoolean(anyString(), anyBoolean())).thenAnswer(inv -> {
            String val = props.get(inv.getArgument(0));
            return val != null ? Boolean.parseBoolean(val) : inv.getArgument(1);
        });
        when(config.getString(anyString())).thenAnswer(inv -> props.get(inv.getArgument(0)));
        when(config.getString(anyString(), anyString())).thenAnswer(inv ->
                props.getOrDefault(inv.getArgument(0), inv.getArgument(1)));

        SakaiCacheManager manager = new SakaiCacheManager();
        manager.setServerConfigurationService(config);

        com.github.benmanes.caffeine.cache.Cache<Object, Object> legacyNative =
                (com.github.benmanes.caffeine.cache.Cache<Object, Object>) manager.getCache(legacyName).getNativeCache();
        Policy<Object, Object> legacyPolicy = legacyNative.policy();
        assertEquals(20_000L, legacyPolicy.eviction().get().getMaximum());
        assertEquals(3_600L, legacyPolicy.expireAfterWrite().get().getExpiresAfter().getSeconds());
        assertEquals(900L, legacyPolicy.expireAfterAccess().get().getExpiresAfter().getSeconds());

        com.github.benmanes.caffeine.cache.Cache<Object, Object> eternalNative =
                (com.github.benmanes.caffeine.cache.Cache<Object, Object>) manager.getCache(eternalName).getNativeCache();
        Policy<Object, Object> eternalPolicy = eternalNative.policy();
        assertEquals(1_234L, eternalPolicy.eviction().get().getMaximum());
        assertFalse(eternalPolicy.expireAfterWrite().isPresent());
        assertFalse(eternalPolicy.expireAfterAccess().isPresent());

        com.github.benmanes.caffeine.cache.Cache<Object, Object> overriddenNative =
                (com.github.benmanes.caffeine.cache.Cache<Object, Object>) manager.getCache(overriddenName).getNativeCache();
        Policy<Object, Object> overriddenPolicy = overriddenNative.policy();
        assertEquals(2_500L, overriddenPolicy.eviction().get().getMaximum());
        assertEquals(600L, overriddenPolicy.expireAfterWrite().get().getExpiresAfter().getSeconds());
    }
}
