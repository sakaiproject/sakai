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

import com.google.gson.JsonParser;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import com.microsoft.playwright.options.SelectOption;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Roster regression script, "Roster Tab-Instructor" sheet: the Overview with its photo sources and layouts, the
 * Role, Group and Search filters, printing and exporting. The site has its own students and teaching assistant, so
 * the counts are exact; the site creator (admin) is a second instructor.
 */
class RosterOverviewTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    /** A 64 by 64 red square. */
    private static final String PNG = "iVBORw0KGgoAAAANSUhEUgAAAEAAAABACAIAAAAlC+aJAAAAeUlEQVR4nO3PQQkAMAzAwCqpfymTNRF7HINABFzm7H7dcEEDWtCAFjSgBQ1oQQNa0IAWNKAFDWhBA1rQgBY0oAUNaEEDWtCAFjSgBQ1oQQNa0IAWNKAFDWhBA1rQgBY0oAUNaEEDWtCAFjSgBQ1oQQNa0IAWNKAFj13Kp0DxHeM4GQAAAABJRU5ErkJggg==";

    private final List<TestUser> users = new ArrayList<>();
    private String siteUrl;
    private String group1;
    private String group2;
    private TestUser ada;
    private TestUser bob;
    private TestUser cy;
    private TestUser tom;
    private String adaId;
    private String bobId;
    private static final List<String> CANDIDATE_DETAILS = List.of("Student Number", "Special Needs", "Notes");

    private boolean viewEmail;
    private boolean viewCandidateDetails;
    private boolean showVisits;
    private boolean pictureUploaded;

    @BeforeEach
    void createSite() {
        ada = user("roster-ada", "Ada");
        bob = user("roster-bob", "Bob");
        cy = user("roster-cy", "Cy");
        tom = user("roster-tom", "Tom");
        adaId = sakai.getUserId(ada.username());
        bobId = sakai.getUserId(bob.username());

        // Ada fills in a nickname, Bob uploads a profile picture
        sakai.login(ada.username());
        APIResponse saved = page.request().patch("/api/users/" + adaId + "/profile", RequestOptions.create()
            .setHeader("Content-Type", "application/json-patch+json")
            .setData("[{\"op\":\"replace\",\"path\":\"/nickname\",\"value\":\"Countess\"}]"));
        assertTrue(saved.ok(), "Profile save HTTP " + saved.status() + " " + saved.text());
        saved.dispose();
        sakai.login(bob.username());
        APIResponse uploaded = page.request().post("/api/users/" + bobId + "/profile/image",
            RequestOptions.create().setForm(FormData.create().set("base64", PNG)));
        assertEquals("SUCCESS", JsonParser.parseString(uploaded.text()).getAsJsonObject().get("status").getAsString(),
            uploaded.text());
        uploaded.dispose();
        APIResponse details = page.request().get("/api/users/" + bobId + "/profile/image/details");
        pictureUploaded = !JsonParser.parseString(details.text()).getAsJsonObject().get("isDefault").getAsBoolean();
        details.dispose();

        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createEmptyCourse(INSTRUCTOR, "sakai.site.roster2");
        sakai.addMember(siteUrl, ada.username(), "Student");
        sakai.addMember(siteUrl, bob.username(), "Student");
        sakai.addMember(siteUrl, cy.username(), "Student");
        sakai.addMember(siteUrl, tom.username(), "Teaching Assistant");
        String id = sakai.randomId();
        group1 = "Group 1 " + id;
        group2 = "Group 2 " + id;
        sakai.addGroup(siteUrl, group1, tom.username(), ada.username());
        sakai.addGroup(siteUrl, group2, bob.username(), cy.username());
    }

    @AfterEach
    void deleteUsers() {
        for (TestUser user : users) {
            user.close();
        }
    }

    /** Section 1: the Overview, the profile and additional information pop-ups, the layouts and photo sources. */
    @Test
    void overviewShowsEveryLayoutAndPhotoSource() {
        openRoster();

        // 1.02 the totals, the default photo source and layout, and the card fields
        assertThat(page.locator(".roster-filter-totals")).hasText(
            "Currently showing 6 participants - 2 in Instructor role, 3 in Student role, 1 in Teaching Assistant role");
        assertThat(page.locator("#roster_official_picture_button")).isChecked();
        assertThat(page.locator("#roster-card-view-radio")).isChecked();
        Locator card = entry(ada);
        assertThat(card.locator(".roster-card-label")).containsText(shownLabels(
            "Name", "Nickname", "Profile", "Pronunciation", "User ID", "Total Visits", "Groups", "Email"));
        assertThat(card).containsText("Test, Ada");
        assertThat(card.locator(".nickname")).hasText("\"Countess\"");
        assertThat(card).containsText(ada.username());
        assertThat(card.locator(".roster-role")).hasText("Student");
        assertThat(card.locator(".roster-group-link")).hasText(group1);
        assertThat(entry(cy).locator(".nickname")).hasText("-");

        // 1.03 the profile button names the user
        Locator profile = card.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("View profile for Ada Test"));
        assertThat(profile).hasText("View profile");

        // 1.04 the profile pop-up
        profile.click();
        Locator account = page.locator("#account-details-modal");
        assertThat(account).isVisible();
        for (String heading : List.of("Basic Information", "Name Pronunciation", "Contact Information", "Social Networking")) {
            assertThat(account).containsText(heading);
        }
        assertThat(account).containsText("Ada");
        assertThat(account).containsText("Countess");
        account.locator(".btn-close").click();
        assertThat(account).isHidden();

        // 1.05 the student number and the additional information pop-up; the demo candidate details provider
        // leaves about one user in ten without them, so the first participant who has them is used
        if (viewCandidateDetails) {
            Locator withDetails = page.locator("#roster-members-content .roster-entry")
                .filter(new Locator.FilterOptions().setHas(page.locator("button.additional-info"))).first();
            assertThat(withDetails.locator(".roster-card-label")
                .filter(new Locator.FilterOptions().setHasText("Student Number"))).hasCount(1);
            String name = withDetails.locator(".roster-card-value").first().innerText().trim();
            withDetails.locator("button.additional-info").click();
            Locator additional = page.locator("#roster-modal");
            assertThat(additional.locator(".modal-title")).hasText("Additional information of user " + name);
            additional.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Close")).click();
            assertThat(additional).isHidden();
        }

        // 1.06 and 1.07 the photo grid, and the profile of a member from their photo
        page.locator("#roster-photo-view-radio").check();
        card = page.locator(".roster-member-card.photogrid").filter(new Locator.FilterOptions().setHas(photo(ada)));
        assertThat(card).containsText("Test, Ada \"Countess\"");
        assertThat(card).containsText(ada.username());
        assertThat(card.locator(".roster-role")).hasCount(0);
        entry(ada).locator("sakai-user-photo .sakai-user-photo").click();
        Locator popover = page.locator(".popover");
        assertThat(popover).isVisible();
        assertThat(popover).containsText("Ada Test");
        page.locator("#roster-members-total").click();
        assertThat(popover).isHidden();

        // 1.08 and 1.09 the list, and the profile of a member from their photo
        page.locator("#roster-spreadsheet-view-radio").check();
        assertThat(page.locator("#roster-table-head th")).containsText(shownLabels(
            "Photo", "Name", "Pronunciation", "User ID", "Role", "Total Visits", "Last Visit", "Groups", "Email",
            "Student Number"));
        Locator row = page.locator("tr.roster-member").filter(new Locator.FilterOptions().setHas(photo(ada)));
        assertThat(row.locator(".roster-name-cell")).hasText(Pattern.compile("Test, Ada\\s+\"Countess\""));
        assertThat(row).containsText("Student");
        entry(ada).locator("sakai-user-photo .sakai-user-photo").click();
        assertThat(popover).containsText("Ada Test");
        page.locator("#roster-members-total").click();
        assertThat(popover).isHidden();

        // 1.10 to 1.12 every layout shows the official photos, or the profile pictures after switching source
        for (String layout : List.of("#roster-card-view-radio", "#roster-photo-view-radio", "#roster-spreadsheet-view-radio")) {
            page.locator(layout).check();
            assertPhotoSource("official");
        }
        page.locator("#roster_profile_picture_button").check();
        for (String layout : List.of("#roster-card-view-radio", "#roster-photo-view-radio", "#roster-spreadsheet-view-radio")) {
            page.locator(layout).check();
            assertPhotoSource("thumb");
        }
        // uploaded pictures are only used when profile2.picture.type allows uploads (upload by default)
        if (pictureUploaded) {
            assertFalse(Arrays.equals(pictureBytes(bobId, "thumb"), pictureBytes(adaId, "thumb")),
                "Bob's profile picture is his upload, Ada's is the default picture");
        }
    }

    /** Section 2: the Role and Group filters and the search. */
    @Test
    void filtersAndSearchNarrowTheParticipants() {
        openRoster();
        Locator members = page.locator("#roster-members-content .roster-entry");
        Locator roles = page.locator("#roster-roles-selector");
        Locator groups = page.locator("#roster-groups-selector");
        assertThat(members).hasCount(6);

        // 2.01 each role
        roles.selectOption("Instructor");
        assertThat(members).hasCount(2);
        roles.selectOption("Student");
        assertThat(members).hasCount(3);
        roles.selectOption("Teaching Assistant");
        assertThat(members).hasCount(1);
        assertThat(members.first()).containsText(tom.username());

        // 2.02 each group, with every role
        roles.selectOption("all");
        assertThat(members).hasCount(6);
        groups.selectOption(new SelectOption().setLabel(group1));
        assertThat(members).hasCount(2);
        assertThat(members.filter(new Locator.FilterOptions().setHas(photo(ada)))).hasCount(1);
        groups.selectOption(new SelectOption().setLabel(group2));
        assertThat(members).hasCount(2);
        assertThat(members.filter(new Locator.FilterOptions().setHas(photo(bob)))).hasCount(1);

        // 2.03 there is no Clear button: the filters go back to All one by one
        groups.selectOption("all");
        assertThat(members).hasCount(6);

        // 2.04 a few letters of a name offer the matching participants
        Locator search = page.locator("#roster-search-field");
        search.pressSequentially("Ada");
        Locator suggestion = page.locator("ul.ui-autocomplete li").filter(new Locator.FilterOptions().setHasText("Ada Test"));
        suggestion.click();
        assertThat(members).hasCount(1);
        assertThat(members.first()).containsText(ada.username());

        // 2.05 the search finds a user id too
        search.fill("");
        assertThat(members).hasCount(6);
        search.fill(cy.username());
        search.press("Enter");
        assertThat(members).hasCount(1);
        assertThat(members.first()).containsText("Test, Cy");
    }

    /** Section 3: printing every layout with both photo sources, and exporting the site and a group. */
    @Test
    void printAndExportTheParticipants() throws IOException {
        openRoster();
        page.evaluate("() => { window.printCalls = 0; window.print = () => window.printCalls++; }");

        // 3.01 to 3.04 every layout prints every participant with the chosen photos
        int calls = 0;
        for (String source : List.of("#roster_official_picture_button", "#roster_profile_picture_button")) {
            page.locator(source).check();
            for (String layout : List.of("#roster-card-view-radio", "#roster-photo-view-radio", "#roster-spreadsheet-view-radio")) {
                page.locator(layout).check();
                page.locator(".roster-print-button").click();
                calls++;
                page.waitForFunction("calls => window.printCalls === calls", calls);
                assertThat(page.locator("#roster-members-content .roster-entry")).hasCount(6);
                assertThat(page.locator("sakai-user-photo[print] img")).hasCount(6);
            }
        }

        // 3.05 and 3.06 the whole site
        page.locator("#roster-card-view-radio").check();
        List<List<String>> rows = export();
        // the site title comes before the column names
        assertEquals(List.of(shownLabels("Name", "User ID", "Email", "Student Number", "Special Needs", "Notes", "Role")),
            rows.get(1), "Exported columns: " + rows);
        assertEquals(8, rows.size(), "The title, the column names and the six participants: " + rows);
        assertRow(rows, ada, "Student");
        assertRow(rows, tom, "Teaching Assistant");

        // 3.07 and 3.08 one group
        page.locator("#roster-groups-selector").selectOption(new SelectOption().setLabel(group1));
        assertThat(page.locator("#roster-members-content .roster-entry")).hasCount(2);
        rows = export();
        assertEquals(List.of(group1), rows.get(1), "The group comes after the site title: " + rows);
        assertEquals(5, rows.size(), "The titles, the column names and the two members of " + group1 + ": " + rows);
        assertRow(rows, ada, "Student");
        assertRow(rows, tom, "Teaching Assistant");
    }

    private TestUser user(String prefix, String firstName) {
        TestUser user = sakai.createUser(prefix, firstName);
        users.add(user);
        return user;
    }

    private void openRoster() {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Roster");
        // the first load of the tool can take a while
        assertThat(page.locator("#roster-members-content .roster-entry"))
            .hasCount(6, new LocatorAssertions.HasCountOptions().setTimeout(20_000));
        viewEmail = (Boolean) page.evaluate("() => roster.viewEmail === true");
        viewCandidateDetails = (Boolean) page.evaluate("() => roster.viewCandidateDetails === true");
        showVisits = (Boolean) page.evaluate("() => roster.showVisits === true");
    }

    /**
     * The expected labels. Email is only checked when the server shows it (roster_view_email, true by default), the
     * student number, special needs and notes with roster_view_candidate_details (true by default), and the visits
     * with roster.showVisits=true (false by default).
     */
    private String[] shownLabels(String... labels) {
        return Arrays.stream(labels).filter(label -> viewEmail || !"Email".equals(label))
            .filter(label -> viewCandidateDetails || !CANDIDATE_DETAILS.contains(label))
            .filter(label -> showVisits || !label.endsWith(" Visits") && !"Last Visit".equals(label))
            .toArray(String[]::new);
    }

    /** The photo of a participant, also usable inside an entry. */
    private Locator photo(TestUser user) {
        return page.locator("sakai-user-photo[user-id='" + sakai.getUserId(user.username()) + "']");
    }

    private Locator entry(TestUser user) {
        return page.locator("#roster-members-content .roster-entry").filter(new Locator.FilterOptions().setHas(photo(user)));
    }

    private void assertPhotoSource(String imageType) {
        Locator photos = page.locator("#roster-members-content sakai-user-photo .sakai-user-photo");
        assertThat(photos).hasCount(6);
        for (Locator photo : photos.all()) {
            assertThat(photo).hasAttribute("style", Pattern.compile("/profile/image/" + imageType + "\\?"));
        }
    }

    /** A picture as the site members see it: other users' pictures are only shown within a shared site. */
    private byte[] pictureBytes(String userId, String imageType) {
        APIResponse response = page.request().get("/api/users/" + userId + "/profile/image/" + imageType
            + "?siteId=" + sakai.siteIdFromUrl(siteUrl));
        try {
            assertTrue(response.ok(), "Picture HTTP " + response.status());
            return response.body();
        } finally {
            response.dispose();
        }
    }

    private List<List<String>> export() throws IOException {
        Download download = page.waitForDownload(() -> page.locator("#roster-export-button").click());
        List<List<String>> rows = new ArrayList<>();
        DataFormatter formatter = new DataFormatter();
        try (InputStream in = Files.newInputStream(download.path()); Workbook workbook = WorkbookFactory.create(in)) {
            Sheet sheet = workbook.getSheetAt(0);
            for (Row row : sheet) {
                List<String> cells = new ArrayList<>();
                row.forEach(cell -> cells.add(formatter.formatCellValue(cell)));
                if (cells.stream().anyMatch(cell -> !cell.isBlank())) {
                    rows.add(cells);
                }
            }
        }
        return rows;
    }

    private void assertRow(List<List<String>> rows, TestUser user, String role) {
        List<String> row = rows.stream().filter(cells -> cells.contains(user.username())).findFirst()
            .orElseThrow(() -> new AssertionError(user.username() + " is not in the export: " + rows));
        if (viewEmail) {
            assertTrue(row.contains(user.username() + "@example.com"), "Email of " + user.username() + ": " + row);
        }
        assertTrue(row.contains(role), "Role of " + user.username() + ": " + row);
    }
}
