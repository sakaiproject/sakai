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

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.LoadState;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The Gradebook regression script, tab "Settings": its accordion, the grade entry in percentages, the release
 * of the course grade and of the statistics to students, and the grading schema.
 */
class GradebookSettingsTest extends SakaiUiTestBase {

    private static final String DISPLAY_COURSE_GRADE = "Display final course grade to students";

    private GradebookUi gradebook;
    private AssignmentsUi members;
    private String id;
    private String siteUrl;

    @BeforeEach
    void logIn() {
        gradebook = new GradebookUi(page, sakai);
        members = new AssignmentsUi(page, sakai);
        id = sakai.randomId();
        sakai.login("instructor1");
    }

    /** Four items of 50 points; the student gets 40, 30, 45 and 35 of them, 150 of 200 or 75%. */
    private List<String> gradedItems(SakaiHelper.TestUser student) {
        gradebook.open(siteUrl);
        List<String> items = List.of(
            gradebook.addItem(GradebookUi.Item.of("GB1 " + id, "50")),
            gradebook.addItem(GradebookUi.Item.of("GB2 " + id, "50")),
            gradebook.addItem(GradebookUi.Item.of("GB3 " + id, "50")),
            gradebook.addItem(GradebookUi.Item.of("GB4 " + id, "50")));
        List<String> scores = List.of("40", "30", "45", "35");
        for (int i = 0; i < items.size(); i++) {
            gradebook.grade(student.username(), items.get(i), scores.get(i));
        }
        return items;
    }

    private Locator section(String name) {
        gradebook.menu("Settings");
        return gradebook.settingsSection(name);
    }

    private Locator accordionButtons() {
        return page.locator(".accordion button[aria-controls]");
    }

    /** Sets the checkboxes of the Grade Release Rules and saves them. */
    private void releaseCourseGrade(boolean display, String... formats) {
        Locator release = section("Grade Release Rules");
        release.getByLabel(DISPLAY_COURSE_GRADE).setChecked(display);
        page.waitForLoadState(LoadState.NETWORKIDLE);
        if (display) {
            for (String format : List.of("Letter Grade", "Percentage", "Points")) {
                release.getByLabel(format).setChecked(List.of(formats).contains(format));
                page.waitForLoadState(LoadState.NETWORKIDLE);
            }
        }
        gradebook.saveSettings();
    }

    private GradebookUi signInToStudentGradebook(BrowserContext studentContext, SakaiHelper.TestUser student) {
        Page studentPage = studentContext.newPage();
        SakaiHelper studentSakai = new SakaiHelper(studentPage, SakaiEnvironment.baseUrl(), studentContext.request());
        studentSakai.login(student.username());
        return new GradebookUi(studentPage, studentSakai);
    }

    /** The course grade the student sees in their Gradebook. */
    private Locator studentCourseGrade(GradebookUi studentGradebook) {
        return studentGradebook.openSummary(siteUrl).locator(".gb-summary-course-grade-value");
    }

    private void instructorCourseGrade(SakaiHelper.TestUser student, String expected) {
        gradebook.menu("Grades");
        gradebook.filterStudents(student.username());
        assertThat(gradebook.courseGrade()).containsText(expected);
    }

