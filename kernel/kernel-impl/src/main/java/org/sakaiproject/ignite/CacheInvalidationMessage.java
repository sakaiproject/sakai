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

/**
 * Lightweight cluster invalidation payload broadcast over Ignite messaging when a
 * node-local Caffeine L1 cache entry is updated, evicted, or cleared.
 */
public final class CacheInvalidationMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String cacheName;
    private final Object key;
    private final boolean clearAll;

    private CacheInvalidationMessage(String cacheName, Object key, boolean clearAll) {
        this.cacheName = Objects.requireNonNull(cacheName, "cacheName must not be null");
        this.key = key;
        this.clearAll = clearAll;
    }

    public static CacheInvalidationMessage forKey(String cacheName, Object key) {
        return new CacheInvalidationMessage(cacheName, Objects.requireNonNull(key, "key must not be null"), false);
    }

    public static CacheInvalidationMessage forClear(String cacheName) {
        return new CacheInvalidationMessage(cacheName, null, true);
    }

    public String getCacheName() {
        return cacheName;
    }

    public Object getKey() {
        return key;
    }

    public boolean isClearAll() {
        return clearAll;
    }

    void applyTo(Map<String, InvalidatingCaffeineCache> caches) {
        InvalidatingCaffeineCache cache = caches.get(cacheName);
        if (cache == null) {
            return;
        }
        if (clearAll) {
            cache.evictAllLocal();
        } else {
            cache.evictLocal(key);
        }
    }
}
