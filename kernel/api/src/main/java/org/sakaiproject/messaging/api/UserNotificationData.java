/**
 * Copyright (c) 2003-2019 The Apereo Foundation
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

import java.time.Duration;

import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import lombok.Data;

@AllArgsConstructor
@NoArgsConstructor
@Data
public class UserNotificationData {

    public static final String BROADCAST = "BROADCAST";

    private String from;
    private String to;
    private String siteId;
    private String title;
    private String url;
    private String commonToolId;
    private String event;
    /** Entity reference used for persistence and unread-deduplication; not the portal URL. */
    private String ref;
    private boolean broadcast;
    private Duration ttl;
    // When true, nothing is added if the recipient has not yet viewed a notification for the same event and ref
    private boolean skipIfUnread;

    public UserNotificationData(String from, String to, String siteId, String title, String url,
            String commonToolId, boolean broadcast, Duration ttl) {
        this(from, to, siteId, title, url, commonToolId, null, null, broadcast, ttl, false);
    }
}
