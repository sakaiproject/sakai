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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.SelectOption;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Assignments regression script: creating assignments ("Basic Functional Testing" sections 1
 * and 2, "Author_Error_Message" and "Initial View").
 */
class AssignmentCreationTest extends SakaiUiTestBase {

    private static final String EMPTY_LIST = "There are currently no assignments at this location.";

    private static String siteUrl;

    private AssignmentsUi assignments;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID,
                "sakai\\.announcements", "sakai\\.schedule", "sakai\\.gradebookng"));
        }
    }

    /** Initial View 1.01-1.04, 1.08-1.10 and 2.01-2.02. */
    @Test
    void emptyToolShowsItsTabsToInstructorsAndOnlyTheListToStudents() {
        String emptySite = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID));
        assignments.open(emptySite);
        assertThat(assignments.toolMenu()).hasText(new String[] {
            "Add", "Assignments by Student", "Student View", "Options", "Trash", "Permissions"});
        assertThat(assignments.infoBanners()).hasText(EMPTY_LIST);

        assignments.menu("Assignments by Student");
        assertThat(assignments.infoBanners()).hasText(EMPTY_LIST);

        assignments.menu("Student View");
        assertThat(assignments.infoBanners().last()).hasText(EMPTY_LIST);

        assignments.menu("Trash");
        assertThat(assignments.heading()).hasText("Trash");
        assertThat(assignments.infoBanners()).hasText(EMPTY_LIST);

        assignments.menu("Options");
        assertThat(page.getByLabel("Default (show all user submissions)")).isChecked();
        assertThat(page.getByLabel("Only show user submissions according to Group Filter and Search result"))
            .not().isChecked();

        assignments.menu("Add");
        assertThat(page.locator("#new_assignment_title")).isVisible();
        assertThat(assignments.heading()).hasText("Add new assignment");

        try (SakaiHelper.TestUser student = assignments.newMember(emptySite, "asn-empty-student", "Student")) {
            sakai.login(student.username());
            assignments.open(emptySite);
            assertThat(assignments.toolMenu()).hasCount(0);
            assertThat(assignments.infoBanners()).hasText(EMPTY_LIST);

            String help = page.locator("a.sak-sysInd-help.desktop-help-icon").getAttribute("href");
            APIResponse helpPage = page.request().get(help);
            try {
                assertTrue(helpPage.ok(), "The help page answers HTTP " + helpPage.status());
            } finally {
                helpPage.dispose();
            }
        }
    }

    /** Initial View 1.05-1.07. */
    @Test
    void defaultPermissionsLetStudentsSubmitAndAssistantsRead() {
        assignments.open(siteUrl);
        assignments.menu("Permissions");
        Locator permissions = page.locator("sakai-permissions");
        assertThat(permissions.locator("input[id='Instructor:asn.new']")).isVisible();

        Map<String, String> expected = new LinkedHashMap<>();
        // Instructor, Teaching Assistant, Student
        expected.put("asn.all.groups", "X--");
        expected.put("asn.new", "X--");
        expected.put("asn.submit", "X-X");
        expected.put("asn.delete", "X--");
        expected.put("asn.read", "XXX");
        expected.put("asn.revise", "X--");
        expected.put("asn.grade", "X--");
        expected.put("asn.receive.notifications", "X--");
        expected.put("asn.share.drafts", "---");
        String[] roles = {"Instructor", "Teaching Assistant", "Student"};

        Map<String, String> actual = new LinkedHashMap<>();
        for (String permission : expected.keySet()) {
            StringBuilder row = new StringBuilder();
            for (String role : roles) {
                row.append(permissions.locator("input[id='" + role + ":" + permission + "']").isChecked() ? 'X' : '-');
            }
            actual.put(permission, row.toString());
        }
        assertEquals(expected, actual);
    }

    /** Basic Functional Testing 1.02-1.06. */
    @Test
    void postingNamesEachMissingOrWrongField() {
        assignments.open(siteUrl);
        assignments.add();
        assignments.formButton("post");
        assertThat(assignments.formAlert()).hasText("Alert: Please specify the assignment title."
            + "This assignment has no instructions. Please make a correction or click the original button to proceed."
            + "Please specify the maximum points.");

        String title = "Basic Test " + sakai.randomId();
        assignments.title(title);
        assignments.instructions("<p>Read chapter one.</p>");
        LocalDateTime now = assignments.now();
        assignments.date("opendate", now.plusDays(2));
        assignments.date("duedate", now.plusDays(1));
        assignments.date("closedate", now.plusDays(1));
        assignments.formButton("post");
        assertThat(assignments.formAlert()).hasText("Alert: Assignment due date should be set after the open date."
            + "Accept submissions deadline should be set after the open date.Please specify the maximum points.");

        assignments.date("opendate", now);
        assignments.date("duedate", now.plusDays(2));
        assignments.date("closedate", now.plusDays(1));
        assignments.formButton("post");
        assertThat(assignments.formAlert()).hasText("Alert: Accept submissions deadline should be set after the due date."
            + "Please specify the maximum points.");

        assignments.date("closedate", now.plusDays(2));
        assignments.formButton("post");
        assertThat(assignments.formAlert()).hasText("Alert: Please specify the maximum points.");

        assignments.maxPoints("a");
        assignments.formButton("post");
        assertThat(assignments.formAlert()).hasText("Alert: Please use a number for the grade field.");

        assignments.maxPoints("10");
        assignments.post();
        assertThat(assignments.assignmentRow(title)).hasCount(1);
    }

    /** Author_Error_Message 2 and 3: a missing title blocks the assignment, missing instructions only warn once. */
    @Test
    void missingTitleBlocksPostingAndMissingInstructionsOnlyWarnOnce() {
        String title = "No Instructions " + sakai.randomId();
        assignments.open(siteUrl);
        assignments.add();
        assignments.instructions("<p>Instructions without a title.</p>");
        assignments.maxPoints("10");
        assignments.formButton("post");
        assertThat(assignments.formAlert()).hasText("Alert: Please specify the assignment title.");

        assignments.title("Titled " + title);
        assignments.post();
        assertThat(assignments.assignmentRow("Titled " + title)).hasCount(1);

        assignments.add();
        assignments.title(title);
        assignments.maxPoints("10");
        assignments.formButton("post");
        assertThat(assignments.formAlert()).hasText(
            "Alert: This assignment has no instructions. Please make a correction or click the original button to proceed.");

        assignments.post();
        assertThat(assignments.assignmentRow(title)).hasCount(1);
    }

    /** Author_Error_Message 1: only the Points scale offers max points and the Gradebook. */
    @Test
    void onlyThePointsScaleOffersMaxPointsAndTheGradebook() {
        String title = "Gradebook Points " + sakai.randomId();
        assignments.open(siteUrl);
        assignments.add();
        assignments.title(title);
        assignments.instructions("<p>Graded with points.</p>");
        Locator maxPoints = page.locator("#new_assignment_grade_points");
        Locator sendToGradebook = page.locator("#new_assignment_send_to_gradebook");
        for (String scale : new String[] {"Letter grade", "Pass/Fail", "Checkmark"}) {
            assignments.gradeScale(scale);
            assertThat(maxPoints).isHidden();
            assertThat(sendToGradebook).isHidden();
        }

        assignments.gradeScale("Points");
        assertThat(maxPoints).isVisible();
        assertThat(sendToGradebook).isChecked();
        assignments.formButton("post");
        assertThat(assignments.formAlert()).hasText("Alert: Please specify the maximum points.");

        assignments.maxPoints("ten");
        assignments.formButton("post");
        assertThat(assignments.formAlert()).hasText("Alert: Please use a number for the grade field.");

        assignments.maxPoints("25");
        assertThat(sendToGradebook).isChecked();
        assignments.post();

        assignments.openTool(siteUrl, "Gradebook");
        assertThat(page.locator(".tabulator-col[data-assignment-id]").filter(new Locator.FilterOptions().setHasText(title)))
            .hasCount(1);
    }

    /**
     * Basic Functional Testing 1.07-1.13 and 2: the hidden due date, the Calendar event and the
     * announcement of the open date, and an edit after the open date that shows the due date again.
     */
    @Test
    void studentSeesTheAnnouncementAndCalendarButNotTheHiddenDueDate() {
        String title = "Hidden Due " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-hidden-student", "Student")) {
            assignments.open(siteUrl);
            assignments.add();
            assignments.title(title);
            assignments.instructions("<p>The due date of this assignment is hidden.</p>");
            LocalDateTime created = assignments.now();
            assignments.date("duedate", created.plusDays(1));
            assignments.date("closedate", created.plusDays(2));
            assignments.option("student_reminder_email", true);
            assignments.option("new_assignment_check_hide_due_date", true);
            assignments.option("new_assignment_check_add_due_date", true);
            assignments.option("new_assignment_check_auto_announce", true);
            page.locator("#assignment_opendate_notification").selectOption(
                new SelectOption().setLabel("Send email notification with the open date to all participants"));
            assignments.maxPoints("10");
            assignments.option("new_assignment_send_to_gradebook", false);
            assignments.post();

            // The display name of instructor1 differs between servers, so it is read from Sakai.
            String instructorName = (String) page.evaluate(
                "() => fetch('/direct/user/current.json').then(response => response.json()).then(user => user.displayName)");
            assertThat(assignments.cell(title, "lastModifiedUser")).hasText(instructorName);
            String instructorDue = assignments.cell(title, "dueDate").innerText().trim();
            assertNotEquals("", instructorDue, "Instructors still see the hidden due date");

            sakai.login(student.username());
            assignments.openTool(siteUrl, "Announcements");
            assertThat(page.locator("main#content table a").filter(new Locator.FilterOptions()
                .setHasText(Pattern.compile("^\\s*Assignment: Open Date for '+" + AssignmentsUi.literal(title) + "'+")))).isVisible();

            assignments.open(siteUrl);
            assertThat(assignments.cell(title, "dueDate")).hasText("");
            assignments.openAssignment(title);
            assertThat(dueDateInAssignment()).hasText("");

            assignments.openTool(siteUrl, "Calendar");
            switchCalendarToList();
            assertThat(page.locator("main#content").getByText("Due " + title)).isVisible();

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Edit");
            assertThat(assignments.formAlert()).containsText("You are revising an assignment after the open date.");
            LocalDateTime now = assignments.now();
            assignments.date("duedate", now.plusDays(3));
            assignments.date("closedate", now.plusDays(4));
            assignments.option("new_assignment_check_hide_due_date", false);
            assignments.post();
            String newDue = assignments.cell(title, "dueDate").innerText().trim();
            assertNotEquals(instructorDue, newDue);

            sakai.login(student.username());
            assignments.open(siteUrl);
            assertThat(assignments.cell(title, "dueDate")).hasText(newDue);
        }
    }

    /** The value of the Due row on the page of an assignment. */
    private Locator dueDateInAssignment() {
        return page.locator("main#content .row")
            .filter(new Locator.FilterOptions().setHas(page.locator(".itemSummaryHeader")
                .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*Due\\s*$")))))
            .locator(".itemSummaryValue");
    }

    /** Shows every event in the Calendar list: by default it only shows the current week. */
    private void switchCalendarToList() {
        Locator view = page.locator("select#view").first();
        assertThat(view).isVisible();
        if (!"List of Events".equals(view.inputValue())) {
            page.waitForNavigation(() -> view.selectOption("List of Events"));
            page.waitForLoadState(LoadState.DOMCONTENTLOADED);
        }
        page.locator("#timeFilterOption").selectOption("SHOW_ALL");
        sakai.submitForm(() -> page.locator("input[name='eventSubmit_doFilter']").click());
        assertThat(page.locator("#timeFilterOption")).hasValue("SHOW_ALL");
    }
}
