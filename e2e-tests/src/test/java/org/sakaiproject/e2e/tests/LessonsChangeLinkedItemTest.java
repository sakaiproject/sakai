/*
 * Copyright (c) 2026 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://opensource.org/licenses/ecl2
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

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

class LessonsChangeLinkedItemTest extends SakaiUiTestBase {

    @Test
    void changingLinkedAssignmentReturnsToEditItemWithUnsavedEdits() {
        String suffix = sakai.randomId();
        String original = "SAK-49295 original " + suffix;
        String replacement = "SAK-49295 replacement " + suffix;
        String description = "Unsaved description " + suffix;

        Locator dialog = openEditItem(original, replacement);
        dialog.locator("#description").fill(description);
        dialog.locator("[data-bs-target='#prereqstuffbody']").click();
        awaitVisible(dialog.locator("#item-required")).check();
        awaitVisible(dialog.locator("#item-required2")).check();
        dialog.locator("#assignment-points").fill("1");
        dialog.locator("#change-assignment").click();
        pickAssignment(replacement);

        awaitVisible(dialog);
        assertThat(dialog.locator("#name")).hasValue(replacement);
        assertThat(dialog.locator("#description")).hasValue(description);
        assertThat(dialog.locator("#item-required")).isChecked();
        dialog.locator("[data-bs-target='#prereqstuffbody']").click();
        awaitVisible(dialog.locator("#item-required"));
        assertThat(dialog.locator("#require-label2")).isVisible();
        assertThat(dialog.locator("#item-required2")).isVisible();
        assertThat(dialog.locator("#item-required2")).isChecked();
        assertThat(dialog.locator("#item-required2")).isEnabled();
        assertThat(dialog.locator("#assignment-points")).isEnabled();
        assertThat(dialog.locator("#assignment-points")).hasValue("1");

        dialog.locator("#edit-item").click();
        assertThat(page.locator(".rowdescription").filter(new Locator.FilterOptions().setHasText(description)))
            .hasCount(1);

        page.reload();
        awaitVisible(page.locator("div.item").filter(new Locator.FilterOptions().setHasText(replacement)));
        assertThat(dialog).isHidden();
    }

    @Test
    void cancellingThePickerReturnsToEditItemWithUnsavedEdits() {
        String suffix = sakai.randomId();
        String original = "SAK-49295 kept " + suffix;
        String renamed = "SAK-49295 renamed " + suffix;
        String description = "Unsaved description " + suffix;

        Locator dialog = openEditItem(original, "SAK-49295 unused " + suffix);
        dialog.locator("#name").fill(renamed);
        dialog.locator("#description").fill(description);
        dialog.locator("#change-assignment").click();
        awaitVisible(page.locator(".hierFlexList").filter(new Locator.FilterOptions().setHasText(original)));
        page.locator("input[type=submit]:not(.bold)").click();

        awaitVisible(dialog);
        assertThat(dialog.locator("#name")).hasValue(renamed);
        assertThat(dialog.locator("#description")).hasValue(description);

        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel").setExact(true)).click();
        assertThat(dialog).isHidden();
        assertThat(page.locator("div.item").filter(new Locator.FilterOptions().setHasText(original))).hasCount(1);
        assertThat(page.locator(".rowdescription").filter(new Locator.FilterOptions().setHasText(description)))
            .hasCount(0);
    }

    @Test
    void changingUrlReturnsToEditItemWithUnsavedEdits() {
        String suffix = sakai.randomId();
        String name = "SAK-53273 link " + suffix;
        String replacementUrl = "https://www.sakailms.org/?replaced=" + suffix;
        String description = "Unsaved description " + suffix;

        Locator dialog = openEditResourceItem(name);
        dialog.locator("#description").fill(description);
        dialog.locator("#change-resource").click();
        addUrl(replacementUrl);

        awaitVisible(dialog);
        assertThat(dialog.locator("#name")).hasValue(name);
        assertThat(dialog.locator("#description")).hasValue(description);

        dialog.locator("#edit-item").click();
        Locator item = page.locator("div.item").filter(new Locator.FilterOptions().setHasText(name));
        assertThat(item.locator(".rowdescription")).hasText(description);
        assertEquals(replacementUrl, linkTarget(item.locator("a.itemlink").getAttribute("href")));
    }

    @Test
    void cancellingChangeUrlReturnsToEditItemWithUnsavedEdits() {
        String suffix = sakai.randomId();
        String name = "SAK-53273 kept " + suffix;
        String renamed = "SAK-53273 renamed " + suffix;
        String description = "Unsaved description " + suffix;

        Locator dialog = openEditResourceItem(name);
        dialog.locator("#name").fill(renamed);
        dialog.locator("#description").fill(description);
        dialog.locator("#change-resource").click();
        Locator mmDialog = awaitVisible(page.locator("#add-multimedia-dialog"));
        mmDialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel").setExact(true)).click();

        awaitVisible(dialog);
        assertThat(mmDialog).isHidden();
        assertThat(dialog.locator("#name")).hasValue(renamed);
        assertThat(dialog.locator("#description")).hasValue(description);
    }

    /** Adds a URL item to Lessons and opens its Edit Item dialog. */
    private Locator openEditResourceItem(String name) {
        sakai.login("instructor1");
        String courseUrl = sakai.createFreshCourse("instructor1", List.of("sakai\\.lessonbuildertool"));
        page.navigate(courseUrl);
        sakai.toolClick("Lessons");

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add Content").setExact(true)).click();
        awaitVisible(page.locator("a.add-resource:visible")).first().click();
        awaitVisible(page.locator("#mm-name")).fill(name);
        addUrl("https://www.sakailms.org/?original=" + name.hashCode());

        Locator item = awaitVisible(page.locator("div.item").filter(new Locator.FilterOptions().setHasText(name)));
        item.hover();
        item.locator(".edit-link").click(new Locator.ClickOptions().setForce(true));
        return awaitVisible(page.locator("#edit-item-dialog"));
    }

    /** Follows the Lessons access redirects of a link up to the external URL it opens. */
    private String linkTarget(String href) {
        String url = page.url().replaceAll("^(https?://[^/]+).*", "$1") + href;
        for (int hop = 0; hop < 5 && url.contains("/access/"); hop++) {
            APIResponse response = page.request().get(url, RequestOptions.create().setMaxRedirects(0));
            try {
                String location = response.headers().getOrDefault("location", url);
                url = location.startsWith("/") ? url.replaceAll("^(https?://[^/]+).*", "$1") + location : location;
            } finally {
                response.dispose();
            }
        }
        return url;
    }

    private void addUrl(String url) {
        Locator mmDialog = awaitVisible(page.locator("#add-multimedia-dialog"));
        mmDialog.locator("#new-url-section-collapse").click();
        awaitVisible(mmDialog.locator("#mm-url")).fill(url);
        mmDialog.locator("#mm-add-item").click();
    }

    /** Creates two assignments, links the first one from Lessons and opens its Edit Item dialog. */
    private Locator openEditItem(String linked, String other) {
        sakai.login("instructor1");
        String courseUrl = sakai.createFreshCourse("instructor1", List.of(
            "sakai\\.assignment\\.grades", "sakai\\.lessonbuildertool"));
        sakai.createAssignment(courseUrl, linked);
        sakai.createAssignment(courseUrl, other);
        page.navigate(courseUrl);
        sakai.toolClick("Lessons");

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add Content").setExact(true)).click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Link to an Assignment").setExact(true)).click();
        pickAssignment(linked);

        Locator item = awaitVisible(page.locator("div.item").filter(new Locator.FilterOptions().setHasText(linked)));
        item.hover();
        item.locator(".edit-link").click(new Locator.ClickOptions().setForce(true));
        return awaitVisible(page.locator("#edit-item-dialog"));
    }

    private void pickAssignment(String title) {
        Locator row = awaitVisible(page.locator(".hierFlexList")
            .filter(new Locator.FilterOptions().setHasText(title)));
        row.locator("input[type=radio]").check();
        page.locator("input[type=submit].bold").click();
    }

    private Locator awaitVisible(Locator locator) {
        locator.first().waitFor(new Locator.WaitForOptions()
            .setState(WaitForSelectorState.VISIBLE).setTimeout(30_000));
        return locator;
    }
}
