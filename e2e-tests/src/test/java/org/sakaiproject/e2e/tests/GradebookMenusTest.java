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
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.SelectOption;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The Gradebook regression script, tab "Dropdown Menus": the gear menus of the item columns, the grade cells,
 * the Course Grade column and the course grade cells, in a Gradebook without categories. The Quick Entry steps
 * (2.22-2.28) are left to the tests of its own tab.
 */
class GradebookMenusTest extends SakaiUiTestBase {

    private static final Pattern EXCUSED = Pattern.compile("\\bgb-excused\\b");
    private static final String INVALID_SCORE =
        "Item score must be a non-negative number with a maximum of 10 digits before and 2 digits after the decimal.";

    private GradebookUi gradebook;
    private AssignmentsUi members;
    private String id;

    @BeforeEach
    void logIn() {
        gradebook = new GradebookUi(page, sakai);
        members = new AssignmentsUi(page, sakai);
        id = sakai.randomId();
        sakai.login("instructor1");
    }

    private String site() {
        return sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
    }

    private String title(String name) {
        return name + " " + id;
    }

    /** Creates items worth 100 points, released and counted, and returns their ids in order. */
    private List<String> items(String... names) {
        return List.of(names).stream().map(name -> gradebook.addItem(GradebookUi.Item.of(title(name), "100"))).toList();
    }

    private Locator done(Locator dialog) {
        return dialog.locator("input[value='Done']");
    }

    /** 1.01-1.03. */
    @Test
    void gradeStatisticsSummarizeTheGradedStudents() {
        String siteUrl = site();
        try (SakaiHelper.TestUser first = members.newMember(siteUrl, "gb-menu-stats-a", "Student");
                SakaiHelper.TestUser second = members.newMember(siteUrl, "gb-menu-stats-b", "Student")) {
            gradebook.open(siteUrl);
            String item = items("X1", "X2", "X3", "X4", "X5").get(0);
            gradebook.grade(first.username(), item, "80");
            gradebook.grade(second.username(), item, "60");

            gradebook.itemMenu(title("X1"), "View Grade Statistics");
            Locator dialog = gradebook.dialog();
            assertThat(dialog.locator(".gb-modal-title")).hasText("Grade Statistics for " + title("X1"));
            assertThat(dialog.locator("canvas")).isVisible();
            assertThat(dialog.locator("dt")).hasText(new String[] {"Average (mean) grade", "Median grade",
                "Standard deviation", "Lowest grade", "Highest grade", "Total graded"});
            assertThat(dialog.locator("dd")).hasText(new String[] {"70.00", "70.00", "14.14", "60.00", "80.00", "2"});
            done(dialog).click();
            assertThat(dialog).isHidden();
        }
    }

    /** 2.01-2.02. */
    @Test
    void hideColumnFromMyViewLeavesACueToShowItAgain() {
        gradebook.open(site());
        items("X1", "X2");
        assertThat(gradebook.columnCount()).hasText("Showing 2 of 2 columns");

        gradebook.itemMenu(title("X1"), "Hide Column from My View");
        assertThat(gradebook.column(title("X1"))).isHidden();
        // The script calls them items, but the toolbar counts the columns.
        assertThat(gradebook.columnCount()).hasText("Showing 1 of 2 columns");
        Locator cue = page.locator(".tabulator-headers .gb-hidden-column-visual-cue");
        assertThat(cue).hasCount(1);

        cue.dispatchEvent("click");
        assertThat(gradebook.column(title("X1"))).isVisible();
        assertThat(gradebook.columnCount()).hasText("Showing 2 of 2 columns");
    }

