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

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.SelectOption;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Roster regression script, "Print Tab" sheet: the print view of every participant and of one group. The browser's
 * print dialog is replaced by a counter. The Total Visits only show with roster.showVisits=true (false by default).
 */
class RosterPrintTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";

    private final List<TestUser> users = new ArrayList<>();
    private String siteUrl;
    private String group;
    private TestUser ada;
    private TestUser bob;

    @BeforeEach
    void createSite() {
        ada = user("print-ada", "Ada");
        bob = user("print-bob", "Bob");
        TestUser cy = user("print-cy", "Cy");
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createEmptyCourse(INSTRUCTOR, "sakai.site.roster2");
        for (TestUser user : users) {
            sakai.addMember(siteUrl, user.username(), "Student");
        }
        // Roster caches the members, so the group is made before opening it
        group = "Print group " + sakai.randomId();
        sakai.addGroup(siteUrl, group, ada.username(), cy.username());
    }

    @AfterEach
    void deleteUsers() {
        for (TestUser user : users) {
            user.close();
        }
    }

    @Test
    void printShowsTheDetailsOfEveryParticipantOrOfOneGroup() {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Roster");
        Locator entries = page.locator("#roster-members-content .roster-entry");
        // the first load of the tool can take a while
        assertThat(entries).hasCount(5, new LocatorAssertions.HasCountOptions().setTimeout(20_000));
        boolean showVisits = (Boolean) page.evaluate("() => roster.showVisits === true");
        boolean viewEmail = (Boolean) page.evaluate("() => roster.viewEmail === true");
        page.evaluate("() => { window.printCalls = 0; window.print = () => window.printCalls++; }");

        // 1.01 every participant with their photo and details
        page.locator(".roster-print-button").click();
        page.waitForFunction("() => window.printCalls === 1");
        assertThat(entries).hasCount(5);
        assertThat(page.locator("#roster-members-content sakai-user-photo[print] img")).hasCount(5);
        Locator card = entries.filter(new Locator.FilterOptions().setHasText(ada.username()));
        List<String> labels = new ArrayList<>(List.of("Name", "Nickname", "Profile", "Pronunciation", "User ID"));
        if (showVisits) {
            labels.add("Total Visits");
        }
        labels.add("Groups");
        if (viewEmail) {
            labels.add("Email");
        }
        assertThat(card.locator(".roster-card-label")).containsText(labels.toArray(String[]::new));
        assertThat(card).containsText("Test, Ada");
        assertThat(card.locator(".roster-role")).hasText("Student");
        assertThat(card.locator(".roster-group-link")).hasText(group);

        // 2.01 and 2.02 the members of one group
        page.locator("#roster-groups-selector").selectOption(new SelectOption().setLabel(group));
        assertThat(entries).hasCount(2);
        page.locator(".roster-print-button").click();
        page.waitForFunction("() => window.printCalls === 2");
        assertThat(entries).hasCount(2);
        assertThat(entries.filter(new Locator.FilterOptions().setHasText(bob.username()))).hasCount(0);
        assertThat(page.locator("#roster-members-content sakai-user-photo[print] img")).hasCount(2);
    }

    private TestUser user(String prefix, String firstName) {
        TestUser user = sakai.createUser(prefix, firstName);
        users.add(user);
        return user;
    }
}
