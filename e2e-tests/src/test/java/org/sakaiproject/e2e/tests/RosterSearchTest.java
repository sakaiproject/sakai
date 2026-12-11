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

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.RequestOptions;
import com.microsoft.playwright.options.SelectOption;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

class RosterSearchTest extends SakaiUiTestBase {

    @Test
    void instructorEntriesAreOnlyVisibleToSiteMembersWithoutRosterPermission() {
        sakai.login("instructor1");
        String siteUrl = sakai.createFreshCourse("instructor1", List.of("sakai\\.site\\.roster2"));
        String instructorId = sakai.getUserId("instructor1");
        String rosterPath = "/direct/roster-membership/" + sakai.siteIdFromUrl(siteUrl);

        try (TestUser student = sakai.createUser("roster-visitor")) {
            sakai.login(student.username());
            assertFalse(getRosterData(rosterPath + "/get-search-index.json").contains(instructorId));
            assertFalse(getRosterData(rosterPath + "/get-membership.json").contains(instructorId));

            sakai.addMember(siteUrl, student.username(), "Student");
            sakai.login(student.username());
            assertTrue(getRosterData(rosterPath + "/get-search-index.json").contains(instructorId));
            assertTrue(getRosterData(rosterPath + "/get-membership.json").contains(instructorId));
        }
    }

    @Test
    void cardsShowNicknameAfterProfileSave() {
        sakai.login("instructor1");
        String siteUrl = sakai.createFreshCourse("instructor1", List.of("sakai.site.roster2"));

        try (TestUser student = sakai.createUser("roster-nickname")) {
            sakai.addMember(siteUrl, student.username(), "Student");
            String userId = sakai.getUserId(student.username());
            sakai.gotoPath(siteUrl);
            sakai.toolClick("Roster");
            Locator cards = page.getByLabel("Cards", new Page.GetByLabelOptions().setExact(true));
            cards.check();
            Locator search = page.locator("#roster-search-field");
            search.fill(student.username());
            search.press("Enter");
            Locator nickname = page.locator(".roster-member-card")
                    .filter(new Locator.FilterOptions().setHas(page.locator("sakai-user-photo[user-id='" + userId + "']")))
                    .locator(".nickname");
            assertThat(nickname).hasText("-");

            sakai.login(student.username());
            APIResponse saved = page.request().patch("/api/users/" + userId + "/profile", RequestOptions.create()
                    .setHeader("Content-Type", "application/json-patch+json")
                    .setData("[{\"op\":\"replace\",\"path\":\"/nickname\",\"value\":\"New & Nickname\"}]"));
            assertTrue(saved.ok(), "Profile save HTTP " + saved.status());
            assertTrue(saved.text().contains("New & Nickname"));
            saved.dispose();

            sakai.login("instructor1");
            String studentsUrl = "/direct/roster-membership/" + sakai.siteIdFromUrl(siteUrl) + "/get-membership.json?all=true&roleId=Student";
            String students = getRosterData(studentsUrl);
            sakai.gotoPath(siteUrl);
            sakai.toolClick("Roster");
            cards.check();
            search.fill(student.username());
            search.press("Enter");
            assertThat(nickname).hasText("\"New & Nickname\"");
            assertTrue(students.contains("New & Nickname"), "Role-filtered roster kept the old nickname");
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

    @Test
    void clearingTheSearchRestoresResultsWithinTheSelectedGroupAndRole() {
        sakai.login("instructor1");
        String siteUrl = sakai.createCourse("instructor1", List.of("sakai\\.site\\.roster2"));
        String group = "Roster search " + sakai.randomId();
        String groupId = sakai.addGroup(siteUrl, group, "student0011", "student0012");

        sakai.gotoPath(siteUrl);
        sakai.toolClick("Roster");
        Locator groups = page.locator("#roster-groups-selector");
        Locator roles = page.locator("#roster-roles-selector");
        Locator members = page.locator("#roster-members .roster-entry");
        Locator search = page.locator("#roster-search-field");

        groups.selectOption(new SelectOption().setLabel(group));
        assertThat(members).hasCount(2);
        roles.selectOption("Student");
        assertThat(members).hasCount(2);

        search.fill("student0011");
        search.press("Enter");
        assertThat(members).hasCount(1);

        // deleting the text, as the native clear button does, restores the group's students
        search.fill("");
        assertThat(members).hasCount(2);
        assertThat(groups).hasValue(groupId);
        assertThat(roles).hasValue("Student");

        search.fill("student0011");
        search.press("Enter");
        assertThat(members).hasCount(1);

        // Enter on an empty field restores them too; the value is emptied without an input event so only Enter can act
        search.evaluate("field => field.value = ''");
        search.press("Enter");
        assertThat(members).hasCount(2);
        assertThat(groups).hasValue(groupId);
        assertThat(roles).hasValue("Student");
    }
}
