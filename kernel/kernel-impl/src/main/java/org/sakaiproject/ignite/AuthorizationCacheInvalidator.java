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

import java.io.Serializable;
import java.util.Map;
import java.util.Objects;

import org.springframework.cache.CacheManager;

/** The same local eviction rules run on the writer, on peers and during event replay. */
public final class AuthorizationCacheInvalidator {

    public sealed interface Change extends Serializable permits Realm, All, Single {}

    // Ignite 2 deserializes compute arguments by assigning fields, which Java records prohibit.
    public static final class Realm implements Change {
        private static final long serialVersionUID = 1L;
        private final String id;

        public Realm(String id) {
            this.id = Objects.requireNonNull(id);
        }
    }

    public enum All implements Change { INSTANCE }

    static final class Single implements Change {
        private static final long serialVersionUID = 1L;
        private final CacheInvalidationMessage message;

        Single(CacheInvalidationMessage message) {
            this.message = message;
        }
    }

    private final CacheManager manager;

    public AuthorizationCacheInvalidator(CacheManager manager) {
        this.manager = manager;
    }

    public void invalidateLocally(Change change) {
        if (manager instanceof SakaiCacheManager sakai) {
            apply(change, sakai.getLocalCaches());
        } else {
            // Plain Spring caches have no separate local eviction API.
            for (AuthorizationCache cache : AuthorizationCache.values()) {
                cache.get(manager).clear();
            }
        }
    }

    public void broadcast(Change change) {
        if (manager instanceof SakaiCacheManager sakai) {
            sakai.broadcastAuthorizationChange(change);
        }
    }

    static void apply(Change change, Map<String, InvalidatingCaffeineCache> caches) {
        if (change instanceof Single single) {
            single.message.applyTo(caches);
            return;
        }
        for (AuthorizationCache type : AuthorizationCache.values()) {
            InvalidatingCaffeineCache cache = caches.get(type.name);
            if (cache == null) {
                continue;
            }
            if (change instanceof Realm realm) {
                invalidateRealm(type, cache, realm.id);
            } else {
                cache.evictAllLocal();
            }
        }
    }

    private static void invalidateRealm(AuthorizationCache type, InvalidatingCaffeineCache cache, String realm) {
        switch (type) {
            case GRANTS, LOCKS -> cache.evictLocal(realm);
            case GROUPS -> cache.evictGroupQueries(realm);
            case SUPER -> {
                if ("/site/!admin".equals(realm)) {
                    cache.evictAllLocal();
                }
            }
            // Permission keys can cover child resources, inherited grants and swapped roles.
            case PERMISSIONS, CONTENT -> cache.evictAllLocal();
        }
    }
}
