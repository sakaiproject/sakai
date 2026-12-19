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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.LoadState;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The Gradebook regression script, tab "Grade Summary Screen": the Grade Summary of a student, its Student Review
 * Mode and the course grade formats of the Grade Release Rules. The item statistics of 1.05 are checked by
 * {@link GradebookMenusTest}.
 */
class GradebookGradeSummaryTest extends SakaiUiTestBase {

    private static final Pattern BLURRED = Pattern.compile("\\bgb-blur\\b");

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

    private String title(String name) {
        return name + " " + id;
    }

    /**
     * 1.01-1.04: five items worth 100 points, the last two not released; the first student gets 90, 50 and 70 in
     * the released ones and a comment, and the second one is excused from the second item.
     */
    private List<String> gradedItems(SakaiHelper.TestUser first, SakaiHelper.TestUser second) {
        List<String> ids = List.of(
            gradebook.addItem(GradebookUi.Item.of(title("G1"), "100")),
            gradebook.addItem(GradebookUi.Item.of(title("G2"), "100")),
            gradebook.addItem(GradebookUi.Item.of(title("G3"), "100")),
            gradebook.addItem(GradebookUi.Item.of(title("G4"), "100").hidden()),
            gradebook.addItem(GradebookUi.Item.of(title("G5"), "100").hidden()));
        gradebook.grade(first.username(), ids.get(0), "90");
        gradebook.grade(first.username(), ids.get(1), "50");
        gradebook.grade(first.username(), ids.get(2), "70");
        Locator commented = gradebook.cell(ids.get(0));
        gradebook.gearMenu(commented, "Add/Edit Comment");
        Locator dialog = gradebook.dialog();
        dialog.locator("textarea").fill("Well done");
        dialog.locator("input[value='Save Comment']").click();
        assertThat(dialog).isHidden();
        gradebook.filterStudents(second.username());
        Locator excused = gradebook.cell(ids.get(1));
        gradebook.gearMenu(excused, "Excuse/Include Grade");
        assertThat(excused).hasClass(Pattern.compile("\\bgb-excused\\b"));
        return ids;
    }

    /** Opens the Grade Summary of the student the filter shows. */
    private Locator openSummary(String username) {
        gradebook.filterStudents(username);
        page.locator(".tabulator-row .gb-view-grade-summary").first().click();
        Locator dialog = gradebook.dialog();
        assertThat(dialog.locator(".gb-modal-title")).containsText("Grade Summary for");
        assertThat(dialog.locator(".gb-modal-title")).containsText("(" + username + ")");
        return dialog;
    }

    private Locator tab(Locator dialog, String name) {
        return dialog.locator(".nav-link").filter(new Locator.FilterOptions().setHasText(name));
    }

    private Locator itemTitles(Locator dialog) {
        return dialog.locator(".gb-summary-grade-title");
    }

    private Locator courseGrade(Locator dialog) {
        return dialog.locator(".gb-summary-course-grade-value > span").first();
    }

    /** Sorts the table of the summary by a column, by its heading. */
    private void sortBy(Locator dialog, String heading) {
        dialog.locator("#gradeSummaryTable thead th").getByText(heading, new Locator.GetByTextOptions().setExact(true)).click();
    }

