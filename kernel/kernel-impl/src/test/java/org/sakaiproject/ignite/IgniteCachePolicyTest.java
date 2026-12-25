/**
 * Copyright (c) 2003-2017 The Apereo Foundation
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

package org.sakaiproject.ignite;

import java.util.List;

import org.apache.ignite.IgniteCache;
import org.apache.ignite.cache.eviction.lru.LruEvictionPolicyFactory;
import org.apache.ignite.configuration.CacheConfiguration;
import org.junit.BeforeClass;
import org.junit.Test;
import org.sakaiproject.test.SakaiKernelTestBase;
import org.springframework.cache.CacheManager;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class IgniteCachePolicyTest extends SakaiKernelTestBase {

    @BeforeClass
    public static void beforeClass() throws Exception {
        oneTimeSetup(null);
    }

    private CacheConfiguration<?, ?> configuration(String name) {
        CacheManager manager = (CacheManager) getService("org.sakaiproject.ignite.SakaiCacheManager");
        IgniteCache<?, ?> cache = (IgniteCache<?, ?>) manager.getCache(name).getNativeCache();
        return cache.getConfiguration(CacheConfiguration.class);
    }

    @Test
    public void boundsSharedValuesAndKeepsMutableEntriesOffHeap() {
        for (String name : List.of("org.sakaiproject.user.api.UserDirectoryService",
                "org.sakaiproject.site.api.SiteService.userSiteCache",
                "org.sakaiproject.authz.impl.DbAuthzGroupService.authzUserGroupIdsCache")) {
            CacheConfiguration<?, ?> cache = configuration(name);
            assertTrue(name, cache.isOnheapCacheEnabled());
            assertFalse(name, cache.isCopyOnRead());
            javax.cache.configuration.Factory<?> factory = cache.getEvictionPolicyFactory();
            LruEvictionPolicyFactory<?, ?> policy = (LruEvictionPolicyFactory<?, ?>) factory;
            assertTrue(name, policy.getMaxSize() > 0);
            assertTrue(name, policy.getMaxMemorySize() > 0);
        }

        for (String name : List.of("org.sakaiproject.site.impl.SiteCacheImpl.cache",
                "org.sakaiproject.user.api.AuthenticationManager",
                "org.sakaiproject.authz.impl.DbAuthzGroupService.realmRoleGroupCache")) {
            CacheConfiguration<?, ?> cache = configuration(name);
            assertFalse(name, cache.isOnheapCacheEnabled());
            assertTrue(name, cache.isCopyOnRead());
        }
    }
}
