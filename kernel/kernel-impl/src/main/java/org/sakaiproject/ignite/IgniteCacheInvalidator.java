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
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

import org.apache.ignite.Ignite;
import org.apache.ignite.IgniteException;
import org.apache.ignite.cluster.ClusterGroup;
import org.apache.ignite.events.Event;
import org.apache.ignite.events.EventType;
import org.apache.ignite.lang.IgniteBiPredicate;
import org.apache.ignite.lang.IgnitePredicate;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Broadcasts and receives lightweight cache invalidation messages over Ignite messaging
 * so node-local Caffeine L1 caches stay coherent across a Sakai cluster without
 * serializing or replicating full cached object graphs.
 */
@Slf4j
public class IgniteCacheInvalidator {

    private static final int[] TOPOLOGY_EVENTS = {
        EventType.EVT_CLIENT_NODE_RECONNECTED, EventType.EVT_NODE_JOINED,
        EventType.EVT_NODE_LEFT, EventType.EVT_NODE_FAILED
    };

    static final String TOPIC = "org.sakaiproject.ignite.cache.invalidation";

    @Setter
    private Ignite sakaiIgnite;

    static final String REGISTRY = IgniteCacheInvalidator.class.getName() + ".caches";
    private final ConcurrentMap<String, InvalidatingCaffeineCache> registeredCaches = new ConcurrentHashMap<>();
    private IgniteBiPredicate<UUID, Object> messageListener;
    private IgnitePredicate<Event> reconnectListener;

    public void init() {
        if (sakaiIgnite == null) {
            log.warn("Ignite instance not configured; cluster cache invalidation is disabled");
            return;
        }

        // Compute jobs look up the registry on the executing node.
        sakaiIgnite.cluster().nodeLocalMap().put(REGISTRY, registeredCaches);
        UUID localNodeId = sakaiIgnite.cluster().localNode().id();
        messageListener = (UUID nodeId, Object payload) -> {
            if (localNodeId.equals(nodeId)) {
                return true;
            }
            if (payload instanceof CacheInvalidationMessage message) {
                message.applyTo(registeredCaches);
            } else {
                log.warn("Ignoring unexpected cache invalidation payload of type {}",
                        payload != null ? payload.getClass().getName() : "null");
            }
            return true;
        };
        sakaiIgnite.message().localListen(TOPIC, messageListener);

        reconnectListener = (Event event) -> {
            if (event.type() == EventType.EVT_CLIENT_NODE_RECONNECTED) {
                registeredCaches.values().forEach(InvalidatingCaffeineCache::evictAllLocal);
            } else {
                AuthorizationCache.clearAll(registeredCaches);
            }
            return true;
        };
        sakaiIgnite.events().localListen(reconnectListener, TOPOLOGY_EVENTS);
    }

    public void destroy() {
        if (sakaiIgnite == null) {
            return;
        }
        try {
            sakaiIgnite.cluster().nodeLocalMap().remove(REGISTRY, registeredCaches);
            if (messageListener != null) {
                sakaiIgnite.message().stopLocalListen(TOPIC, messageListener);
            }
            if (reconnectListener != null) {
                sakaiIgnite.events().stopLocalListen(reconnectListener, TOPOLOGY_EVENTS);
            }
        } catch (IllegalStateException | IgniteException e) {
            log.debug("Ignite already stopped while unregistering cache invalidation listeners: {}", e.getMessage());
        }
    }

    InvalidatingCaffeineCache getOrCreate(String name, Function<String, InvalidatingCaffeineCache> factory) {
        return registeredCaches.computeIfAbsent(name, factory);
    }

    Map<String, InvalidatingCaffeineCache> getLocalCaches() {
        return Collections.unmodifiableMap(registeredCaches);
    }

    public void invalidateKey(String cacheName, Object key) {
        if (key == null) {
            return;
        }
        if (!(key instanceof Serializable)) {
            log.warn("Non-serializable key of type {} in cache {}; broadcasting full cache clear",
                    key.getClass().getName(), cacheName);
            invalidateAll(cacheName);
            return;
        }
        sendToRemotes(CacheInvalidationMessage.forKey(cacheName, key));
    }

    public void invalidateAll(String cacheName) {
        sendToRemotes(CacheInvalidationMessage.forClear(cacheName));
    }

    void sendToRemotes(CacheInvalidationMessage message) {
        // Even a one-way send can block while Ignite reconnects to a peer.
        runAsync(() -> {
            ClusterGroup remotes = sakaiIgnite.cluster().forRemotes();
            if (!remotes.nodes().isEmpty()) {
                sakaiIgnite.message(remotes).send(TOPIC, message);
            }
        });
    }

    void runAsync(Runnable invalidation) {
        if (sakaiIgnite == null) {
            return;
        }
        try {
            sakaiIgnite.scheduler().runLocal(() -> {
                try {
                    invalidation.run();
                } catch (RuntimeException e) {
                    log.warn("Failed to propagate cache invalidation", e);
                }
            });
        } catch (RuntimeException e) {
            log.warn("Could not schedule cache invalidation", e);
        }
    }
}