    /** 2.03-2.15. */
    @Test
    void setScoreForEmptyCellsFillsOnlyTheEmptyCellsOfTheChosenStudents() {
        String siteUrl = site();
        try (SakaiHelper.TestUser grouped = members.newMember(siteUrl, "gb-menu-empty-a", "Student");
                SakaiHelper.TestUser other = members.newMember(siteUrl, "gb-menu-empty-b", "Student")) {
            String group = "Recitation " + id;
            sakai.addGroup(siteUrl, group, grouped.username());
            gradebook.open(siteUrl);
            List<String> ids = items("X1", "X2");
            gradebook.grade(grouped.username(), ids.get(0), "80");

            // 2.03-2.05
            Locator dialog = openSetScore("X1");
            assertThat(dialog.locator(".help-block")).containsText(
                "Provide a value below to override all currently ungraded (i.e., empty) cells.");
            assertThat(dialog.locator(".help-block")).containsText("The value below will only apply to ungraded scores"
                + " within this Gradebook Item, and will not affect existing scores that have been entered. This can not be undone!");
            Locator confirmation = submitSetScore(dialog, "5");
            assertThat(confirmation.locator(".modal-body")).hasText(
                "This action will apply the score 5 to students in All Sections/Groups.");
            confirmation.locator(".gb-update-ungraded-cancel").click();
            assertThat(confirmation).isHidden();
            dialog.locator("button.btn-link").filter(new Locator.FilterOptions().setHasText("Cancel")).click();
            assertThat(dialog).isHidden();
            gradebook.filterStudents(other.username());
            assertThat(GradebookUi.value(gradebook.cell(ids.get(0)))).hasText("");

            // 2.06-2.10
            dialog = openSetScore("X1");
            for (String wrong : List.of("A", "-1")) {
                submitSetScore(dialog, wrong).locator(".gb-update-ungraded-continue").click();
                assertThat(dialog).containsText(INVALID_SCORE);
            }

            // 2.11-2.12
            continueSetScore(dialog, "0.0");
            gradebook.filterStudents(other.username());
            assertThat(GradebookUi.value(gradebook.cell(ids.get(0)))).hasText("0");
            gradebook.filterStudents(grouped.username());
            assertThat(GradebookUi.value(gradebook.cell(ids.get(0)))).hasText("80");

            // 2.13-2.15
            dialog = openSetScore("X2");
            dialog.locator(".gb-update-ungraded-group").selectOption(new SelectOption().setLabel(group));
            assertThat(dialog.locator(".gb-update-ungraded-value")).hasValue("0.0");
            confirmation = submitSetScore(dialog, "0.0");
            assertThat(confirmation.locator(".modal-body")).hasText(
                "This action will apply the score 0.0 to students in " + group + ".");
            confirmation.locator(".gb-update-ungraded-continue").click();
            assertThat(dialog).isHidden();
            gradebook.settle();
            gradebook.filterStudents(grouped.username());
            assertThat(GradebookUi.value(gradebook.cell(ids.get(1)))).hasText("0");
            gradebook.filterStudents(other.username());
            assertThat(GradebookUi.value(gradebook.cell(ids.get(1)))).hasText("");
        }
    }

    private Locator openSetScore(String name) {
        gradebook.itemMenu(title(name), "Set Score for Empty Cells");
        Locator dialog = gradebook.dialog();
        assertThat(dialog.locator(".gb-modal-title")).hasText("Set Score for Empty Cells");
        return dialog;
    }

    /** Types a score in the Set Score for Empty Cells dialog, presses Done and returns the confirmation. */
    private Locator submitSetScore(Locator dialog, String score) {
        dialog.locator(".gb-update-ungraded-value").fill(score);
        dialog.locator(".gb-update-ungraded-fake-submit").click();
        Locator confirmation = page.locator(".gb-update-ungraded-confirmation");
        assertThat(confirmation.locator(".modal-title")).hasText("Set Score Confirmation");
        return confirmation;
    }

    private void continueSetScore(Locator dialog, String score) {
        submitSetScore(dialog, score).locator(".gb-update-ungraded-continue").click();
        assertThat(dialog).isHidden();
        gradebook.settle();
    }

    /** 2.16-2.19. */
    @Test
    void deleteItemCanBeCancelled() {
        gradebook.open(site());
        items("X1", "X2", "X3", "X4", "X5");

        gradebook.itemMenu(title("X5"), "Delete Item");
        Locator dialog = gradebook.dialog();
        assertThat(dialog.locator(".gb-modal-title")).hasText("Delete Item");
        assertThat(dialog.locator(".sak-banner-warn")).hasText("Are you sure you want to delete '" + title("X5")
            + "'? Please be aware that deleting this Gradebook item cannot be undone"
            + " and scores entered will be removed from the gradebook.");
        dialog.locator("input[value='Cancel']").click();
        assertThat(dialog).isHidden();
        assertThat(gradebook.column(title("X5"))).isVisible();

        gradebook.itemMenu(title("X5"), "Delete Item");
        gradebook.dialog().locator("input[value='Delete']").click();
        assertThat(gradebook.column(title("X5"))).hasCount(0);
        assertThat(gradebook.itemTitles()).hasText(new String[] {title("X1"), title("X2"), title("X3"), title("X4")});
    }

    /** 2.20-2.21. */
    @Test
    void moveLeftAndRightKeepTheNewOrder() {
        String siteUrl = site();
        gradebook.open(siteUrl);
        items("X1", "X2", "X3");

        gradebook.itemMenu(title("X2"), "Move Left");
        assertThat(gradebook.itemTitles()).hasText(new String[] {title("X2"), title("X1"), title("X3")});
        gradebook.open(siteUrl);
        assertThat(gradebook.itemTitles()).hasText(new String[] {title("X2"), title("X1"), title("X3")});

        gradebook.itemMenu(title("X1"), "Move Right");
        assertThat(gradebook.itemTitles()).hasText(new String[] {title("X2"), title("X3"), title("X1")});
        gradebook.open(siteUrl);
        assertThat(gradebook.itemTitles()).hasText(new String[] {title("X2"), title("X3"), title("X1")});
    }

