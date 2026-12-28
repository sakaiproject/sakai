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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Roster regression script, "Export Tab" sheet: the export of every participant, the Groups and Sections sheets once
 * the site has groups, and the export of one group. Ada is in two Lab sections, which the Sections sheet lists in the
 * Lab column. The groups are made through the web services instead of Site Info's Auto Groups.
 */
class RosterExportTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> COLUMNS =
        List.of("Name", "User ID", "Email", "Student Number", "Special Needs", "Notes", "Role");

    private final List<TestUser> users = new ArrayList<>();
    private String siteUrl;
    private TestUser ada;
    private TestUser bob;
    private TestUser cy;
    private static final List<String> CANDIDATE_DETAILS = List.of("Student Number", "Special Needs", "Notes");

    private boolean viewEmail;
    private boolean viewCandidateDetails;

    @BeforeEach
    void createSite() {
        ada = user("export-ada", "Ada");
        bob = user("export-bob", "Bob");
        cy = user("export-cy", "Cy");
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createEmptyCourse(INSTRUCTOR, "sakai.site.roster2", "sakai.sections");
        sakai.setSiteProperty(siteUrl, "sections_externally_maintained", "false");
        for (TestUser user : users) {
            sakai.addMember(siteUrl, user.username(), "Student");
        }
    }

    @AfterEach
    void deleteUsers() {
        for (TestUser user : users) {
            user.close();
        }
    }

    /** Section 1: a site without groups exports only the Roster sheet. */
    @Test
    void exportListsEveryParticipant() throws IOException {
        openRoster();
        Map<String, List<List<String>>> workbook = export();
        assertEquals(List.of("Roster"), List.copyOf(workbook.keySet()));
        List<List<String>> roster = workbook.get("Roster");
        assertEquals(columns(), header(roster), "Exported columns: " + roster);
        // the site title, the column names, both instructors and the three students
        assertEquals(7, roster.size(), "Exported rows: " + roster);
        assertRow(roster, ada, "Student");
        assertRow(roster, bob, "Student");
        assertRow(roster, cy, "Student");
    }

    /**
     * Section 2: with groups and sections the export adds the Groups and Sections sheets, and exports one group.
     * Roster caches the members, and the web services don't clear that cache, so the groups are made first.
     */
    @Test
    void exportAddsTheGroupsAndSectionsOfTheParticipants() throws IOException {
        // 2.01 two groups, and two Lab sections with Ada in both
        String id = sakai.randomId();
        String group1 = "Group 1 " + id;
        String group2 = "Group 2 " + id;
        sakai.addGroup(siteUrl, group1, ada.username(), bob.username());
        sakai.addGroup(siteUrl, group2, cy.username());
        String labA = "Lab A " + id;
        String labB = "Lab B " + id;
        addLabSection(labA);
        addLabSection(labB);
        Map<String, String> groupIds = groupIds();
        sakai.addMemberToGroup(siteUrl, groupIds.get(labA), ada.username());
        sakai.addMemberToGroup(siteUrl, groupIds.get(labB), ada.username());
        sakai.addMemberToGroup(siteUrl, groupIds.get(labB), bob.username());

        // 2.02 the Groups sheet lists each group's members, the Sections sheet each member's sections and groups
        openRoster();
        Map<String, List<List<String>>> workbook = export();
        assertEquals(List.of("Roster", "Groups", "Sections"), List.copyOf(workbook.keySet()));
        List<List<String>> groupRows = workbook.get("Groups");
        assertEquals(List.of(ada.username(), bob.username()), membersAfter(groupRows, group1));
        assertEquals(List.of(cy.username()), membersAfter(groupRows, group2));

        List<List<String>> sections = workbook.get("Sections");
        List<String> header = sections.get(0);
        assertEquals(columns(), header(sections).subList(0, columns().size()), "Sections columns: " + header);
        int lab = header.indexOf("Sections Category: Lab");
        assertTrue(lab > 0, "A Lab column: " + header);
        int firstGroup = header.indexOf("Group: " + group1);
        assertTrue(firstGroup > lab, "The groups come after the categories: " + header);
        // the sections of one category are joined in one cell
        String adaLabs = row(sections, ada).get(lab);
        assertEquals(List.of(labA, labB), List.of(adaLabs.split(",")).stream().sorted().toList(), "Ada's Lab sections");
        assertEquals(labB, row(sections, bob).get(lab));
        assertEquals("", cellOrEmpty(row(sections, cy), lab));
        assertEquals(group1, row(sections, ada).get(firstGroup));

        // 2.03 and 2.04 one group
        page.locator("#roster-groups-selector").selectOption(new SelectOption().setLabel(group1));
        assertThat(page.locator("#roster-members-content .roster-entry")).hasCount(2);
        List<List<String>> roster = export().get("Roster");
        assertEquals(List.of(group1), roster.get(1), "The group comes after the site title: " + roster);
        assertEquals(5, roster.size(), "The titles, the column names and the two members of the group: " + roster);
        assertRow(roster, ada, "Student");
        assertRow(roster, bob, "Student");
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
            .hasCount(5, new LocatorAssertions.HasCountOptions().setTimeout(20_000));
        viewEmail = (Boolean) page.evaluate("() => roster.viewEmail === true");
        viewCandidateDetails = (Boolean) page.evaluate("() => roster.viewCandidateDetails === true");
    }

    private void addLabSection(String title) {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Section Info");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Add Sections").setExact(true)).click();
        page.locator("select[id$=':category']").selectOption(new SelectOption().setLabel("Lab"));
        page.locator("input[id$=':titleInput']").fill(title);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add Sections").setExact(true)).click();
        assertThat(page.locator("tr").filter(new Locator.FilterOptions().setHasText(title))).hasCount(1);
    }

    /** The ids of the site's groups and sections, by title. */
    private Map<String, String> groupIds() {
        APIResponse response = page.request().get("/direct/site/" + sakai.siteIdFromUrl(siteUrl) + "/groups.json");
        try {
            assertTrue(response.ok(), "Groups HTTP " + response.status());
            Map<String, String> ids = new HashMap<>();
            for (JsonElement group : JsonParser.parseString(response.text()).getAsJsonArray()) {
                JsonObject object = group.getAsJsonObject();
                ids.put(object.get("title").getAsString(), object.get("id").getAsString());
            }
            return ids;
        } finally {
            response.dispose();
        }
    }

    /**
     * The expected column names: Email only when the server shows it (roster_view_email, true by default), and the
     * student number, special needs and notes with roster_view_candidate_details (true by default).
     */
    private List<String> columns() {
        return COLUMNS.stream().filter(column -> viewEmail || !"Email".equals(column))
            .filter(column -> viewCandidateDetails || !CANDIDATE_DETAILS.contains(column))
            .toList();
    }

    /** The exported column names, after the title rows. */
    private static List<String> header(List<List<String>> rows) {
        return rows.stream().filter(row -> row.contains("User ID")).findFirst().orElseThrow();
    }

    /** The user ids listed under a group's title in the Groups sheet, up to the next group. */
    private static List<String> membersAfter(List<List<String>> rows, String group) {
        int start = rows.indexOf(List.of(group));
        assertTrue(start >= 0, group + " in the Groups sheet: " + rows);
        List<String> members = new ArrayList<>();
        for (List<String> row : rows.subList(start + 1, rows.size())) {
            if (row.size() == 1) {
                break;
            }
            if (!row.contains("User ID")) {
                members.add(row.get(1));
            }
        }
        return members;
    }

    private static List<String> row(List<List<String>> rows, TestUser user) {
        return rows.stream().filter(row -> row.contains(user.username())).findFirst()
            .orElseThrow(() -> new AssertionError(user.username() + " is not in the export: " + rows));
    }

    private static String cellOrEmpty(List<String> row, int index) {
        return index < row.size() ? row.get(index) : "";
    }

    private void assertRow(List<List<String>> rows, TestUser user, String role) {
        List<String> row = row(rows, user);
        assertTrue(row.contains(role), "Role of " + user.username() + ": " + row);
        if (viewEmail) {
            assertTrue(row.contains(user.username() + "@example.com"), "Email of " + user.username() + ": " + row);
        }
    }

    /** The non-empty rows of every sheet, by sheet name. */
    private Map<String, List<List<String>>> export() throws IOException {
        Download download = page.waitForDownload(() -> page.locator("#roster-export-button").click());
        Map<String, List<List<String>>> sheets = new LinkedHashMap<>();
        DataFormatter formatter = new DataFormatter();
        try (InputStream in = Files.newInputStream(download.path()); Workbook workbook = WorkbookFactory.create(in)) {
            for (Sheet sheet : workbook) {
                List<List<String>> rows = new ArrayList<>();
                for (Row row : sheet) {
                    List<String> cells = new ArrayList<>();
                    for (int i = 0; i < row.getLastCellNum(); i++) {
                        cells.add(row.getCell(i) == null ? "" : formatter.formatCellValue(row.getCell(i)));
                    }
                    if (cells.stream().anyMatch(cell -> !cell.isBlank())) {
                        rows.add(cells);
                    }
                }
                sheets.put(sheet.getSheetName(), rows);
            }
        }
        return sheets;
    }
}
