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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.apache.ignite.Ignite;
import org.apache.ignite.Ignition;
import org.apache.ignite.configuration.IgniteConfiguration;
import org.apache.ignite.spi.communication.tcp.TcpCommunicationSpi;
import org.apache.ignite.spi.discovery.tcp.TcpDiscoverySpi;
import org.apache.ignite.spi.discovery.tcp.ipfinder.vm.TcpDiscoveryVmIpFinder;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.ignite.api.CacheAdminService;
import org.springframework.cache.Cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Two-node embedded Ignite cluster test verifying that {@link IgniteCacheInvalidator}
 * propagates key evictions, puts, and clears between peer nodes' local Caffeine L1 caches.
 */
public class IgniteCacheInvalidatorClusterTest {

    private static Ignite igniteA;
    private static Ignite igniteB;
    private static IgniteCacheInvalidator invalidatorA;
    private static IgniteCacheInvalidator invalidatorB;
    private static SakaiCacheManager managerA;
    private static SakaiCacheManager managerB;
    private static Map<String, String> configOverrides;
    private static TcpDiscoveryVmIpFinder sharedIpFinder;
    private static Path workDirA;
    private static Path workDirB;

    @BeforeClass
    public static void startTwoNodeCluster() throws Exception {
        System.setProperty("IGNITE_NO_ASCII", "true");
        System.setProperty("IGNITE_QUIET", "true");
        System.setProperty("IGNITE_PERFORMANCE_SUGGESTIONS_DISABLED", "true");

        sharedIpFinder = new TcpDiscoveryVmIpFinder(true);
        sharedIpFinder.setAddresses(Collections.singletonList("127.0.0.1:47500..47509"));

        workDirA = Files.createTempDirectory("ignite-l1-nodeA");
        workDirB = Files.createTempDirectory("ignite-l1-nodeB");

        igniteA = Ignition.start(nodeConfig("l1-cluster-a-" + UUID.randomUUID(), sharedIpFinder, workDirA));
        configOverrides = new HashMap<>();
        ServerConfigurationService config = mockConfig(configOverrides);

        invalidatorA = new IgniteCacheInvalidator();
        invalidatorA.setSakaiIgnite(igniteA);
        invalidatorA.init();

        managerA = new SakaiCacheManager();
        managerA.setCacheInvalidator(invalidatorA);
        managerA.setServerConfigurationService(config);

        Cache permissions = AuthorizationCache.PERMISSIONS.get(managerA);
        permissions.put("before-join", true);

        igniteB = Ignition.start(nodeConfig("l1-cluster-b-" + UUID.randomUUID(), sharedIpFinder, workDirB));

        assertEquals("Expected two-node Ignite cluster", 2, igniteA.cluster().nodes().size());

        awaitNull(permissions, "before-join");

        invalidatorB = new IgniteCacheInvalidator();
        invalidatorB.setSakaiIgnite(igniteB);
        invalidatorB.init();

        managerB = new SakaiCacheManager();
        managerB.setCacheInvalidator(invalidatorB);
        managerB.setServerConfigurationService(config);
    }

    @AfterClass
    public static void stopTwoNodeCluster() {
        if (invalidatorA != null) {
            invalidatorA.destroy();
        }
        if (invalidatorB != null) {
            invalidatorB.destroy();
        }
        if (igniteB != null) {
            igniteB.close();
        }
        if (igniteA != null) {
            igniteA.close();
        }
    }

    @Test
    public void evictOnNodeAInvalidatesKeyOnNodeB() throws Exception {
        String cacheName = "cluster.evict." + UUID.randomUUID();
        Cache cacheA = managerA.getCache(cacheName);
        Cache cacheB = managerB.getCache(cacheName);

        cacheB.put("k1", "v1");
        cacheB.put("k2", "v2");

        cacheA.evict("k1");

        awaitNull(cacheB, "k1");
        assertEquals("v2", cacheB.get("k2", String.class));
        assertTrue(((InvalidatingCaffeineCache) cacheB).getRemoteInvalidations() >= 1L);
    }

