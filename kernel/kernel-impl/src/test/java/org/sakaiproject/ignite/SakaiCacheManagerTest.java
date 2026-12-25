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

import java.util.UUID;

import org.apache.ignite.IgniteCache;
import org.junit.BeforeClass;
import org.junit.Test;
import org.sakaiproject.ignite.api.CacheAdminService;
import org.sakaiproject.test.SakaiKernelTestBase;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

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
        CacheManager cacheManager = (CacheManager) getService("org.sakaiproject.ignite.SakaiCacheManager");
        assertTrue(cacheManager instanceof SakaiCacheManager);

        Cache authCache = cacheManager.getCache("org.sakaiproject.user.api.AuthenticationManager");
        assertNotNull(authCache);
        assertTrue("AuthenticationManager should remain Ignite-backed",
                authCache.getNativeCache() instanceof IgniteCache<?, ?>);

        Cache siteCache = cacheManager.getCache("org.sakaiproject.site.impl.SiteCacheImpl.cache");
        assertNotNull(siteCache);
        assertTrue("Site cache should use local Caffeine L1",
                siteCache.getNativeCache() instanceof com.github.benmanes.caffeine.cache.Cache<?, ?>);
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
}
