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
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.sakaiproject.e2e.support.SakaiHelper;

/**
 * What the Rubrics + Assignments sheets share in one site: the students, their submissions, what they see once
 * graded, and the criterion comments written while grading, in the grader or in the classic grading page.
 */
final class RubricsAssignmentsUi {

    private final Page page;
    private final SakaiHelper sakai;
    private final AssignmentsUi assignments;
    private final RubricsUi rubrics;
    private final GradebookUi gradebook;
    private final String siteUrl;

    RubricsAssignmentsUi(Page page, SakaiHelper sakai, AssignmentsUi assignments, RubricsUi rubrics,
            GradebookUi gradebook, String siteUrl) {
        this.page = page;
        this.sakai = sakai;
        this.assignments = assignments;
        this.rubrics = rubrics;
        this.gradebook = gradebook;
        this.siteUrl = siteUrl;
    }

    // ---- Students ---------------------------------------------------------------------------

    /** A student of the site; the last name orders the students in the grader and in the submission list. */
    SakaiHelper.TestUser student(String prefix, String lastName) {
        return assignments.newMember(siteUrl, prefix, "Student", "E2E", lastName);
    }

    /** The student submits an inline answer to the assignment. */
    void submit(SakaiHelper.TestUser student, String title) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        assignments.submissionText("<p>Answer of " + student.username() + ".</p>");
        assignments.proceedAndSubmit();
    }

    /** The signed-in student sees the graded rubric in the list, the assignment and the Gradebook. */
    void assertGradedEverywhere(String title, int... ratings) {
        assignments.open(siteUrl);
        rubrics.assertPreview(assignments.assignmentRow(title), ratings);
        assignments.openAssignment(title);
        Locator graded = page.locator("main#content sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        RubricsUi.assertRated(graded, ratings);
        rubrics.assertPreview(studentSummaryRow(title), ratings);
    }

    /** The student sees the assignment with the ratings of the graded rubric, or none. */
    void assertGradedRubric(SakaiHelper.TestUser student, String title, int... ratings) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator graded = page.locator("main#content sakai-rubric-student");
        // With no ratings expected, the rubric may be missing, as for an ungraded submission; when it's there, it is
        // drawn once its association, rubric and evaluation have loaded, so the check waits for that first.
        if (ratings.length > 0 || graded.count() > 0) {
            assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        }
        RubricsUi.assertRated(graded, ratings);
    }

    /** The student sees the grade, out of the given points, in Assignments and in the Gradebook. */
    void assertStudentGrade(SakaiHelper.TestUser student, String title, String grade, String maxPoints) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assertThat(assignments.cell(title, "grade")).containsText(grade);
        Locator score = studentSummaryRow(title).locator(".gb-summary-grade-score");
        assertThat(score.locator(".gb-summary-grade-score-raw")).hasText(grade);
        assertThat(score.locator(".gb-summary-grade-score-outof")).hasText("/" + maxPoints);
    }

    /** The row of a gradebook item in the student summary of the signed-in student. */
    Locator studentSummaryRow(String item) {
        return gradebook.openSummary(siteUrl).locator("tr.gb-summary-grade-row")
                .filter(new Locator.FilterOptions().setHasText(item));
    }

    /**
     * The signed-in student opens the assignment and sees the feedback comment, the attachment and the graded
     * rubric, which is returned.
     */
    Locator feedbackOf(String title, String which, String attachment, int... ratings) {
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
     * The signed-in student opens the assignment and sees a text of the feedback and the graded rubric with its
     * ratings; or, while SAK-53310 is open, the rubric with no ratings at all after a Return to List in the
     * classic grading page, for which it returns null.
     */
    Locator releasedOrBlank(String title, String text, int... ratings) {
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator content = page.locator("main#content");
        if (text != null) {
            assertThat(content).containsText(text);
        }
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
    static void assertComments(Locator graded, String... texts) {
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

    // ---- Criterion comments -----------------------------------------------------------------

    /**
     * Opens the comment of a criterion, counted from 0, types in it, and closes it with Done or by clicking
     * outside it; the editor saves the comment when it loses the focus.
     */
    void typeComment(Locator grading, int criterion, Runnable typing, boolean done) {
        Locator comment = grading.locator("sakai-rubric-grading-comment").nth(criterion);
        comment.locator("button[data-bs-toggle='dropdown']").click();
        Locator body = comment.frameLocator("iframe").locator("body[contenteditable=true]");
        body.click();
        assertThat(body).isFocused();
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
    void formatted(String shortcut, String word) {
        page.keyboard().press(shortcut);
        page.keyboard().type(word);
        page.keyboard().press(shortcut);
    }

    /** Fills in the adjusted points of a criterion, counted from 0, in a rubric that lets them be adjusted. */
    static void adjust(Locator grading, int criterion, String points) {
        Locator field = grading.locator(".fine-tune-points").nth(criterion);
        field.fill(points);
        field.blur();
    }

    // ---- Adjusted points ---------------------------------------------------------------------

    /** The student submits a file to the assignment. */
    void submitFile(SakaiHelper.TestUser student, String title) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        assignments.attach(AssignmentsUi.textFile("answer.txt", "Answer of " + student.username()));
        assignments.proceedAndSubmit();
    }

    /**
     * The signed-in student sees the ratings in the list and the Gradebook, and the final points of each criterion,
     * none struck through, with the assignment.
     */
    void assertFinalPoints(String title, int[] ratings, String total, String... points) {
        assignments.open(siteUrl);
        rubrics.assertPreview(assignments.assignmentRow(title), ratings);
        rubrics.assertPreview(studentSummaryRow(title), ratings);
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator graded = page.locator("main#content sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        RubricsUi.assertRated(graded, ratings);
        assertPoints(graded, total, points);
        assertThat(graded.locator(".strike")).hasCount(0);
    }

    /** Checks the points shown for each criterion of a graded rubric, and its total. */
    static void assertPoints(Locator graded, String total, String... points) {
        assertThat(graded.locator(".criterion-actions .points-display")).hasText(points);
        assertThat(graded.locator(".total-points strong")).hasText(total);
    }

    /** Adjusts the points of every criterion, in order. */
    static void adjustAll(Locator grading, String... points) {
        for (int c = 0; c < points.length; c++) {
            adjust(grading, c, points[c]);
        }
    }

    /** Checks the adjusted points of each criterion, empty for those not adjusted. */
    static void assertAdjusted(Locator grading, String... points) {
        Locator fields = grading.locator(".fine-tune-points");
        for (int c = 0; c < points.length; c++) {
            assertThat(fields.nth(c)).hasValue(points[c]);
        }
    }

    /** Opens the rubric preview of a student in the submission list and returns the graded rubric. */
    Locator openListPreview(SakaiHelper.TestUser student) {
        assignments.submissionRow(student.username()).locator("td[headers='grade'] sakai-rubric-student-button a")
                .first().click();
        Locator graded = page.locator("#rubric-preview sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        return graded;
    }

    /** The released checkmark of a student in the submission list. */
    void assertReleased(SakaiHelper.TestUser student, boolean released) {
        assertThat(assignments.submissionRow(student.username()).locator("td[headers='gradereleased'] .si-check"))
                .hasCount(released ? 1 : 0);
    }

    /** Closes the rubric preview of the submission list. */
    void closeListPreview() {
        page.locator("#rubric-preview .btn-close").click();
        assertThat(page.locator("#rubric-preview")).isHidden();
    }
}
