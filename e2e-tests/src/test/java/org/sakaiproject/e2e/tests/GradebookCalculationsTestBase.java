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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The steps that the "Points" and "Percent" tabs of the Gradebook Calculations regression script share: a gradebook
 * of three students with the script's eight items, first without categories, then with categories and their drop
 * and keep rules, unweighted (sections A-F) and weighted (sections G-K). Both tabs expect the same figures, those of
 * the Sakai_GB_Calculations spreadsheet that the script links to, which the script's screenshots show. The grade
 * table is checked for every student after each section, and the grade summary for one of them, a different one
 * each time, as logging each student in after every section would make the tests much longer.
 */
abstract class GradebookCalculationsTestBase extends SakaiUiTestBase {

    private static final String EXAMS = "Exams";
    private static final String HOMEWORK = "Homework";
    private static final String QUIZZES = "Quizzes";
    /** The names of the students as the import file gives them. */
    private static final List<String> NAMES = List.of("Calc, Stu01", "Calc, Stu02", "Calc, Stu03");
    private static final List<String> HOMEWORK_ITEMS = List.of("HW01", "HW02", "HW03", "HW04");

    /**
     * A tab of the script: its import file, the grade entry of the Gradebook (null for points), the items of the
     * file with their points, the scores of each student in the order of the items ("" is no score), the mean of
     * each item in its statistics, the total of Homework before it drops scores, and a prefix for the accounts.
     */
    record Script(String file, String gradeEntry, List<String> titles, List<String> points, List<List<String>> scores,
            List<String> means, String homeworkTotal, String prefix) {
    }

    /** The tab of the script that the subclass tests. */
    abstract Script script();

    @TempDir
    Path files;

    private final Map<String, StudentView> studentSessions = new HashMap<>();
    private GradebookUi gradebook;
    private AssignmentsUi members;

    /**
     * What a section expects of each student: the course grade, the Homework average and the Homework items it
     * drops. Exams and Quizzes keep the same averages in every section.
     */
    private record Expected(List<Double> courseGrades, List<Double> homework, List<List<String>> dropped) {
    }

    @BeforeEach
    void logIn() {
        gradebook = new GradebookUi(page, sakai);
        members = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
    }

    /** A course with the Gradebook only, whose course grade the students see. */
    private String course() {
        String siteUrl = sakai.createEmptyCourse("instructor1", "sakai.gradebookng");
        gradebook.open(siteUrl);
        gradebook.menu("Settings");
        gradebook.settingsSection("Grade Release Rules").getByLabel("Display final course grade to students",
            new Locator.GetByLabelOptions().setExact(true)).check();
        if (script().gradeEntry() != null) {
            gradebook.settingsSection("Grade Entry").getByLabel(script().gradeEntry(),
                new Locator.GetByLabelOptions().setExact(true)).check();
        }
        gradebook.saveSettings();
        return siteUrl;
    }

