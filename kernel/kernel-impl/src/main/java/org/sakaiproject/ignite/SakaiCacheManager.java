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

import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.apache.commons.lang3.StringUtils;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.lang.Nullable;

import com.github.benmanes.caffeine.cache.Caffeine;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Routing Spring {@link CacheManager} for Sakai.
 *
 * Serves hot-path application caches from bounded local Caffeine on-heap caches
 * synchronized across cluster nodes via {@link IgniteCacheInvalidator}, while
 * delegating genuinely cluster-shared caches (allowlisted or configured with
 * {@code cache.<name>.mode=distributed}) directly to {@link IgniteSpringCacheManager}.
 */
@Slf4j
public class SakaiCacheManager implements CacheManager {

    static final String PROP_L1_ENABLED = "cache.l1.enabled";
    static final String PROP_DEFAULT_MAX_SIZE = "cache.l1.default.maxSize";
    static final String PROP_DEFAULT_TTL_SECONDS = "cache.l1.default.ttlSeconds";
    static final String PROP_INVALIDATE_ON_PUT = "cache.l1.invalidateOnPut";

    static final long DEFAULT_MAX_SIZE = 10_000L;
    static final long DEFAULT_TTL_SECONDS = 7_200L;

    @Setter
    private CacheManager igniteCacheManager;

    @Setter
    private IgniteCacheInvalidator cacheInvalidator;

    @Setter
    private ServerConfigurationService serverConfigurationService;

    @Setter
    private Set<String> distributedCacheNames = Collections.emptySet();

    private final ConcurrentMap<String, InvalidatingCaffeineCache> localCaches = new ConcurrentHashMap<>();

    @Override
    @Nullable
    public Cache getCache(String name) {
        if (StringUtils.isBlank(name)) {
            return null;
        }
        if (isDistributed(name)) {
            return igniteCacheManager.getCache(name);
        }
        return localCaches.computeIfAbsent(name, this::createLocalCache);
    }

    @Override
    public Collection<String> getCacheNames() {
        Set<String> names = new LinkedHashSet<>(localCaches.keySet());
        if (igniteCacheManager != null) {
            names.addAll(igniteCacheManager.getCacheNames());
        }
        return Collections.unmodifiableSet(names);
    }

    Map<String, InvalidatingCaffeineCache> getLocalCaches() {
        return Collections.unmodifiableMap(localCaches);
    }

    void clearAllLocalCaches() {
        for (InvalidatingCaffeineCache cache : localCaches.values()) {
            cache.clear();
        }
    }

    boolean isDistributed(String cacheName) {
        if (!getBoolean(PROP_L1_ENABLED, true)) {
            return true;
        }
        String modeOverride = getString("cache." + cacheName + ".mode", null);
        if ("distributed".equalsIgnoreCase(modeOverride)) {
            return true;
        }
        if ("local".equalsIgnoreCase(modeOverride)) {
            return false;
        }
        return distributedCacheNames != null && distributedCacheNames.contains(cacheName);
    }

    private InvalidatingCaffeineCache createLocalCache(String cacheName) {
        long defaultMaxSize = Math.max(1L, getLong(PROP_DEFAULT_MAX_SIZE, DEFAULT_MAX_SIZE));
        long maxSize = Math.max(1L, getLong("cache." + cacheName + ".maxSize", defaultMaxSize));
        long defaultTtlSeconds = getLong(PROP_DEFAULT_TTL_SECONDS, DEFAULT_TTL_SECONDS);
        long ttlSeconds = getLong("cache." + cacheName + ".ttlSeconds", defaultTtlSeconds);
        boolean defaultInvalidateOnPut = getBoolean(PROP_INVALIDATE_ON_PUT, true);
        boolean invalidateOnPut = getBoolean("cache." + cacheName + ".invalidateOnPut", defaultInvalidateOnPut);

        Caffeine<Object, Object> builder = Caffeine.newBuilder()
                .maximumSize(maxSize)
                .recordStats();
        if (ttlSeconds > 0L) {
            builder.expireAfterWrite(Duration.ofSeconds(ttlSeconds));
        }

        InvalidatingCaffeineCache cache = new InvalidatingCaffeineCache(
                cacheName, builder.build(), cacheInvalidator, invalidateOnPut);
        if (cacheInvalidator != null) {
            cacheInvalidator.register(cacheName, cache);
        }
        log.debug("Created local Caffeine L1 cache {} (maxSize={}, ttlSeconds={}, invalidateOnPut={})",
                cacheName, maxSize, ttlSeconds, invalidateOnPut);
        return cache;
    }

    private boolean getBoolean(String key, boolean defaultValue) {
        return serverConfigurationService != null
                ? serverConfigurationService.getBoolean(key, defaultValue)
                : defaultValue;
    }

    private long getLong(String key, long defaultValue) {
        if (serverConfigurationService == null) {
            return defaultValue;
        }
        String raw = serverConfigurationService.getString(key);
        if (StringUtils.isBlank(raw)) {
            return defaultValue;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            log.warn("Invalid long value '{}' for property {}; using default {}", raw, key, defaultValue);
            return defaultValue;
        }
    }

    private String getString(String key, String defaultValue) {
        return serverConfigurationService != null
                ? serverConfigurationService.getString(key, defaultValue)
                : defaultValue;
    }
}
