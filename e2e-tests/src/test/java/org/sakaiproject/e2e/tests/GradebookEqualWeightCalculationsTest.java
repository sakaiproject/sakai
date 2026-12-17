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

import com.microsoft.playwright.Locator;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The Gradebook Calculations regression script, tab "Points_Equal_Weight": weighted categories whose items are
 * worth different points, before and after Equal Weight is turned on for every category. The expected figures are
 * those of the Equal_Weight tab of the Sakai_GB_Calculations spreadsheet that the script links to.
 */
class GradebookEqualWeightCalculationsTest extends SakaiUiTestBase {

    private static final String EXAMS = "Exams";
    private static final String HOMEWORK = "Homework";
    private static final String QUIZZES = "Quizzes";
    private static final List<String> CATEGORIES = List.of(HOMEWORK, QUIZZES, EXAMS);
    private static final List<String> TITLES = List.of("HW01", "HW02", "HW03", "HW04", "Quiz01", "Quiz02", "Midterm",
        "Final");
    private static final List<String> POINTS = List.of("25", "30", "35", "40", "50", "100", "100", "200");
    /** The scores of equal_weight_points.csv, one row per student, in the order of the titles. */
    private static final List<List<String>> SCORES = List.of(
        List.of("25", "25", "35", "35", "50", "90", "100", "190"),
        List.of("20", "30", "30", "40", "40", "100", "95", "200"),
        List.of("15", "20", "25", "35", "40", "90", "90", "195"));

    @TempDir
    Path files;

    private GradebookUi gradebook;

    /** equal_weight_points.csv with the students of the course in place of the script's ones. */
    private Path importFile(List<SakaiHelper.TestUser> students) {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < TITLES.size(); i++) {
            items.add(TITLES.get(i) + " [" + POINTS.get(i) + "]");
        }
        return GradebookUi.importFile(files.resolve("equal_weight_points.csv"), items, students, SCORES,
            List.of("Calc, Stu01", "Calc, Stu02", "Calc, Stu03"));
    }

    private static String category(String title) {
        return title.startsWith("HW") ? HOMEWORK : title.startsWith("Quiz") ? QUIZZES : EXAMS;
    }

    private static void assertPercentage(double expected, String text, String what) {
        assertEquals(expected, GradebookUi.percentage(text), 0.005, () -> what + ": " + text);
    }

    /**
     * Checks the course grade and the category averages of each student in the grade table, in the order of
     * {@link #CATEGORIES}, then the grade summary of one of them.
     */
    private void assertGrades(String siteUrl, List<SakaiHelper.TestUser> students, List<Double> courseGrades,
            List<List<Double>> averages, int viewer) {
        for (int s = 0; s < students.size(); s++) {
            String username = students.get(s).username();
            gradebook.filterStudents(username);
            assertPercentage(courseGrades.get(s), gradebook.courseGrade().innerText(), "Course grade of " + username);
            for (int c = 0; c < CATEGORIES.size(); c++) {
                assertPercentage(averages.get(s).get(c),
                    GradebookUi.value(gradebook.categoryCell(CATEGORIES.get(c))).innerText(),
                    CATEGORIES.get(c) + " of " + username);
            }
        }
        gradebook.filterStudents("");

        SakaiHelper.TestUser student = students.get(viewer);
        sakai.login(student.username());
        Locator summary = gradebook.openSummary(siteUrl);
        assertPercentage(courseGrades.get(viewer), summary.locator(".gb-summary-course-grade-value").innerText(),
            "Course grade seen by " + student.username());
        for (int c = 0; c < CATEGORIES.size(); c++) {
            Locator row = summary.locator(".gb-summary-category-row").filter(new Locator.FilterOptions().setHas(
                page.locator(".gb-summary-category-name").getByText(CATEGORIES.get(c),
                    new Locator.GetByTextOptions().setExact(true))));
            assertPercentage(averages.get(viewer).get(c), row.locator(".gb-summary-category-grade").innerText(),
                CATEGORIES.get(c) + " seen by " + student.username());
        }
        sakai.login("instructor1");
        gradebook.open(siteUrl);
    }

    /** Sections A and B. */
    @Test
    void equalWeightAveragesTheItemsOfEachCategory() {
        gradebook = new GradebookUi(page, sakai);
        AssignmentsUi members = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
        String siteUrl = sakai.createEmptyCourse("instructor1", "sakai.gradebookng");
        try (SakaiHelper.TestUser stu01 = members.newMember(siteUrl, "gb-calc-equal-1", "Student", "Stu01", "Calc");
                SakaiHelper.TestUser stu02 = members.newMember(siteUrl, "gb-calc-equal-2", "Student", "Stu02", "Calc");
                SakaiHelper.TestUser stu03 = members.newMember(siteUrl, "gb-calc-equal-3", "Student", "Stu03", "Calc")) {
            List<SakaiHelper.TestUser> students = List.of(stu01, stu02, stu03);
            gradebook.open(siteUrl);
            gradebook.menu("Settings");
            gradebook.settingsSection("Grade Release Rules").getByLabel("Display final course grade to students",
                new Locator.GetByLabelOptions().setExact(true)).check();
            gradebook.saveSettings();

            // A: weighted categories first, then the import, which places each new item in its category.
            gradebook.categories("Categories & weighting", GradebookUi.Category.of(HOMEWORK, "40"),
                GradebookUi.Category.of(QUIZZES, "20"), GradebookUi.Category.of(EXAMS, "40"));
            gradebook.importNewItems(importFile(students), GradebookEqualWeightCalculationsTest::category,
                TITLES.toArray(String[]::new));
            gradebook.open(siteUrl);
            for (String title : TITLES) {
                assertThat(gradebook.column(title)).hasAttribute("data-category-id",
                    gradebook.categoryColumn(category(title)).first().getAttribute("data-category-id"));
            }
            assertGrades(siteUrl, students, List.of(94.26, 94.92, 84.56), List.of(
                List.of(92.31, 93.33, 96.67), List.of(92.31, 93.33, 98.33), List.of(73.08, 86.67, 95.0)), 0);

            // B: Equal Weight for the three categories, where each item then counts the same whatever its points.
            gradebook.menu("Settings");
            gradebook.categoryRule("Equal weight", true);
            for (String name : CATEGORIES) {
                gradebook.categoryEqualWeight(name);
            }
            gradebook.saveSettings();
            gradebook.menu("Grades");
            for (String name : CATEGORIES) {
                assertThat(gradebook.categoryColumn(name).first().locator(".gb-flag-equal-weight")).hasCount(1);
            }
            assertGrades(siteUrl, students, List.of(95.08, 93.57, 83.06), List.of(
                List.of(92.71, 95.0, 97.5), List.of(91.43, 90.0, 97.5), List.of(71.4, 85.0, 93.75)), 2);
        }
    }
}
