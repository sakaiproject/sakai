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
import java.util.UUID;

import org.apache.ignite.Ignite;
import org.apache.ignite.lang.IgniteCallable;
import org.apache.ignite.resources.IgniteInstanceResource;

/** One acknowledged operation per realm change, regardless of membership size. */
final class AuthorizationInvalidation implements IgniteCallable<UUID> {
    private static final long serialVersionUID = 1L;
    static final String PERMISSIONS = "org.sakaiproject.authz.api.SecurityService.cache";
    static final String CONTENT = "org.sakaiproject.authz.api.SecurityService.contentCache";
    static final String SUPER = "org.sakaiproject.authz.api.SecurityService.superCache";
    static final String GRANTS = "org.sakaiproject.authz.impl.DbAuthzGroupService.realmRoleGroupCache";
    static final String LOCKS = "org.sakaiproject.authz.impl.DbAuthzGroupService.realmLocksCache";
    static final String GROUPS = "org.sakaiproject.authz.impl.DbAuthzGroupService.authzUserGroupIdsCache";
    static final Set<String> NAMES = Set.of(PERMISSIONS, CONTENT, SUPER, GRANTS, LOCKS, GROUPS);

    @IgniteInstanceResource
    private transient Ignite ignite;
    private final CacheInvalidationMessage single;
    private final String realm;

    AuthorizationInvalidation(CacheInvalidationMessage single) {
        this.single = single;
        this.realm = null;
    }

    AuthorizationInvalidation(String realm) {
        this.single = null;
        this.realm = realm;
    }

    @Override
    public UUID call() {
        Map<String, InvalidatingCaffeineCache> caches = ignite.cluster()
                .<String, Map<String, InvalidatingCaffeineCache>>nodeLocalMap().get(IgniteCacheInvalidator.REGISTRY);
        if (caches == null) {
            throw new IllegalStateException("Authorization cache registry unavailable on " + ignite.name());
        }
        apply(caches);
        return ignite.cluster().localNode().id();
    }

    void apply(Map<String, InvalidatingCaffeineCache> caches) {
        if (single != null) {
            InvalidatingCaffeineCache cache = caches.get(single.getCacheName());
            if (cache != null) {
                if (single.isClearAll()) {
                    cache.evictAllLocal();
                } else {
                    cache.evictLocal(single.getKey());
                }
            }
            return;
        }
        for (String name : NAMES) {
            InvalidatingCaffeineCache cache = caches.get(name);
            if (cache == null) {
                continue;
            }
            if (realm == null) {
                cache.evictAllLocal();
            } else if (GRANTS.equals(name) || LOCKS.equals(name)) {
                cache.evictLocal(realm);
            } else if (GROUPS.equals(name)) {
                // Match the query, including cached misses and users no longer in the realm.
                cache.evictGroupQueries(realm);
            } else if (!SUPER.equals(name) || "/site/!admin".equals(realm)) {
                cache.evictAllLocal();
            }
        }
    }
}