    /** The import file of the script with the students of the course in place of the script's ones. */
    private Path importFile(List<SakaiHelper.TestUser> students) {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < script().titles().size(); i++) {
            items.add(script().titles().get(i) + " [" + script().points().get(i) + "]");
        }
        return GradebookUi.importFile(files.resolve(script().file()), items, students, script().scores(), NAMES);
    }

    /** A score as the grade table shows it, with a percent sign in a gradebook of percentages. */
    private String shown(String score) {
        return score.isEmpty() || script().gradeEntry() == null ? score : score + "%";
    }

    private static void assertPercentage(double expected, String text, String what) {
        assertEquals(expected, GradebookUi.percentage(text), 0.005, () -> what + ": " + text);
    }

    /** Moves the imported items to their categories, all of them counted in the course grade. */
    private void moveToCategories() {
        for (int i = 0; i < script().titles().size(); i++) {
            String title = script().titles().get(i);
            String category = title.startsWith("HW") ? HOMEWORK : title.startsWith("Quiz") ? QUIZZES : EXAMS;
            Locator dialog = gradebook.editItem(title);
            gradebook.fillItem(dialog, GradebookUi.Item.of(title, script().points().get(i)).inCategory(category));
            gradebook.saveItem(dialog);
        }
    }

    /** Checks the Grades page of the instructor for each student. */
    private void assertGrades(List<SakaiHelper.TestUser> students, Expected expected, boolean categories) {
        gradebook.menu("Grades");
        for (int s = 0; s < students.size(); s++) {
            String username = students.get(s).username();
            gradebook.filterStudents(username);
            assertPercentage(expected.courseGrades().get(s), gradebook.courseGrade().innerText(), "Course grade of " + username);
            if (categories) {
                assertPercentage(List.of(87.5, 67.5, 50.0).get(s), GradebookUi.value(gradebook.categoryCell(EXAMS)).innerText(),
                    "Exams of " + username);
                assertPercentage(expected.homework().get(s), GradebookUi.value(gradebook.categoryCell(HOMEWORK)).innerText(),
                    "Homework of " + username);
                assertPercentage(List.of(95.0, 75.0, 60.0).get(s), GradebookUi.value(gradebook.categoryCell(QUIZZES)).innerText(),
                    "Quizzes of " + username);
                for (String item : HOMEWORK_ITEMS) {
                    Locator cell = gradebook.cell(gradebook.itemId(item));
                    if (expected.dropped().get(s).contains(item)) {
                        assertThat(cell).hasClass(Pattern.compile("\\bgb-dropped-grade-cell\\b"));
                    } else {
                        assertThat(cell).not().hasClass(Pattern.compile("\\bgb-dropped-grade-cell\\b"));
                    }
                }
            }
        }
        gradebook.filterStudents("");
    }

    private record StudentView(Page page, GradebookUi gradebook) {
    }

    private StudentView loginStudent(String username) {
        BrowserContext session = newBrowserContext();
        try {
            Page studentPage = session.newPage();
            SakaiHelper helper = new SakaiHelper(studentPage, SakaiEnvironment.baseUrl(), session.request());
            helper.login(username);
            return new StudentView(studentPage, new GradebookUi(studentPage, helper));
        } catch (RuntimeException | Error failure) {
            session.close();
            throw failure;
        }
    }

    @AfterEach
    void closeStudentSessions() {
        studentSessions.values().forEach(view -> view.page().context().close());
    }

    /** Keep the instructor on Grades and fetch a fresh summary in the student's own session. */
    private void assertStudentView(String siteUrl, SakaiHelper.TestUser student, double courseGrade, Double homework) {
        StudentView view = studentSessions.computeIfAbsent(student.username(), this::loginStudent);
        Locator summary = view.gradebook().openSummary(siteUrl);
        assertPercentage(courseGrade, summary.locator(".gb-summary-course-grade-value").innerText(),
            "Course grade seen by " + student.username());
        if (homework != null) {
            Locator row = summary.locator(".gb-summary-category-row").filter(new Locator.FilterOptions().setHas(
                view.page().locator(".gb-summary-category-name").getByText(HOMEWORK, new Locator.GetByTextOptions().setExact(true))));
            assertPercentage(homework, row.locator(".gb-summary-category-grade").innerText(),
                "Homework seen by " + student.username());
        }
    }

    /** The Homework heading: its total, "n/a" once it drops scores, and the rules it shows. */
    private void assertHomeworkHeading(String total, String... rules) {
        Locator heading = gradebook.categoryColumn(HOMEWORK);
        assertThat(heading.locator(".gb-total-points")).hasText(total);
        assertThat(heading.locator(".gb-drop-info")).hasText(rules);
    }

    /** Changes the category rules on the Settings page, saves them and goes back to the grade table. */
    private void changeRules(Runnable change) {
        gradebook.menu("Settings");
        change.run();
        gradebook.saveSettings();
        gradebook.menu("Grades");
    }

    /** Sections A-F. */
    @Test
    void unweightedCategoriesAndDropRules() {
        String siteUrl = course();
        try (SakaiHelper.TestUser stu01 = members.newMember(siteUrl, script().prefix() + "-1", "Student", "Stu01", "Calc");
                SakaiHelper.TestUser stu02 = members.newMember(siteUrl, script().prefix() + "-2", "Student", "Stu02", "Calc");
                SakaiHelper.TestUser stu03 = members.newMember(siteUrl, script().prefix() + "-3", "Student", "Stu03", "Calc")) {
            List<SakaiHelper.TestUser> students = List.of(stu01, stu02, stu03);

            // A: import without categories, then the item and course grade statistics.
            gradebook.importNewItems(importFile(students), script().titles().toArray(String[]::new));
            gradebook.open(siteUrl);
            for (int s = 0; s < students.size(); s++) {
                gradebook.filterStudents(students.get(s).username());
                for (int i = 0; i < script().titles().size(); i++) {
                    assertThat(GradebookUi.value(gradebook.cell(gradebook.itemId(script().titles().get(i)))))
                        .hasText(shown(script().scores().get(s).get(i)));
                }
            }
            gradebook.filterStudents("");
            Expected none = new Expected(List.of(89.0, 70.0, 53.33), null, null);
            assertGrades(students, none, false);
            for (int i = 0; i < script().titles().size(); i++) {
                String title = script().titles().get(i);
                gradebook.itemMenu(title, "View Grade Statistics");
                Locator dialog = gradebook.dialog();
                Map<String, String> statistics = GradebookUi.statistics(dialog);
                List<Double> scores = script().scores().stream().map(row -> row.get(script().titles().indexOf(title))).filter(s -> !s.isEmpty())
                    .map(Double::valueOf).toList();
                assertEquals(script().means().get(i), statistics.get("Average (mean) grade"), () -> title + " " + statistics);
                assertEquals(String.format(Locale.ROOT, "%.2f", scores.stream().mapToDouble(Double::doubleValue).min().orElseThrow()),
                    statistics.get("Lowest grade"), () -> title + " " + statistics);
                assertEquals(String.format(Locale.ROOT, "%.2f", scores.stream().mapToDouble(Double::doubleValue).max().orElseThrow()),
                    statistics.get("Highest grade"), () -> title + " " + statistics);
                assertEquals(String.valueOf(scores.size()), statistics.get("Total graded"), () -> title + " " + statistics);
                dialog.locator("input[value='Done']").click();
                assertThat(dialog).isHidden();
            }
            gradebook.gearMenu(gradebook.courseGradeColumn(), "View Course Grade Statistics");
            Locator dialog = gradebook.dialog();
            Map<String, String> statistics = GradebookUi.statistics(dialog);
            assertEquals("70.78", statistics.get("Average (mean) grade"), () -> "Course grade statistics " + statistics);
            dialog.locator("input[value='Done']").click();
            assertThat(dialog).isHidden();
            assertStudentView(siteUrl, stu01, 89.0, null);

            // B: categories only; every item is moved to its category, which leaves the course grades as they were.
            gradebook.categories("Categories only", GradebookUi.Category.of(HOMEWORK, "0"),
                GradebookUi.Category.of(QUIZZES, "0"), GradebookUi.Category.of(EXAMS, "0"));
            gradebook.menu("Grades");
            moveToCategories();
            gradebook.groupByCategory(true);
            // Each category average follows the items of its category. While SAK-47558 is open, items of a category
            // that were not imported next to each other (Final and Midterm in the Points file) split it in two, each
            // part with its own average.
            // Wicket has already updated the toggle while Tabulator is still building the headers.
            assertThat(gradebook.itemTitles()).hasCount(script().titles().size());
            List<String> columns = page.locator(".tabulator-headers .tabulator-col[data-column-type]")
                .evaluateAll("columns => columns.map(column => column.dataset.columnType + ':' + column.dataset.categoryId)")
                instanceof List<?> list ? list.stream().map(String::valueOf).toList() : List.of();
            assertEquals(script().titles().size(), columns.stream().filter(column -> column.startsWith("assignment:")).count());
            long averages = columns.stream().filter(column -> column.startsWith("category:")).count();
            assertTrue(averages == 3 || averages == 4, () -> "Category columns " + columns);
            for (int i = 0; i < columns.size(); i++) {
                if (columns.get(i).startsWith("category:")) {
                    int at = i;
                    assertTrue(i > 0 && columns.get(i - 1).equals(columns.get(i).replace("category:", "assignment:")),
                        () -> "Category column " + at + " does not follow its items: " + columns);
                }
            }
            assertHomeworkHeading(script().homeworkTotal());
            assertGrades(students, new Expected(List.of(89.0, 70.0, 53.33), List.of(86.0, 70.0, 53.33),
                List.of(List.of(), List.of(), List.of())), true);
            assertStudentView(siteUrl, stu02, 70.0, 70.0);

            // C: Drop Highest 1 on Homework.
            changeRules(() -> {
                gradebook.categoryRule("Drop highest", true);
                gradebook.categoryRuleValue(HOMEWORK, "Drop highest", "1");
            });
            // The script expects a smaller total (or relative weight), but a category that drops scores shows none.
            assertHomeworkHeading("n/a", "Drop Highest: 1");
            assertGrades(students, new Expected(List.of(88.27, 68.0, 50.0), List.of(81.33, 60.0, 40.0),
                List.of(List.of("HW01"), List.of("HW01"), List.of("HW01"))), true);
            assertStudentView(siteUrl, stu03, 50.0, 40.0);

            // D: Drop Lowest 1 as well.
            changeRules(() -> {
                gradebook.categoryRule("Drop lowest", true);
                gradebook.categoryRuleValue(HOMEWORK, "Drop lowest", "1");
            });
            assertHomeworkHeading("n/a", "Drop Highest: 1", "Drop Lowest: 1");
            assertGrades(students, new Expected(List.of(89.43, 70.0, 54.29), List.of(86.0, 70.0, 60.0),
                List.of(List.of("HW01", "HW04"), List.of("HW01", "HW04"), List.of("HW01", "HW03"))), true);
            assertStudentView(siteUrl, stu01, 89.43, 86.0);

            // E: Drop Lowest only.
            changeRules(() -> gradebook.categoryRule("Drop highest", false));
            assertHomeworkHeading("n/a", "Drop Lowest: 1");
            assertGrades(students, new Expected(List.of(90.13, 72.0, 57.5), List.of(90.67, 80.0, 70.0),
                List.of(List.of("HW04"), List.of("HW04"), List.of("HW03"))), true);
            assertStudentView(siteUrl, stu02, 72.0, 80.0);

            // F: Keep Highest 2 in place of Drop Lowest.
            changeRules(() -> gradebook.categoryRule("Drop lowest", false));
            changeRules(() -> {
                gradebook.categoryRule("Keep highest", true);
                gradebook.categoryRuleValue(HOMEWORK, "Keep highest", "2");
            });
            assertHomeworkHeading("n/a", "Keep Highest: 2");
            assertGrades(students, new Expected(List.of(90.86, 72.86, 57.5), List.of(96.0, 90.0, 70.0),
                List.of(List.of("HW03", "HW04"), List.of("HW03", "HW04"), List.of("HW03"))), true);
            assertStudentView(siteUrl, stu03, 57.5, 70.0);
        }
    }

    /**
     * Sections G-K. The script reaches G from the end of F; here the items are imported into a new course and
     * moved to the weighted categories, which gives the same Gradebook without the Keep Highest rule.
     */
    @Test
    void weightedCategoriesAndDropRules() {
        String siteUrl = course();
        try (SakaiHelper.TestUser stu01 = members.newMember(siteUrl, script().prefix() + "-weighted-1", "Student", "Stu01", "Calc");
                SakaiHelper.TestUser stu02 = members.newMember(siteUrl, script().prefix() + "-weighted-2", "Student", "Stu02", "Calc");
                SakaiHelper.TestUser stu03 = members.newMember(siteUrl, script().prefix() + "-weighted-3", "Student", "Stu03", "Calc")) {
            List<SakaiHelper.TestUser> students = List.of(stu01, stu02, stu03);
            gradebook.importNewItems(importFile(students), script().titles().toArray(String[]::new));

            // G: Exams 40%, Homework 40% and Quizzes 20%.
            gradebook.open(siteUrl);
            gradebook.categories("Categories & weighting", GradebookUi.Category.of(HOMEWORK, "40"),
                GradebookUi.Category.of(QUIZZES, "20"), GradebookUi.Category.of(EXAMS, "40"));
            gradebook.menu("Grades");
            moveToCategories();
            assertThat(gradebook.categoryColumn(HOMEWORK).locator(".gb-category-weight")).hasText("[40%]");
            assertThat(gradebook.categoryColumn(QUIZZES).locator(".gb-category-weight")).hasText("[20%]");
            assertThat(gradebook.categoryColumn(EXAMS).first().locator(".gb-category-weight")).hasText("[40%]");
            assertHomeworkHeading(script().homeworkTotal());
            assertGrades(students, new Expected(List.of(88.4, 70.0, 53.33), List.of(86.0, 70.0, 53.33),
                List.of(List.of(), List.of(), List.of())), true);
            assertStudentView(siteUrl, stu01, 88.4, 86.0);

            // H: Drop Highest 1 on Homework.
            changeRules(() -> {
                gradebook.categoryRule("Drop highest", true);
                gradebook.categoryRuleValue(HOMEWORK, "Drop highest", "1");
            });
            assertHomeworkHeading("n/a", "Drop Highest: 1");
            assertGrades(students, new Expected(List.of(86.53, 66.0, 48.0), List.of(81.33, 60.0, 40.0),
                List.of(List.of("HW01"), List.of("HW01"), List.of("HW01"))), true);
            assertStudentView(siteUrl, stu02, 66.0, 60.0);

            // I: Drop Lowest 1 as well.
            changeRules(() -> {
                gradebook.categoryRule("Drop lowest", true);
                gradebook.categoryRuleValue(HOMEWORK, "Drop lowest", "1");
            });
            assertHomeworkHeading("n/a", "Drop Highest: 1", "Drop Lowest: 1");
            assertGrades(students, new Expected(List.of(88.4, 70.0, 56.0), List.of(86.0, 70.0, 60.0),
                List.of(List.of("HW01", "HW04"), List.of("HW01", "HW04"), List.of("HW01", "HW03"))), true);
            assertStudentView(siteUrl, stu03, 56.0, 60.0);

            // J: Drop Lowest only.
            changeRules(() -> gradebook.categoryRule("Drop highest", false));
            assertHomeworkHeading("n/a", "Drop Lowest: 1");
            assertGrades(students, new Expected(List.of(90.27, 74.0, 60.0), List.of(90.67, 80.0, 70.0),
                List.of(List.of("HW04"), List.of("HW04"), List.of("HW03"))), true);
            assertStudentView(siteUrl, stu01, 90.27, 90.67);

            // K: Keep Highest 2 in place of Drop Lowest.
            changeRules(() -> gradebook.categoryRule("Drop lowest", false));
            changeRules(() -> {
                gradebook.categoryRule("Keep highest", true);
                gradebook.categoryRuleValue(HOMEWORK, "Keep highest", "2");
            });
            assertHomeworkHeading("n/a", "Keep Highest: 2");
            assertGrades(students, new Expected(List.of(92.4, 78.0, 60.0), List.of(96.0, 90.0, 70.0),
                List.of(List.of("HW03", "HW04"), List.of("HW03", "HW04"), List.of("HW03"))), true);
            assertStudentView(siteUrl, stu02, 78.0, 90.0);
        }
    }
}
