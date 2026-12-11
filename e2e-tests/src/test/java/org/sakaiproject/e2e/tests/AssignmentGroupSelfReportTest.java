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
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** Assignments-Rubrics-Peer Review, Self-assess regression script: "Self-assessment-Group". */
class AssignmentGroupSelfReportTest extends SakaiUiTestBase {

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
            String title = "Group Self Report Rubric " + sakai.randomId();
            assignments.open(course);
            rubrics.createRubric(course, title);
            // Shared with the next test only once the whole setup has worked.
            rubric = title;
            siteUrl = course;
        }
    }

    /**
     * Self-assessment-Group 1.02-1.04 and 2.01-2.25: one member fills in the self-report for the whole
     * group as each option asks, and the other members find the submission and its self-report.
     */
    @Test
    void oneMemberSelfReportsForTheGroup() {
        String id = sakai.randomId();
        String all = "Group All " + id;
        String one = "Group One " + id;
        String none = "Group None " + id;
        try (SakaiHelper.TestUser submitter = assignments.newMember(siteUrl, "asn-gself-1", "Student", "Submitter");
             SakaiHelper.TestUser partner = assignments.newMember(siteUrl, "asn-gself-2", "Student", "Partner");
             SakaiHelper.TestUser other = assignments.newMember(siteUrl, "asn-gself-3", "Student", "Other")) {
            String group = "Self Group A " + id;
            String otherGroup = "Self Group B " + id;
            sakai.addGroup(siteUrl, group, submitter.username(), partner.username());
            sakai.addGroup(siteUrl, otherGroup, other.username());
            sakai.login("instructor1");
            assignments.open(siteUrl);
            createGroupSelfReport(all, RubricsUi.SelfReport.ALL_CRITERIA, group, otherGroup);
            createGroupSelfReport(one, RubricsUi.SelfReport.ONE_CRITERION, group, otherGroup);
            createGroupSelfReport(none, RubricsUi.SelfReport.NOTHING, group, otherGroup);

            sakai.login(submitter.username());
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
            assignments.submissionText("<p>Group answer with the whole self-report.</p>");
            assertThat(rubrics.proceed()).isDisabled();
            RubricsUi.rate(selfReport, 0, 1);
            rubrics.comment(selfReport, 0, "Our group is nearly done.");
            assertThat(rubrics.proceed()).isDisabled();
            RubricsUi.rate(selfReport, 1, 3);
            assertThat(rubrics.proceed()).isEnabled();
            assignments.proceedAndSubmit();
            assignments.backToList();

            assignments.openAssignment(one);
            selfReport = rubrics.selfReportForm();
            assignments.submissionText("<p>Group answer with part of the self-report.</p>");
            assertThat(rubrics.proceed()).isDisabled();
            RubricsUi.rate(selfReport, 0, 2);
            rubrics.comment(selfReport, 0, "Only our first part.");
            assertThat(rubrics.proceed()).isEnabled();
            assignments.proceedAndSubmit();
            assignments.backToList();

            assignments.openAssignment(none);
            rubrics.selfReportForm();
            assignments.submissionText("<p>Group answer without a self-report.</p>");
            assertThat(rubrics.proceed()).isEnabled();
            assignments.proceedAndSubmit();
            assignments.backToList();

            // Self-assessment-Group 2.10, 2.11, 2.18, 2.19 and 2.24: the partner sees what was submitted for them.
            sakai.login(partner.username());
            assignments.open(siteUrl);
            assertSubmittedSelfReport(all, "Group answer with the whole self-report.", 1, 3);
            assertThat(page.locator("main#content sakai-rubric-student")).containsText("Our group is nearly done.");
            assertSubmittedSelfReport(one, "Group answer with part of the self-report.", 2);
            assertSubmittedSelfReport(none, "Group answer without a self-report.");

            // Self-assessment-Group 2.12, 2.20 and 2.25: the other group has a submission of its own to make.
            sakai.login(other.username());
            assignments.open(siteUrl);
            for (String title : List.of(all, one, none)) {
                assertThat(assignments.cell(title, "status")).not().containsText("Submitted");
            }
            assignments.openAssignment(none);
            assignments.submissionText("<p>Answer of the other group.</p>");
            assignments.proceedAndSubmit();
            assignments.backToList();
            assertThat(assignments.cell(none, "status")).containsText("Submitted");
        }
    }

    /**
     * Self-assessment-Group 3.01-4.03: the instructor grades each group beside its self-report in both
     * graders, and the graded rubric reaches the Gradebook and every member of the group.
     */
    @Test
    void instructorGradesEachGroupBesideItsSelfReport() {
        String id = sakai.randomId();
        String title = "Group Graded " + id;
        String graded = "Graded Group " + id;
        String classic = "Classic Group " + id;
        try (SakaiHelper.TestUser classicGrader = assignments.newMember(siteUrl, "asn-gselfg-grader", "Instructor", "Classic");
             SakaiHelper.TestUser submitter = assignments.newMember(siteUrl, "asn-gselfg-1", "Student", "Submitter");
             SakaiHelper.TestUser partner = assignments.newMember(siteUrl, "asn-gselfg-2", "Student", "Partner");
             SakaiHelper.TestUser other = assignments.newMember(siteUrl, "asn-gselfg-3", "Student", "Other")) {
            sakai.addGroup(siteUrl, graded, submitter.username(), partner.username());
            sakai.addGroup(siteUrl, classic, other.username());
            sakai.login("instructor1");
            assignments.open(siteUrl);
            createGroupSelfReport(title, RubricsUi.SelfReport.ALL_CRITERIA, graded, classic);
            submitSelfReport(submitter, title, 1, 3, "Our group is nearly done.");
            submitSelfReport(other, title, 2, 4, "All of it.");

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            groupRow(graded).locator("td[headers='studentname'] a").first().click();
            Locator grader = page.locator("sakai-grader");
            assertThat(grader.locator("#grader-rubric-button")).isVisible();
            grader.locator("#student-rubric-button").click();
            Locator selfReport = grader.locator("#student-rubric-block sakai-rubric-student");
            RubricsUi.assertRated(selfReport, 1, 3);
            assertThat(selfReport).containsText("Our group is nearly done.");
            grader.locator("#student-rubric-block > button").click();
            grader.locator("#grader-rubric-button").click();
            Locator grading = grader.locator("#grader-rubric-block sakai-rubric-grading");
            RubricsUi.rate(grading, 0, 2);
            RubricsUi.rate(grading, 1, 3);
            grader.locator("#grader-rubric-block > button").click();
            assertThat(page.locator("#score-grade-input")).hasValue("17");
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();
            assertThat(groupRow(graded).locator("td[headers=gradereleased] .si-check")).hasCount(1);
            rubrics.assertPreview(groupRow(graded).locator("td[headers='grade']"), 2, 3);

            // The grader choice is a preference of the user, so it is changed for an instructor of this test only.
            sakai.login(classicGrader.username());
            sakai.setAssignmentGrader(false);
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            groupRow(classic).locator("td[headers='studentname'] a").first().click();
            page.locator("[data-bs-target='#submission-rubric']").click();
            Locator rubricTab = page.locator("#submission-rubric");
            Locator classicSelfReport = rubricTab.locator("sakai-rubric-student[is-peer-or-self]");
            RubricsUi.assertRated(classicSelfReport, 2, 4);
            assertThat(classicSelfReport).containsText("All of it.");
            Locator classicGrading = rubricTab.locator("sakai-rubric-grading");
            RubricsUi.rate(classicGrading, 0, 1);
            RubricsUi.rate(classicGrading, 1, 4);
            // The first grade field is the group's; the others override it for single members.
            assertThat(page.locator("input#grade").first()).hasValue("21");
            sakai.submitForm(() -> page.locator("#save-and-return").click());
            assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");
            sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
            assertThat(groupRow(classic).locator("td[headers=gradereleased] .si-check")).hasCount(1);
            rubrics.assertPreview(groupRow(classic).locator("td[headers='grade']"), 1, 4);

            // Self-assessment-Group 3.15-3.16: the rubric of the group is in the summary of each member.
            assignments.openTool(siteUrl, "Gradebook");
            Locator filter = page.locator("#studentFilterInput");
            filter.fill(partner.username());
            filter.press("Enter");
            Locator students = page.locator(".gb-view-grade-summary");
            assertThat(students).hasCount(1);
            students.click();
            Locator summary = page.locator(".gb-modal-dialog:visible");
            rubrics.assertPreview(summary.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title)), 2, 3);

            // Self-assessment-Group 4.01-4.03: as seen by the member who did not submit.
            sakai.login(partner.username());
            assignments.open(siteUrl);
            rubrics.assertPreview(assignments.assignmentRow(title), 2, 3);
            assignments.openAssignment(title);
            assertThat(page.locator("main#content")).containsText("Autoevaluation");
            assertThat(page.locator("main#content")).containsText("Our group is nearly done.");
            Locator rubricsShown = page.locator("main#content sakai-rubric-student");
            assertThat(rubricsShown).hasCount(2);
            RubricsUi.assertRated(rubricsShown.nth(0), 1, 3);
            RubricsUi.assertRated(rubricsShown.nth(1), 2, 3);
            assignments.openTool(siteUrl, "Gradebook");
            rubrics.assertPreview(page.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title)), 2, 3);
        }
    }

    private void assertSubmittedSelfReport(String title, String answer, int... ratings) {
        assignments.open(siteUrl);
        assertThat(assignments.cell(title, "status")).containsText("Submitted");
        assignments.openAssignment(title);
        assertThat(page.locator("main#content")).containsText(answer);
        Locator submitted = page.locator("main#content sakai-rubric-student");
        assertThat(submitted.locator(".criterion-ratings").first()).isVisible();
        RubricsUi.assertRated(submitted, ratings);
    }

    private void submitSelfReport(SakaiHelper.TestUser student, String title, int first, int second, String comment) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator selfReport = rubrics.selfReportForm();
        assignments.submissionText("<p>Answer of the group of " + student.username() + ".</p>");
        RubricsUi.rate(selfReport, 0, first);
        RubricsUi.rate(selfReport, 1, second);
        rubrics.comment(selfReport, 0, comment);
        assignments.proceedAndSubmit();
    }

    /** The row of a group in the submissions list of a group assignment. */
    private Locator groupRow(String group) {
        return page.locator("main#content tr").filter(new Locator.FilterOptions()
            .setHas(page.locator("td[headers='studentname']").filter(new Locator.FilterOptions().setHasText(group))));
    }

    private void createGroupSelfReport(String title, RubricsUi.SelfReport required, String... groups) {
        assignments.add();
        assignments.title(title);
        assignments.instructions("<p>Grade the work of your group with the rubric.</p>");
        assignments.maxPoints(String.valueOf(RubricsUi.MAX_POINTS));
        page.locator("#groupAssignment").check();
        Locator choices = page.locator("#selectedGroups");
        List<String> ids = new ArrayList<>();
        for (String group : groups) {
            ids.add(choices.locator("option").filter(new Locator.FilterOptions().setHasText(group)).getAttribute("value"));
        }
        choices.selectOption(ids.toArray(new String[0]));
        rubrics.useRubric(rubric);
        rubrics.selfReport(required);
        assignments.post();
        assertThat(assignments.assignmentRow(title)).isVisible();
    }
}
