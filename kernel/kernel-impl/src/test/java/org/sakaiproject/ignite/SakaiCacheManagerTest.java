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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.apache.ignite.IgniteCache;
import org.junit.BeforeClass;
import org.junit.Test;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.component.impl.SpringCompMgr;
import org.sakaiproject.ignite.api.CacheAdminService;
import org.sakaiproject.messagebundle.api.MessageBundleService;
import org.sakaiproject.test.SakaiKernelTestBase;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import com.github.benmanes.caffeine.cache.Policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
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
    public void onlySelectedCachesUseCaffeine() {
        SpringCompMgr components = (SpringCompMgr) testComponentManagerContainer.getComponentManager();
        CacheManager manager = components.getApplicationContext().getBean(CacheManager.class);
        assertTrue(manager instanceof SakaiCacheManager);

        for (String name : new String[] {
                "contrib." + UUID.randomUUID(),
                "org.sakaiproject.user.api.AuthenticationManager",
                "org.sakaiproject.sitestats.api.PrefsData",
                "org.sakaiproject.sitestats.api.report.ReportDef",
                "org.sakaiproject.commons.sortedPostCache" }) {
            assertTrue(name, manager.getCache(name).getNativeCache() instanceof IgniteCache<?, ?>);
        }

        for (AuthorizationCache type : AuthorizationCache.values()) {
            assertTrue(type.name, type.get(manager) instanceof InvalidatingCaffeineCache);
        }
        for (String name : new String[] {
                "org.sakaiproject.site.impl.SiteCacheImpl.cache",
                "org.sakaiproject.site.impl.SiteCacheImpl.cacheTools",
                "org.sakaiproject.site.impl.SiteCacheImpl.cachePages",
                "org.sakaiproject.site.impl.SiteCacheImpl.cacheGroups",
                "org.sakaiproject.site.api.SiteService.userSiteCache",
                "org.sakaiproject.site.api.SiteService.userSiteCache.accessibleIds",
                "org.sakaiproject.user.api.UserDirectoryService",
                "org.sakaiproject.user.api.UserDirectoryService.callCache",
                "org.sakaiproject.time.impl.BasicTimeService.userLocaleCache",
                "org.sakaiproject.time.impl.BasicTimeService.userTimezoneCache",
                "org.sakaiproject.messagebundle.cache.bundles" }) {
            assertTrue(name, manager.getCache(name) instanceof InvalidatingCaffeineCache);
        }
    }

    @Test
    public void cachedMessageBundlesCannotBeEditedByCallers() {
        MessageBundleService bundles = getService(MessageBundleService.class);
        Map<String, String> bundle = bundles.getBundle("test", "cache", Locale.ENGLISH);
        assertThrows(UnsupportedOperationException.class, () -> bundle.put("key", "unsaved"));
        assertFalse(bundles.getBundle("test", "cache", Locale.ENGLISH).containsKey("key"));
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
    public void nullKeysAreIgnoredWithoutCallingTheLoader() {
        Cache cache = getService(SakaiCacheManager.class).getCache("org.sakaiproject.site.impl.SiteCacheImpl.cacheTools");
        cache.put(null, "value");
        assertNull(cache.putIfAbsent(null, "value"));
        assertNull(cache.get(null));
        assertNull(cache.get(null, String.class));
        assertNull(cache.get(null, () -> { throw new AssertionError("Unexpected load"); }));
        cache.evict(null);
        assertFalse(cache.evictIfPresent(null));
    }

    @Test
    public void caffeineL1SupportsSpringCacheContractIncludingNullValues() {
        CacheManager cacheManager = (CacheManager) getService("org.sakaiproject.ignite.SakaiCacheManager");
        Cache cache = cacheManager.getCache("org.sakaiproject.site.impl.SiteCacheImpl.cacheTools");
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
        String cacheName = "org.sakaiproject.site.impl.SiteCacheImpl.cachePages";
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
        when(config.getString(anyString())).thenAnswer(inv -> props.get(inv.getArgument(0)));
        when(config.getString(anyString(), anyString())).thenAnswer(inv ->
                props.getOrDefault(inv.getArgument(0), inv.getArgument(1)));

        SakaiCacheManager manager = new SakaiCacheManager();
        manager.setCacheInvalidator(new IgniteCacheInvalidator());
        manager.setServerConfigurationService(config);
        manager.setLocalCacheNames(Set.of(legacyName, eternalName, "disabled"));
        props.put("cache." + overriddenName + ".mode", "local");
        props.put("cache.disabled.mode", "distributed");
        assertTrue(manager.isDistributed("disabled"));
        assertTrue(manager.isDistributed("unknown"));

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
