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
import com.microsoft.playwright.Page;
import java.util.ArrayList;
import java.util.List;
import org.sakaiproject.e2e.support.SakaiHelper;

/** The rubric of the Assignments grader, the grading page users get unless they turn it off. */
final class RubricGraderUi {

    /** The warning of the grader when it's left with unsaved changes. */
    static final String UNSAVED_WARNING = "You have unsaved changes. Do you want to continue without saving?";

    private final Page page;
    private final AssignmentsUi assignments;
    private final String siteUrl;

    RubricGraderUi(Page page, AssignmentsUi assignments, String siteUrl) {
        this.page = page;
        this.assignments = assignments;
        this.siteUrl = siteUrl;
    }

    /** Opens a student's submission of an assignment in the grader. */
    void open(String title, SakaiHelper.TestUser student) {
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        assignments.openSubmission(student.username());
    }

    /** Opens the rubric of the grader and returns it, once its ratings show. */
    Locator openRubric() {
        page.locator("sakai-grader #grader-rubric-button").click();
        Locator grading = page.locator("sakai-grader #grader-rubric-block sakai-rubric-grading");
        assertThat(grading.locator(".criterion-ratings").first()).isVisible();
        return grading;
    }

    /** Closes the rubric of the grader with Done. */
    void closeRubric() {
        Locator done = page.locator("sakai-grader #grader-rubric-block > button");
        done.click();
        assertThat(done).isHidden();
    }

    /** The score field of the grader. */
    Locator score() {
        return page.locator("#score-grade-input");
    }

    /** Chooses a rating and checks the grade it makes. */
    void rateAndExpect(Locator grading, int criterion, int rating, String grade) {
        RubricsUi.rate(grading, criterion, rating);
        assertThat(score()).hasValue(grade);
    }

    /**
     * Moves to the next student and checks it's the expected one. The rubric of the previous student stays drawn
     * until the evaluation of the new one arrives and replaces it, so this waits for that evaluation.
     */
    void next(SakaiHelper.TestUser student) {
        graderNextWithEvaluation();
        assertThat(assignments.graderStudent()).containsText(student.username());
    }

    /** Moves to the next student, accepting the warning that drops the unsaved changes. */
    void nextDroppingChanges(SakaiHelper.TestUser next) {
        List<String> warnings = new ArrayList<>();
        page.onceDialog(dialog -> {
            warnings.add(dialog.message());
            dialog.accept();
        });
        graderNextWithEvaluation();
        assertThat(assignments.graderStudent()).containsText(next.username());
        assertEquals(List.of(UNSAVED_WARNING), warnings);
    }

    /**
     * Moves to the next student once the evaluation of the new one has been read in full, not only its headers, so
     * the rubric applies it right away. An empty evaluation is read the same way.
     */
    private void graderNextWithEvaluation() {
        page.waitForRequestFinished(new Page.WaitForRequestFinishedOptions().setPredicate(request ->
                request.url().contains("/rubric-evaluations/tools/") && request.url().contains("/owners/")),
                assignments::graderNext);
    }

    /** Goes back to the submission list, accepting the warning that drops the unsaved changes. */
    void returnToListDroppingChanges() {
        List<String> warnings = new ArrayList<>();
        page.onceDialog(dialog -> {
            warnings.add(dialog.message());
            dialog.accept();
        });
        assignments.graderReturnToList();
        assertEquals(List.of(UNSAVED_WARNING), warnings);
    }

    /** Attaches a file to the feedback in the grader, saved with the grade. */
    void attachFeedback(String name) {
        FileChooser picker = page.waitForFileChooser(
                () -> page.locator("sakai-grader-file-picker button").click());
        // The grader lists it once the grade is saved; the student sees it with the feedback.
        picker.setFiles(AssignmentsUi.textFile(name, "Feedback file " + name));
    }
}
