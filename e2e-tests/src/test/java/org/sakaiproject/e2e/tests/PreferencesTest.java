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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.RequestOptions;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;

class PreferencesTest extends SakaiUiTestBase {

    @Test
    void hidingAPinnedSiteUpdatesTheDashboardImmediately() {
        try (TestUser user = sakai.createUser("hide-site")) {
            sakai.login("instructor1");
            String course = sakai.createCourse("instructor1", List.of("sakai.announcements"));
            String siteId = sakai.siteIdFromUrl(course);
            sakai.addMember(course, user.username(), "Student");
            sakai.login(user.username());
            String dashboard = "/api/users/" + page.evaluate("portal.user.id") + "/dashboard";
            assertTrue(isPinned(siteId));
            assertTrue(page.request().put(dashboard + "/filters/announcements", RequestOptions.create()
                    .setData(Map.of("siteId", siteId, "sort", "latest_first"))).ok());

            sakai.gotoPath("/portal/site/~" + user.username());
            sakai.toolClick("Preferences");
            page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Sites").setExact(true)).click();
            page.locator(".site-entry.favorite-site .site-hidden").check();
            page.onceDialog(dialog -> dialog.accept());
            page.locator("[id='hidden_sites_form:submit']").click();
            assertThat(page.locator("#hidden_sites_form .sak-banner-success")).isVisible();

            assertFalse(isPinned(siteId));
            JsonObject announcements = getJson(dashboard).getAsJsonObject("widgetFilters").getAsJsonObject("announcements");
            assertFalse(announcements.has("siteId"));
            assertEquals("latest_first", announcements.get("sort").getAsString());
        }
    }

    private boolean isPinned(String siteId) {
        return getJson("/api/users/current/sites?pinned=true").getAsJsonArray("sites").asList().stream()
                .anyMatch(site -> siteId.equals(site.getAsJsonObject().get("siteId").getAsString()));
    }

    private JsonObject getJson(String url) {
        APIResponse response = page.request().get(url);
        try {
            assertTrue(response.ok(), url + " returned HTTP " + response.status());
            return JsonParser.parseString(response.text()).getAsJsonObject();
        } finally {
            response.dispose();
        }
    }

    @Test
    void userCanSaveATimeZoneAndReadItInANewSession() {
        try (TestUser user = sakai.createUser("timezone")) {
            String username = user.username();
            String selected = "Europe/Paris";
            sakai.login(username);
            sakai.setUserTimeZone(username, selected);
            openUserTimeZone(username);
            assertThat(page.locator("[id='timezone_form'] select")).hasValue(selected);
        }
    }

    private void openUserTimeZone(String username) {
        sakai.login(username);
        sakai.gotoPath("/portal/site/~" + username);
        sakai.toolClick("Preferences");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Time Zone").setExact(true)).click();
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);
        assertThat(page.locator("[id='timezone_form']")).isVisible();
    }

    @Test
    void administratorCanReviewAndResubmitAConflictingEdit() throws Exception {
        sakai.login("instructor1");
        String siteUrl = sakai.createProject("instructor1", List.of("sakai.admin.prefs"));
        sakai.login("admin");
        page.navigate(siteUrl);
        sakai.toolClick("Administrator Preferences");
        String toolUrl = page.url();
        String editedName = "e2e-edited-" + UUID.randomUUID();
        String concurrentName = "e2e-concurrent-" + UUID.randomUUID();
        try (AutoCloseable cleanup = () -> {
            page.navigate(toolUrl);
            if (page.locator("[id='prefs_form']").isVisible()) {
                page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Cancel").setExact(true)).click();
            }
            openAdminPreferences();
            for (String name : List.of(editedName, concurrentName)) {
                Locator input = valueInput(name);
                if (input.count() > 0) {
                    input.fill("");
                }
            }
            save();
        }) {
            setPreference(editedName, "original");
            openAdminPreferences();
            valueInput(editedName).fill("pending");

            // This public action commits a separate edit after the form's document was read.
            setPreference(concurrentName, "concurrent");
            save();
            assertThat(page.locator("[id='prefs_form']")).isVisible();
            assertThat(page.getByText("Preferences changed in another session. Review your changes and save again.",
                    new Page.GetByTextOptions().setExact(true))).isVisible();
            assertThat(valueInput(editedName)).hasValue("pending");

            save();
            assertThat(page.locator("[id='options_form']")).isVisible();
            openAdminPreferences();
            assertThat(valueInput(editedName)).hasValue("pending");
            assertThat(valueInput(concurrentName)).hasValue("concurrent");
        }
    }

    private void openAdminPreferences() {
        page.locator("[id='options_form'] input[type='text']").fill("admin");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Edit").setExact(true)).click();
        assertThat(page.locator("[id='prefs_form']")).isVisible();
    }

    private Locator valueInput(String propertyName) {
        return page.locator("[id='prefs_form'] tr").filter(new Locator.FilterOptions()
                .setHas(page.locator("input[value='" + propertyName + "']"))).locator("input[type='text']").nth(2);
    }

    private void save() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save").setExact(true)).click();
    }

    private void setPreference(String name, String value) {
        APIResponse response = page.request().post("/direct/userPrefs/admin/saveDivState",
                RequestOptions.create().setQueryParam("key", name).setQueryParam("state", value));
        try {
            assertTrue(response.ok(), "Could not save the concurrent preference: HTTP " + response.status());
        } finally {
            response.dispose();
        }
    }
}
