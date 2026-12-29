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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.assertions.LocatorAssertions;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Roster regression script, "Permissions Tab" sheet: the default permissions of each role, and granting and removing
 * one for students. Site maintainers only see the tab with roster.showPermsToMaintainers=true (the default).
 */
class RosterPermissionsTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final String[] ROLES = {"Instructor", "Teaching Assistant", "Student"};

    @Test
    void rolesHaveTheirDefaultPermissionsAndChangesTakeEffect() {
        try (TestUser student = sakai.createUser("permissions-student", "Sam");
                TestUser ta = sakai.createUser("permissions-ta", "Tom")) {
            sakai.login(INSTRUCTOR);
            String siteUrl = sakai.createEmptyCourse(INSTRUCTOR, "sakai.site.roster2");
            sakai.addMember(siteUrl, student.username(), "Student");
            sakai.addMember(siteUrl, ta.username(), "Teaching Assistant");

            // 1.01 the permissions of the three roles
            openPermissions(siteUrl);
            Locator permissions = page.locator("sakai-permissions");
            assertThat(permissions.locator("#permission-header .role")).containsText(ROLES);
            Locator rows = permissions.locator(".permission-row");
            assertThat(rows).hasCount(12);
            for (String permission : List.of("View all participants", "View hidden participants", "Export roster",
                    "View groups", "View participant's enrollment status", "View participant's profile",
                    "View participant's id", "View participant's email", "View participant's official photo",
                    "View participant's site visits", "View participant's properties",
                    "View participant's additional information")) {
                assertThat(rows.filter(new Locator.FilterOptions().setHasText(permission))).hasCount(1);
            }

            // 1.02 to 1.04 Instructor, Teaching Assistant, Student
            Map<String, String> expected = new LinkedHashMap<>();
            expected.put("roster.viewallmembers", "X--");
            expected.put("roster.viewhidden", "XX-");
            expected.put("roster.export", "XX-");
            expected.put("roster.viewgroup", "X--");
            expected.put("roster.viewenrollmentstatus", "X--");
            expected.put("roster.viewprofile", "XXX");
            expected.put("roster.viewid", "XX-");
            expected.put("roster.viewemail", "XX-");
            expected.put("roster.viewofficialphoto", "XX-");
            expected.put("roster.viewsitevisits", "X--");
            expected.put("roster.viewuserproperties", "---");
            expected.put("roster.viewcandidatedetails", "X--");
            assertEquals(expected, matrix(permissions, expected));

            // 2.01 and 2.02 students may export the roster once they are allowed to
            sakai.login(student.username());
            openRoster(siteUrl);
            assertThat(page.locator("#roster-export-button")).isHidden();
            setStudentExport(siteUrl, true);
            sakai.login(student.username());
            openRoster(siteUrl);
            assertThat(page.locator("#roster-export-button")).isVisible();

            // 2.03 and 2.04 and not after removing it again
            setStudentExport(siteUrl, false);
            sakai.login(student.username());
            openRoster(siteUrl);
            assertThat(page.locator("#roster-export-button")).isHidden();
        }
    }

    private void openRoster(String siteUrl) {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Roster");
        // the first load of the tool can take a while
        assertThat(page.locator("#roster-members-content .roster-entry").first())
            .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(20_000));
    }

    private void openPermissions(String siteUrl) {
        openRoster(siteUrl);
        Locator tab = page.locator("#navbar_permissions_link a");
        assumeTrue(tab.isVisible(), "Site maintainers don't see the Permissions tab (roster.showPermsToMaintainers)");
        tab.click();
        assertThat(page.locator("sakai-permissions input[id='Instructor:roster.export']")).isVisible();
    }

    /** Checks or unchecks Export roster for students, saves, and is back in the Overview. */
    private void setStudentExport(String siteUrl, boolean allowed) {
        sakai.login(INSTRUCTOR);
        openPermissions(siteUrl);
        Locator box = page.locator("sakai-permissions input[id='Student:roster.export']");
        box.setChecked(allowed);
        page.locator("sakai-permissions input[type='button'][value='Save']").click();
        assertThat(page.locator(".roster-filter-totals")).isVisible();
        assertThat(page.locator("sakai-permissions")).hasCount(0);
    }

    private static Map<String, String> matrix(Locator permissions, Map<String, String> expected) {
        Map<String, String> actual = new LinkedHashMap<>();
        for (String permission : expected.keySet()) {
            StringBuilder row = new StringBuilder();
            for (String role : ROLES) {
                row.append(permissions.locator("input[id='" + role + ":" + permission + "']").isChecked() ? 'X' : '-');
            }
            actual.put(permission, row.toString());
        }
        return actual;
    }
}
