/**
 * Copyright (c) 2003-2026 The Apereo Foundation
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

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.apache.ignite.Ignite;
import org.apache.ignite.IgniteCluster;
import org.apache.ignite.IgniteException;
import org.apache.ignite.cache.CacheMetrics;
import org.apache.ignite.lang.IgniteCallable;
import org.apache.ignite.resources.IgniteInstanceResource;

import org.sakaiproject.ignite.api.CacheAdminService;

import com.github.benmanes.caffeine.cache.stats.CacheStats;

import lombok.Setter;

/**
 * Ignite-backed implementation of {@link CacheAdminService}, sharing the same live
 * {@code sakaiIgnite} cluster handle as {@link IgniteSpringCacheManager}.
 */
public class CacheAdminServiceImpl implements CacheAdminService {

    @Setter private Ignite sakaiIgnite;
    @Setter private SakaiCacheManager sakaiCacheManager;

    @Override
    public long getAvailableMemory() {
        return Runtime.getRuntime().freeMemory();
    }

    @Override
    public void clearAllCaches() {
        sakaiIgnite.cacheNames().forEach(name -> sakaiIgnite.cache(name).clear());
        try {
            visitLocalCaches(null, true);
        } catch (IgniteException | IllegalStateException e) {
            throw new LocalResetException(e);
        }
    }

    @Override
    public Map<String, Long> getLocalCacheSizes() {
        return visitLocalCaches(null, false);
    }

    @Override
    public boolean clearLocalCache(String name) {
        return visitLocalCaches(Objects.requireNonNull(name), true).containsKey(name);
    }

    // Admin operations wait for the nodes to finish. Ordinary evictions use messaging.
    private Map<String, Long> visitLocalCaches(String name, boolean clear) {
        Map<String, Long> sizes = new HashMap<>();
        for (Map<String, Long> result : sakaiIgnite.compute(sakaiIgnite.cluster()).withNoFailover().broadcast(new LocalCacheOperation(name, clear))) {
            result.forEach((key, value) -> sizes.merge(key, value, Long::sum));
        }
        return sizes;
    }

    private static final class LocalCacheOperation implements IgniteCallable<Map<String, Long>> {
        private static final long serialVersionUID = 1L;

        @IgniteInstanceResource
        private transient Ignite ignite;
        private final String name;
        private final boolean clear;

        LocalCacheOperation(String name, boolean clear) {
            this.name = name;
            this.clear = clear;
        }

        @Override
        public Map<String, Long> call() {
            Map<String, InvalidatingCaffeineCache> caches = ignite.cluster()
                    .<String, Map<String, InvalidatingCaffeineCache>>nodeLocalMap().get(IgniteCacheInvalidator.REGISTRY);
            if (caches == null) {
                throw new IllegalStateException("Local cache registry unavailable on " + ignite.name());
            }
            Map<String, Long> sizes = new HashMap<>();
            caches.forEach((key, cache) -> {
                if (name == null || name.equals(key)) {
                    sizes.put(key, cache.getEstimatedSize());
                    if (clear) {
                        cache.evictAllLocal();
                    }
                }
            });
            return sizes;
        }
    }

    @Override
    public void evictExpiredMembers() {
        // Ignite's caches are configured with eagerTtl, so expired entries are already
        // swept in the background - nothing to do here.
    }

    @Override
    public String getStatus() {
        StringBuilder sb = new StringBuilder();

        Runtime runtime = Runtime.getRuntime();
        sb.append("JVM Memory: free=").append(runtime.freeMemory())
                .append(", total=").append(runtime.totalMemory())
                .append(", max=").append(runtime.maxMemory())
                .append("\n\n");

        IgniteCluster cluster = sakaiIgnite.cluster();
        sb.append("Ignite Cluster: name=").append(sakaiIgnite.name())
                .append(", id=").append(cluster.id())
                .append(", state=").append(cluster.state())
                .append(", nodes=").append(cluster.nodes().size())
                .append("\n\n");

        sb.append("Ignite Caches:\n");
        sakaiIgnite.cacheNames().stream().sorted().forEach(name -> {
            CacheMetrics metrics = sakaiIgnite.cache(name).metrics();
            sb.append("  ").append(name)
                    .append(": size=").append(metrics.getCacheSize())
                    .append(", hits=").append(metrics.getCacheHits())
                    .append(", misses=").append(metrics.getCacheMisses())
                    .append(", puts=").append(metrics.getCachePuts())
                    .append(", removals=").append(metrics.getCacheRemovals())
                    .append("\n");
        });

        if (sakaiCacheManager != null && !sakaiCacheManager.getLocalCaches().isEmpty()) {
            sb.append("\nLocal L1 Caches (Caffeine + Ignite invalidation):\n");
            Map<String, InvalidatingCaffeineCache> localCaches = sakaiCacheManager.getLocalCaches();
            localCaches.keySet().stream().sorted().forEach(name -> {
                InvalidatingCaffeineCache cache = localCaches.get(name);
                CacheStats stats = cache.getStats();
                sb.append("  ").append(name)
                        .append(": size=").append(cache.getEstimatedSize())
                        .append(", hits=").append(stats.hitCount())
                        .append(", misses=").append(stats.missCount())
                        .append(", evictions=").append(stats.evictionCount())
                        .append(", remoteInvalidations=").append(cache.getRemoteInvalidations())
                        .append("\n");
            });
        }

        return sb.toString();
    }
}
