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
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.adjust;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Student Summary" sheet: the Student Summary and Criteria Summary of a
 * rubric as students are graded, in the grader for a standard rubric and in the classic grading page for a
 * weighted one. The grader is a preference of the user, so the grading is done by an instructor made for the
 * test. The rubrics are made through the Rubrics API. Section 3, negative and unordered ratings, has no steps
 * after opening the grader yet.
 */
class RubricsAssignmentsSummaryTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");

    /** Criteria of 0 to 20 points, 0 to 20 points and 0 to 10 points: 50 points. */
    private static final double[][] DATA = {
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 5, 10},
    };

    private static final double[] RATINGS = {0, 25, 50};

    private AssignmentsUi assignments;
    private RubricsUi rubrics;
    private RubricAssociationUi form;
    private RubricsAssignmentsUi ui;
    private String siteUrl;
    private String id;
    private final List<SakaiHelper.TestUser> users = new ArrayList<>();

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        rubrics = new RubricsUi(page);
        form = new RubricAssociationUi(page, assignments);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics, new GradebookUi(page, sakai), siteUrl);
        id = sakai.randomId();
    }

    @AfterEach
    void removeUsers() {
        RuntimeException failure = null;
        for (SakaiHelper.TestUser user : users) {
            try {
                user.close();
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    /** Section 1: a standard rubric in the grader. */
    @Test
    void standardRubricSummaries() {
        List<SakaiHelper.TestUser> students = students("rbss-s", 6);
        SakaiHelper.TestUser instructor = member("rbss-grader", "Instructor", "Grader");

        // 1.01 - 1.02
        String data = "Data " + id;
        rubrics.createRubricWithCriteria(siteUrl, data, DATA);
        String title = "Standard Data " + id;
        form.createOfType(siteUrl, title, AssignmentsUi.NON_ELECTRONIC, "50", data, true);

        // 1.03 - 1.08
        sakai.login(instructor.username());
        sakai.setAssignmentGrader(true);
        RubricGraderUi grader = new RubricGraderUi(page, assignments, siteUrl);
        grader.open(title, students.get(0));
        Locator grading = grader.openRubric();
        assertThat(studentSummaryBlock(grading)).containsText("No students have been evaluated yet.");
        assertThat(criteriaSummaryBlock(grading)).containsText("No students have been evaluated yet.");

        // 1.09 - 1.12
        gradingView(grading);
        RubricsUi.rateAll(grading, 3, 3, 2);
        adjust(grading, 2, "9");
        // The summaries are made of the saved evaluations.
        grading = saveAndReopen(grader, grading);
        Locator table = studentSummary(grading);
        assertThat(studentRow(table, 1)).hasText(new String[] {"15", "15", "9", "39"});
        assertThat(averageRow(table)).hasText(new String[] {"15.00", "15.00", "9.00", "39.00"});
        Locator summary = criteriaSummary(grading);
        // The adjusted points of Criterion 3 get a column of their own, between the ratings around them.
        assertThat(headers(summary, 2)).hasText(new String[] {"0 Points", "5 Points", "Adjusted Scores*", "10 Points"});
        assertCriterion(summary, 2, new String[] {"0", "0", "1", "0"}, "9.00", "9", "0.00");

        // 1.13: the summary shows the rubric's score, not the grade.
        gradingView(grading);
        grader.closeRubric();
        page.locator("#score-grade-input").fill("40");
        assignments.graderSaveAndRelease();
        grading = grader.openRubric();
        table = studentSummary(grading);
        assertThat(studentRow(table, 1)).hasText(new String[] {"15", "15", "9", "39"});

        // 1.14 - 1.17
        grade(grader, grading, students.get(1));
        grading = grader.openRubric();
        RubricsUi.rateAll(grading, 3, 4, 1);
        adjust(grading, 2, "7");
        grading = saveAndReopen(grader, grading);
        table = studentSummary(grading);
        assertThat(studentRow(table, 2)).hasText(new String[] {"15", "20", "7", "42"});
        assertThat(averageRow(table)).hasText(new String[] {"15.00", "17.50", "8.00", "40.50"});
        summary = criteriaSummary(grading);
        assertCriterion(summary, 0, new String[] {"0", "0", "0", "2", "0"}, "15.00", "15.00", "0.00");
        assertCriterion(summary, 1, new String[] {"0", "0", "0", "1", "1"}, "17.50", "17.50", "2.50");
        assertCriterion(summary, 2, new String[] {"0", "0", "2", "0"}, "8.00", "8.00", "1.00");

        // 1.18 - 1.20
        grade(grader, grading, students.get(2));
        grading = grader.openRubric();
        RubricsUi.rateAll(grading, 2, 0, 1);
        grading = saveAndReopen(grader, grading);
        summary = criteriaSummary(grading);
        assertCriterion(summary, 0, new String[] {"0", "0", "1", "2", "0"}, "13.33", "15", "2.36");
        assertCriterion(summary, 1, new String[] {"1", "0", "0", "1", "1"}, "11.67", "15", "8.50");
        assertCriterion(summary, 2, new String[] {"0", "1", "2", "0"}, "7.00", "7", "1.63");

        // 1.21 - 1.22: no rating for Criterion 1, only 17 points.
        grade(grader, grading, students.get(3));
        grading = grader.openRubric();
        adjust(grading, 0, "17");
        RubricsUi.rate(grading, 1, 2);
        RubricsUi.rate(grading, 2, 2);

        // 1.23 - 1.26
        grade(grader, grading, students.get(4));
        grading = grader.openRubric();
        RubricsUi.rateAll(grading, 4, 4, 2);
        grade(grader, grading, students.get(5));
        grading = grader.openRubric();
        RubricsUi.rateAll(grading, 3, 1, 0);
        grading = saveAndReopen(grader, grading);

        // 1.27 - 1.28
        table = studentSummary(grading);
        // A row for each student, and the averages after them.
        assertThat(table.locator("tbody tr")).hasCount(6);
        assertThat(averageRow(table)).hasText(new String[] {"15.33", "11.67", "6.83", "33.83"});
        summary = criteriaSummary(grading);
        assertThat(headers(summary, 0)).hasText(new String[] {
            "0 Points", "5 Points", "10 Points", "15 Points", "Adjusted Scores*", "20 Points"});
        assertCriterion(summary, 0, new String[] {"0", "0", "1", "3", "1", "1"}, "15.33", "15.00", "2.98");
        assertCriterion(summary, 1, new String[] {"1", "1", "1", "1", "2"}, "11.67", "12.50", "7.45");
        assertCriterion(summary, 2, new String[] {"1", "1", "2", "2"}, "6.83", "8.00", "3.53");
    }

    /** Section 2: a weighted rubric in the classic grading page. */
    @Test
    void weightedRubricSummaries() {
        List<SakaiHelper.TestUser> students = students("rbss-w", 3);
        SakaiHelper.TestUser instructor = member("rbss-wgrader", "Instructor", "Grader");

        // 2.01 - 2.02
        String data = "Data 2 " + id;
        rubrics.createWeightedRubric(siteUrl, data, new double[] {35, 25, 20, 15, 5},
                RATINGS, RATINGS, RATINGS, RATINGS, RATINGS);
        String title = "Weighted Data " + id;
        form.createOfType(siteUrl, title, AssignmentsUi.NON_ELECTRONIC, "50", data, true);

        // 2.03 - 2.08
        sakai.login(instructor.username());
        sakai.setAssignmentGrader(false);
        ClassicGradingUi classic = new ClassicGradingUi(page, sakai, assignments, siteUrl);
        Locator grading = classic.openGrading(title, students.get(0));
        RubricsUi.rateAll(grading, 2, 1, 1, 1, 1);
        // The summaries are made of the saved evaluations.
        classic.saveAndRelease();
        grading = classic.openRubricTab();
        Locator table = studentSummary(grading);
        assertThat(studentRow(table, 1)).hasText(new String[] {"17.5", "6.25", "5", "3.75", "1.25", "33.75"});
        Locator summary = criteriaSummary(grading);
        // The ratings show their weighted points first.
        assertThat(headers(summary, 0)).hasText(new String[] {"(0) 0 Points", "(8.75) 25 Points", "(17.5) 50 Points"});
        assertCriterion(summary, 0, new String[] {"0", "0", "1"}, "17.50", "17.5", "0.00");
        gradingView(grading);

        // 2.09 - 2.12
        classic.next(students.get(1));
        grading = classic.openRubricTab();
        RubricsUi.rateAll(grading, 1, 1, 2, 2, 2);
        adjust(grading, 1, "8");
        classic.saveAndRelease();
        classic.next(students.get(2));
        grading = classic.openRubricTab();
        RubricsUi.rateAll(grading, 2, 2, 2, 2, 2);
        classic.saveAndRelease();
        grading = classic.openRubricTab();

        // 2.13: only the adjusted points of Criterion 2 get a column of their own.
        summary = criteriaSummary(grading);
        assertCriterion(summary, 0, new String[] {"0", "1", "2"}, "14.58", "17.5", "4.12");
        assertCriterion(summary, 1, new String[] {"0", "1", "1", "1"}, "8.92", "8", "2.63");
        assertCriterion(summary, 2, new String[] {"0", "1", "2"}, "8.33", "10", "2.36");
        assertCriterion(summary, 3, new String[] {"0", "1", "2"}, "6.25", "7.5", "1.77");
        assertCriterion(summary, 4, new String[] {"0", "1", "2"}, "2.08", "2.5", "0.59");
    }

    private List<SakaiHelper.TestUser> students(String prefix, int count) {
        List<SakaiHelper.TestUser> students = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            students.add(member(prefix + i, "Student", "Student" + i));
        }
        return students;
    }

    private SakaiHelper.TestUser member(String prefix, String role, String lastName) {
        SakaiHelper.TestUser user = assignments.newMember(siteUrl, prefix, role, "E2E", lastName);
        users.add(user);
        return user;
    }

    /** Closes the rubric of the grader, saves and releases, and opens the rubric again. */
    private Locator saveAndReopen(RubricGraderUi grader, Locator grading) {
        gradingView(grading);
        grader.closeRubric();
        assignments.graderSaveAndRelease();
        return grader.openRubric();
    }

    /** Closes the rubric of the grader, saves and releases, and moves on to the next student. */
    private void grade(RubricGraderUi grader, Locator grading, SakaiHelper.TestUser next) {
        gradingView(grading);
        grader.closeRubric();
        assignments.graderSaveAndRelease();
        grader.next(next);
    }

    /** Shows the rubric to grade with again. */
    private static void gradingView(Locator grading) {
        grading.locator("select").first().selectOption("grading-rubric");
        assertThat(grading.locator(".criterion-ratings").first()).isVisible();
    }

    /**
     * Picks a summary in the view selector. Each pick adds a new summary, with the evaluations as they are then,
     * after the ones before, so the last one is the current one.
     */
    private static Locator pick(Locator grading, String view, String selector) {
        Locator select = grading.locator("select").first();
        if (!"grading-rubric".equals(select.inputValue())) {
            select.selectOption("grading-rubric");
        }
        select.selectOption(view);
        Locator summary = grading.locator(selector).last();
        assertThat(summary).isVisible();
        return summary;
    }

    private static Locator studentSummaryBlock(Locator grading) {
        return pick(grading, "student-summary", "sakai-rubric-summary[summary-type='student']");
    }

    private static Locator criteriaSummaryBlock(Locator grading) {
        return pick(grading, "criteria-summary", "sakai-rubric-summary[summary-type='criteria']");
    }

    /** The table of the Student Summary. */
    private static Locator studentSummary(Locator grading) {
        Locator table = studentSummaryBlock(grading).locator("table#student-summary");
        assertThat(table).isVisible();
        return table;
    }

    /** The Criteria Summary, with every criterion unfolded. */
    private Locator criteriaSummary(Locator grading) {
        Locator summary = criteriaSummaryBlock(grading);
        // The summary is drawn again when the saved evaluations arrive, which folds the criteria back; Expand All only
        // unfolds the folded ones, so it is repeated until they stay open.
        sakai.retryUntil(
            () -> summary.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Expand All")).click(),
            () -> assertThat(summary.locator(".card-body").first())
                .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(SakaiHelper.RETRY_CHECK_TIMEOUT_MS)));
        return summary;
    }

    /** The points and score of a student in the Student Summary, by the number in their last name. */
    private static Locator studentRow(Locator table, int student) {
        return table.locator("tr").filter(new Locator.FilterOptions().setHasText("Student" + student))
                .locator("td[class*='point-cell']");
    }

    private static Locator averageRow(Locator table) {
        return table.locator("td.rubrics-summary-average-row");
    }

    /** The headers of the ratings of a criterion in the Criteria Summary, adjusted points included. */
    private static Locator headers(Locator summary, int criterion) {
        return summary.locator(".card-body").nth(criterion).locator("tr").first()
                .locator("th:not(.d-none) > div:first-child, th:not(.d-none):not(:has(div))");
    }

    /** The counts of each rating of a criterion, and its average, median and standard deviation. */
    private static void assertCriterion(Locator summary, int criterion, String[] counts, String average,
            String median, String deviation) {
        Locator body = summary.locator(".card-body").nth(criterion);
        assertThat(body.locator("tr").nth(1).locator("td:not(.d-none)")).hasText(counts);
        assertThat(body.locator("dd")).hasText(new String[] {average, median, deviation});
    }
}