    @Test
    public void realmChangeReachesPeerAndReplayStaysLocal() throws Exception {
        String realm = "/site/!admin";
        for (AuthorizationCache type : AuthorizationCache.values()) {
            Cache peer = type.get(managerB);
            if (type == AuthorizationCache.GROUPS) {
                peer.put("removed", Map.of(Set.of(realm), Set.of(realm)));
                peer.put("denied", Map.of(Set.of(realm), Set.of()));
                peer.put("other", Map.of(Set.of("/site/other"), Set.of()));
            } else {
                peer.put(realm, true);
            }
        }
        Cache grants = AuthorizationCache.GRANTS.get(managerB);
        grants.put("/site/other", true);
        InvalidatingCaffeineCache groups = (InvalidatingCaffeineCache) AuthorizationCache.GROUPS.get(managerB);
        AuthorizationCache.Target.PEERS.invalidateRealm(managerA, realm);
        awaitNull(groups, "removed");
        awaitNull(groups, "denied");
        for (AuthorizationCache type : AuthorizationCache.values()) {
            awaitNull(type.get(managerB), realm);
        }
        assertNotNull(groups.get("other"));
        assertNotNull(grants.get("/site/other"));

        Cache local = AuthorizationCache.GRANTS.get(managerA);
        local.put(realm, true);
        grants.put(realm, true);
        AuthorizationCache.Target.LOCAL.invalidateRealm(managerB, realm);
        assertNull(grants.get(realm));
        assertNotNull(local.get(realm));
    }

    @Test
    public void clearingOneAuthorizationCacheLeavesOtherPeerCachesIntact() throws Exception {
        Cache permissions = AuthorizationCache.PERMISSIONS.get(managerB);
        Cache grants = AuthorizationCache.GRANTS.get(managerB);
        permissions.put("decision", true);
        grants.put("/site/other", true);

        AuthorizationCache.PERMISSIONS.get(managerA).clear();

        awaitNull(permissions, "decision");
        assertNotNull(grants.get("/site/other"));
    }

    @Test
    public void onlyAdminAndProviderChangesClearSuperuserDecisions() throws Exception {
        Cache superusers = AuthorizationCache.SUPER.get(managerB);
        superusers.put("super@user", true);
        Cache grants = AuthorizationCache.GRANTS.get(managerB);
        grants.put("/site/ordinary", true);
        AuthorizationCache.Target.PEERS.invalidateRealm(managerA, "/site/ordinary");
        awaitNull(grants, "/site/ordinary");
        assertEquals(Boolean.TRUE, superusers.get("super@user", Boolean.class));

        for (AuthorizationCache type : AuthorizationCache.values()) {
            type.get(managerB).put("unrelated", true);
        }
        AuthorizationCache.Target.PEERS.invalidateAll(managerA);
        for (AuthorizationCache type : AuthorizationCache.values()) {
            awaitNull(type.get(managerB), "unrelated");
        }
    }

    @Test
    public void localRevocationSucceedsWithoutAPeerListener() {
        Cache local = AuthorizationCache.SUPER.get(managerA);
        invalidatorB.destroy();
        try {
            local.put("super@user", true);
            local.evict("super@user");
            assertNull(local.get("super@user"));

            local.put("super@user", true);
            AuthorizationCache.Target.LOCAL.invalidateRealm(managerA, "/site/!admin");
            AuthorizationCache.Target.PEERS.invalidateRealm(managerA, "/site/!admin");
            assertNull(local.get("super@user"));
        } finally {
            invalidatorB.init();
        }
    }

