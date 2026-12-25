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
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.apache.ignite.Ignite;
import org.apache.ignite.IgniteException;
import org.apache.ignite.cluster.ClusterGroup;
import org.apache.ignite.cluster.ClusterNode;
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
                handleRemoteInvalidation(message);
            } else {
                log.warn("Ignoring unexpected cache invalidation payload of type {}",
                        payload != null ? payload.getClass().getName() : "null");
            }
            return true;
        };
        sakaiIgnite.message().localListen(TOPIC, messageListener);

        reconnectListener = (Event event) -> {
            boolean reconnect = event.type() == EventType.EVT_CLIENT_NODE_RECONNECTED;
            registeredCaches.forEach((name, cache) -> {
                if (reconnect || AuthorizationInvalidation.NAMES.contains(name)) {
                    cache.evictAllLocal();
                }
            });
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

    public void register(String cacheName, InvalidatingCaffeineCache cache) {
        registeredCaches.put(cacheName, cache);
    }

    public void invalidateKey(String cacheName, Object key) {
        if (sakaiIgnite == null || key == null) {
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
        if (sakaiIgnite == null) {
            return;
        }
        sendToRemotes(CacheInvalidationMessage.forClear(cacheName));
    }

    void acknowledge(AuthorizationInvalidation change) {
        if (sakaiIgnite == null) {
            throw new IllegalStateException("Ignite is unavailable for authorization invalidation");
        }
        ClusterGroup remotes = sakaiIgnite.cluster().forRemotes();
        Set<UUID> expected = new HashSet<>();
        for (ClusterNode node : remotes.nodes()) {
            expected.add(node.id());
        }
        if (expected.isEmpty()) {
            return;
        }
        try {
            Collection<UUID> confirmed = sakaiIgnite.compute(remotes.forNodeIds(expected))
                    .withNoFailover().broadcast(change);
            expected.removeAll(confirmed);
            if (!expected.isEmpty()) {
                throw new IgniteException("Missing authorization invalidation acknowledgements from " + expected);
            }
        } catch (RuntimeException e) {
            log.error("Authorization invalidation unconfirmed for nodes {}", expected, e);
            throw e;
        }
    }

    private void sendToRemotes(CacheInvalidationMessage message) {
        if (AuthorizationInvalidation.NAMES.contains(message.getCacheName())) {
            acknowledge(new AuthorizationInvalidation(message));
            return;
        }
        try {
            ClusterGroup remotes = sakaiIgnite.cluster().forRemotes();
            if (remotes.nodes().isEmpty()) {
                return;
            }
            sakaiIgnite.message(remotes).send(TOPIC, message);
        } catch (IllegalStateException | IgniteException e) {
            log.warn("Failed to broadcast cache invalidation for cache {} (clearAll={})",
                    message.getCacheName(), message.isClearAll(), e);
        }
    }

    private void handleRemoteInvalidation(CacheInvalidationMessage message) {
        InvalidatingCaffeineCache cache = registeredCaches.get(message.getCacheName());
        if (cache == null) {
            return;
        }
        if (message.isClearAll()) {
            cache.evictAllLocal();
        } else {
            cache.evictLocal(message.getKey());
        }
    }
}
