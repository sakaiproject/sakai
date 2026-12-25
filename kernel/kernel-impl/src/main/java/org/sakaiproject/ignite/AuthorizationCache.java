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

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

/** Local eviction rules for the six authorization caches. */
public enum AuthorizationCache {
    PERMISSIONS("org.sakaiproject.authz.api.SecurityService.cache"),
    CONTENT("org.sakaiproject.authz.api.SecurityService.contentCache"),
    SUPER("org.sakaiproject.authz.api.SecurityService.superCache"),
    GRANTS("org.sakaiproject.authz.impl.DbAuthzGroupService.realmRoleGroupCache"),
    LOCKS("org.sakaiproject.authz.impl.DbAuthzGroupService.realmLocksCache"),
    GROUPS("org.sakaiproject.authz.impl.DbAuthzGroupService.authzUserGroupIdsCache");

    final String name;

    AuthorizationCache(String name) {
        this.name = name;
    }

    public Cache get(CacheManager manager) {
        return manager.getCache(name);
    }

    /** Priority observers invalidate locally. Only the originating node notifies peers. */
    public enum Target {
        LOCAL, PEERS;

        public void invalidateRealm(CacheManager manager, String realm) {
            invalidate(manager, CacheInvalidationMessage.forRealm(realm));
        }

        public void invalidateAll(CacheManager manager) {
            invalidate(manager, CacheInvalidationMessage.forAllRealms());
        }

        private void invalidate(CacheManager manager, CacheInvalidationMessage change) {
            if (manager instanceof SakaiCacheManager sakai) {
                if (this == LOCAL) {
                    change.applyTo(sakai.getLocalCaches());
                } else {
                    sakai.broadcastAuthorizationChange(change);
                }
            } else if (this == LOCAL) {
                // Plain Spring caches have no separate local eviction API.
                for (AuthorizationCache cache : AuthorizationCache.values()) {
                    cache.get(manager).clear();
                }
            }
        }
    }

    static void clearAll(Map<String, InvalidatingCaffeineCache> caches) {
        for (AuthorizationCache type : values()) {
            InvalidatingCaffeineCache cache = caches.get(type.name);
            if (cache != null) {
                cache.evictAllLocal();
            }
        }
    }

    static void clearRealm(Map<String, InvalidatingCaffeineCache> caches, String realm) {
        for (AuthorizationCache type : values()) {
            InvalidatingCaffeineCache cache = caches.get(type.name);
            if (cache == null) {
                continue;
            }
            switch (type) {
                case GRANTS, LOCKS -> cache.evictLocal(realm);
                case GROUPS -> cache.evictGroupQueries(realm);
                case SUPER -> {
                    if ("/site/!admin".equals(realm)) {
                        cache.evictAllLocal();
                    }
                }
                // Decisions can depend on inherited permissions or a swapped role.
                case PERMISSIONS, CONTENT -> cache.evictAllLocal();
            }
        }
    }
}