    @Test
    public void failedLocalResetReportsCompletedIgnitePhase() {
        CacheAdminServiceImpl admin = new CacheAdminServiceImpl();
        admin.setSakaiIgnite(igniteA);
        String name = "reset." + UUID.randomUUID();
        igniteA.getOrCreateCache(name).put("key", "value");
        invalidatorB.destroy();
        try {
            assertThrows(CacheAdminService.LocalResetException.class, admin::clearAllCaches);
            assertNull(igniteA.cache(name).get("key"));
        } finally {
            invalidatorB.init();
            igniteA.destroyCache(name);
        }
    }

    @Test
    public void administrativeResetsIncludeClientNodes() throws Exception {
        Path workDir = Files.createTempDirectory("ignite-l1-client");
        try (Ignite client = Ignition.start(nodeConfig("l1-client-" + UUID.randomUUID(), sharedIpFinder, workDir).setClientMode(true))) {
            IgniteCacheInvalidator invalidator = new IgniteCacheInvalidator();
            invalidator.setSakaiIgnite(client);
            invalidator.init();
            try {
                SakaiCacheManager manager = new SakaiCacheManager();
                manager.setCacheInvalidator(invalidator);
                manager.setServerConfigurationService(mockConfig(configOverrides));
                CacheAdminServiceImpl admin = new CacheAdminServiceImpl();
                admin.setSakaiIgnite(igniteA);
                admin.setSakaiCacheManager(managerA);
                Cache serverCache = managerA.getCache("shared." + UUID.randomUUID());
                Cache clientCache = manager.getCache(serverCache.getName());
                serverCache.put("key", "server");
                clientCache.put("key", "client");
                assertEquals(Long.valueOf(2), admin.getLocalCacheSizes().get(serverCache.getName()));
                assertTrue(admin.clearLocalCache(serverCache.getName()));
                assertNull(serverCache.get("key"));
                assertNull(clientCache.get("key"));

                serverCache.put("key", "server");
                clientCache.put("key", "client");
                admin.clearAllCaches();
                assertNull(serverCache.get("key"));
                assertNull(clientCache.get("key"));
            } finally {
                invalidator.destroy();
            }
        }
    }

    @Test
    public void administratorCanInspectAndClearCachesOnlyUsedByAPeer() {
        CacheAdminServiceImpl admin = new CacheAdminServiceImpl();
        admin.setSakaiIgnite(igniteA);
        admin.setSakaiCacheManager(managerA);
        Cache peer = managerB.getCache("peer." + UUID.randomUUID());
        Cache other = managerB.getCache("other." + UUID.randomUUID());
        peer.put("key", "value");
        other.put("key", "other");
        assertEquals(Long.valueOf(1), admin.getLocalCacheSizes().get(peer.getName()));
        assertTrue(admin.clearLocalCache(peer.getName()));
        assertNull(peer.get("key"));
        assertEquals("other", other.get("key", String.class));
        admin.clearAllCaches();
        assertNull(other.get("key"));
    }

    @Test
    public void perCacheOverrideBroadcastsPuts() throws Exception {
        String cacheName = "cluster.put." + UUID.randomUUID();
        configOverrides.put("cache." + cacheName + ".invalidateOnPut", "true");
        Cache cacheA = managerA.getCache(cacheName);
        Cache cacheB = managerB.getCache(cacheName);

        // Seed B locally so setup cannot send a late invalidation back to A.
        @SuppressWarnings("unchecked")
        com.github.benmanes.caffeine.cache.Cache<Object, Object> localB =
                (com.github.benmanes.caffeine.cache.Cache<Object, Object>) cacheB.getNativeCache();
        localB.put("k1", "stale");
        assertEquals("stale", cacheB.get("k1", String.class));

        cacheA.put("k1", "fresh");
        assertEquals("fresh", cacheA.get("k1", String.class));
        awaitNull(cacheB, "k1");

        localB.put("loaded", "stale");
        assertEquals("fresh", cacheA.get("loaded", () -> "fresh"));
        awaitNull(cacheB, "loaded");
    }

