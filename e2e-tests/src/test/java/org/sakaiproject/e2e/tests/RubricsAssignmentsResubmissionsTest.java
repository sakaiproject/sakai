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
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.assertAdjusted;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.assertPoints;

import com.microsoft.playwright.Locator;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Resubmissions" sheet: a rubric evaluation stays with the submission
 * when the student resubmits, in the grader and in the classic grading page, whether the assignment or the grading
 * allows the resubmission. The grader is a preference of the user, so the grading is done by an instructor made
 * for each test. The rubrics are made through the Rubrics API.
 */
class RubricsAssignmentsResubmissionsTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");

    /** Three criteria of 0, 5 and 10 points: 30 points. */
    private static final double[][] BLUE = {
        {0, 5, 10},
        {0, 5, 10},
        {0, 5, 10},
    };

    private AssignmentsUi assignments;
    private RubricAssociationUi form;
    private RubricsUi rubrics;
    private RubricsAssignmentsUi ui;
    private RubricGraderUi grader;
    private ClassicGradingUi classic;
    private String siteUrl;
    private String id;
    private String blue;
    private SakaiHelper.TestUser instructor;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        form = new RubricAssociationUi(page, assignments);
        rubrics = new RubricsUi(page);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics, new GradebookUi(page, sakai), siteUrl);
        grader = new RubricGraderUi(page, assignments, siteUrl);
        classic = new ClassicGradingUi(page, sakai, assignments, siteUrl);
        id = sakai.randomId();
        blue = "Blue " + id;
        rubrics.createRubricWithCriteria(siteUrl, blue, BLUE);
        instructor = assignments.newMember(siteUrl, "rbr-grader", "Instructor");
    }

    @AfterEach
    void removeInstructor() {
        if (instructor != null) {
            instructor.close();
        }
    }

    /** Section 1: the assignment allows a resubmission. */
    @Test
    void assignmentResubmissionsKeepTheEvaluation() {
        String title = "Resubmission 1 " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbr-as1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbr-as2", "Student2")) {
            // 1.01 - 1.03
            create(title, AssignmentsUi.INLINE_ONLY, true);
            ui.submit(student1, title);
            ui.submit(student2, title);

            // 1.04 - 1.12: in the grader, which offers the resubmission the assignment allows.
            signIn(true);
            grader.open(title, student1);
            Locator grading = grader.openRubric();
            gradeSeventeen(grading);
            grader.closeRubric();
            Locator resubmission = page.locator("sakai-grader").getByLabel("Allow Resubmission");
            assertThat(resubmission).isChecked();
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();

            // 1.13 - 1.18: in the classic grading page.
            signIn(false);
            grading = classic.openGrading(title, student2);
            gradeSeventeen(grading);
            classic.saveAndRelease();

            // 1.19 - 1.20
            resubmitText(student1, title);
            resubmitText(student2, title);

            // 1.21 - 1.27
            signIn(true);
            grader.open(title, student1);
            regrade(grader.openRubric());
            grader.closeRubric();
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();

            // 1.28 - 1.33
            signIn(false);
            regrade(classic.openGrading(title, student2));
            classic.saveAndRelease();

            // 1.34
            assertRegraded(student1, title);
            assertRegraded(student2, title);
        }
    }

    /** Section 2: the assignment doesn't allow resubmissions; the grading allows one to each student. */
    @Test
    void studentResubmissionsKeepTheEvaluation() {
        String title = "Resubmission 2 " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbr-us1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbr-us2", "Student2")) {
            // 2.01 - 2.02
            create(title, AssignmentsUi.ATTACHMENTS_ONLY, false);
            ui.submitFile(student1, title);
            ui.submitFile(student2, title);

            // 2.03 - 2.12: in the grader.
            signIn(true);
            grader.open(title, student1);
            Locator grading = grader.openRubric();
            gradeSeventeen(grading);
            grader.closeRubric();
            Locator graderPage = page.locator("sakai-grader");
            Locator resubmission = graderPage.getByLabel("Allow Resubmission");
            assertThat(resubmission).not().isChecked();
            resubmission.check();
            graderPage.locator("select").filter(new Locator.FilterOptions().setHas(page.locator("option[value='1']")))
                    .first().selectOption("1");
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();

            // 2.13 - 2.19: in the classic grading page.
            signIn(false);
            grading = classic.openGrading(title, student2);
            gradeSeventeen(grading);
            page.locator("#allowResToggle").check();
            page.locator("#allowResubmitNumberSelect").selectOption("1");
            classic.saveAndRelease();

            // 2.20 - 2.21
            resubmitFile(student1, title);
            resubmitFile(student2, title);

            // 2.22 - 2.29
            signIn(true);
            grader.open(title, student1);
            regrade(grader.openRubric());
            grader.closeRubric();
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();

            // 2.30 - 2.34
            signIn(false);
            regrade(classic.openGrading(title, student2));
            classic.saveAndRelease();

            // 2.35
            assertRegraded(student1, title);
            assertRegraded(student2, title);
        }
    }

    /** Adds and posts an assignment of 30 points graded with Blue, whose points can be adjusted. */
    private void create(String title, String submissionType, boolean resubmissions) {
        assignments.open(siteUrl);
        Locator association = form.openForm();
        assignments.title(title);
        assignments.instructions("<p>Instructions for " + title + ".</p>");
        page.locator("#subType").selectOption(submissionType);
        if (resubmissions) {
            page.locator("#allowResToggle").check();
            page.locator("#allowResubmitNumberSelect").selectOption("1");
        }
        assignments.maxPoints("30");
        association.locator("#do-associate-radio").check();
        RubricAssociationUi.choose(association, blue);
        association.locator("input[name='rbcs-config-fineTunePoints']").check();
        assignments.post();
    }

    /** Signs in as the instructor of the test, who grades in the grader or in the classic page. */
    private void signIn(boolean newGrader) {
        sakai.login(instructor.username());
        sakai.setAssignmentGrader(newGrader);
    }

    /** Rates 5, 5 and 5, adjusts Criterion 3 to 7 and comments it: 17. */
    private void gradeSeventeen(Locator grading) {
        RubricsUi.rateAll(grading, 1, 1, 1);
        adjust(grading, 2, "7");
        rubrics.comment(grading, 2, "Comment for Criterion 3.");
    }

    /** Checks the evaluation kept from the first grading and rates Criterion 2 with 10 points: 22. */
    private void regrade(Locator grading) {
        RubricsUi.assertRated(grading, 1, 1, 1);
        assertAdjusted(grading, "", "", "7");
        assertThat(grading.locator("sakai-rubric-grading-comment").nth(2).locator("i.bi-chat-fill")).isVisible();
        RubricsUi.rate(grading, 1, 2);
        assertThat(grading.locator("#sakai-rubrics-total-points")).hasText("22");
    }

    /** The student resubmits an inline answer and no longer sees the grade or the graded rubric. */
    private void resubmitText(SakaiHelper.TestUser student, String title) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        assignments.submissionText("<p>Second answer of " + student.username() + ".</p>");
        assignments.proceedAndSubmit();
        assertNotGraded(title);
    }

    /** The student resubmits a file and no longer sees the grade or the graded rubric. */
    private void resubmitFile(SakaiHelper.TestUser student, String title) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        assignments.attach(AssignmentsUi.textFile("second-answer.txt", "Second answer of " + student.username()));
        assignments.proceedAndSubmit();
        assertNotGraded(title);
    }

    private void assertNotGraded(String title) {
        assignments.open(siteUrl);
        assertThat(assignments.cell(title, "grade")).not().containsText("17");
        assignments.openAssignment(title);
        assertThat(RubricsUi.selected(page.locator("main#content sakai-rubric-student"))).hasCount(0);
        assertThat(page.locator("main#content")).not().containsText("Comment for Criterion 3.");
    }

    /** The student sees the new grade and the graded rubric, with the adjusted points and the comment. */
    private void assertRegraded(SakaiHelper.TestUser student, String title) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assertThat(assignments.cell(title, "grade")).containsText("22");
        Locator graded = ui.releasedOrBlank(title, null, 1, 2, 1);
        assertPoints(graded, "22", "5", "10", "7");
        RubricsAssignmentsUi.assertComments(graded, null, null, "Comment for Criterion 3.");
    }
}
