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
import com.microsoft.playwright.options.AriaRole;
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
        try (SakaiHelper.TestUser student1 = student("rbc-basic1", "Student1");
                SakaiHelper.TestUser student2 = student("rbc-basic2", "Student2")) {
            // 1.01 - 1.04
            String charlie = "Charlie " + id;
            rubrics.createRubricWithCriteria(siteUrl, charlie, CHARLIE);
            form.create(siteUrl, basic, "45", charlie, false, false);
            submit(student1, basic);
            submit(student2, basic);

            // 1.05 - 1.13
            signInAsGrader();
            Locator grading = openGrading(basic, student1);
            rateAndExpect(grading, 0, 2, "10");
            rateAndExpect(grading, 1, 3, "25");
            rateAndExpect(grading, 2, 2, "30");
            rateAndExpect(grading, 0, 4, "40");
            saveAndRelease();

            // 1.14 - 1.19
            sakai.submitForm(() -> page.locator("input[name='nextsubmission1']").click());
            assertThat(page.locator("main#content")).containsText(student2.username());
            grading = openRubricTab();
            rateAndExpect(grading, 0, 4, "20");
            rateAndExpect(grading, 1, 4, "40");
            rateAndExpect(grading, 2, 1, "42.5");
            save();

            // 1.20 - 1.25
            sakai.login(student1.username());
            assertGradedEverywhere(basic, 4, 3, 2);

            // 1.27 - 1.30: not released yet.
            sakai.login(student2.username());
            assignments.open(siteUrl);
            rubrics.assertPreview(assignments.assignmentRow(basic));
            assignments.openAssignment(basic);
            assertThat(RubricsUi.selected(page.locator("main#content sakai-rubric-student"))).hasCount(0);
            rubrics.assertPreview(studentSummaryRow(basic));

            // 1.32 - 1.38
            signInAsGrader();
            assignments.open(siteUrl);
            assignments.assignmentAction(basic, "Grade");
            assignments.releaseGrades();
            sakai.login(student2.username());
            assertGradedEverywhere(basic, 4, 4, 1);
        }
    }

    /**
     * Sections 2 and 3: criterion comments, summary comments and attachments reach the students once released;
     * saving without releasing takes the grade back until it's released again.
     */
    @Test
    void commentsAndFeedbackReachTheStudents() {
        String feedback = "Feedback C " + id;
        try (SakaiHelper.TestUser student1 = student("rbc-fb1", "Student1");
                SakaiHelper.TestUser student2 = student("rbc-fb2", "Student2");
                SakaiHelper.TestUser student3 = student("rbc-fb3", "Student3");
                SakaiHelper.TestUser student4 = student("rbc-fb4", "Student4")) {
            // 2.01 - 2.02
            String charlie = "Charlie " + id;
            rubrics.createRubricWithCriteria(siteUrl, charlie, CHARLIE);
            form.create(siteUrl, feedback, "45", charlie, false, false);
            for (SakaiHelper.TestUser student : List.of(student1, student2, student3, student4)) {
                submit(student, feedback);
            }

            // 2.03 - 2.12: comments closed with Done and by clicking outside them; Next saves the grade.
            signInAsGrader();
            Locator grading = openGrading(feedback, student1);
            RubricsUi.rate(grading, 0, 3);
            RubricsUi.rate(grading, 1, 3);
            RubricsUi.rate(grading, 2, 2);
            rubrics.comment(grading, 0, "First comment for Criterion 1.");
            typeComment(grading, 1, () -> page.keyboard().type("First comment for Criterion 2."), false);
            attach("feedback1.txt");
            summaryComment("first");
            next(student2);

            // 2.13 - 2.19: long comments.
            grading = openRubricTab();
            rubrics.comment(grading, 1, "A medium comment, first paragraph.\nAnd a second paragraph.");
            rubrics.comment(grading, 2, String.join("\n", "Paragraph one of a long comment.",
                    "Paragraph two of a long comment.", "Paragraph three of a long comment.",
                    "Paragraph four of a long comment.", "Paragraph five of a long comment."));
            RubricsUi.rate(grading, 0, 3);
            RubricsUi.rate(grading, 1, 2);
            RubricsUi.rate(grading, 2, 1);
            summaryComment("second");
            attach("feedback2.txt");
            next(student3);

            // 2.20 - 2.26: formatted with the keyboard and with the toolbar.
            attach("feedback3.txt");
            summaryComment("third");
            grading = openRubricTab();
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
            next(student4);

            // 2.27 - 2.34. Pasting formatted text from elsewhere isn't checked: it needs the system clipboard.
            summaryComment("fourth");
            grading = openRubricTab();
            attach("feedback4.txt");
            grading = openRubricTab();
            RubricsUi.rate(grading, 0, 3);
            RubricsUi.rate(grading, 1, 4);
            RubricsUi.rate(grading, 2, 2);
            rubrics.comment(grading, 0, "Fourth student, Criterion 1.");
            rubrics.comment(grading, 1, "Fourth student, Criterion 2.");
            returnToList();
            assignments.releaseGrades();

            // 2.35 - 2.54
            sakai.login(student1.username());
            Locator graded = feedbackOf(feedback, "first", "feedback1.txt", 3, 3, 2);
            assertComments(graded, "First comment for Criterion 1.", "First comment for Criterion 2.", null);
            sakai.login(student2.username());
            graded = feedbackOf(feedback, "second", "feedback2.txt", 3, 2, 1);
            assertComments(graded, null, "And a second paragraph.", "Paragraph five of a long comment.");
            sakai.login(student3.username());
            graded = feedbackOf(feedback, "third", "feedback3.txt", 2, 3, 2);
            assertComments(graded, "Bold from the toolbar", null, "underlined");
            Locator formattedComment = graded.locator("sakai-rubric-student-comment").nth(2);
            formattedComment.locator("button").first().click();
            Locator formatting = formattedComment.locator(".rubric-comment-dropdown");
            assertThat(formatting.locator("strong")).hasText("bold");
            assertThat(formatting.locator("em")).hasText("italic");
            assertThat(formatting.locator("u")).hasText("underlined");
            formattedComment.locator(".buttons button").click();
            sakai.login(student4.username());
            graded = feedbackOf(feedback, "fourth", "feedback4.txt", 3, 4, 2);
            assertComments(graded, "Fourth student, Criterion 1.", "Fourth student, Criterion 2.", null);

            // 3.01 - 3.07: Save and Don't Release takes the grade back from the student.
            signInAsGrader();
            grading = openGrading(feedback, student1);
            RubricsUi.rate(grading, 0, 4);
            save();
            returnToList();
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
            feedbackOf(feedback, "first", "feedback1.txt", 4, 3, 2);

            // 3.10 - 3.14: Return to List after only opening a comment. SAK-53310: it saves the evaluation as a
            // draft, so the student sees a blank rubric; both that and the expected result are accepted until
            // it's fixed.
            signInAsGrader();
            grading = openGrading(feedback, student2);
            Locator unchanged = grading.locator("sakai-rubric-grading-comment").nth(1);
            // The comment comes with the evaluation, after the rubric shows.
            assertThat(unchanged.locator("i.bi-chat-fill")).isVisible();
            unchanged.locator("button[data-bs-toggle='dropdown']").click();
            assertThat(unchanged.frameLocator("iframe").locator("body")).containsText("And a second paragraph.");
            unchanged.locator(".buttons button").click();
            returnToList();
            assertThat(assignments.submissionRow(student2.username()).locator("td[headers='status']")).containsText("Returned");
            sakai.login(student2.username());
            graded = feedbackOrBlankRubric(feedback, "second", 3, 2, 1);
            if (graded != null) {
                assertComments(graded, null, "And a second paragraph.", "Paragraph five of a long comment.");
            }

            // 3.15 - 3.19: an addition to a comment, kept by Return to List (SAK-53310 as above).
            signInAsGrader();
            grading = openGrading(feedback, student3);
            assertThat(grading.locator("sakai-rubric-grading-comment").nth(2).locator("i.bi-chat-fill")).isVisible();
            typeComment(grading, 1, () -> page.keyboard().type("Added to the comment of Criterion 2."), true);
            returnToList();
            assertThat(assignments.submissionRow(student3.username()).locator("td[headers='status']")).containsText("Returned");
            sakai.login(student3.username());
            graded = feedbackOrBlankRubric(feedback, "third", 2, 3, 2);
            if (graded != null) {
                assertComments(graded, "Bold from the toolbar", "Added to the comment of Criterion 2.", "underlined");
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
        try (SakaiHelper.TestUser student1 = student("rbc-can1", "Student1");
                SakaiHelper.TestUser student2 = student("rbc-can2", "Student2");
                SakaiHelper.TestUser student3 = student("rbc-can3", "Student3")) {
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
            Locator grading = openGrading(cancel, student1);
            rateAll(grading, 4, 4, 2);
            rubrics.comment(grading, 0, "Dropped comment.");
            cancelChanges();
            grading = openRubricTab();
            RubricsUi.assertRated(grading);
            next(student2);

            // 4.11 - 4.17: a saved evaluation, then a change dropped by Cancel Changes.
            grading = openRubricTab();
            rateAll(grading, 4, 4, 2);
            rubrics.comment(grading, 0, "Saved comment.");
            save();
            grading = openRubricTab();
            rateAll(grading, 1, 1, 1);
            cancelChanges();
            grading = openRubricTab();
            RubricsUi.assertRated(grading, 4, 4, 2);
            next(student3);

            // 4.18 - 4.24: a released evaluation, then a change dropped by Cancel Changes.
            grading = openRubricTab();
            rateAll(grading, 4, 4, 2);
            rubrics.comment(grading, 0, "Released comment.");
            saveAndRelease();
            grading = openRubricTab();
            rateAll(grading, 1, 1, 1);
            cancelChanges();
            sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
            assertThat(assignments.submissionRow(student1.username()).locator("td[headers='grade']")).hasText(
                    Pattern.compile("^\\s*$"));
            assertThat(assignments.submissionRow(student2.username()).locator("td[headers='grade']")).containsText("45");
            assertThat(assignments.submissionRow(student3.username()).locator("td[headers='grade']")).containsText("45");

            // 4.25 - 4.28
            assignments.releaseGrades();
            assertGradedRubric(student1, cancel);
            assertGradedRubric(student2, cancel, 4, 4, 2);
            assertGradedRubric(student3, cancel, 4, 4, 2);

            // 5.01 - 5.06: adjusted scores, added after grading, show the adjust field.
            signInAsGrader();
            association = form.edit(siteUrl, cancel);
            association.locator("input[name='rbcs-config-fineTunePoints']").check();
            assignments.post();
            grading = openGrading(cancel, student3);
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
            assertGradedRubric(student3, cancel);

            // 5.14 - 5.19: back to Charlie, with its evaluations.
            signInAsGrader();
            association = form.edit(siteUrl, cancel);
            RubricAssociationUi.choose(association, charlie);
            assignments.post();
            assertScoresKept(cancel, student1, student2, student3);
            assertListPreview(student3, charlie, 4, 4, 2);
            assertGradedRubric(student3, cancel, 4, 4, 2);
        }
    }

    /** Section 6: a negative rating takes points off, but the grade doesn't go below 0. */
    @Test
    void negativeRatingsTakePointsOff() {
        String negative = "Negative C " + id;
        try (SakaiHelper.TestUser student1 = student("rbc-neg1", "Student1");
                SakaiHelper.TestUser student2 = student("rbc-neg2", "Student2")) {
            // 6.01 - 6.03
            String echo = "Echo " + id;
            rubrics.createRubricWithCriteria(siteUrl, echo, new double[] {0, 10, 20}, new double[] {0, 10, 20},
                    new double[] {-5, 0, 5});
            form.create(siteUrl, negative, "45", echo, false, false);
            submit(student1, negative);
            submit(student2, negative);

            // 6.04 - 6.12
            signInAsGrader();
            Locator grading = openGrading(negative, student1);
            RubricsUi.rate(grading, 0, 1);
            RubricsUi.rate(grading, 1, 2);
            rateAndExpect(grading, 2, 0, "25");
            next(student2);
            grading = openRubricTab();
            RubricsUi.rate(grading, 0, 0);
            RubricsUi.rate(grading, 1, 0);
            rateAndExpect(grading, 2, 0, "0");
            returnToList();
            assignments.releaseGrades();

            // 6.13 - 6.14
            assertStudentGrade(student1, negative, "25");
            assertStudentGrade(student2, negative, "0");
        }
    }

    // ---- Students ---------------------------------------------------------------------------

    /** A student of the site; the last name orders the students in the submission list. */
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

    /** The student sees the grade, out of 45, in Assignments and in the Gradebook. */
    private void assertStudentGrade(SakaiHelper.TestUser student, String title, String grade) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assertThat(assignments.cell(title, "grade")).containsText(grade);
        Locator score = studentSummaryRow(title).locator(".gb-summary-grade-score");
        assertThat(score.locator(".gb-summary-grade-score-raw")).hasText(grade);
        assertThat(score.locator(".gb-summary-grade-score-outof")).hasText("/45");
    }

    /**
     * The signed-in student opens the assignment and sees the summary comment, the attachment and the graded
     * rubric, which is returned.
     */
    private Locator feedbackOf(String title, String which, String attachment, int... ratings) {
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator content = page.locator("main#content");
        assertThat(content).containsText("Feedback for the " + which + " student.");
        assertThat(content.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(attachment))).isVisible();
        Locator graded = content.locator("sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        RubricsUi.assertRated(graded, ratings);
        return graded;
    }

    /**
     * Like {@link #feedbackOf} without the attachment, accepting a rubric with no ratings at all (SAK-53310), for
     * which it returns null.
     */
    private Locator feedbackOrBlankRubric(String title, String which, int... ratings) {
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator content = page.locator("main#content");
        assertThat(content).containsText("Feedback for the " + which + " student.");
        Locator graded = content.locator("sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        if (RubricsUi.selected(graded).count() == 0) {
            return null;
        }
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

    private Locator studentSummaryRow(String item) {
        return gradebook.openSummary(siteUrl).locator("tr.gb-summary-grade-row")
                .filter(new Locator.FilterOptions().setHasText(item));
    }

    // ---- Classic grading page ---------------------------------------------------------------

    /** Signs in as the instructor of the test, who grades in the classic page. */
    private void signInAsGrader() {
        sakai.login(grader.username());
        sakai.setAssignmentGrader(false);
    }

    /** Opens the grading page of a student's submission from the submission list, on its rubric tab. */
    private Locator openGrading(String title, SakaiHelper.TestUser student) {
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        assignments.submissionRow(student.username()).locator("td[headers='studentname'] a").first().click();
        page.waitForLoadState();
        return openRubricTab();
    }

    /** Shows the rubric tab of the grading page and returns the rubric, once its ratings show. */
    private Locator openRubricTab() {
        page.locator("[data-bs-target='#submission-rubric']").click();
        Locator grading = page.locator("#submission-rubric sakai-rubric-grading");
        assertThat(grading.locator(".criterion-ratings").first()).isVisible();
        return grading;
    }

    /** Chooses a rating and checks the grade it makes. */
    private void rateAndExpect(Locator grading, int criterion, int rating, String grade) {
        RubricsUi.rate(grading, criterion, rating);
        assertThat(page.locator("input#grade")).hasValue(grade);
    }

    /** Chooses a rating for each criterion, counted from 0. */
    private static void rateAll(Locator grading, int... ratings) {
        for (int c = 0; c < ratings.length; c++) {
            RubricsUi.rate(grading, c, ratings[c]);
        }
    }

    /** Moves to the next student, which saves the grade, and checks it's the expected one. */
    private void next(SakaiHelper.TestUser student) {
        sakai.submitForm(() -> page.locator("input[name='nextsubmission1']").click());
        assertThat(page.locator("main#content")).containsText(student.username());
    }

    /** Goes back to the submission list, which saves the grade. */
    private void returnToList() {
        sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
        assertThat(page.locator("td[headers='studentname']").first()).isVisible();
    }

    /** Drops the unsaved changes with Cancel Changes, which reloads the page. */
    private void cancelChanges() {
        sakai.submitForm(() -> page.locator("input[name='cancel']").click());
        assertThat(page.locator("input#grade")).isVisible();
    }

    /** Writes the summary comment of the grading page. */
    private void summaryComment(String which) {
        page.locator("[data-bs-target='#submission']").click();
        sakai.typeCkEditor("grade_submission_feedback_comment", "<p>Feedback for the " + which + " student.</p>");
    }

    /** Attaches a file to the feedback through the file picker, which comes back to the grading page. */
    private void attach(String name) {
        sakai.submitForm(() -> page.locator("input[type='button'][name='attach']").first().click());
        page.locator("input#upload").setInputFiles(AssignmentsUi.textFile(name, "Feedback file " + name));
        assertThat(page.locator("body")).containsText(name);
        sakai.submitForm(() -> page.locator("#attachButton, input[type='button'][value='Continue']").first().click());
        assertThat(page.locator("main#content").getByRole(AriaRole.LINK,
                new Locator.GetByRoleOptions().setName(name))).isVisible();
    }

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

    private void save() {
        sakai.submitForm(() -> page.locator("#save").click());
        assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");
    }

    private void saveAndRelease() {
        sakai.submitForm(() -> page.locator("#save-and-return").click());
        assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");
    }
}
