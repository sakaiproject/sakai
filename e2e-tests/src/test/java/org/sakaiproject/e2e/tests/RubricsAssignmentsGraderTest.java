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

import com.microsoft.playwright.FileChooser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Basic Grading - Grader" sheet: grading with a rubric in the grader,
 * releasing it, criterion comments and feedback, editing and cancelling rubric grades, and negative ratings, as
 * the students see them in Assignments and the Gradebook. The rubrics are made through the Rubrics API.
 */
class RubricsAssignmentsGraderTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");

    /** Criterion 1 and 2 go up to 20 points and Criterion 3 to 5: 45 points. */
    private static final double[][] CHARLIE = {
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 2.5, 5},
    };
    /** With a negative rating in Criterion 3: 45 points. */
    private static final double[][] ECHO = {
        {0, 10, 20},
        {0, 10, 20},
        {-5, 0, 5},
    };

    private static final String UNSAVED_WARNING = "You have unsaved changes. Do you want to continue without saving?";

    private AssignmentsUi assignments;
    private RubricAssociationUi form;
    private RubricsUi rubrics;
    private GradebookUi gradebook;
    private String siteUrl;
    private String id;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        form = new RubricAssociationUi(page, assignments);
        rubrics = new RubricsUi(page);
        gradebook = new GradebookUi(page, sakai);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        id = sakai.randomId();
    }

    /** Section 1: the grade follows the ratings, and students see the graded rubric only once it's released. */
    @Test
    void ratingsMakeTheGradeAndShowOnceReleased() {
        String basic = "Basic G " + id;
        try (SakaiHelper.TestUser student1 = student("rbg-basic1", "Student1");
                SakaiHelper.TestUser student2 = student("rbg-basic2", "Student2")) {
            // 1.01 - 1.02
            String charlie = "Charlie " + id;
            rubrics.createRubricWithCriteria(siteUrl, charlie, CHARLIE);
            form.create(siteUrl, basic, "45", charlie, false, false);
            submit(student1, basic);
            submit(student2, basic);

            // 1.03 - 1.11: the grade adds up the ratings as they're chosen. Dragging the rubric isn't checked.
            sakai.login(INSTRUCTOR);
            openGrader(basic, student1);
            Locator grading = openRubric();
            rateAndExpect(grading, 0, 2, "10");
            rateAndExpect(grading, 1, 3, "25");
            rateAndExpect(grading, 2, 2, "30");
            rateAndExpect(grading, 0, 4, "40");
            // 1.12 - 1.13
            closeRubric();
            assertThat(score()).hasValue("40");
            assignments.graderSaveAndRelease();

            // 1.14 - 1.20
            assignments.graderNext();
            assertThat(assignments.graderStudent()).containsText(student2.username());
            grading = openRubric();
            rateAndExpect(grading, 0, 4, "20");
            rateAndExpect(grading, 1, 4, "40");
            rateAndExpect(grading, 2, 1, "42.5");
            closeRubric();
            assertThat(score()).hasValue("42.5");
            assignments.graderSave();

            // 1.21 - 1.26
            sakai.login(student1.username());
            assertGradedEverywhere(basic, 4, 3, 2);

            // 1.27 - 1.31: not released yet.
            sakai.login(student2.username());
            assignments.open(siteUrl);
            rubrics.assertPreview(assignments.assignmentRow(basic));
            assignments.openAssignment(basic);
            assertThat(RubricsUi.selected(page.locator("main#content sakai-rubric-student"))).hasCount(0);
            rubrics.assertPreview(studentSummaryRow(basic));

            // 1.32 - 1.38
            sakai.login(INSTRUCTOR);
            assignments.open(siteUrl);
            assignments.assignmentAction(basic, "Grade");
            assignments.releaseGrades();
            sakai.login(student2.username());
            assertGradedEverywhere(basic, 4, 4, 1);
        }
    }

    /**
     * Sections 2 and 3: criterion comments, feedback comments and attachments reach the students once released;
     * saving a change takes the grade back until it's released again.
     */
    @Test
    void commentsAndFeedbackReachTheStudents() {
        String feedback = "Feedback G " + id;
        try (SakaiHelper.TestUser student1 = student("rbg-fb1", "Student1");
                SakaiHelper.TestUser student2 = student("rbg-fb2", "Student2");
                SakaiHelper.TestUser student3 = student("rbg-fb3", "Student3");
                SakaiHelper.TestUser student4 = student("rbg-fb4", "Student4")) {
            // 2.01 - 2.02
            String charlie = "Charlie " + id;
            rubrics.createRubricWithCriteria(siteUrl, charlie, CHARLIE);
            form.create(siteUrl, feedback, "45", charlie, false, false);
            for (SakaiHelper.TestUser student : List.of(student1, student2, student3, student4)) {
                submit(student, feedback);
            }

            // 2.03 - 2.13: comments closed with Done and by clicking outside them.
            sakai.login(INSTRUCTOR);
            openGrader(feedback, student1);
            Locator grading = openRubric();
            RubricsUi.rate(grading, 0, 3);
            RubricsUi.rate(grading, 1, 3);
            RubricsUi.rate(grading, 2, 2);
            rubrics.comment(grading, 0, "First comment for Criterion 1.");
            typeComment(grading, 1, () -> page.keyboard().type("First comment for Criterion 2."), false);
            closeRubric();
            attachFeedback("feedback1.txt");
            assignments.graderFeedbackComment("<p>Feedback for the first student.</p>");
            assignments.graderSave();

            // 2.14 - 2.22: long comments.
            assignments.graderNext();
            assertThat(assignments.graderStudent()).containsText(student2.username());
            grading = openRubric();
            String medium = "A medium comment, first paragraph.\nAnd a second paragraph.";
            String large = String.join("\n", "Paragraph one of a long comment.", "Paragraph two of a long comment.",
                    "Paragraph three of a long comment.", "Paragraph four of a long comment.",
                    "Paragraph five of a long comment.");
            rubrics.comment(grading, 1, medium);
            rubrics.comment(grading, 2, large);
            RubricsUi.rate(grading, 0, 3);
            RubricsUi.rate(grading, 1, 2);
            RubricsUi.rate(grading, 2, 1);
            closeRubric();
            assignments.graderFeedbackComment("<p>Feedback for the second student.</p>");
            attachFeedback("feedback2.txt");
            assignments.graderSave();

            // 2.23 - 2.31: formatted with the keyboard and with the toolbar.
            assignments.graderNext();
            assertThat(assignments.graderStudent()).containsText(student3.username());
            attachFeedback("feedback3.txt");
            assignments.graderFeedbackComment("<p>Feedback for the third student.</p>");
            grading = openRubric();
            typeComment(grading, 2, () -> {
                page.keyboard().type("Plain, ");
                formatted("ControlOrMeta+B", "bold");
                page.keyboard().type(", ");
                formatted("ControlOrMeta+I", "italic");
                page.keyboard().type(", ");
                formatted("ControlOrMeta+U", "underlined");
            }, true);
            Locator toolbarComment = grading.locator("sakai-rubric-grading-comment").nth(0);
            typeComment(grading, 0, () -> {
                toolbarComment.locator(".cke_button__bold").click();
                page.keyboard().type("Bold from the toolbar");
                toolbarComment.locator(".cke_button__bold").click();
            }, true);
            RubricsUi.rate(grading, 0, 2);
            RubricsUi.rate(grading, 1, 3);
            RubricsUi.rate(grading, 2, 2);
            closeRubric();
            assignments.graderSave();

            // 2.32 - 2.42. Pasting formatted text from elsewhere isn't checked: it needs the system clipboard.
            assignments.graderNext();
            assertThat(assignments.graderStudent()).containsText(student4.username());
            assignments.graderFeedbackComment("<p>Feedback for the fourth student.</p>");
            attachFeedback("feedback4.txt");
            grading = openRubric();
            RubricsUi.rate(grading, 0, 3);
            RubricsUi.rate(grading, 1, 4);
            RubricsUi.rate(grading, 2, 2);
            rubrics.comment(grading, 0, "Fourth student, Criterion 1.");
            rubrics.comment(grading, 1, "Fourth student, Criterion 2.");
            closeRubric();
            assignments.graderSave();
            assignments.graderReturnToList();
            assignments.releaseGrades();

            // 2.43 - 2.62
            sakai.login(student1.username());
            Locator graded = feedbackOf(feedback, "first", "feedback1.txt", 3, 3, 2);
            assertComments(graded, "First comment for Criterion 1.", "First comment for Criterion 2.", null);
            sakai.login(student2.username());
            graded = feedbackOf(feedback, "second", "feedback2.txt", 3, 2, 1);
            assertComments(graded, null, "And a second paragraph.", "Paragraph five of a long comment.");
            sakai.login(student3.username());
            graded = feedbackOf(feedback, "third", "feedback3.txt", 2, 3, 2);
            assertComments(graded, "Bold from the toolbar", null, "underlined");
            Locator formatting = graded.locator("sakai-rubric-student-comment").nth(2).locator(".rubric-comment-dropdown");
            formatting.page().locator("body").click();
            graded.locator("sakai-rubric-student-comment").nth(2).locator("button").first().click();
            assertThat(formatting.locator("strong")).hasText("bold");
            assertThat(formatting.locator("em")).hasText("italic");
            assertThat(formatting.locator("u")).hasText("underlined");
            graded.locator("sakai-rubric-student-comment").nth(2).locator(".buttons button").click();
            sakai.login(student4.username());
            graded = feedbackOf(feedback, "fourth", "feedback4.txt", 3, 4, 2);
            assertComments(graded, "Fourth student, Criterion 1.", "Fourth student, Criterion 2.", null);

            // 3.01 - 3.08: saving a change takes the grade back from the student.
            sakai.login(INSTRUCTOR);
            openGrader(feedback, student1);
            grading = openRubric();
            RubricsUi.rate(grading, 0, 4);
            closeRubric();
            assignments.graderSave();
            assignments.graderReturnToList();
            assertThat(assignments.submissionRow(student1.username()).locator("td[headers='status']")).containsText("Graded");
            assertThat(assignments.submissionRow(student1.username()).locator("td[headers='gradereleased'] .si-check"))
                    .hasCount(0);
            sakai.login(student1.username());
            assignments.open(siteUrl);
            assignments.openAssignment(feedback);
            assertThat(page.locator("main#content")).not().containsText("Feedback for the first student.");
            assertThat(RubricsUi.selected(page.locator("main#content sakai-rubric-student"))).hasCount(0);

            // 3.09 - 3.10
            sakai.login(INSTRUCTOR);
            assignments.open(siteUrl);
            assignments.assignmentAction(feedback, "Grade");
            assignments.releaseGrades();
            sakai.login(student1.username());
            feedbackOf(feedback, "first", "feedback1.txt", 4, 3, 2);

            // 3.11 - 3.16: opening a comment without changing it changes nothing.
            sakai.login(INSTRUCTOR);
            openGrader(feedback, student2);
            grading = openRubric();
            Locator unchanged = grading.locator("sakai-rubric-grading-comment").nth(1);
            // The comment comes with the evaluation, after the rubric shows.
            assertThat(unchanged.locator("i.bi-chat-fill")).isVisible();
            unchanged.locator("button[data-bs-toggle='dropdown']").click();
            assertThat(unchanged.frameLocator("iframe").locator("body")).containsText("And a second paragraph.");
            unchanged.locator(".buttons button").click();
            closeRubric();
            assignments.graderReturnToList();
            assertThat(assignments.submissionRow(student2.username()).locator("td[headers='status']")).containsText("Returned");
            sakai.login(student2.username());
            graded = feedbackOf(feedback, "second", "feedback2.txt", 3, 2, 1);
            assertComments(graded, null, "And a second paragraph.", "Paragraph five of a long comment.");

            // 3.17 - 3.22: Return to List warns about the unsaved addition to a comment and drops it. The script
            // expects the student to see it, as the old grader saved comments at once.
            sakai.login(INSTRUCTOR);
            openGrader(feedback, student3);
            grading = openRubric();
            typeComment(grading, 1, () -> page.keyboard().type("Added to the comment of Criterion 2."), true);
            closeRubric();
            List<String> warnings = new ArrayList<>();
            page.onceDialog(dialog -> {
                warnings.add(dialog.message());
                dialog.accept();
            });
            assignments.graderReturnToList();
            assertEquals(List.of(UNSAVED_WARNING), warnings);
            assertThat(assignments.submissionRow(student3.username()).locator("td[headers='status']")).containsText("Returned");
            sakai.login(student3.username());
            graded = feedbackOf(feedback, "third", "feedback3.txt", 2, 3, 2);
            assertComments(graded, "Bold from the toolbar", null, "underlined");

            // 3.23 - 3.29: saving an addition takes the grade back from the student.
            sakai.login(INSTRUCTOR);
            openGrader(feedback, student4);
            grading = openRubric();
            // The comment comes with the evaluation, after the rubric shows, and would replace what's typed before.
            assertThat(grading.locator("sakai-rubric-grading-comment").nth(1).locator("i.bi-chat-fill")).isVisible();
            typeComment(grading, 1, () -> page.keyboard().type(" Added later."), true);
            closeRubric();
            assignments.graderSave();
            assignments.graderReturnToList();
            assertThat(assignments.submissionRow(student4.username()).locator("td[headers='gradereleased'] .si-check"))
                    .hasCount(0);
            sakai.login(student4.username());
            assignments.open(siteUrl);
            assignments.openAssignment(feedback);
            assertThat(page.locator("main#content")).not().containsText("Feedback for the fourth student.");
            assertThat(RubricsUi.selected(page.locator("main#content sakai-rubric-student"))).hasCount(0);

            // 3.30 - 3.32
            sakai.login(INSTRUCTOR);
            openGrader(feedback, student4);
            assignments.graderSaveAndRelease();
            sakai.login(student4.username());
            graded = feedbackOf(feedback, "fourth", "feedback4.txt", 3, 4, 2);
            assertComments(graded, "Fourth student, Criterion 1.", "Fourth student, Criterion 2. Added later.", null);
        }
    }

    /**
     * Section 4: unsaved rubric changes are dropped, after a warning, when moving to another student or back to
     * the list, and the saved evaluation stays.
     */
    @Test
    void unsavedRubricChangesAreDropped() {
        String cancel = "Cancel G " + id;
        try (SakaiHelper.TestUser student1 = student("rbg-can1", "Student1");
                SakaiHelper.TestUser student2 = student("rbg-can2", "Student2");
                SakaiHelper.TestUser student3 = student("rbg-can3", "Student3");
                SakaiHelper.TestUser student4 = student("rbg-can4", "Student4")) {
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
            for (SakaiHelper.TestUser student : List.of(student1, student2, student3, student4)) {
                sakai.login(student.username());
                assignments.open(siteUrl);
                assignments.openAssignment(cancel);
                assignments.attach(AssignmentsUi.textFile("answer.txt", "Answer of " + student.username()));
                assignments.proceedAndSubmit();
            }

            // 4.03 - 4.12: the rubric keeps its ratings and comment when it's opened again. The grader shows the
            // rubric in its panel, with no close button of its own (4.09).
            sakai.login(INSTRUCTOR);
            openGrader(cancel, student1);
            Locator grading = openRubric();
            RubricsUi.rate(grading, 0, 4);
            RubricsUi.rate(grading, 1, 3);
            RubricsUi.rate(grading, 2, 2);
            rubrics.comment(grading, 0, "Kept comment.");
            closeRubric();
            assertThat(score()).hasValue("40");
            grading = openRubric();
            RubricsUi.assertRated(grading, 4, 3, 2);
            assertThat(grading.locator("sakai-rubric-grading-comment").nth(0).locator("i.bi-chat-fill")).isVisible();
            closeRubric();
            assignments.graderSaveAndRelease();

            // 4.13 - 4.20. The Cancel button of the grading panel shows only on small screens; moving to the next
            // student drops the changes the same way, after the same warning.
            assignments.graderNext();
            assertThat(assignments.graderStudent()).containsText(student2.username());
            grading = openRubric();
            RubricsUi.rate(grading, 0, 4);
            RubricsUi.rate(grading, 1, 3);
            RubricsUi.rate(grading, 2, 2);
            rubrics.comment(grading, 1, "Dropped comment.");
            closeRubric();
            nextDroppingChanges(student3);

            // 4.21 - 4.31: a saved evaluation, then an unsaved change dropped by Next.
            grading = openRubric();
            RubricsUi.rate(grading, 0, 0);
            RubricsUi.rate(grading, 1, 0);
            RubricsUi.rate(grading, 2, 1);
            rubrics.comment(grading, 2, "Saved comment.");
            closeRubric();
            assignments.graderSave();
            grading = openRubric();
            RubricsUi.rate(grading, 0, 1);
            closeRubric();
            nextDroppingChanges(student4);

            // 4.32 - 4.41: a released evaluation, then an unsaved change dropped by Return to List.
            grading = openRubric();
            RubricsUi.rate(grading, 0, 0);
            RubricsUi.rate(grading, 1, 0);
            RubricsUi.rate(grading, 2, 1);
            rubrics.comment(grading, 2, "Released comment.");
            closeRubric();
            assignments.graderSaveAndRelease();
            grading = openRubric();
            RubricsUi.rate(grading, 0, 1);
            closeRubric();
            List<String> warnings = new ArrayList<>();
            page.onceDialog(dialog -> {
                warnings.add(dialog.message());
                dialog.accept();
            });
            assignments.graderReturnToList();
            assertEquals(List.of(UNSAVED_WARNING), warnings);

            // 4.42 - 4.46
            assignments.releaseGrades();
            assertGradedRubric(student1, cancel, 4, 3, 2);
            assertGradedRubric(student2, cancel);
            assertGradedRubric(student3, cancel, 0, 0, 1);
            assertGradedRubric(student4, cancel, 0, 0, 1);
        }
    }

    /** Section 5: a negative rating takes points off, but the grade doesn't go below 0. */
    @Test
    void negativeRatingsTakePointsOff() {
        String negative = "Negative G " + id;
        try (SakaiHelper.TestUser student1 = student("rbg-neg1", "Student1");
                SakaiHelper.TestUser student2 = student("rbg-neg2", "Student2")) {
            // 5.01 - 5.03
            String echo = "Echo " + id;
            rubrics.createRubricWithCriteria(siteUrl, echo, ECHO);
            form.create(siteUrl, negative, "45", echo, false, false);
            submit(student1, negative);
            submit(student2, negative);

            // 5.04 - 5.10
            sakai.login(INSTRUCTOR);
            openGrader(negative, student1);
            Locator grading = openRubric();
            RubricsUi.rate(grading, 0, 1);
            RubricsUi.rate(grading, 1, 2);
            rateAndExpect(grading, 2, 0, "25");
            closeRubric();
            assignments.graderSaveAndRelease();

            // 5.11 - 5.16
            assignments.graderNext();
            assertThat(assignments.graderStudent()).containsText(student2.username());
            grading = openRubric();
            RubricsUi.rate(grading, 0, 0);
            RubricsUi.rate(grading, 1, 0);
            rateAndExpect(grading, 2, 0, "0");
            closeRubric();
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();

            // 5.17 - 5.18
            assertStudentGrade(student1, negative, "25");
            assertStudentGrade(student2, negative, "0");
        }
    }

    // ---- Students ---------------------------------------------------------------------------

    /** A student of the site; the last name orders the students in the grader. */
    private SakaiHelper.TestUser student(String prefix, String lastName) {
        return assignments.newMember(siteUrl, prefix, "Student", "E2E", lastName);
    }

    /** The student submits an inline answer to the assignment. */
    private void submit(SakaiHelper.TestUser student, String title) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        assignments.submissionText("<p>Answer of " + student.username() + ".</p>");
        assignments.proceedAndSubmit();
    }

    /** The signed-in student sees the graded rubric in the list, the assignment and the Gradebook. */
    private void assertGradedEverywhere(String title, int... ratings) {
        assignments.open(siteUrl);
        rubrics.assertPreview(assignments.assignmentRow(title), ratings);
        assignments.openAssignment(title);
        Locator graded = page.locator("main#content sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        RubricsUi.assertRated(graded, ratings);
        rubrics.assertPreview(studentSummaryRow(title), ratings);
    }

    /** The student sees the grade, out of 45, in Assignments and in the Gradebook. */
    private void assertStudentGrade(SakaiHelper.TestUser student, String title, String grade) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assertThat(assignments.cell(title, "grade")).containsText(grade);
        Locator score = studentSummaryRow(title).locator(".gb-summary-grade-score");
        assertThat(score.locator(".gb-summary-grade-score-raw")).hasText(grade);
        assertThat(score.locator(".gb-summary-grade-score-outof")).hasText("/45");
    }

    private Locator studentSummaryRow(String item) {
        return gradebook.openSummary(siteUrl).locator("tr.gb-summary-grade-row")
                .filter(new Locator.FilterOptions().setHasText(item));
    }

    /** Moves to the next student, accepting the warning that drops the unsaved changes. */
    private void nextDroppingChanges(SakaiHelper.TestUser next) {
        List<String> warnings = new ArrayList<>();
        page.onceDialog(dialog -> {
            warnings.add(dialog.message());
            dialog.accept();
        });
        assignments.graderNext();
        assertThat(assignments.graderStudent()).containsText(next.username());
        assertEquals(List.of(UNSAVED_WARNING), warnings);
    }

    /** The student sees the assignment with the ratings of the graded rubric, or none. */
    private void assertGradedRubric(SakaiHelper.TestUser student, String title, int... ratings) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator graded = page.locator("main#content sakai-rubric-student");
        if (ratings.length > 0) {
            assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        }
        RubricsUi.assertRated(graded, ratings);
    }

    // ---- Comments and feedback --------------------------------------------------------------

    /**
     * Opens the comment of a criterion, counted from 0, types in it, and closes it with Done or by clicking
     * outside it; the editor saves the comment when it loses the focus.
     */
    private void typeComment(Locator grading, int criterion, Runnable typing, boolean done) {
        Locator comment = grading.locator("sakai-rubric-grading-comment").nth(criterion);
        comment.locator("button[data-bs-toggle='dropdown']").click();
        Locator body = comment.frameLocator("iframe").locator("body");
        assertThat(body).isVisible();
        body.click();
        page.keyboard().press("ControlOrMeta+End");
        typing.run();
        if (done) {
            comment.locator(".buttons button").click();
        } else {
            grading.locator(".criterion-ratings").first().locator(".rating-item").first().hover();
            page.mouse().click(5, 5);
        }
        // The editor hands the comment to the rubric when it notices the lost focus, a moment later.
        page.waitForFunction("() => Object.values(CKEDITOR.instances).every(editor => !editor.focusManager.hasFocus)");
        assertThat(comment.locator("i.bi-chat-fill")).isVisible();
    }

    /** Types a word with a format turned on by its shortcut, and turned off after it. */
    private void formatted(String shortcut, String word) {
        page.keyboard().press(shortcut);
        page.keyboard().type(word);
        page.keyboard().press(shortcut);
    }

    /** Attaches a file to the feedback in the grader, saved with the grade. */
    private void attachFeedback(String name) {
        FileChooser picker = page.waitForFileChooser(
                () -> page.locator("sakai-grader-file-picker button").click());
        // The grader lists it once the grade is saved; the student sees it with the feedback.
        picker.setFiles(AssignmentsUi.textFile(name, "Feedback file " + name));
    }

    /**
     * The signed-in student opens the assignment and sees the feedback comment, the attachment and the graded
     * rubric, which is returned.
     */
    private Locator feedbackOf(String title, String which, String attachment, int... ratings) {
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator content = page.locator("main#content");
        assertThat(content).containsText("Feedback for the " + which + " student.");
        assertThat(content.getByRole(AriaRole.LINK,
                new Locator.GetByRoleOptions().setName(attachment))).isVisible();
        Locator graded = content.locator("sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        RubricsUi.assertRated(graded, ratings);
        return graded;
    }

    /**
     * Checks which criteria of a graded rubric have a comment, and that each opens with a text it holds; null for
     * a criterion without one.
     */
    private void assertComments(Locator graded, String... texts) {
        for (int c = 0; c < texts.length; c++) {
            Locator comment = graded.locator("sakai-rubric-student-comment").nth(c);
            if (texts[c] == null) {
                assertThat(comment.locator("button").first()).isDisabled();
                continue;
            }
            assertThat(comment.locator("i.bi-chat-fill")).isVisible();
            comment.locator("button").first().click();
            Locator dropdown = comment.locator(".rubric-comment-dropdown");
            assertThat(dropdown).isVisible();
            assertThat(dropdown).containsText(texts[c]);
            comment.locator(".buttons button").click();
            assertThat(dropdown).isHidden();
        }
    }

    // ---- Grader -----------------------------------------------------------------------------

    private void openGrader(String title, SakaiHelper.TestUser student) {
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        assignments.openSubmission(student.username());
    }

    /** Opens the rubric of the grader and returns it, once its ratings show. */
    private Locator openRubric() {
        page.locator("sakai-grader #grader-rubric-button").click();
        Locator grading = page.locator("sakai-grader #grader-rubric-block sakai-rubric-grading");
        assertThat(grading.locator(".criterion-ratings").first()).isVisible();
        return grading;
    }

    /** Closes the rubric of the grader with Done. */
    private void closeRubric() {
        Locator done = page.locator("sakai-grader #grader-rubric-block > button");
        done.click();
        assertThat(done).isHidden();
    }

    private Locator score() {
        return page.locator("#score-grade-input");
    }

    /** Chooses a rating and checks the grade it makes. */
    private void rateAndExpect(Locator grading, int criterion, int rating, String grade) {
        RubricsUi.rate(grading, criterion, rating);
        assertThat(score()).hasValue(grade);
    }
}
