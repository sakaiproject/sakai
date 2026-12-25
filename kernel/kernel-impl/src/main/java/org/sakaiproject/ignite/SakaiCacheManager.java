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
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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
 * delegating all other caches to {@link IgniteSpringCacheManager}.
 */
@Slf4j
public class SakaiCacheManager implements CacheManager {

    private static final Set<String> AUTHORIZATION_CACHES = Arrays.stream(AuthorizationCache.values())
            .map(cache -> cache.name)
            .collect(Collectors.toUnmodifiableSet());

    static final String PROP_DEFAULT_MAX_SIZE = "cache.l1.default.maxSize";
    static final String PROP_DEFAULT_TTL_SECONDS = "cache.l1.default.ttlSeconds";
    static final String PROP_DEFAULT_TTI_SECONDS = "cache.l1.default.ttiSeconds";

    static final long DEFAULT_MAX_SIZE = 10_000L;
    static final long DEFAULT_TTL_SECONDS = 7_200L;
    static final long DEFAULT_TTI_SECONDS = 0L;

    @Setter
    private CacheManager igniteCacheManager;

    @Setter
    private IgniteCacheInvalidator cacheInvalidator;

    @Setter
    private ServerConfigurationService serverConfigurationService;

    @Setter
    private Set<String> localCacheNames = Collections.emptySet();

    @Override
    @Nullable
    public Cache getCache(String name) {
        if (StringUtils.isBlank(name)) {
            return null;
        }
        if (isDistributed(name)) {
            return igniteCacheManager.getCache(name);
        }
        return cacheInvalidator.getOrCreate(name, this::createLocalCache);
    }

    @Override
    public Collection<String> getCacheNames() {
        Set<String> names = new LinkedHashSet<>(getLocalCaches().keySet());
        if (igniteCacheManager != null) {
            names.addAll(igniteCacheManager.getCacheNames());
        }
        return Collections.unmodifiableSet(names);
    }

    Map<String, InvalidatingCaffeineCache> getLocalCaches() {
        return cacheInvalidator.getLocalCaches();
    }

    void invalidateAuthorization(CacheInvalidationMessage change) {
        change.applyTo(getLocalCaches());
        cacheInvalidator.sendToRemotes(change);
    }

    boolean isDistributed(String cacheName) {
        // Realm changes invalidate local entries on each node.
        if (AUTHORIZATION_CACHES.contains(cacheName)) {
            return false;
        }
        String modeOverride = getString("cache." + cacheName + ".mode");
        if ("distributed".equalsIgnoreCase(modeOverride)) {
            return true;
        }
        if ("local".equalsIgnoreCase(modeOverride)) {
            return false;
        }
        return !localCacheNames.contains(cacheName);
    }

    private InvalidatingCaffeineCache createLocalCache(String cacheName) {
        Map<String, String> legacyParams = parseLegacyMemoryConfig(cacheName);
        boolean legacyEternal = Boolean.parseBoolean(legacyParams.get("eternal"));

        long defaultMaxSize = Math.max(1L, getLong(PROP_DEFAULT_MAX_SIZE, DEFAULT_MAX_SIZE));
        long legacyMaxSize = parsePositiveOrDefault(
                legacyParams.get("maxElementsInMemory"), "memory." + cacheName + " (maxElementsInMemory)", defaultMaxSize);
        long maxSize = Math.max(1L, getLong("cache." + cacheName + ".maxSize", legacyMaxSize));

        long defaultTtlSeconds = getLong(PROP_DEFAULT_TTL_SECONDS, DEFAULT_TTL_SECONDS);
        long legacyTtlSeconds = legacyEternal
                ? 0L
                : parseLongOrDefault(legacyParams.get("timeToLiveSeconds"), "memory." + cacheName + " (timeToLiveSeconds)", defaultTtlSeconds);
        long ttlSeconds = getLong("cache." + cacheName + ".ttlSeconds", legacyTtlSeconds);

        long defaultTtiSeconds = getLong(PROP_DEFAULT_TTI_SECONDS, DEFAULT_TTI_SECONDS);
        long legacyTtiSeconds = legacyEternal
                ? 0L
                : parseLongOrDefault(legacyParams.get("timeToIdleSeconds"), "memory." + cacheName + " (timeToIdleSeconds)", defaultTtiSeconds);
        long ttiSeconds = getLong("cache." + cacheName + ".ttiSeconds", legacyTtiSeconds);

        Caffeine<Object, Object> builder = Caffeine.newBuilder()
                .maximumSize(maxSize)
                .recordStats();
        if (ttlSeconds > 0L) {
            builder.expireAfterWrite(Duration.ofSeconds(ttlSeconds));
        }
        if (ttiSeconds > 0L) {
            builder.expireAfterAccess(Duration.ofSeconds(ttiSeconds));
        }

        log.debug("Created local Caffeine cache {} (maxSize={}, ttlSeconds={}, ttiSeconds={})",
                cacheName, maxSize, ttlSeconds, ttiSeconds);
        return new InvalidatingCaffeineCache(cacheName, builder.build(), cacheInvalidator);
    }

    /**
     * Parse legacy Ehcache-style {@code memory.<cacheName>=key=value,...} property entries
     * (supporting {@code maxElementsInMemory}, {@code timeToLiveSeconds},
     * {@code timeToIdleSeconds}, and {@code eternal}).
     */
    private Map<String, String> parseLegacyMemoryConfig(String cacheName) {
        String raw = getString("memory." + cacheName);
        if (StringUtils.isBlank(raw)) {
            return Collections.emptyMap();
        }
        Map<String, String> params = new HashMap<>();
        String[] entries = raw.split(",");
        for (String entry : entries) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq <= 0 || eq == trimmed.length() - 1) {
                log.warn("Ignoring malformed legacy cache setting '{}' in memory.{}", trimmed, cacheName);
                continue;
            }
            params.put(trimmed.substring(0, eq).trim(), trimmed.substring(eq + 1).trim());
        }
        return params;
    }

    private long parsePositiveOrDefault(String raw, String key, long defaultValue) {
        long parsed = parseLongOrDefault(raw, key, defaultValue);
        return parsed > 0L ? parsed : defaultValue;
    }

    private long parseLongOrDefault(String raw, String key, long defaultValue) {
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

    private long getLong(String key, long defaultValue) {
        return parseLongOrDefault(getString(key), key, defaultValue);
    }

    private String getString(String key) {
        return serverConfigurationService != null
                ? serverConfigurationService.getString(key)
                : null;
    }
}
