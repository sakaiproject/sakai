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

import java.util.Map;

import org.apache.ignite.Ignite;
import org.apache.ignite.IgniteCluster;
import org.apache.ignite.cache.CacheMetrics;

import org.sakaiproject.ignite.api.CacheAdminService;

import com.github.benmanes.caffeine.cache.stats.CacheStats;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Ignite-backed implementation of {@link CacheAdminService}, sharing the same live
 * {@code sakaiIgnite} cluster handle as {@link IgniteSpringCacheManager}.
 */
@Slf4j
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
        int localCount = 0;
        if (sakaiCacheManager != null) {
            localCount = sakaiCacheManager.getLocalCaches().size();
            sakaiCacheManager.clearAllLocalCaches();
        }
        log.info("Cleared all {} Ignite caches and {} local L1 caches",
                sakaiIgnite.cacheNames().size(), localCount);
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
