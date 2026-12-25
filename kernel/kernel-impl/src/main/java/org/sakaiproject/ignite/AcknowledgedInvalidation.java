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
import java.util.UUID;

import org.apache.ignite.Ignite;
import org.apache.ignite.lang.IgniteCallable;
import org.apache.ignite.resources.IgniteInstanceResource;

/** A peer acknowledges a change only after applying it to its local registry. */
final class AcknowledgedInvalidation implements IgniteCallable<UUID> {
    private static final long serialVersionUID = 1L;
    @IgniteInstanceResource
    private transient Ignite ignite;
    private final AuthorizationCacheInvalidator.Change change;

    AcknowledgedInvalidation(AuthorizationCacheInvalidator.Change change) {
        this.change = change;
    }

    @Override
    public UUID call() {
        Map<String, InvalidatingCaffeineCache> caches = ignite.cluster()
                .<String, Map<String, InvalidatingCaffeineCache>>nodeLocalMap().get(IgniteCacheInvalidator.REGISTRY);
        if (caches == null) {
            throw new IllegalStateException("Authorization cache registry unavailable on " + ignite.name());
        }
        AuthorizationCacheInvalidator.apply(change, caches);
        return ignite.cluster().localNode().id();
    }
}
