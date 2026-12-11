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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** Assignments-Rubrics-Peer Review, Self-assess regression script: "Self-assessment-Individuals". */
class AssignmentSelfReportTest extends SakaiUiTestBase {

    private static String siteUrl;
    private static String rubric;

    private AssignmentsUi assignments;
    private RubricsUi rubrics;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        rubrics = new RubricsUi(page);
        sakai.login("instructor1");
        if (siteUrl == null) {
            String course = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng"));
            String title = "Self Report Rubric " + sakai.randomId();
            assignments.open(course);
            rubrics.createRubric(course, title);
            // Shared with the next test only once the whole setup has worked.
            rubric = title;
            siteUrl = course;
        }
    }

    /**
     * Self-assessment-Individuals 1.02-1.04 and 2.01-2.28: what each self-report option asks of the
     * student before the submission can go ahead, and the self-report seen again after submitting.
     */
    @Test
    void selfReportOptionsDecideWhenStudentsCanProceed() {
        String all = "Self All " + sakai.randomId();
        String one = "Self One " + sakai.randomId();
        String none = "Self None " + sakai.randomId();
        try (SakaiHelper.TestUser first = assignments.newMember(siteUrl, "asn-self-1", "Student", "First");
             SakaiHelper.TestUser second = assignments.newMember(siteUrl, "asn-self-2", "Student", "Second")) {
            assignments.open(siteUrl);
            createSelfReport(all, RubricsUi.SelfReport.ALL_CRITERIA);
            createSelfReport(one, RubricsUi.SelfReport.ONE_CRITERION);
            createSelfReport(none, RubricsUi.SelfReport.NOTHING);

            // Self-assessment-Individuals 2.01-2.03: the rubric can be previewed before submitting.
            sakai.login(first.username());
            assignments.openTool(siteUrl, "Gradebook");
            for (String title : List.of(all, one, none)) {
                rubrics.assertPreview(page.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title)));
            }
            assignments.open(siteUrl);
            for (String title : List.of(all, one, none)) {
                rubrics.assertPreview(assignments.assignmentRow(title));
            }

            assignments.openAssignment(all);
            Locator selfReport = rubrics.selfReportForm();
            assignments.submissionText("<p>Answer with the whole self-report.</p>");
            assertThat(rubrics.proceed()).isDisabled();
            RubricsUi.rate(selfReport, 0, 1);
            rubrics.comment(selfReport, 0, "Most of it is done.");
            assertThat(rubrics.proceed()).isDisabled();
            RubricsUi.rate(selfReport, 1, 3);
            assertThat(rubrics.proceed()).isEnabled();
            assignments.proceedAndSubmit();
            assignments.backToList();
            assignments.openAssignment(all);
            assertThat(page.locator("main#content")).containsText("Answer with the whole self-report.");
            Locator submitted = page.locator("main#content sakai-rubric-student");
            RubricsUi.assertRated(submitted, 1, 3);
            assertThat(submitted).containsText("Most of it is done.");

            assignments.open(siteUrl);
            assignments.openAssignment(one);
            selfReport = rubrics.selfReportForm();
            assignments.submissionText("<p>Answer with part of the self-report.</p>");
            assertThat(rubrics.proceed()).isDisabled();
            RubricsUi.rate(selfReport, 0, 2);
            rubrics.comment(selfReport, 0, "Only the first part.");
            assertThat(rubrics.proceed()).isEnabled();
            assignments.proceedAndSubmit();
            assignments.backToList();
            assignments.openAssignment(one);
            assertThat(page.locator("main#content")).containsText("Answer with part of the self-report.");
            RubricsUi.assertRated(page.locator("main#content sakai-rubric-student"), 2);

            assignments.open(siteUrl);
            assignments.openAssignment(none);
            rubrics.selfReportForm();
            assignments.submissionText("<p>Answer without a self-report.</p>");
            assertThat(rubrics.proceed()).isEnabled();
            assignments.proceedAndSubmit();
            assignments.backToList();
            assignments.openAssignment(none);
            assertThat(page.locator("main#content")).containsText("Answer without a self-report.");
            submitted = page.locator("main#content sakai-rubric-student");
            assertThat(submitted).isVisible();
            assertThat(RubricsUi.selected(submitted)).hasCount(0);

            // Self-assessment-Individuals 2.22-2.25: a full self-report still needs the work itself.
            sakai.login(second.username());
            assignments.open(siteUrl);
            assignments.openAssignment(one);
            selfReport = rubrics.selfReportForm();
            RubricsUi.rate(selfReport, 0, 2);
            RubricsUi.rate(selfReport, 1, 4);
            assertThat(rubrics.proceed()).isEnabled();
            rubrics.proceed().click();
            assertThat(page.locator("main#content .sak-banner-error")).containsText(
                "You must either type in your answer in the text input or attach at least one document before submission.");
            assignments.submissionText("<p>Answer after the alert.</p>");
            assignments.proceedAndSubmit();
            assignments.backToList();
            assertThat(assignments.cell(one, "status")).containsText("Submitted");
        }
    }

    /**
     * Self-assessment-Individuals 3.01-4.03: the instructor reads each self-report beside the rubric
     * grading in both graders, the rubric total becomes the grade, and the graded rubric reaches the
     * submissions list, the Gradebook and the student.
     */
    @Test
    void instructorGradesBesideTheSelfReport() {
        String title = "Self Graded " + sakai.randomId();
        try (SakaiHelper.TestUser classicGrader = assignments.newMember(siteUrl, "asn-selfg-grader", "Instructor", "Classic");
             SakaiHelper.TestUser first = assignments.newMember(siteUrl, "asn-selfg-1", "Student", "Graded");
             SakaiHelper.TestUser second = assignments.newMember(siteUrl, "asn-selfg-2", "Student", "Classic")) {
            assignments.open(siteUrl);
            createSelfReport(title, RubricsUi.SelfReport.ALL_CRITERIA);
            submitSelfReport(first, title, 1, 3, "Nearly there.");
            submitSelfReport(second, title, 2, 4, "All of it.");

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            assignments.openSubmission(first.username());
            Locator grader = page.locator("sakai-grader");
            assertThat(grader.locator("#grader-rubric-button")).isVisible();
            grader.locator("#student-rubric-button").click();
            Locator selfReport = grader.locator("#student-rubric-block sakai-rubric-student");
            RubricsUi.assertRated(selfReport, 1, 3);
            assertThat(selfReport).containsText("Nearly there.");
            grader.locator("#student-rubric-block > button").click();
            grader.locator("#grader-rubric-button").click();
            Locator grading = grader.locator("#grader-rubric-block sakai-rubric-grading");
            RubricsUi.rate(grading, 0, 2);
            RubricsUi.rate(grading, 1, 3);
            grader.locator("#grader-rubric-block > button").click();
            assertThat(page.locator("#score-grade-input")).hasValue("17");
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();
            assertThat(released(first)).hasCount(1);
            rubrics.assertPreview(assignments.submissionRow(first.username()).locator("td[headers='grade']"), 2, 3);

            // The grader choice is a preference of the user, so it is changed for an instructor of this test only.
            sakai.login(classicGrader.username());
            sakai.setAssignmentGrader(false);
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            assignments.submissionRow(second.username()).locator("td[headers='studentname'] a").first().click();
            page.locator("[data-bs-target='#submission-rubric']").click();
            Locator classic = page.locator("#submission-rubric");
            Locator classicSelfReport = classic.locator("sakai-rubric-student[is-peer-or-self]");
            RubricsUi.assertRated(classicSelfReport, 2, 4);
            assertThat(classicSelfReport).containsText("All of it.");
            Locator classicGrading = classic.locator("sakai-rubric-grading");
            RubricsUi.rate(classicGrading, 0, 1);
            RubricsUi.rate(classicGrading, 1, 4);
            assertThat(page.locator("input#grade")).hasValue("21");
            sakai.submitForm(() -> page.locator("#save-and-return").click());
            assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");
            sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
            assertThat(released(second)).hasCount(1);
            rubrics.assertPreview(assignments.submissionRow(second.username()).locator("td[headers='grade']"), 1, 4);

            assignments.openTool(siteUrl, "Gradebook");
            Locator filter = page.locator("#studentFilterInput");
            filter.fill(first.username());
            filter.press("Enter");
            Locator students = page.locator(".gb-view-grade-summary");
            assertThat(students).hasCount(1);
            students.click();
            Locator summary = page.locator(".gb-modal-dialog:visible");
            rubrics.assertPreview(summary.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title)), 2, 3);

            sakai.login(first.username());
            assignments.open(siteUrl);
            rubrics.assertPreview(assignments.assignmentRow(title), 2, 3);
            assignments.openAssignment(title);
            assertThat(page.locator("main#content")).containsText("Autoevaluation");
            assertThat(page.locator("main#content")).containsText("Nearly there.");
            Locator rubricsShown = page.locator("main#content sakai-rubric-student");
            assertThat(rubricsShown).hasCount(2);
            RubricsUi.assertRated(rubricsShown.nth(0), 1, 3);
            RubricsUi.assertRated(rubricsShown.nth(1), 2, 3);
            assignments.openTool(siteUrl, "Gradebook");
            rubrics.assertPreview(page.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title)), 2, 3);
        }
    }

    private void submitSelfReport(SakaiHelper.TestUser student, String title, int first, int second, String comment) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator selfReport = rubrics.selfReportForm();
        assignments.submissionText("<p>Answer of " + student.username() + ".</p>");
        RubricsUi.rate(selfReport, 0, first);
        RubricsUi.rate(selfReport, 1, second);
        rubrics.comment(selfReport, 0, comment);
        assignments.proceedAndSubmit();
    }

    private Locator released(SakaiHelper.TestUser student) {
        return assignments.submissionRow(student.username()).locator("td[headers=gradereleased] .si-check");
    }

    private void createSelfReport(String title, RubricsUi.SelfReport required) {
        assignments.add();
        assignments.title(title);
        assignments.instructions("<p>Grade your own work with the rubric.</p>");
        assignments.maxPoints(String.valueOf(RubricsUi.MAX_POINTS));
        rubrics.useRubric(rubric);
        rubrics.selfReport(required);
        assignments.post();
        assertThat(assignments.assignmentRow(title)).isVisible();
    }
}