    /** 1.01-1.03 and 5.01-5.03. */
    @Test
    void accordionOpensEverySectionAndTheGradingSchemaChangesTheCourseGrade() {
        siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-settings-schema", "Student")) {
            gradedItems(student);
            gradebook.filterStudents(student.username());
            assertThat(gradebook.courseGrade()).containsText("C (75%)");

            // 1.01-1.03
            gradebook.menu("Settings");
            Locator buttons = accordionButtons();
            assertThat(buttons).hasText(new String[] {"Grade Entry", "Grade Release Rules", "Statistics",
                "Categories & Weighting", "Grading Schema"});
            for (Locator button : buttons.all()) {
                assertThat(button).hasAttribute("aria-expanded", "false");
                button.click();
                assertThat(button).hasAttribute("aria-expanded", "true");
                assertThat(page.locator("#" + button.getAttribute("aria-controls"))).isVisible();
                button.click();
                assertThat(button).hasAttribute("aria-expanded", "false");
            }
            page.getByText("Expand All").first().click();
            for (Locator button : buttons.all()) {
                assertThat(button).hasAttribute("aria-expanded", "true");
            }
            page.getByText("Collapse All").first().click();
            for (Locator button : buttons.all()) {
                assertThat(button).hasAttribute("aria-expanded", "false");
            }

            // 5.01-5.03: 75% is a C until B- starts there.
            Locator schema = gradebook.settingsSection("Grading Schema");
            assertThat(schema.locator("#gradingschemaType option:checked")).hasText("Letter Grades with +/-");
            Locator bMinus = schema.locator("#table-grading-schema tbody tr")
                .filter(new Locator.FilterOptions().setHas(page.locator("input[name$=':grade'][value='B-']")));
            assertThat(bMinus.locator("input[name$=':minPercent']")).hasValue("80");
            bMinus.locator("input[name$=':minPercent']").fill("75");
            page.keyboard().press("Tab");
            page.waitForLoadState(LoadState.NETWORKIDLE);
            gradebook.saveSettings();
            gradebook.menu("Grades");
            gradebook.filterStudents(student.username());
            assertThat(gradebook.courseGrade()).containsText("B- (75%)");
        }
    }

    /** 2.01-3.16. */
    @Test
    void percentagesKeepTheScoresAndStudentsSeeTheReleasedCourseGradeFormats() {
        siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-settings-release", "Student");
             BrowserContext studentContext = newBrowserContext()) {
            // 2.01-2.02
            List<String> items = gradedItems(student);
            gradebook.filterStudents(student.username());
            assertThat(gradebook.courseGrade()).containsText("C (75%)");

            // 3.01-3.03
            Locator entry = section("Grade Entry");
            assertThat(entry.getByLabel("Points", new Locator.GetByLabelOptions().setExact(true))).isChecked();
            entry.getByLabel("Percentages", new Locator.GetByLabelOptions().setExact(true)).check();
            page.waitForLoadState(LoadState.NETWORKIDLE);
            gradebook.saveSettings();
            gradebook.menu("Grades");
            gradebook.filterStudents(student.username());
            assertThat(GradebookUi.value(gradebook.cell(items.get(0)))).hasText("80%");
            assertThat(GradebookUi.value(gradebook.cell(items.get(1)))).hasText("60%");
            assertThat(gradebook.courseGrade()).containsText("C (75%)");

            // 3.04
            GradebookUi studentGradebook = signInToStudentGradebook(studentContext, student);
            Locator summary = studentGradebook.openSummary(siteUrl);
            assertThat(summary.locator(".gb-summary-course-grade-value")).hasText("-");
            assertThat(summary.locator("#gradeSummaryTable tbody tr").first()).containsText("80");

            // 3.05-3.10: Letter Grade and Percentage come already checked, so Percentage is unchecked.
            Locator release = section("Grade Release Rules");
            assertThat(release.getByLabel("Display released Gradebook items to students")).isChecked();
            assertThat(release.getByLabel(DISPLAY_COURSE_GRADE)).not().isChecked();
            releaseCourseGrade(true, "Letter Grade");
            instructorCourseGrade(student, "C (75%)");
            assertThat(studentCourseGrade(studentGradebook)).hasText("C");

            // 3.11-3.12
            releaseCourseGrade(true, "Letter Grade", "Percentage");
            assertThat(studentCourseGrade(studentGradebook)).hasText("C (75%)");

            // 3.13-3.14
            releaseCourseGrade(true, "Letter Grade", "Percentage", "Points");
            assertThat(studentCourseGrade(studentGradebook)).hasText("C (75%) [150/200]");

            // 3.15-3.16
            releaseCourseGrade(false);
            assertThat(studentCourseGrade(studentGradebook)).hasText("-");
        }
    }

    /** 4.01-4.07. */
    @Test
    void statisticsAreShownToStudentsOnlyWhenReleased() {
        siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-settings-stats", "Student");
             BrowserContext studentContext = newBrowserContext()) {
            gradedItems(student);
            String first = "GB1 " + id;

            // 4.01-4.02: both statistics are on by default, but the course grade is not displayed.
            Locator stats = section("Statistics");
            assertThat(stats.getByLabel("Display Gradebook item statistics to students")).isChecked();
            assertThat(stats.getByLabel("Display course grade statistics to students")).isChecked();
            GradebookUi studentGradebook = signInToStudentGradebook(studentContext, student);
            Locator summary = studentGradebook.openSummary(siteUrl);
            Locator itemStats = summary.locator("#gradeSummaryTable .gb-summary-grade-stats");
            assertThat(itemStats).hasCount(4);
            assertThat(courseGradeStats(summary)).hasCount(0);
            itemStats.first().click();
            Locator dialog = studentGradebook.dialog();
            assertThat(dialog.locator(".gb-modal-title")).hasText("Grade Statistics for " + first);
            assertThat(dialog.locator("canvas")).isVisible();
            dialog.locator(".gb-modal-close").click();
            assertThat(dialog).isHidden();

            // 4.03-4.04
            stats = section("Statistics");
            stats.getByLabel("Display Gradebook item statistics to students").uncheck();
            stats.getByLabel("Display course grade statistics to students").uncheck();
            page.waitForLoadState(LoadState.NETWORKIDLE);
            gradebook.saveSettings();
            summary = studentGradebook.openSummary(siteUrl);
            assertThat(summary.locator("#gradeSummaryTable tbody tr")).hasCount(4);
            assertThat(summary.locator(".gb-summary-grade-stats")).hasCount(0);

            // 4.05-4.07
            stats = section("Statistics");
            stats.getByLabel("Display course grade statistics to students").check();
            page.waitForLoadState(LoadState.NETWORKIDLE);
            gradebook.saveSettings();
            releaseCourseGrade(true, "Letter Grade", "Points");
            summary = studentGradebook.openSummary(siteUrl);
            assertThat(summary.locator("#gradeSummaryTable .gb-summary-grade-stats")).hasCount(0);
            assertThat(courseGradeStats(summary)).isVisible();
            courseGradeStats(summary).click();
            dialog = studentGradebook.dialog();
            assertThat(dialog.locator(".gb-modal-title")).hasText("Course Grade Statistics");
            assertThat(dialog.locator("canvas")).isVisible();
        }
    }

    private Locator courseGradeStats(Locator summary) {
        return summary.locator(".gb-summary-grade-stats:not(#gradeSummaryTable *)");
    }
}
