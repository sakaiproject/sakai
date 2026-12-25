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

import org.springframework.cache.CacheManager;

/** Priority observers invalidate locally. Only the originating node notifies peers. */
public enum AuthorizationCacheInvalidator {
    LOCAL, PEERS;

    public void invalidateRealm(CacheManager manager, String realm) {
        invalidate(manager, AuthorizationInvalidationJob.forRealm(realm));
    }

    public void invalidateAll(CacheManager manager) {
        invalidate(manager, AuthorizationInvalidationJob.forAllRealms());
    }

    private void invalidate(CacheManager manager, AuthorizationInvalidationJob change) {
        if (manager instanceof SakaiCacheManager sakai) {
            if (this == LOCAL) {
                change.applyTo(sakai.getLocalCaches());
            } else {
                sakai.broadcastAuthorizationChange(change);
            }
        } else if (this == LOCAL) {
            // Plain Spring caches have no separate local eviction API.
            for (AuthorizationCache cache : AuthorizationCache.values()) {
                cache.get(manager).clear();
            }
        }
    }
}
