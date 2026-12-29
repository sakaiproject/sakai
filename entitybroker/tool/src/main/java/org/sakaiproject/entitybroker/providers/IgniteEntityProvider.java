/*
 * Copyright (c) 2003-2021 The Apereo Foundation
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
package org.sakaiproject.entitybroker.providers;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.apache.ignite.IgniteCache;
import org.apache.ignite.IgniteCluster;
import org.apache.ignite.IgniteException;
import org.apache.ignite.IgniteSpringBean;
import org.apache.ignite.cache.CachePeekMode;
import org.sakaiproject.entitybroker.DeveloperHelperService;
import org.sakaiproject.entitybroker.EntityReference;
import org.sakaiproject.entitybroker.EntityView;
import org.sakaiproject.entitybroker.entityprovider.annotations.EntityCustomAction;
import org.sakaiproject.entitybroker.entityprovider.capabilities.ActionsExecutable;
import org.sakaiproject.entitybroker.entityprovider.capabilities.OutputFormattable;
import org.sakaiproject.entitybroker.entityprovider.extension.ActionReturn;
import org.sakaiproject.entitybroker.entityprovider.extension.EntityData;
import org.sakaiproject.entitybroker.entityprovider.extension.Formats;
import org.sakaiproject.entitybroker.exception.FormatUnsupportedException;
import org.sakaiproject.entitybroker.util.AbstractEntityProvider;
import org.sakaiproject.ignite.api.CacheAdminService;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Ignite provider that exposes information from ignite.
 *
 * see https://ignite.apache.org/docs/latest/monitoring-metrics/intro
 */

@Slf4j
public class IgniteEntityProvider extends AbstractEntityProvider implements ActionsExecutable, OutputFormattable {

    public static final String PREFIX = "ignite";

    @Setter private IgniteSpringBean ignite;
    @Setter private DeveloperHelperService developerHelperService;
    @Setter private CacheAdminService cacheAdminService;

    @Override
    public String getEntityPrefix() {
        return PREFIX;
    }

    @Override
    public String[] getHandledOutputFormats() {
        return new String[] { Formats.XML, Formats.JSON, Formats.HTML };
    }

    //Checks if the current user is an admin and throws a SecurityException if they are not
    private void requiresAdmin() throws SecurityException {
        String currentUserRef = developerHelperService.getCurrentUserReference();
        if (!developerHelperService.isUserAdmin(currentUserRef)) {
            throw new SecurityException("User [" + currentUserRef + "] doesn't have the authority to perform this action");
        }
    }
    
    @EntityCustomAction(viewKey=EntityView.VIEW_LIST)
    public ActionReturn clusterInfo(EntityView view) {
        requiresAdmin();
        Map<String, Object> data = new HashMap<>();
        IgniteCluster cluster = ignite.cluster();
        data.put("IgniteInstanceName", ignite.name());
        data.put("IgniteClusterId", cluster.id().toString());
        data.put("IgniteClusterState", cluster.state().toString());
        data.put("IgniteClusterTopologyVersion", Long.toString(cluster.topologyVersion()));
        data.put("IgniteCoordinatorNode", cluster.forOldest().node().id().toString());
        List<String> nodeIds = cluster.nodes().stream()
                .map(n -> "id=" + n.id().toString() + ", consistentId=" + n.consistentId() + ", version=" + n.version())
                .collect(Collectors.toList());

        Integer configuredNodeSize = (Integer) ignite.getConfiguration().getUserAttributes().get("DiscoveryAddressesSize");
        data.put("IgniteCurrentNodeSize", String.valueOf(nodeIds.size()));
        data.put("IgniteConfiguredNodeSize", String.valueOf(configuredNodeSize));
        if (nodeIds.size() == configuredNodeSize) {
            data.put("IgniteNodeStatus", "CONNECTED");
        } else {
            data.put("IgniteNodeStatus", "SEGMENTED");
        }
        data.put("IgniteClusterNodeList", nodeIds);

        return new ActionReturn(data);
    }

    @EntityCustomAction(viewKey=EntityView.VIEW_LIST)
    public ActionReturn cacheNames(EntityView view) {
        requiresAdmin();
        Set<String> names = new TreeSet<>(ignite.cacheNames());
        try {
            names.addAll(cacheAdminService.getLocalCacheSizes().keySet());
            return new ActionReturn(names);
        } catch (IgniteException | IllegalStateException e) {
            log.warn("Local cache inventory unavailable", e);
            ActionReturn result = new ActionReturn(names, Map.of("X-Sakai-Cache-Inventory", "ignite-only"));
            result.getEntityData().setDisplayTitle("Only Ignite caches are shown. Local cache inventory is unavailable.");
            return result;
        }
    }

    @EntityCustomAction
    public ActionReturn cacheMetrics(EntityView view) {
        requiresAdmin();
        String cacheName = view.getEntityReference().getId();
        if (ignite.cacheNames().contains(cacheName)) {
            return new ActionReturn(ignite.cache(cacheName).metrics(), Map.of("X-Sakai-Cache-Provider", "Ignite"));
        }
        Long entries = cacheAdminService.getLocalCacheSizes().get(cacheName);
        if (entries != null) {
            return new ActionReturn(Map.of("provider", "Caffeine", "estimatedClusterEntries", entries));
        } else {
            return new ActionReturn(
                    (Object) ("The cache [" + cacheName + "] does not exist please supply a valid cache name"));
        }
    }

