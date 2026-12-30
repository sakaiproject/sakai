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

    /**
     * Counts, on each rubric of the grader and for each student, the loads it starts (association, rubric and
     * evaluation) and the evaluations it has applied. The applied counter runs after the rubric's own handler of the
     * evaluation, in a later task.
     */
    private static final String TRACK_LOADS = """
            customElements.whenDefined("sakai-rubric-grading").then(() => {
              const proto = customElements.get("sakai-rubric-grading").prototype;
              if (proto.e2eTracked) return;
              proto.e2eTracked = true;
              const getAssociation = proto.apiGetAssociation;
              const getEvaluation = proto.apiGetEvaluation;
              proto.apiGetAssociation = function (...args) {
                const item = this.evaluatedItemId;
                this.e2eStarted = this.e2eStarted || {};
                this.e2eStarted[item] = (this.e2eStarted[item] || 0) + 1;
                return getAssociation.apply(this, args);
              };
              proto.apiGetEvaluation = function (...args) {
                const item = this.evaluatedItemId;
                const evaluation = getEvaluation.apply(this, args);
                const applied = () => setTimeout(() => {
                  this.e2eApplied = this.e2eApplied || {};
                  this.e2eApplied[item] = (this.e2eApplied[item] || 0) + 1;
                });
                evaluation.then(applied, applied);
                return evaluation;
              };
            });
            """;

    RubricGraderUi(Page page, AssignmentsUi assignments, String siteUrl) {
        this.page = page;
        this.assignments = assignments;
        this.siteUrl = siteUrl;
        page.addInitScript(TRACK_LOADS);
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
        awaitEvaluation(grading);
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
     * Moves to the next student once the rubric has applied every evaluation it asked for. The grader sets the
     * student of its rubric twice, so the rubric loads the new student's evaluation twice, and either answer would
     * undo changes made before it is applied. Loads for the previous student don't count: dropping the changes sets
     * the previous student again, and that load stops without an evaluation once the new student is set.
     */
    private void graderNextWithEvaluation() {
        Locator grading = page.locator("sakai-grader #grader-rubric-block sakai-rubric-grading");
        grading.evaluate("el => { el.e2eStarted = {}; el.e2eApplied = {}; }");
        assignments.graderNext();
        awaitEvaluation(grading);
    }

    /** Waits for the rubric to apply its evaluation before entering or releasing ratings. */
    static void awaitEvaluation(Locator grading) {
        grading.page().waitForCondition(() -> Boolean.TRUE.equals(
                grading.evaluate("el => el.e2eStarted?.[el.evaluatedItemId] > 0\n"
                        + "&& el.e2eApplied?.[el.evaluatedItemId] >= el.e2eStarted[el.evaluatedItemId]")));
        grading.evaluate("el => el.updateComplete");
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