    @Test
    public void readThroughCachesKeepLocalFillsUntilExplicitEviction() throws Exception {
        String name = "org.sakaiproject.site.impl.SiteCacheImpl.cache";
        Cache cacheA = managerA.getCache(name);
        Cache cacheB = managerB.getCache(name);
        cacheA.put("site", "A");
        cacheB.put("site", "B");
        cacheA.putIfAbsent("other", "A");
        assertEquals("B", cacheB.get("other", () -> "B"));

        // Exercise messaging in both directions even when the writer has no local entry.
        cacheA.put("a", "a");
        cacheB.put("b", "b");
        cacheB.evictIfPresent("a");
        cacheA.evict("b");
        awaitNull(cacheA, "a");
        awaitNull(cacheB, "b");
        for (String key : new String[] { "site", "other" }) {
            assertEquals("A", cacheA.get(key, String.class));
            assertEquals("B", cacheB.get(key, String.class));
        }

        cacheA.evict("site");
        cacheA.put("site", "updated");
        awaitNull(cacheB, "site");
        assertEquals("updated", cacheA.get("site", String.class));
        assertEquals("B", cacheB.get("other", String.class));
    }

    @Test
    public void clearOnNodeAClearsNodeB() throws Exception {
        String cacheName = "cluster.clear." + UUID.randomUUID();
        Cache cacheA = managerA.getCache(cacheName);
        Cache cacheB = managerB.getCache(cacheName);

        cacheB.put("k1", "v1");
        cacheB.put("k2", "v2");
        assertNotNull(cacheB.get("k1"));
        assertNotNull(cacheB.get("k2"));

        cacheA.clear();

        awaitNull(cacheB, "k1");
        awaitNull(cacheB, "k2");
    }

    @Test
    public void nonSerializableKeyFallsBackToClearAllOnPeer() throws Exception {
        String cacheName = "cluster.nonSerializable." + UUID.randomUUID();
        Cache cacheA = managerA.getCache(cacheName);
        Cache cacheB = managerB.getCache(cacheName);

        cacheB.put("k1", "v1");
        cacheA.evict(new Object());

        awaitNull(cacheB, "k1");
    }

    private static void awaitNull(Cache cache, Object key) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            if (cache.get(key) == null) {
                return;
            }
            Thread.sleep(20L);
        }
        assertNull("Expected key " + key + " to be invalidated on peer node", cache.get(key));
    }

    private static IgniteConfiguration nodeConfig(
            String name, TcpDiscoveryVmIpFinder ipFinder, Path workDir) {
        IgniteConfiguration cfg = new IgniteConfiguration();
        cfg.setIgniteInstanceName(name);
        cfg.setLocalHost("127.0.0.1");
        cfg.setWorkDirectory(workDir.toAbsolutePath().toString());
        cfg.setMetricsLogFrequency(0L);

        TcpDiscoverySpi discoverySpi = new TcpDiscoverySpi();
        discoverySpi.setLocalAddress("127.0.0.1");
        discoverySpi.setIpFinder(ipFinder);
        cfg.setDiscoverySpi(discoverySpi);

        TcpCommunicationSpi commSpi = new TcpCommunicationSpi();
        commSpi.setLocalAddress("127.0.0.1");
        cfg.setCommunicationSpi(commSpi);
        return cfg;
    }

    private static ServerConfigurationService mockConfig(Map<String, String> overrides) {
        ServerConfigurationService config = mock(ServerConfigurationService.class);
        when(config.getBoolean(anyString(), anyBoolean())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            boolean def = inv.getArgument(1);
            String val = overrides.get(key);
            return val != null ? Boolean.parseBoolean(val) : def;
        });
        // These standalone nodes exercise only local caches.
        when(config.getString(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return key.endsWith(".mode") ? "local" : overrides.get(key);
        });
        when(config.getString(anyString(), anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            String def = inv.getArgument(1);
            return overrides.getOrDefault(key, def);
        });
        return config;
    }
}