    /** 2.01-2.11. */
    @Test
    void gradeSummaryAndStudentReviewModeShowWhatTheStudentWouldSee() {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        String name = "Summary" + id;
        // Next Student follows the whole class list, so the last names sort next to each other in any roster.
        try (SakaiHelper.TestUser first = members.newMember(siteUrl, "gb-summary-a", "Student", name, "Pair" + id + "A");
                SakaiHelper.TestUser second = members.newMember(siteUrl, "gb-summary-b", "Student", name, "Pair" + id + "B")) {
            gradebook.open(siteUrl);
            gradedItems(first, second);

            // 2.01
            gradebook.menu("Settings");
            Locator release = gradebook.settingsSection("Grade Release Rules");
            assertThat(release.getByLabel("Display final course grade to students")).not().isChecked();
            gradebook.open(siteUrl);

            // 2.02
            Locator dialog = openSummary(first.username());
            assertThat(tab(dialog, "Grade Summary")).hasClass(Pattern.compile("\\bcurrent\\b"));
            assertThat(courseGrade(dialog)).hasText("C- (70%)");
            assertThat(itemTitles(dialog)).hasText(new String[] {title("G1"), title("G2"), title("G3"), title("G4"), title("G5")});
            assertThat(dialog.locator(".gb-summary-grade-score-raw")).hasText(new String[] {"90", "50", "70", "-", "-"});
            assertThat(dialog.locator(".gb-summary-grade-comments")).hasText(new String[] {"Well done", "", "", "", ""});
            for (int i = 0; i < 5; i++) {
                assertThat(dialog.locator(".gb-summary-grade-row").nth(i).locator(".gb-flag-not-released")).hasCount(i < 3 ? 0 : 1);
            }

            // 2.03: the ungraded items come first going up.
            sortBy(dialog, "Grade");
            assertThat(itemTitles(dialog)).hasText(new String[] {title("G4"), title("G5"), title("G2"), title("G3"), title("G1")});
            sortBy(dialog, "Grade");
            assertThat(itemTitles(dialog).first()).hasText(title("G1"));
            sortBy(dialog, "Gradebook Item");
            assertThat(itemTitles(dialog)).hasText(new String[] {title("G1"), title("G2"), title("G3"), title("G4"), title("G5")});

            // 2.04: Print writes the summary to a new window; it is caught here so no print dialog opens.
            page.evaluate("() => { window.__printed = ''; window.open = () => ({"
                + " document: { open() {}, write(html) { window.__printed += html; }, close() {},"
                + " head: { insertAdjacentHTML() {} } }, focus() {}, print() {}, close() {} }); }");
            dialog.locator(".gb-summary-print").click();
            String printed = (String) page.evaluate("() => window.__printed");
            assertTrue(printed.contains("Grade Summary for") && printed.contains(first.username())
                && printed.contains(title("G1")) && printed.contains("Well done"), printed);

            // 2.05
            dialog.locator(".gb-summary-next-student").click();
            assertThat(dialog.locator(".gb-modal-title")).containsText("(" + second.username() + ")");
            assertThat(dialog.locator(".gb-summary-grade-row").nth(1).locator(".gb-flag-excused")).hasCount(1);

            // 2.06
            tab(dialog, "Student Review Mode").click();
            assertThat(tab(dialog, "Student Review Mode")).hasClass(Pattern.compile("\\bcurrent\\b"));
            assertThat(page.locator("#gradeTableWrapper")).hasClass(BLURRED);
            assertThat(itemTitles(dialog)).hasText(new String[] {title("G1"), title("G2"), title("G3")});
            assertThat(courseGrade(dialog)).hasText("Not Yet Released");

            // 2.07
            sortBy(dialog, "Gradebook Item");
            sortBy(dialog, "Gradebook Item");
            assertThat(itemTitles(dialog)).hasText(new String[] {title("G3"), title("G2"), title("G1")});

            // 2.08: the student navigation only shows in the Grade Summary tab, not in Student Review Mode.
            assertThat(dialog.locator(".gb-summary-previous-student")).hasCount(0);
            tab(dialog, "Grade Summary").click();
            dialog.locator(".gb-summary-previous-student").click();
            assertThat(dialog.locator(".gb-modal-title")).containsText("(" + first.username() + ")");
            tab(dialog, "Student Review Mode").click();
            assertThat(tab(dialog, "Student Review Mode")).hasClass(Pattern.compile("\\bcurrent\\b"));
            assertThat(dialog.locator(".gb-summary-grade-score-raw")).hasText(new String[] {"90", "50", "70"});

            // 2.09-2.10
            dialog.locator(".gb-summary-fake-close").click();
            Locator confirmation = page.locator(".gb-grade-summary-close-confirmation");
            assertThat(confirmation.locator(".modal-title")).hasText("You are about to leave Student Review mode.");
            assertThat(confirmation.locator(".modal-body")).hasText("Unreleased grades and other students' data will become visible.");
            // Bootstrap ignores a close while the dialog is still fading in, and it moves the focus to Cancel once shown.
            assertThat(confirmation.locator(".btn-student-summary-cancel")).isFocused();
            confirmation.locator(".btn-student-summary-cancel").click();
            assertThat(confirmation).hasCount(0);
            assertThat(dialog).isVisible();
            assertThat(page.locator("#gradeTableWrapper")).hasClass(BLURRED);

            // 2.11
            tab(dialog, "Grade Summary").click();
            assertThat(tab(dialog, "Grade Summary")).hasClass(Pattern.compile("\\bcurrent\\b"));
            assertThat(page.locator("#gradeTableWrapper")).not().hasClass(BLURRED);
            dialog.locator(".gb-summary-close").click();
            assertThat(dialog).isHidden();
            assertThat(page.locator(".gb-view-grade-summary").first()).isVisible();
        }
    }

