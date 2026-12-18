/**
 * Copyright (c) 2026 The Apereo Foundation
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
package org.sakaiproject.messaging.api;

import java.util.List;

/**
 * Provides active notifications for items available in a site when a user joins late.
 */
public interface LateJoinNotificationProvider {

    /**
     * Returns open item notifications to create for the given user in the specified site.
     * Each {@link UserNotificationData} should set {@code ref} to the entity reference used by
     * the tool's normal notification handler (not the portal URL).
     */
    List<UserNotificationData> getOpenItemNotificationsForUser(String siteId, String userId);
}
