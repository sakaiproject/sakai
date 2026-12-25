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

import org.springframework.cache.Cache;
import org.springframework.cache.support.SimpleValueWrapper;
import org.springframework.lang.Nullable;

import com.github.benmanes.caffeine.cache.stats.CacheStats;

/**
 * Spring {@link Cache} backed by a local bounded Caffeine cache that broadcasts
 * lightweight invalidations to peer cluster nodes via {@link IgniteCacheInvalidator}.
 */
public class InvalidatingCaffeineCache implements Cache {

    private static final Object NULL_VALUE = new Object();

    private final String name;
    private final com.github.benmanes.caffeine.cache.Cache<Object, Object> cache;
    private final IgniteCacheInvalidator invalidator;
    private final boolean invalidateOnPut;
    private final AtomicLong remoteInvalidations = new AtomicLong();

    public InvalidatingCaffeineCache(
            String name,
            com.github.benmanes.caffeine.cache.Cache<Object, Object> cache,
            IgniteCacheInvalidator invalidator,
            boolean invalidateOnPut) {
        this.name = name;
        this.cache = cache;
        this.invalidator = invalidator;
        this.invalidateOnPut = invalidateOnPut;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Object getNativeCache() {
        return cache;
    }

    @Override
    @Nullable
    public ValueWrapper get(Object key) {
        if (key == null) {
            return null;
        }
        return toValueWrapper(cache.getIfPresent(key));
    }

    @Override
    @Nullable
    @SuppressWarnings("unchecked")
    public <T> T get(Object key, @Nullable Class<T> type) {
        ValueWrapper wrapper = get(key);
        if (wrapper == null) {
            return null;
        }
        Object value = wrapper.get();
        if (value == null) {
            return null;
        }
        if (type != null && !type.isInstance(value)) {
            throw new IllegalStateException(
                    "Cached value is not of required type [" + type.getName() + "]: " + value);
        }
        return (T) value;
    }

    @Override
    @Nullable
    @SuppressWarnings("unchecked")
    public <T> T get(Object key, Callable<T> valueLoader) {
        if (key == null) {
            return null;
        }
        AtomicBoolean loaded = invalidateOnPut && invalidator != null ? new AtomicBoolean() : null;
        Object stored = cache.get(key, k -> {
            if (loaded != null) {
                loaded.set(true);
            }
            try {
                return toStoreValue(valueLoader.call());
            } catch (Exception ex) {
                throw new ValueRetrievalException(key, valueLoader, ex);
            }
        });
        if (loaded != null && loaded.get()) {
            invalidator.invalidateKey(name, key);
        }
        return (T) fromStoreValue(stored);
    }

    @Override
    public void put(Object key, @Nullable Object value) {
        if (key == null) {
            return;
        }
        cache.put(key, toStoreValue(value));
        if (invalidateOnPut && invalidator != null) {
            invalidator.invalidateKey(name, key);
        }
    }

    @Override
    @Nullable
    public ValueWrapper putIfAbsent(Object key, @Nullable Object value) {
        if (key == null) {
            return null;
        }
        Object existing = cache.asMap().putIfAbsent(key, toStoreValue(value));
        if (existing == null && invalidateOnPut && invalidator != null) {
            invalidator.invalidateKey(name, key);
        }
        return toValueWrapper(existing);
    }

    @Override
    public void evict(Object key) {
        if (key == null) {
            return;
        }
        cache.invalidate(key);
        if (invalidator != null) {
            invalidator.invalidateKey(name, key);
        }
    }

    @Override
    public boolean evictIfPresent(Object key) {
        if (key == null) {
            return false;
        }
        boolean removed = cache.asMap().remove(key) != null;
        if (invalidator != null) {
            invalidator.invalidateKey(name, key);
        }
        return removed;
    }

    @Override
    public void clear() {
        cache.invalidateAll();
        if (invalidator != null) {
            invalidator.invalidateAll(name);
        }
    }

    @Override
    public boolean invalidate() {
        boolean notEmpty = !cache.asMap().isEmpty();
        clear();
        return notEmpty;
    }

    void evictLocal(Object key) {
        if (key != null) {
            cache.invalidate(key);
            remoteInvalidations.incrementAndGet();
        }
    }

    void evictGroupQueries(String realm) {
        cache.asMap().entrySet().removeIf(entry -> entry.getValue() instanceof Map<?, ?> queries
                && queries.keySet().stream().anyMatch(key -> key instanceof Set<?> ids && ids.contains(realm)));
        remoteInvalidations.incrementAndGet();
    }

    void evictAllLocal() {
        cache.invalidateAll();
        remoteInvalidations.incrementAndGet();
    }

    CacheStats getStats() {
        return cache.stats();
    }

    long getEstimatedSize() {
        return cache.estimatedSize();
    }

    long getRemoteInvalidations() {
        return remoteInvalidations.get();
    }

    private Object toStoreValue(@Nullable Object userValue) {
        return userValue != null ? userValue : NULL_VALUE;
    }

    @Nullable
    private Object fromStoreValue(@Nullable Object storeValue) {
        return storeValue == NULL_VALUE ? null : storeValue;
    }

    @Nullable
    private ValueWrapper toValueWrapper(@Nullable Object storeValue) {
        if (storeValue == null) {
            return null;
        }
        return new SimpleValueWrapper(fromStoreValue(storeValue));
    }
}