    /** 3.01-3.11. */
    @Test
    void releasedCourseGradeShowsTheChosenFormats() {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser first = members.newMember(siteUrl, "gb-summary-format-a", "Student");
                SakaiHelper.TestUser second = members.newMember(siteUrl, "gb-summary-format-b", "Student")) {
            gradebook.open(siteUrl);
            gradedItems(first, second);

            // 3.01-3.04
            Locator release = releaseRules();
            release.getByLabel("Display final course grade to students").check();
            assertThat(release.getByLabel("Letter Grade")).isChecked();
            assertThat(release.getByLabel("Percentage")).isChecked();
            assertThat(release.getByLabel("Points")).not().isChecked();
            page.waitForLoadState(LoadState.NETWORKIDLE);
            gradebook.saveSettings();
            assertCourseGrade(siteUrl, first, "C- (70%)", "C- (70%)");

            // 3.05-3.07
            release = releaseRules();
            release.getByLabel("Letter Grade").uncheck();
            page.waitForLoadState(LoadState.NETWORKIDLE);
            gradebook.saveSettings();
            assertCourseGrade(siteUrl, first, "C- (70%)", "70%");

            // 3.08
            release = releaseRules();
            release.getByLabel("Percentage").uncheck();
            page.waitForLoadState(LoadState.NETWORKIDLE);
            page.locator(".act button.active").first().click();
            // The panel shows the same warning before the save, so it is checked among the messages of the save.
            assertThat(page.locator(".messageError").getByText(
                "Display course grade is selected but you haven't selected any formatting options.")).isVisible();
            // The Settings page is loaded again from the tool, as its menu link does not leave the page.
            gradebook.open(siteUrl);
            release = releaseRules();
            assertThat(release.getByLabel("Percentage")).isChecked();

            // 3.09-3.11
            for (String format : List.of("Letter Grade", "Percentage", "Points")) {
                release.getByLabel(format).check();
                page.waitForLoadState(LoadState.NETWORKIDLE);
            }
            gradebook.saveSettings();
            assertCourseGrade(siteUrl, first, "C- (70%) [210/300]", "C- (70%) [210/300]");
        }
    }

    private Locator releaseRules() {
        gradebook.menu("Settings");
        return gradebook.settingsSection("Grade Release Rules");
    }

    /** Closing the item statistics opened from Student Review Mode closes only them, without the leave confirmation. */
    @Test
    void closingStatisticsInStudentReviewModeKeepsTheSummaryOpen() {
        // A single student keeps the next and previous student links of the summary out of the way.
        String siteUrl = sakai.createEmptyCourse("instructor1", "sakai.gradebookng");
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-summary-stats", "Student")) {
            gradebook.open(siteUrl);
            String item = gradebook.addItem(GradebookUi.Item.of(title("Stats"), "100"));
            gradebook.grade(student.username(), item, "90");

            Locator dialog = openSummary(student.username());
            tab(dialog, "Student Review Mode").click();
            assertThat(tab(dialog, "Student Review Mode")).hasClass(Pattern.compile("\\bcurrent\\b"));
            dialog.locator("#gradeSummaryTable .gb-summary-grade-stats").first().click();
            Locator stats = dialog.locator(".gb-modal-dialog");
            assertThat(stats.locator(".gb-modal-title")).hasText("Grade Statistics for " + title("Stats"));

            stats.locator(".gb-modal-close").click();
            assertThat(stats).hasCount(0);
            assertThat(page.locator(".gb-grade-summary-close-confirmation")).hasCount(0);
            assertThat(tab(dialog, "Student Review Mode")).hasClass(Pattern.compile("\\bcurrent\\b"));

            // The summary's own close still asks before leaving Student Review Mode.
            dialog.locator(".gb-modal-close").click();
            assertThat(page.locator(".gb-grade-summary-close-confirmation .btn-student-summary-cancel")).isFocused();
        }
    }

    /**
     * Checks the course grade the Grade Summary and its Student Review Mode show for a student: the instructor
     * always sees the letter and the percentage, and the points once they are released.
     */
    private void assertCourseGrade(String siteUrl, SakaiHelper.TestUser student, String inSummary, String inReviewMode) {
        gradebook.open(siteUrl);
        Locator dialog = openSummary(student.username());
        assertThat(courseGrade(dialog)).hasText(inSummary);
        tab(dialog, "Student Review Mode").click();
        assertThat(tab(dialog, "Student Review Mode")).hasClass(Pattern.compile("\\bcurrent\\b"));
        assertThat(courseGrade(dialog)).hasText(inReviewMode);
        tab(dialog, "Grade Summary").click();
        assertThat(tab(dialog, "Grade Summary")).hasClass(Pattern.compile("\\bcurrent\\b"));
        dialog.locator(".gb-summary-close").click();
        assertThat(dialog).isHidden();
    }
}