    @EntityCustomAction
    public ActionReturn clearCache(EntityView view) {
        requiresAdmin();
        String cacheName = view.getEntityReference().getId();
        boolean shared = ignite.cacheNames().contains(cacheName);
        long cacheSize = 0;
        if (shared) {
            IgniteCache cache = ignite.cache(cacheName);
            cacheSize = cache.sizeLong(CachePeekMode.ALL);
            cache.clear();
            log.info("Cleared cache [{}:{}] by user {}", cacheName, cacheSize, developerHelperService.getCurrentUserId());
        }

        // A local cache can share the same name as an Ignite cache.
        boolean local;
        try {
            local = cacheAdminService.clearLocalCache(cacheName);
        } catch (IgniteException | IllegalStateException e) {
            log.warn("Could not confirm local reset for cache [{}]", cacheName, e);
            String message = shared ? "Cleared Ignite cache [" + cacheName + "]. " : "";
            return resetUnavailable(message + "Local cache reset could not be confirmed for [" + cacheName + "].");
        }
        if (shared) {
            return new ActionReturn((Object) ("Cleared cache [" + cacheName + ":" + cacheSize + "] at " + LocalDateTime.now()));
        }
        if (!local) {
            return new ActionReturn((Object) ("The cache [" + cacheName + "] does not exist please supply a valid cache name"));
        }
        log.info("Cleared local cache [{}] across nodes by user {}", cacheName, developerHelperService.getCurrentUserId());
        return new ActionReturn((Object) ("Cleared cache [" + cacheName + "] at " + LocalDateTime.now()));
    }

    private ActionReturn resetUnavailable(String message) {
        ActionReturn result = new ActionReturn("UTF-8", "text/plain", message);
        result.setResponseCode(503);
        return result;
    }

    @EntityCustomAction(viewKey=EntityView.VIEW_LIST)
    public ActionReturn clearAllCaches(EntityView view) {
        requiresAdmin();
        try {
            cacheAdminService.clearAllCaches();
        } catch (CacheAdminService.LocalResetException e) {
            log.warn("Unable to confirm local resets for user {}", developerHelperService.getCurrentUserId(), e);
            return resetUnavailable(e.getMessage());
        }
        log.info("Cleared all caches by user {}", developerHelperService.getCurrentUserId());
        return new ActionReturn((Object) ("Cleared all caches at " + LocalDateTime.now()));
    }

    @EntityCustomAction(viewKey=EntityView.VIEW_LIST)
    public ActionReturn status(EntityView view) {
        requiresAdmin();
        return new ActionReturn((Object) cacheAdminService.getStatus());
    }

    @EntityCustomAction(viewKey= EntityView.VIEW_LIST)
    public ActionReturn localNodeMetrics(EntityView view) {
        requiresAdmin();
        return new ActionReturn(ignite.cluster().localNode().metrics());
    }

    @EntityCustomAction(viewKey= EntityView.VIEW_LIST)
    public ActionReturn transactionMetrics(EntityView view) {
        requiresAdmin();
        return new ActionReturn(ignite.transactions().metrics());
    }

    @Override
    public void formatOutput(EntityReference ref, String format, List<EntityData> entities, Map<String, Object> params, OutputStream output) {
        if (Formats.HTML.equals(format) && "cacheNames".equals(ref.getId())) {
            StringBuilder out = new StringBuilder();
            entities.forEach(e -> outputEntityCacheNames(out, e));
            try {
                output.write(out.toString().getBytes(StandardCharsets.UTF_8));
            } catch (IOException ioe) {
                log.warn("While writing entity data to OutputStream, {}", ioe.toString());
            }
            return;
        }
        throw new FormatUnsupportedException("Use internal formatter", ref.getReference(), format);
    }

    private void outputEntityCacheNames(StringBuilder out, EntityData entityData) {
        boolean canClearCache = developerHelperService.isUserAdmin(developerHelperService.getCurrentUserReference());

        if (entityData.getDisplayTitle() != null) {
            out.append("<div style=\"font-weight:bold;\">")
                    .append(entityData.getDisplayTitle())
                    .append("</div>");
        }

        out.append("<table border=\"1\">")
                .append("<tbody><tr>");

        if (entityData.getData() instanceof Collection) {
            Collection<String> data = (Collection<String>) entityData.getData();

            out.append("<td width=\"3%\">data type=collection size=")
                    .append(data.size())
                    .append("</td><td>")
                    .append("<table border=\"1\">")
                    .append("<tbody>");

            data.forEach(n -> {
                // create link to view cache metrics
                out.append("<tr><td><a href=/direct/")
                        .append(PREFIX)
                        .append("/")
                        .append(n)
                        .append("/cacheMetrics>")
                        .append(n)
                        .append("</a>");
                if (canClearCache) {
                    // create link for clearing cache
                    out.append("</td><td><a href=/direct/")
                            .append(PREFIX)
                            .append("/")
                            .append(n)
                            .append("/clearCache>clear</a></td></tr>");
                }
            });

            out.append("</tbody>")
                .append("</table></td>");
        }

        out.append("</tr>")
                .append("</tbody>")
                .append("</table>");
    }
}
