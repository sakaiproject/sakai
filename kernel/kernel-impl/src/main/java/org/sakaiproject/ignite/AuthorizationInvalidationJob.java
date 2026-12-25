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
import java.util.Objects;
import java.util.UUID;

import org.apache.ignite.Ignite;
import org.apache.ignite.lang.IgniteCallable;
import org.apache.ignite.resources.IgniteInstanceResource;

/** A peer acknowledges a change only after applying it to its local registry. */
final class AuthorizationInvalidationJob implements IgniteCallable<UUID> {
    private static final long serialVersionUID = 1L;

    private enum Operation { REALM, ALL_REALMS, CACHE }

    @IgniteInstanceResource
    private transient Ignite ignite;

    private final Operation operation;
    private final String realm;
    private final CacheInvalidationMessage message;

    private AuthorizationInvalidationJob(Operation operation, String realm, CacheInvalidationMessage message) {
        this.operation = operation;
        this.realm = realm;
        this.message = message;
    }

    static AuthorizationInvalidationJob forRealm(String realm) {
        return new AuthorizationInvalidationJob(Operation.REALM, Objects.requireNonNull(realm), null);
    }

    static AuthorizationInvalidationJob forAllRealms() {
        return new AuthorizationInvalidationJob(Operation.ALL_REALMS, null, null);
    }

    static AuthorizationInvalidationJob forCache(CacheInvalidationMessage message) {
        return new AuthorizationInvalidationJob(Operation.CACHE, null, Objects.requireNonNull(message));
    }

    void applyTo(Map<String, InvalidatingCaffeineCache> caches) {
        switch (operation) {
            case REALM -> AuthorizationCache.clearRealm(caches, realm);
            case ALL_REALMS -> AuthorizationCache.clearAll(caches);
            case CACHE -> message.applyTo(caches);
        }
    }

    @Override
    public UUID call() {
        Map<String, InvalidatingCaffeineCache> caches = ignite.cluster()
                .<String, Map<String, InvalidatingCaffeineCache>>nodeLocalMap().get(IgniteCacheInvalidator.REGISTRY);
        if (caches == null) {
            throw new IllegalStateException("Authorization cache registry unavailable on " + ignite.name());
        }
        applyTo(caches);
        return ignite.cluster().localNode().id();
    }
}
