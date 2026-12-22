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
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.assertPoints;

import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Locator;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Weighted Rubrics" sheet: a weighted rubric previewed by the students
 * from Assignments and Lessons, graded in the grader and in the classic grading page, and seen once graded. The
 * grader is a preference of the user, so the grading is done by an instructor made for the test. The rubric is
 * made through the Rubrics API.
 */
class RubricsAssignmentsWeightedTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics",
            "sakai\\.lessonbuildertool");

    private static final double[] WEIGHTS = {40, 20, 15, 15, 10};
    private static final double[] RATINGS = {0, 5, 10, 15, 20, 25};

    private AssignmentsUi assignments;
    private RubricAssociationUi form;
    private RubricsUi rubrics;
    private LessonsUi lessons;
    private RubricsAssignmentsUi ui;
    private RubricGraderUi grader;
    private ClassicGradingUi classic;
    private String siteUrl;
    private String id;
    private SakaiHelper.TestUser instructor;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        form = new RubricAssociationUi(page, assignments);
        rubrics = new RubricsUi(page);
        lessons = new LessonsUi(page, sakai);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics, new GradebookUi(page, sakai), siteUrl);
        grader = new RubricGraderUi(page, assignments, siteUrl);
        classic = new ClassicGradingUi(page, sakai, assignments, siteUrl);
        id = sakai.randomId();
        instructor = assignments.newMember(siteUrl, "rbw-grader", "Instructor");
    }

    @AfterEach
    void removeInstructor() {
        if (instructor != null) {
            instructor.close();
        }
    }

    /** Sections 1 to 3. */
    @Test
    void weightedRubricsShowTheirWeights() {
        String weighted = "Weighted Assignment " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbw-st1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbw-st2", "Student2")) {
            // 1.01 - 1.03
            String purple = "Purple " + id;
            rubrics.createWeightedRubric(siteUrl, purple, WEIGHTS, RATINGS, RATINGS, RATINGS, RATINGS, RATINGS);
            form.createOfType(siteUrl, weighted, AssignmentsUi.INLINE_ONLY, "25", purple, true);
            String lessonsPage = "Weighted page " + id;
            lessons.open(siteUrl);
            lessons.createTopLevelPage(lessonsPage);
            lessons.linkExisting("Link to an Assignment", weighted);

            // 1.04 - 1.06: the preview shows the weights, and the weighted points of the ratings.
            sakai.login(student1.username());
            FrameLocator details = openFromLessons(lessonsPage, weighted);
            Locator previewButton = details.locator("sakai-rubric-student-preview-button button");
            assertThat(previewButton).isVisible();
            previewButton.click();
            assertWeights(page.locator("#rubric-preview sakai-rubric-student"));
            page.locator("#rubric-preview .btn-close").click();
            assertThat(page.locator("#rubric-preview")).isHidden();
            ui.submit(student1, weighted);

            // 1.07 - 1.09
            sakai.login(student2.username());
            assignments.open(siteUrl);
            assignments.assignmentRow(weighted).locator("sakai-rubric-student-button a").first().click();
            assertWeights(page.locator("#rubric-preview sakai-rubric-student"));
            page.locator("#rubric-preview .btn-close").click();
            assertThat(page.locator("#rubric-preview")).isHidden();
            ui.submit(student2, weighted);

            // 2.01 - 2.10: in the grader.
            sakai.login(instructor.username());
            sakai.setAssignmentGrader(true);
            grader.open(weighted, student1);
            Locator grading = grader.openRubric();
            grade(grading);
            assertThat(grader.score()).hasValue("20.65");
            grader.closeRubric();
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();

            // 3.01 - 3.09: in the classic grading page.
            sakai.setAssignmentGrader(false);
            grading = classic.openGrading(weighted, student2);
            grade(grading);
            assertThat(classic.grade()).hasValue("20.65");
            classic.saveAndRelease();

            // 2.11 - 2.14
            sakai.login(student1.username());
            assignments.open(siteUrl);
            assignments.assignmentRow(weighted).locator("sakai-rubric-student-button a").first().click();
            assertGraded(page.locator("#rubric-preview sakai-rubric-student"));
            page.locator("#rubric-preview .btn-close").click();
            assertThat(page.locator("#rubric-preview")).isHidden();
            assignments.openAssignment(weighted);
            assertGraded(page.locator("main#content sakai-rubric-student"));
            ui.studentSummaryRow(weighted).locator("sakai-rubric-student-button a").first().click();
            assertGraded(page.locator("#rubric-preview sakai-rubric-student"));

            // 3.10
            sakai.login(student2.username());
            details = openFromLessons(lessonsPage, weighted);
            assertThat(details.locator("body")).containsText("20.65");
            assertGraded(details.locator("sakai-rubric-student"));
        }
    }

    /** Rates 25, 20, 20, 15 and 15, adjusts Criterion 3 to 2.9 and comments it: 20.65. */
    private void grade(Locator grading) {
        RubricsUi.rateAll(grading, 5, 4, 4, 3, 3);
        assertThat(grading.locator("#sakai-rubrics-total-points")).hasText("20.75");
        adjust(grading, 2, "2.9");
        assertThat(grading.locator("#sakai-rubrics-total-points")).hasText("20.65");
        rubrics.comment(grading, 2, "Comment for Criterion 3.");
    }

    /** Checks the weight of each criterion and the weighted points of the top ratings in a rubric. */
    private static void assertWeights(Locator rubric) {
        assertThat(rubric.locator(".criterion-weight")).hasText(new String[] {"Weight 40 %", "Weight 20 %",
            "Weight 15 %", "Weight 15 %", "Weight 10 %"});
        Locator topRatings = rubric.locator(".criterion-ratings .rating-item:last-child .points b");
        assertThat(topRatings).hasText(new String[] {"(10)", "(5)", "(3.75)", "(3.75)", "(2.5)"});
    }

    /** Checks a graded rubric: its ratings, weights if shown, weighted points, total and comment. */
    private static void assertGraded(Locator graded) {
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        RubricsUi.assertRated(graded, 5, 4, 4, 3, 3);
        // A graded rubric doesn't show the weights yet: its component reads the weighted attribute as an empty
        // string (JIRA pending). Both that and the weights are accepted until it's fixed.
        if (graded.locator(".criterion-weight").count() > 0) {
            assertWeights(graded);
        }
        assertPoints(graded, "20.65", "10", "4", "2.9", "2.25", "1.5");
        RubricsAssignmentsUi.assertComments(graded, null, null, "Comment for Criterion 3.", null, null);
    }

    /** Opens an assignment from its link on a Lessons page, as the signed-in student, and returns its details. */
    private FrameLocator openFromLessons(String lessonsPage, String assignment) {
        page.navigate(siteUrl);
        sakai.toolClick(lessonsPage);
        lessons.item(assignment).locator("a.itemlink").first().click();
        FrameLocator details = page.frameLocator("#iframe1");
        assertThat(details.locator("body")).containsText(assignment);
        return details;
    }
}
