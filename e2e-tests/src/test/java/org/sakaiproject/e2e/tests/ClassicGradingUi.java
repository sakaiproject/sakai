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

/** The classic grading page of Assignments, used instead of the grader when the user turns the grader off. */
final class ClassicGradingUi {

    private final Page page;
    private final SakaiHelper sakai;
    private final AssignmentsUi assignments;
    private final String siteUrl;

    ClassicGradingUi(Page page, SakaiHelper sakai, AssignmentsUi assignments, String siteUrl) {
        this.page = page;
        this.sakai = sakai;
        this.assignments = assignments;
        this.siteUrl = siteUrl;
    }

    /** Opens the grading page of a student's submission from the submission list, on its rubric tab. */
    Locator openGrading(String title, SakaiHelper.TestUser student) {
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        assignments.submissionRow(student.username()).locator("td[headers='studentname'] a").first().click();
        page.waitForLoadState();
        return openRubricTab();
    }

    /** Shows the rubric tab of the grading page and returns the rubric, once its ratings show. */
    Locator openRubricTab() {
        page.locator("[data-bs-target='#submission-rubric']").click();
        Locator grading = page.locator("#submission-rubric sakai-rubric-grading");
        assertThat(grading.locator(".criterion-ratings").first()).isVisible();
        return grading;
    }

    /** The grade field of the page. */
    Locator grade() {
        return page.locator("input#grade");
    }

    /** Chooses a rating and checks the grade it makes. */
    void rateAndExpect(Locator grading, int criterion, int rating, String grade) {
        RubricsUi.rate(grading, criterion, rating);
        assertThat(grade()).hasValue(grade);
    }

    /** Chooses a rating for each criterion, counted from 0. */
    static void rateAll(Locator grading, int... ratings) {
        for (int c = 0; c < ratings.length; c++) {
            RubricsUi.rate(grading, c, ratings[c]);
        }
    }

    /** Moves to the next student, which saves the grade, and checks it's the expected one. */
    void next(SakaiHelper.TestUser student) {
        sakai.submitForm(() -> page.locator("input[name='nextsubmission1']").click());
        assertThat(page.locator("main#content")).containsText(student.username());
    }

    /** Goes back to the submission list, which saves the grade. */
    void returnToList() {
        sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
        assertThat(page.locator("td[headers='studentname']").first()).isVisible();
    }

    /** Drops the unsaved changes with Cancel Changes, which reloads the page. */
    void cancelChanges() {
        sakai.submitForm(() -> page.locator("input[name='cancel']").click());
        assertThat(grade()).isVisible();
    }

    /** Writes the summary comment of the grading page. */
    void summaryComment(String which) {
        page.locator("[data-bs-target='#submission']").click();
        sakai.typeCkEditor("grade_submission_feedback_comment", "<p>Feedback for the " + which + " student.</p>");
    }

    /** Attaches a file to the feedback through the file picker, which comes back to the grading page. */
    void attach(String name) {
        sakai.submitForm(() -> page.locator("input[type='button'][name='attach']").first().click());
        page.locator("input#upload").setInputFiles(AssignmentsUi.textFile(name, "Feedback file " + name));
        assertThat(page.locator("body")).containsText(name);
        sakai.submitForm(() -> page.locator("#attachButton, input[type='button'][value='Continue']").first().click());
        assertThat(page.locator("main#content").getByRole(AriaRole.LINK,
                new Locator.GetByRoleOptions().setName(name))).isVisible();
    }

    /** Saves without releasing. */
    void save() {
        sakai.submitForm(() -> page.locator("#save").click());
        assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");
    }

    /** Saves and releases the grade. */
    void saveAndRelease() {
        sakai.submitForm(() -> page.locator("#save-and-return").click());
        assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");
    }
}
