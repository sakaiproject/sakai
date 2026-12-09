/*
 * Copyright (c) 2003-2026 The Apereo Foundation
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
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.SelectOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;
import org.sakaiproject.e2e.support.SakaiHelper;

/** Shared steps for creating, submitting and grading assignments in the Assignments tool. */
final class AssignmentsUi {

    static final String TOOL_ID = "sakai\\.assignment\\.grades";

    private static final double OPEN_TIMEOUT = 15_000;
    private static final DateTimeFormatter DATE_TIME_LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private final Page page;
    private final SakaiHelper sakai;

    AssignmentsUi(Page page, SakaiHelper sakai) {
        this.page = page;
        this.sakai = sakai;
        // New accounts get the welcome tutorial at an unpredictable moment, on top of the tool,
        // so close it whenever it shows up instead of only right after logging in.
        // Closing one step opens the next, so mark the tutorial as seen and drop its tips.
        page.addLocatorHandler(page.locator(".sakai-tutorial"), overlay -> page.evaluate("() => {"
            + " try { localStorage.setItem('tutorialFlagSet', 'true'); sessionStorage.setItem('tutorialFlagSet', 'true'); } catch (e) { }"
            + " document.querySelectorAll('.sakai-tutorial, .qtip-overlay').forEach(e => e.remove());"
            + "}"));
    }

    /**
     * An account outside the course roster is never rewritten by the provider refresh, which
     * briefly removes promoted members and can leave them with a cached permission denial.
     * The account is removed again if it cannot join the site.
     */
    SakaiHelper.TestUser newMember(String siteUrl, String prefix, String role) {
        return newMember(siteUrl, prefix, role, "E2E");
    }

    /** As {@link #newMember(String, String, String)}, with a first name that tells the account apart in name lists. */
    SakaiHelper.TestUser newMember(String siteUrl, String prefix, String role, String firstName) {
        SakaiHelper.TestUser user = sakai.createUser(prefix, firstName);
        try {
            sakai.addMember(siteUrl, user.username(), role);
        } catch (RuntimeException e) {
            try {
                user.close();
            } catch (RuntimeException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw e;
        }
        return user;
    }

    /** Opens a tool of the site by the name shown in the site menu. */
    void openTool(String siteUrl, String toolName) {
        page.navigate(siteUrl);
        assertThat(page.locator("li.site-list-item.is-current-site").first())
            .isAttached(new LocatorAssertions.IsAttachedOptions().setTimeout(OPEN_TIMEOUT));
        sakai.toolClick(toolName);
    }

    /** Opens the Assignments tool on its landing page, the assignment list. */
    void open(String siteUrl) {
        openTool(siteUrl, "Assignments");
        assertThat(heading().filter(new Locator.FilterOptions().setHasText("Assignments")))
            .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(OPEN_TIMEOUT));
    }

    /** The links in the tool menu (Add, Assignments by Student, Options...). */
    Locator toolMenu() {
        return page.locator("main#content .navIntraTool a");
    }

    /** Follows a link of the tool menu by its exact text. */
    void menu(String name) {
        toolMenu().filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*" + literal(name) + "\\s*$")))
            .first().click();
        page.waitForLoadState();
    }

    /** Escapes a text for a regular expression; Playwright runs it as JavaScript, which has no Pattern.quote syntax. */
    static String literal(String text) {
        return text.replaceAll("[\\\\^$.|?*+()\\[\\]{}]", "\\\\$0");
    }

    /** The heading of the current page of the tool. */
    Locator heading() {
        return page.locator("main#content h1:not(.skip)");
    }

    /** The blue information banners of the tool, such as the message of an empty list. */
    Locator infoBanners() {
        return page.locator("main#content .sak-banner-info:visible");
    }

    /** The alert shown at the top of the assignment form when it is rejected. */
    Locator formAlert() {
        return page.locator("#generalAlert");
    }

    // ---- Assignment list -------------------------------------------------------------------

    /** The row of an assignment in the list, matched by its whole title. */
    Locator assignmentRow(String title) {
        return page.locator("#assignments-list tbody tr")
            .filter(new Locator.FilterOptions().setHas(titleLink(title)));
    }

    private Locator titleLink(String title) {
        return page.locator("td[headers='title'] strong a")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*" + literal(title) + "\\s*$")));
    }

    /** A cell of a row of the assignment list, by the id of its column header (dueDate, status...). */
    Locator cell(String title, String column) {
        return assignmentRow(title).locator("td[headers='" + column + "']");
    }

    /** Opens an assignment from the list, as an instructor or as a student. */
    void openAssignment(String title) {
        assignmentRow(title).locator("td[headers='title'] strong a").first().click();
        page.waitForLoadState();
    }

    /** Follows a link under the title of an assignment in the list (Edit, Duplicate, Grade...). */
    void assignmentAction(String title, String action) {
        // Each link also holds the title of the assignment as hidden text for screen readers.
        assignmentRow(title).locator(".itemAction a")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*" + literal(action) + "\\b")))
            .first().click();
        page.waitForLoadState();
    }

    // ---- Assignment form -------------------------------------------------------------------

    /** Opens an empty assignment form from the tool menu. */
    void add() {
        menu("Add");
        assertThat(page.locator("#new_assignment_title")).isVisible();
    }

    void title(String title) {
        page.locator("#new_assignment_title").fill(title);
    }

    void instructions(String html) {
        sakai.typeCkEditor("new_assignment_instructions", html);
    }

    /** The current time in the timezone of the signed-in user, which the date pickers use. */
    LocalDateTime now() {
        ZoneId zone = ZoneId.of((String) page.evaluate("() => portal.user.timezone"));
        return LocalDateTime.now(zone).withSecond(0).withNano(0);
    }

    /** Sets a date picker of the form: opendate, duedate, closedate... */
    void date(String picker, LocalDateTime value) {
        sakai.selectDate("#" + picker, value.format(DATE_TIME_LOCAL));
    }

    void gradeScale(String label) {
        page.locator("#new_assignment_grade_type").selectOption(new SelectOption().setLabel(label));
    }

    void maxPoints(String points) {
        page.locator("#new_assignment_grade_points").fill(points);
    }

    void submissionType(String label) {
        page.locator("#subType").selectOption(new SelectOption().setLabel(label));
    }

    /** Sets a checkbox of the form, by its id, to the given state. */
    void option(String id, boolean checked) {
        page.locator("#" + id).setChecked(checked);
    }

    /** Clicks a button at the bottom of the form (Post, Save Draft, Preview, Cancel) and waits for the next page. */
    void formButton(String name) {
        sakai.submitForm(() -> page.locator("input[type='button'][name='" + name + "']:visible").first().click());
    }

    /** Posts the form and waits for the assignment list. */
    void post() {
        formButton("post");
        assertThat(page.locator("#assignments-list")).isVisible();
    }

    /**
     * Creates and posts a graded assignment worth 10 points through the form, open from now
     * and due in a week, and leaves the browser on the assignment list.
     */
    void createAssignment(String title) {
        add();
        title(title);
        instructions("<p>Instructions for " + title + ".</p>");
        maxPoints("10");
        post();
        assertThat(assignmentRow(title)).hasCount(1);
    }
}
