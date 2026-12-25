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
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.lang.Nullable;

import com.github.benmanes.caffeine.cache.stats.CacheStats;

/**
 * Spring cache backed by a local bounded Caffeine cache that broadcasts
 * lightweight invalidations to peer cluster nodes via {@link IgniteCacheInvalidator}.
 */
public class InvalidatingCaffeineCache extends CaffeineCache {

    private final IgniteCacheInvalidator invalidator;
    private final boolean invalidateOnPut;
    private final AtomicLong remoteInvalidations = new AtomicLong();

    public InvalidatingCaffeineCache(
            String name,
            com.github.benmanes.caffeine.cache.Cache<Object, Object> cache,
            IgniteCacheInvalidator invalidator,
            boolean invalidateOnPut) {
        super(name, cache, true);
        this.invalidator = invalidator;
        this.invalidateOnPut = invalidateOnPut && invalidator != null;
    }

    @Override
    protected Object lookup(Object key) {
        return key == null ? null : super.lookup(key);
    }

    @Override
    public <T> T get(Object key, Callable<T> valueLoader) {
        if (key == null) {
            return null;
        }
        if (!invalidateOnPut) {
            return super.get(key, valueLoader);
        }
        AtomicBoolean loaded = new AtomicBoolean();
        T value = super.get(key, () -> {
            loaded.set(true);
            return valueLoader.call();
        });
        if (loaded.get()) {
            invalidator.invalidateKey(getName(), key);
        }
        return value;
    }

    @Override
    public void put(Object key, @Nullable Object value) {
        if (key == null) {
            return;
        }
        super.put(key, value);
        if (invalidateOnPut) {
            invalidator.invalidateKey(getName(), key);
        }
    }

    @Override
    @Nullable
    public ValueWrapper putIfAbsent(Object key, @Nullable Object value) {
        if (key == null) {
            return null;
        }
        ValueWrapper existing = super.putIfAbsent(key, value);
        if (existing == null && invalidateOnPut) {
            invalidator.invalidateKey(getName(), key);
        }
        return existing;
    }

    @Override
    public void evict(Object key) {
        evictIfPresent(key);
    }

    @Override
    public boolean evictIfPresent(Object key) {
        if (key == null) {
            return false;
        }
        boolean removed = super.evictIfPresent(key);
        // A peer may have the key even when this node does not.
        if (invalidator != null) {
            invalidator.invalidateKey(getName(), key);
        }
        return removed;
    }

    @Override
    public void clear() {
        invalidate();
    }

    @Override
    public boolean invalidate() {
        boolean removed = super.invalidate();
        if (invalidator != null) {
            invalidator.invalidateAll(getName());
        }
        return removed;
    }

    void evictLocal(Object key) {
        if (key != null) {
            super.evict(key);
            remoteInvalidations.incrementAndGet();
        }
    }

    void evictGroupQueries(String realm) {
        getNativeCache().asMap().entrySet().removeIf(entry -> entry.getValue() instanceof Map<?, ?> queries
                && queries.keySet().stream().anyMatch(key -> key instanceof Set<?> ids && ids.contains(realm)));
        remoteInvalidations.incrementAndGet();
    }

    void evictAllLocal() {
        super.clear();
        remoteInvalidations.incrementAndGet();
    }

    CacheStats getStats() {
        return getNativeCache().stats();
    }

    long getEstimatedSize() {
        return getNativeCache().estimatedSize();
    }

    long getRemoteInvalidations() {
        return remoteInvalidations.get();
    }
}