    /** 3.01-3.10. */
    @Test
    void gradeCellMenusShowTheLogKeepCommentsAndExcuseGrades() {
        String siteUrl = site();
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-menu-cell", "Student")) {
            gradebook.open(siteUrl);
            List<String> ids = items("X1", "X2");
            gradebook.grade(student.username(), ids.get(0), "80");
            Locator graded = gradebook.cell(ids.get(0));
            Locator empty = gradebook.cell(ids.get(1));
            String studentName = "E2E Test (" + student.username() + ")";

            // 3.01-3.02
            gradebook.gearMenu(empty, "Grade Log");
            Locator dialog = gradebook.dialog();
            assertThat(dialog.locator(".gb-modal-title")).hasText("Grade Log for " + studentName);
            assertThat(dialog.locator(".grade-log-item-wrap")).hasText("No grades have been entered for this cell.");
            done(dialog).click();
            assertThat(dialog).isHidden();
            gradebook.gearMenu(graded, "Grade Log");
            assertThat(dialog.locator(".grade-log-item")).hasCount(1);
            // The display name of instructor1 depends on the server, so only its username is checked.
            assertThat(dialog.locator(".grade-log-item"))
                .containsText(Pattern.compile("Score set to 80 by .+ \\(instructor1\\)"));
            done(dialog).click();
            assertThat(dialog).isHidden();

            // 3.03-3.08
            gradebook.gearMenu(graded, "Add/Edit Comment");
            assertThat(dialog.locator(".gb-modal-title")).hasText("Comment for " + studentName + " - " + title("X1"));
            saveComment(dialog, "Good work");
            Locator icon = graded.locator(".gb-comment-notification");
            Locator popup = openComment(icon, "Good work");
            popup.locator(".gb-edit-comments").click();
            assertThat(dialog.locator("textarea")).hasValue("Good work");
            saveComment(dialog, "Very good work");
            openComment(icon, "Very good work");

            // 3.09-3.10
            gradebook.gearMenu(empty, "Excuse/Include Grade");
            assertThat(empty).hasClass(EXCUSED);
            assertThat(empty.locator(".gb-notification.gb-flag-excused")).hasCount(1);
            gradebook.gearMenu(empty, "Excuse/Include Grade");
            assertThat(empty).not().hasClass(EXCUSED);
            assertThat(empty.locator(".gb-flag-excused")).hasCount(0);
        }
    }

    private void saveComment(Locator dialog, String comment) {
        dialog.locator("textarea").fill(comment);
        dialog.locator("input[value='Save Comment']").click();
        assertThat(dialog).isHidden();
    }

    /** Opens the comment of a cell from its icon and returns the popup that shows it. */
    private Locator openComment(Locator icon, String comment) {
        page.keyboard().press("Escape");
        icon.click();
        Locator popup = page.locator(".gb-metadata:visible");
        assertThat(popup.locator("blockquote")).hasText(comment);
        return popup;
    }

    /** 4.01-4.05. */
    @Test
    void courseGradeColumnMenuZeroesEmptyCellsAndShowsTheBreakdown() {
        String siteUrl = site();
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-menu-course", "Student")) {
            gradebook.open(siteUrl);
            List<String> ids = items("X1", "X2");
            gradebook.grade(student.username(), ids.get(0), "80");
            assertThat(gradebook.courseGrade()).containsText("(80%)");

            // 4.01-4.02
            gradebook.gearMenu(gradebook.courseGradeColumn(), "Set Zero Score For Empty Cells");
            Locator dialog = gradebook.dialog();
            assertThat(dialog.locator(".gb-modal-title")).hasText("Set zero score for empty cells");
            assertThat(dialog.locator(".help-block")).containsText("Continuing will assign zero to any grade items that do not"
                + " have a grade. Not zeroing may result in higher course grades than intended.");
            assertThat(dialog.locator(".help-block")).containsText("Clicking Update will assign a grade of zero to all"
                + " ungraded items in this gradebook. This can not be undone!");
            dialog.locator("button").filter(new Locator.FilterOptions().setHasText("Update")).click();
            assertThat(dialog).isHidden(new LocatorAssertions.IsHiddenOptions().setTimeout(30_000));
            gradebook.settle();
            gradebook.filterStudents(student.username());
            assertThat(GradebookUi.value(gradebook.cell(ids.get(1)))).hasText("0");
            assertThat(gradebook.courseGrade()).containsText("(40%)");

            // 4.03
            gradebook.gearMenu(gradebook.courseGradeColumn(), "Show Points");
            // Show Points loads the page again, which may come back without the student filter.
            assertThat(page.locator(".tabulator-cell[data-course-grade-id]").first()).containsText(Pattern.compile("\\d+/\\d+"));
            gradebook.filterStudents(student.username());
            assertThat(gradebook.courseGrade()).containsText("[80/200]");

            // 4.04
            gradebook.gearMenu(gradebook.courseGradeColumn(), "View Course Grade Statistics");
            assertThat(dialog.locator(".gb-modal-title")).hasText("Course Grade Statistics");
            assertThat(dialog.locator("canvas")).isVisible();
            done(dialog).click();
            assertThat(dialog).isHidden();

            // 4.05: everybody has a score once the empty cells are zeroed; the column is only marked while some lack one.
            gradebook.gearMenu(gradebook.courseGradeColumn(), "Course Grade Breakdown");
            assertThat(dialog.locator(".gb-modal-title")).hasText("Course Grade Breakdown");
            assertThat(dialog.locator(".nameColumn")).hasText(new String[] {title("X1"), title("X2")});
            assertThat(dialog.locator("td.totalColumn")).hasText(new String[] {"100", "100"});
            assertThat(dialog.locator("tr:has(.nameColumn) td:nth-child(3)")).hasText(new Pattern[] {
                Pattern.compile("^\\s*(\\d+) / \\1\\s*$"), Pattern.compile("^\\s*(\\d+) / \\1\\s*$")});
            assertThat(dialog.locator("td.totalPoints").last()).hasText("200");
            done(dialog).click();
            assertThat(dialog).isHidden();
        }
    }

    /** 5.01-5.08. */
    @Test
    void courseGradeCellMenuKeepsCommentsAndOverrides() {
        String siteUrl = site();
        try (SakaiHelper.TestUser commented = members.newMember(siteUrl, "gb-menu-comment", "Student");
                SakaiHelper.TestUser overridden = members.newMember(siteUrl, "gb-menu-override", "Student")) {
            gradebook.open(siteUrl);
            List<String> ids = items("X1");
            gradebook.grade(commented.username(), ids.get(0), "80");
            gradebook.grade(overridden.username(), ids.get(0), "70");

            // 5.01-5.05
            gradebook.filterStudents(commented.username());
            Locator courseGrade = gradebook.courseGrade();
            gradebook.gearMenu(courseGrade, "Add/Edit Comment");
            Locator dialog = gradebook.dialog();
            assertThat(dialog.locator(".gb-modal-title")).containsText("Comment for E2E Test (" + commented.username() + ")");
            assertThat(dialog.locator(".gb-modal-title")).containsText("Course Grade");
            saveComment(dialog, "Steady progress");
            Locator icon = courseGrade.locator(".gb-course-comment-notification, .gb-comment-notification").first();
            Locator popup = openComment(icon, "Steady progress");
            popup.locator(".gb-edit-course-grade-comments, .gb-edit-comments").first().click();
            assertThat(dialog.locator("textarea")).hasValue("Steady progress");
            saveComment(dialog, "Steady progress, keep it up");
            // The table may be drawn again without the student filter after a save from the popup.
            gradebook.filterStudents(commented.username());
            openComment(icon, "Steady progress, keep it up");
            page.keyboard().press("Escape");

            // 5.06-5.07
            gradebook.filterStudents(overridden.username());
            courseGrade = gradebook.courseGrade();
            gradebook.gearMenu(courseGrade, "Course Grade Override");
            assertThat(dialog.locator(".gb-modal-title")).hasText("Course Grade Override for E2E Test ("
                + overridden.username() + ")");
            assertThat(dialog.locator("thead th")).hasText(new String[] {"Student Name", "Student ID", "Points",
                "Calculated Grade", "Grade Override"});
            assertThat(dialog.locator("tbody td").nth(1)).hasText(overridden.username());
            assertThat(dialog.locator("tbody td").nth(2)).hasText("70/100");
            dialog.locator("input[name$='overrideGrade']").fill("A");
            dialog.locator("button").filter(new Locator.FilterOptions().setHasText("Save Course Grade Override")).click();
            assertThat(dialog).isHidden();
            gradebook.settle();
            gradebook.filterStudents(overridden.username());
            assertThat(gradebook.courseGrade().locator(".gb-overridden")).containsText("A");

            // 5.08
            gradebook.gearMenu(gradebook.courseGrade(), "Course Grade Override Log");
            assertThat(dialog.locator(".gb-modal-title")).hasText("Course Grade Override Log for E2E Test ("
                + overridden.username() + ")");
            assertThat(dialog.locator(".grade-log-item")).hasCount(1);
            assertThat(dialog.locator(".grade-log-item"))
                .containsText(Pattern.compile("Course Grade set to A by .+ \\(instructor1\\)"));
            done(dialog).click();
            assertThat(dialog).isHidden();
        }
    }
}
