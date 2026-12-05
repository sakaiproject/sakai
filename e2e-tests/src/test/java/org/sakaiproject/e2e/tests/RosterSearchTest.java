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
package org.sakaiproject.e2e.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

class RosterSearchTest extends SakaiUiTestBase {

    @Test
    void instructorEntriesAreOnlyVisibleToSiteMembersWithoutRosterPermission() {
        sakai.login("instructor1");
        String siteUrl = sakai.createCourse("instructor1", List.of("sakai\\.site\\.roster2"));
        String instructorId = sakai.getUserId("instructor1");
        String rosterPath = "/direct/roster-membership/" + sakai.siteIdFromUrl(siteUrl);

        String visitor = "ta1";
        String visitorId = sakai.getUserId(visitor);
        sakai.login(visitor);
        assertFalse(getRosterData(rosterPath + "/get-search-index.json").contains(instructorId));
        assertFalse(getRosterData(rosterPath + "/get-membership.json").contains(instructorId));

        sakai.login("instructor1");
        APIResponse membership = page.request().post("/direct/membership/new", RequestOptions.create()
            .setForm(FormData.create().set("locationReference", "/site/" + sakai.siteIdFromUrl(siteUrl))
                .set("userId", visitorId).set("memberRole", "Student").set("active", "true")));
        assertTrue(membership.ok(), membership.text());
        sakai.login(visitor);
        assertTrue(getRosterData(rosterPath + "/get-search-index.json").contains(instructorId));
        assertTrue(getRosterData(rosterPath + "/get-membership.json").contains(instructorId));
    }

    @Test
    void studentCannotDistinguishHiddenAndMissingDirectoryEntries() {
        sakai.login("student0011");
        for (String path : List.of("/direct/user/admin.json", "/direct/user/missing-" + sakai.randomId() + ".json")) {
            APIResponse response = page.request().get(path);
            try {
                assertEquals(404, response.status());
            } finally {
                response.dispose();
            }
        }
    }

    private String getRosterData(String path) {
        APIResponse response = page.request().get(path);
        try {
            String body = response.text();
            assertTrue(response.ok(), body);
            return body;
        } finally {
            response.dispose();
        }
    }
}
