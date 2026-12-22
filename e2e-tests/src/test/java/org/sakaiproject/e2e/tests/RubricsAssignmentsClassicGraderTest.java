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
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Basic Grading - Classic" sheet: grading with a rubric in the classic
 * grading page instead of the grader. The grader is a preference of the user, so the grading is done by an
 * instructor made for each test. The rubrics are made through the Rubrics API.
 */
class RubricsAssignmentsClassicGraderTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");

    /** Criterion 1 and 2 go up to 20 points and Criterion 3 to 5: 45 points. */
    private static final double[][] CHARLIE = {
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 2.5, 5},
    };

    private AssignmentsUi assignments;
    private RubricAssociationUi form;
    private RubricsUi rubrics;
    private GradebookUi gradebook;
    private String siteUrl;
    private RubricsAssignmentsUi ui;
    private ClassicGradingUi classic;
    private String id;
    private SakaiHelper.TestUser grader;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        form = new RubricAssociationUi(page, assignments);
        rubrics = new RubricsUi(page);
        gradebook = new GradebookUi(page, sakai);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics, gradebook, siteUrl);
        classic = new ClassicGradingUi(page, sakai, assignments, siteUrl);
        id = sakai.randomId();
        grader = assignments.newMember(siteUrl, "rbc-grader", "Instructor");
    }

    @AfterEach
    void removeGrader() {
        if (grader != null) {
            grader.close();
        }
    }

    /** Section 1: the grade follows the ratings, and students see the graded rubric only once it's released. */
    @Test
    void ratingsMakeTheGradeAndShowOnceReleased() {
        String basic = "Basic C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbc-basic1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbc-basic2", "Student2")) {
            // 1.01 - 1.04
            String charlie = "Charlie " + id;
            rubrics.createRubricWithCriteria(siteUrl, charlie, CHARLIE);
            form.create(siteUrl, basic, "45", charlie, false, false);
            ui.submit(student1, basic);
            ui.submit(student2, basic);

            // 1.05 - 1.13
            signInAsGrader();
            Locator grading = classic.openGrading(basic, student1);
            classic.rateAndExpect(grading, 0, 2, "10");
            classic.rateAndExpect(grading, 1, 3, "25");
            classic.rateAndExpect(grading, 2, 2, "30");
            classic.rateAndExpect(grading, 0, 4, "40");
            classic.saveAndRelease();

            // 1.14 - 1.19
            sakai.submitForm(() -> page.locator("input[name='nextsubmission1']").click());
            assertThat(page.locator("main#content")).containsText(student2.username());
            grading = classic.openRubricTab();
            classic.rateAndExpect(grading, 0, 4, "20");
            classic.rateAndExpect(grading, 1, 4, "40");
            classic.rateAndExpect(grading, 2, 1, "42.5");
            classic.save();

            // 1.20 - 1.25
            sakai.login(student1.username());
            ui.assertGradedEverywhere(basic, 4, 3, 2);

            // 1.27 - 1.30: not released yet.
            sakai.login(student2.username());
            assignments.open(siteUrl);
            rubrics.assertPreview(assignments.assignmentRow(basic));
            assignments.openAssignment(basic);
            assertThat(RubricsUi.selected(page.locator("main#content sakai-rubric-student"))).hasCount(0);
            rubrics.assertPreview(ui.studentSummaryRow(basic));

            // 1.32 - 1.38
            signInAsGrader();
            assignments.open(siteUrl);
            assignments.assignmentAction(basic, "Grade");
            assignments.releaseGrades();
            sakai.login(student2.username());
            ui.assertGradedEverywhere(basic, 4, 4, 1);
        }
    }

    /**
     * Sections 2 and 3: criterion comments, summary comments and attachments reach the students once released;
     * saving without releasing takes the grade back until it's released again.
     */
    @Test
    void commentsAndFeedbackReachTheStudents() {
        String feedback = "Feedback C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbc-fb1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbc-fb2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rbc-fb3", "Student3");
                SakaiHelper.TestUser student4 = ui.student("rbc-fb4", "Student4")) {
            // 2.01 - 2.02
            String charlie = "Charlie " + id;
            rubrics.createRubricWithCriteria(siteUrl, charlie, CHARLIE);
            form.create(siteUrl, feedback, "45", charlie, false, false);
            for (SakaiHelper.TestUser student : List.of(student1, student2, student3, student4)) {
                ui.submit(student, feedback);
            }

            // 2.03 - 2.12: comments closed with Done and by clicking outside them; Next saves the grade.
            signInAsGrader();
            Locator grading = classic.openGrading(feedback, student1);
            RubricsUi.rate(grading, 0, 3);
            RubricsUi.rate(grading, 1, 3);
            RubricsUi.rate(grading, 2, 2);
            rubrics.comment(grading, 0, "First comment for Criterion 1.");
            ui.typeComment(grading, 1, () -> page.keyboard().type("First comment for Criterion 2."), false);
            classic.attach("feedback1.txt");
            classic.summaryComment("first");
            classic.next(student2);

            // 2.13 - 2.19: long comments.
            grading = classic.openRubricTab();
            rubrics.comment(grading, 1, "A medium comment, first paragraph.\nAnd a second paragraph.");
            rubrics.comment(grading, 2, String.join("\n", "Paragraph one of a long comment.",
                    "Paragraph two of a long comment.", "Paragraph three of a long comment.",
                    "Paragraph four of a long comment.", "Paragraph five of a long comment."));
            RubricsUi.rate(grading, 0, 3);
            RubricsUi.rate(grading, 1, 2);
            RubricsUi.rate(grading, 2, 1);
            classic.summaryComment("second");
            classic.attach("feedback2.txt");
            classic.next(student3);

            // 2.20 - 2.26: formatted with the keyboard and with the toolbar.
            classic.attach("feedback3.txt");
            classic.summaryComment("third");
            grading = classic.openRubricTab();
            ui.typeComment(grading, 2, () -> {
                page.keyboard().type("Plain, ");
                ui.formatted("ControlOrMeta+B", "bold");
                page.keyboard().type(", ");
                ui.formatted("ControlOrMeta+I", "italic");
                page.keyboard().type(", ");
                ui.formatted("ControlOrMeta+U", "underlined");
            }, true);
            Locator toolbarComment = grading.locator("sakai-rubric-grading-comment").nth(0);
            ui.typeComment(grading, 0, () -> {
                toolbarComment.locator(".cke_button__bold").click();
                page.keyboard().type("Bold from the toolbar");
                toolbarComment.locator(".cke_button__bold").click();
            }, true);
            RubricsUi.rate(grading, 0, 2);
            RubricsUi.rate(grading, 1, 3);
            RubricsUi.rate(grading, 2, 2);
            classic.next(student4);

            // 2.27 - 2.34. Pasting formatted text from elsewhere isn't checked: it needs the system clipboard.
            classic.summaryComment("fourth");
            grading = classic.openRubricTab();
            classic.attach("feedback4.txt");
            grading = classic.openRubricTab();
            RubricsUi.rate(grading, 0, 3);
            RubricsUi.rate(grading, 1, 4);
            RubricsUi.rate(grading, 2, 2);
            rubrics.comment(grading, 0, "Fourth student, Criterion 1.");
            rubrics.comment(grading, 1, "Fourth student, Criterion 2.");
            classic.returnToList();
            assignments.releaseGrades();

            // 2.35 - 2.54
            sakai.login(student1.username());
            Locator graded = ui.feedbackOf(feedback, "first", "feedback1.txt", 3, 3, 2);
            RubricsAssignmentsUi.assertComments(graded, "First comment for Criterion 1.", "First comment for Criterion 2.", null);
            sakai.login(student2.username());
            graded = ui.feedbackOf(feedback, "second", "feedback2.txt", 3, 2, 1);
            RubricsAssignmentsUi.assertComments(graded, null, "And a second paragraph.", "Paragraph five of a long comment.");
            sakai.login(student3.username());
            graded = ui.feedbackOf(feedback, "third", "feedback3.txt", 2, 3, 2);
            RubricsAssignmentsUi.assertComments(graded, "Bold from the toolbar", null, "underlined");
            Locator formattedComment = graded.locator("sakai-rubric-student-comment").nth(2);
            formattedComment.locator("button").first().click();
            Locator formatting = formattedComment.locator(".rubric-comment-dropdown");
            assertThat(formatting.locator("strong")).hasText("bold");
            assertThat(formatting.locator("em")).hasText("italic");
            assertThat(formatting.locator("u")).hasText("underlined");
            formattedComment.locator(".buttons button").click();
            sakai.login(student4.username());
            graded = ui.feedbackOf(feedback, "fourth", "feedback4.txt", 3, 4, 2);
            RubricsAssignmentsUi.assertComments(graded, "Fourth student, Criterion 1.", "Fourth student, Criterion 2.", null);

            // 3.01 - 3.07: Save and Don't Release takes the grade back from the student.
            signInAsGrader();
            grading = classic.openGrading(feedback, student1);
            RubricsUi.rate(grading, 0, 4);
            classic.save();
            classic.returnToList();
            assertThat(assignments.submissionRow(student1.username()).locator("td[headers='status']")).containsText("Graded");
            assertThat(assignments.submissionRow(student1.username()).locator("td[headers='gradereleased'] .si-check"))
                    .hasCount(0);
            sakai.login(student1.username());
            assignments.open(siteUrl);
            assignments.openAssignment(feedback);
            assertThat(page.locator("main#content")).not().containsText("Feedback for the first student.");
            assertThat(RubricsUi.selected(page.locator("main#content sakai-rubric-student"))).hasCount(0);

            // 3.08 - 3.09
            signInAsGrader();
            assignments.open(siteUrl);
            assignments.assignmentAction(feedback, "Grade");
            assignments.releaseGrades();
            sakai.login(student1.username());
            ui.feedbackOf(feedback, "first", "feedback1.txt", 4, 3, 2);

            // 3.10 - 3.14: Return to List after only opening a comment. SAK-53310: it saves the evaluation as a
            // draft, so the student sees a blank rubric; both that and the expected result are accepted until
            // it's fixed.
            signInAsGrader();
            grading = classic.openGrading(feedback, student2);
            Locator unchanged = grading.locator("sakai-rubric-grading-comment").nth(1);
            // The comment comes with the evaluation, after the rubric shows.
            assertThat(unchanged.locator("i.bi-chat-fill")).isVisible();
            unchanged.locator("button[data-bs-toggle='dropdown']").click();
            assertThat(unchanged.frameLocator("iframe").locator("body")).containsText("And a second paragraph.");
            unchanged.locator(".buttons button").click();
            classic.returnToList();
            assertThat(assignments.submissionRow(student2.username()).locator("td[headers='status']")).containsText("Returned");
            sakai.login(student2.username());
            graded = ui.releasedOrBlank(feedback, "Feedback for the second student.", 3, 2, 1);
            if (graded != null) {
                RubricsAssignmentsUi.assertComments(graded, null, "And a second paragraph.", "Paragraph five of a long comment.");
            }

            // 3.15 - 3.19: an addition to a comment, kept by Return to List (SAK-53310 as above).
            signInAsGrader();
            grading = classic.openGrading(feedback, student3);
            assertThat(grading.locator("sakai-rubric-grading-comment").nth(2).locator("i.bi-chat-fill")).isVisible();
            ui.typeComment(grading, 1, () -> page.keyboard().type("Added to the comment of Criterion 2."), true);
            classic.returnToList();
            assertThat(assignments.submissionRow(student3.username()).locator("td[headers='status']")).containsText("Returned");
            sakai.login(student3.username());
            graded = ui.releasedOrBlank(feedback, "Feedback for the third student.", 2, 3, 2);
            if (graded != null) {
                RubricsAssignmentsUi.assertComments(graded, "Bold from the toolbar", "Added to the comment of Criterion 2.", "underlined");
            }
        }
    }

    /**
     * Sections 4 and 5: Cancel Changes drops the unsaved rubric changes and keeps what was saved; changing the
     * rubric settings or the rubric itself after grading keeps the scores, and going back to the rubric brings
     * its evaluations back.
     */
    @Test
    void cancelledChangesAndChangedSettingsKeepTheSavedGrades() {
        String cancel = "Cancel C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbc-can1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbc-can2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rbc-can3", "Student3")) {
            // 4.01 - 4.02: attachments only.
            String charlie = "Charlie " + id;
            rubrics.createRubricWithCriteria(siteUrl, charlie, CHARLIE);
            assignments.open(siteUrl);
            Locator association = form.openForm();
            assignments.title(cancel);
            assignments.instructions("<p>Instructions for " + cancel + ".</p>");
            page.locator("#subType").selectOption("2");
            assignments.maxPoints("45");
            association.locator("#do-associate-radio").check();
            RubricAssociationUi.choose(association, charlie);
            assignments.post();
            for (SakaiHelper.TestUser student : List.of(student1, student2, student3)) {
                sakai.login(student.username());
                assignments.open(siteUrl);
                assignments.openAssignment(cancel);
                assignments.attach(AssignmentsUi.textFile("answer.txt", "Answer of " + student.username()));
                assignments.proceedAndSubmit();
            }

            // 4.03 - 4.10: Cancel Changes leaves the rubric blank.
            signInAsGrader();
            Locator grading = classic.openGrading(cancel, student1);
            ClassicGradingUi.rateAll(grading, 4, 4, 2);
            rubrics.comment(grading, 0, "Dropped comment.");
            classic.cancelChanges();
            grading = classic.openRubricTab();
            RubricsUi.assertRated(grading);
            classic.next(student2);

            // 4.11 - 4.17: a saved evaluation, then a change dropped by Cancel Changes.
            grading = classic.openRubricTab();
            ClassicGradingUi.rateAll(grading, 4, 4, 2);
            rubrics.comment(grading, 0, "Saved comment.");
            classic.save();
            grading = classic.openRubricTab();
            ClassicGradingUi.rateAll(grading, 1, 1, 1);
            classic.cancelChanges();
            grading = classic.openRubricTab();
            RubricsUi.assertRated(grading, 4, 4, 2);
            classic.next(student3);

            // 4.18 - 4.24: a released evaluation, then a change dropped by Cancel Changes.
            grading = classic.openRubricTab();
            ClassicGradingUi.rateAll(grading, 4, 4, 2);
            rubrics.comment(grading, 0, "Released comment.");
            classic.saveAndRelease();
            grading = classic.openRubricTab();
            ClassicGradingUi.rateAll(grading, 1, 1, 1);
            classic.cancelChanges();
            sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
            assertThat(assignments.submissionRow(student1.username()).locator("td[headers='grade']")).hasText(
                    Pattern.compile("^\\s*$"));
            assertThat(assignments.submissionRow(student2.username()).locator("td[headers='grade']")).containsText("45");
            assertThat(assignments.submissionRow(student3.username()).locator("td[headers='grade']")).containsText("45");

            // 4.25 - 4.28
            assignments.releaseGrades();
            ui.assertGradedRubric(student1, cancel);
            ui.assertGradedRubric(student2, cancel, 4, 4, 2);
            ui.assertGradedRubric(student3, cancel, 4, 4, 2);

            // 5.01 - 5.06: adjusted scores, added after grading, show the adjust field.
            signInAsGrader();
            association = form.edit(siteUrl, cancel);
            association.locator("input[name='rbcs-config-fineTunePoints']").check();
            assignments.post();
            grading = classic.openGrading(cancel, student3);
            RubricsUi.assertRated(grading, 4, 4, 2);
            assertThat(grading.locator("sakai-rubric-grading-comment").nth(0).locator("i.bi-chat-fill")).isVisible();
            assertThat(grading.locator("input.fine-tune-points")).hasCount(3);

            // 5.07 - 5.13: another rubric keeps the scores, with no evaluation yet.
            String delta = "Delta " + id;
            rubrics.createRubricWithCriteria(siteUrl, delta, new double[] {0, 10, 20}, new double[] {0, 10, 20},
                    new double[] {0, 5});
            association = form.edit(siteUrl, cancel);
            RubricAssociationUi.choose(association, delta);
            assignments.post();
            assertScoresKept(cancel, student1, student2, student3);
            assertListPreview(student3, delta);
            ui.assertGradedRubric(student3, cancel);

            // 5.14 - 5.19: back to Charlie, with its evaluations.
            signInAsGrader();
            association = form.edit(siteUrl, cancel);
            RubricAssociationUi.choose(association, charlie);
            assignments.post();
            assertScoresKept(cancel, student1, student2, student3);
            assertListPreview(student3, charlie, 4, 4, 2);
            ui.assertGradedRubric(student3, cancel, 4, 4, 2);
        }
    }

    /** Section 6: a negative rating takes points off, but the grade doesn't go below 0. */
    @Test
    void negativeRatingsTakePointsOff() {
        String negative = "Negative C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbc-neg1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbc-neg2", "Student2")) {
            // 6.01 - 6.03
            String echo = "Echo " + id;
            rubrics.createRubricWithCriteria(siteUrl, echo, new double[] {0, 10, 20}, new double[] {0, 10, 20},
                    new double[] {-5, 0, 5});
            form.create(siteUrl, negative, "45", echo, false, false);
            ui.submit(student1, negative);
            ui.submit(student2, negative);

            // 6.04 - 6.12
            signInAsGrader();
            Locator grading = classic.openGrading(negative, student1);
            RubricsUi.rate(grading, 0, 1);
            RubricsUi.rate(grading, 1, 2);
            classic.rateAndExpect(grading, 2, 0, "25");
            classic.next(student2);
            grading = classic.openRubricTab();
            RubricsUi.rate(grading, 0, 0);
            RubricsUi.rate(grading, 1, 0);
            classic.rateAndExpect(grading, 2, 0, "0");
            classic.returnToList();
            assignments.releaseGrades();

            // 6.13 - 6.14
            ui.assertStudentGrade(student1, negative, "25", "45");
            ui.assertStudentGrade(student2, negative, "0", "45");
        }
    }

    // ---- Submission list ------------------------------------------------------------------

    /** The scores of the submission list stay as they were graded: none, 45 and 45. */
    private void assertScoresKept(String title, SakaiHelper.TestUser ungraded, SakaiHelper.TestUser... graded) {
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        assertThat(assignments.submissionRow(ungraded.username()).locator("td[headers='grade']"))
                .hasText(Pattern.compile("^\\s*$"));
        for (SakaiHelper.TestUser student : graded) {
            assertThat(assignments.submissionRow(student.username()).locator("td[headers='grade']")).containsText("45");
        }
    }

    /** The rubric preview of a student in the submission list shows a rubric and its ratings, or none. */
    private void assertListPreview(SakaiHelper.TestUser student, String rubric, int... ratings) {
        Locator button = assignments.submissionRow(student.username()).locator("td[headers='grade'] sakai-rubric-student-button");
        button.locator("a").first().click();
        Locator preview = page.locator("#rubric-preview");
        assertThat(preview.locator("sakai-rubric-student h3")).containsText(rubric);
        page.locator("#rubric-preview .btn-close").click();
        assertThat(preview).isHidden();
        rubrics.assertPreview(assignments.submissionRow(student.username()).locator("td[headers='grade']"), ratings);
    }

    // ---- Grader -----------------------------------------------------------------------------

    /** Signs in as the instructor of the test, who grades in the classic page. */
    private void signInAsGrader() {
        sakai.login(grader.username());
        sakai.setAssignmentGrader(false);
    }
}
