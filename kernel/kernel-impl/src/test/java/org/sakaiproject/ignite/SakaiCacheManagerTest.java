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

import java.util.Locale;
import java.util.Map;
import java.util.Set;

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

        assertTrue(manager.getCache("contrib.unknown").getNativeCache() instanceof IgniteCache<?, ?>);
        assertTrue(manager.getCache("org.sakaiproject.user.api.AuthenticationManager").getNativeCache() instanceof IgniteCache<?, ?>);
        assertTrue(manager.getCache("org.sakaiproject.site.impl.SiteCacheImpl.cache") instanceof InvalidatingCaffeineCache);
        assertTrue(manager.getCache("org.sakaiproject.user.api.UserDirectoryService") instanceof InvalidatingCaffeineCache);
        for (AuthorizationCache type : AuthorizationCache.values()) {
            assertTrue(type.name, type.get(manager) instanceof InvalidatingCaffeineCache);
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
    public void cachedNullIsDistinctFromAMiss() {
        Cache cache = getService(SakaiCacheManager.class).getCache("org.sakaiproject.site.impl.SiteCacheImpl.cacheTools");
        assertNull(cache.get("missing-tool"));
        cache.put("missing-tool", null);
        Cache.ValueWrapper cached = cache.get("missing-tool");
        assertNotNull(cached);
        assertNull(cached.get());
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

        adminService.clearAllCaches();
        assertNull(cache.get("k"));
    }

    @Test
    public void honorsLegacyMemoryCacheConfigAndAllowsNewPropertyOverrides() {
        ServerConfigurationService config = mock(ServerConfigurationService.class);
        when(config.getString("memory.legacy")).thenReturn("timeToLiveSeconds=3600,timeToIdleSeconds=900,maxElementsInMemory=20000");
        when(config.getString("memory.eternal")).thenReturn("eternal=true,maxElementsInMemory=1234");
        when(config.getString("memory.override")).thenReturn("timeToLiveSeconds=300,maxElementsInMemory=500");
        when(config.getString("cache.override.maxSize")).thenReturn("2500");
        when(config.getString("cache.override.ttlSeconds")).thenReturn("600");
        when(config.getString("cache.override.mode")).thenReturn("local");
        when(config.getString("cache.disabled.mode")).thenReturn("distributed");

        SakaiCacheManager manager = new SakaiCacheManager();
        manager.setCacheInvalidator(new IgniteCacheInvalidator());
        manager.setServerConfigurationService(config);
        manager.setLocalCacheNames(Set.of("legacy", "eternal", "disabled"));
        assertTrue(manager.isDistributed("disabled"));
        assertTrue(manager.isDistributed("unknown"));
        for (AuthorizationCache type : AuthorizationCache.values()) {
            when(config.getString("cache." + type.name + ".mode")).thenReturn("distributed");
            assertTrue(type.name, type.get(manager) instanceof InvalidatingCaffeineCache);
        }

        Policy<Object, Object> legacy = policy(manager, "legacy");
        assertEquals(20_000L, legacy.eviction().get().getMaximum());
        assertEquals(3_600L, legacy.expireAfterWrite().get().getExpiresAfter().getSeconds());
        assertEquals(900L, legacy.expireAfterAccess().get().getExpiresAfter().getSeconds());

        Policy<Object, Object> eternal = policy(manager, "eternal");
        assertEquals(1_234L, eternal.eviction().get().getMaximum());
        assertTrue(eternal.expireAfterWrite().isEmpty());
        assertTrue(eternal.expireAfterAccess().isEmpty());

        Policy<Object, Object> override = policy(manager, "override");
        assertEquals(2_500L, override.eviction().get().getMaximum());
        assertEquals(600L, override.expireAfterWrite().get().getExpiresAfter().getSeconds());
    }

    private Policy<Object, Object> policy(CacheManager manager, String name) {
        InvalidatingCaffeineCache cache = (InvalidatingCaffeineCache) manager.getCache(name);
        return cache.getNativeCache().policy();
    }
}
