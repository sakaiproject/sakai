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

/** A one-way eviction applied locally by each recipient, including during event replay. */
final class CacheInvalidationMessage implements Serializable {
    private static final long serialVersionUID = 1L;

    private enum Operation { KEY, CLEAR, REALM, ALL_REALMS }

    private final Operation operation;
    private final String name;
    private final Object key;

    private CacheInvalidationMessage(Operation operation, String name, Object key) {
        this.operation = operation;
        this.name = name;
        this.key = key;
    }

    static CacheInvalidationMessage forKey(String name, Object key) {
        return new CacheInvalidationMessage(Operation.KEY, Objects.requireNonNull(name), Objects.requireNonNull(key));
    }

    static CacheInvalidationMessage forClear(String name) {
        return new CacheInvalidationMessage(Operation.CLEAR, Objects.requireNonNull(name), null);
    }

    static CacheInvalidationMessage forRealm(String realm) {
        return new CacheInvalidationMessage(Operation.REALM, Objects.requireNonNull(realm), null);
    }

    static CacheInvalidationMessage forAllRealms() {
        return new CacheInvalidationMessage(Operation.ALL_REALMS, null, null);
    }

    void applyTo(Map<String, InvalidatingCaffeineCache> caches) {
        switch (operation) {
            case REALM -> AuthorizationCache.clearRealm(caches, name);
            case ALL_REALMS -> AuthorizationCache.clearAll(caches);
            case KEY, CLEAR -> {
                InvalidatingCaffeineCache cache = caches.get(name);
                if (cache == null) {
                    return;
                }
                if (operation == Operation.CLEAR) {
                    cache.evictAllLocal();
                } else {
                    cache.evictLocal(key);
                }
            }
        }
    }
}
