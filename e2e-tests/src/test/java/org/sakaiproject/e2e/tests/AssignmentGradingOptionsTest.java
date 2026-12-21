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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** Assignments regression script: "Grading Options" and "Ungraded Assignment". */
class AssignmentGradingOptionsTest extends SakaiUiTestBase {

    private static final String CATEGORY = "Homework";
    private static final String EXISTING_ITEM = "Existing Item";

    private static String siteUrl;

    @TempDir
    Path folder;

    private AssignmentsUi assignments;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng"));
        }
    }

    /**
     * Grading Options 1 to 3 and 5: each grade scale is graded in the grader with inline feedback
     * and released, and the student sees the grade and the comments.
     */
    @ParameterizedTest
    @ValueSource(strings = {"Pass/Fail", "Letter grade", "Checkmark", "Points"})
    void eachGradeScaleIsGradedAndReturnedWithInlineComments(String scale) {
        String title = scale + " " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-scale", "Student")) {
            assignments.open(siteUrl);
            assignments.add();
            assignments.title(title);
            assignments.assignToSite();
            assignments.instructions("<p>Graded with " + scale + ".</p>");
            assignments.gradeScale(scale);
            if ("Points".equals(scale)) {
                assignments.maxPoints("25");
                assignments.option("new_assignment_send_to_gradebook", false);
            }
            assignments.post();
            submitText(student, title, "<p>My answer.</p>");

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            assignments.openSubmission(student.username());
            assignments.graderInlineFeedback("<p>My answer. {{Explain why.}}</p>");
            String expected = switch (scale) {
                case "Pass/Fail" -> {
                    gradeSelector("#pass-fail-selector", "pass");
                    yield "Pass";
                }
                case "Letter grade" -> {
                    gradeSelector("#letter-grade-selector", "B");
                    yield "B";
                }
                case "Checkmark" -> {
                    page.locator("#check-grade-input").check();
                    yield "Checked";
                }
                default -> {
                    assertThat(page.locator("sakai-grader")).containsText("(max 25.00)");
                    assignments.graderGrade("20");
                    yield "20";
                }
            };
            assignments.graderFeedbackComment("<p>Good effort.</p>");
            assignments.graderSaveAndRelease();

            sakai.login(student.username());
            assignments.open(siteUrl);
            assertThat(assignments.cell(title, "status")).containsText("Returned");
            assertThat(assignments.cell(title, "grade")).containsText(expected);
            assignments.openAssignment(title);
            Locator content = page.locator("main#content");
            assertThat(content.locator(".highlight").filter(new Locator.FilterOptions().setHasText("Explain why.")))
                .hasCount(1);
            assertThat(content).containsText("Good effort.");
        }
    }

    /**
     * Grading Options 4.01-4.16: a points assignment goes to the Gradebook as a new item, in a
     * category, or as an existing item, and the student finds the grade there.
     */
    @Test
    void pointsAssignmentsReachTheGradebookAsNewCategorisedOrExistingItems() {
        String plain = "GB New " + sakai.randomId();
        String categorised = "GB Category " + sakai.randomId();
        String associated = "GB Existing " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-gb", "Student")) {
            assignments.open(siteUrl);
            assignments.add();
            assignments.title(plain);
            assignments.assignToSite();
            assignments.instructions("<p>Worth 25 points.</p>");
            assignments.maxPoints("25");
            assertThat(page.locator("#new_assignment_send_to_gradebook")).isChecked();
            assertThat(page.locator("#create-gradebook-item")).isChecked();
            assignments.post();

            setUpGradebook();
            assignments.open(siteUrl);
            assignments.add();
            assignments.title(categorised);
            assignments.assignToSite();
            assignments.instructions("<p>Worth 25 points, in a category.</p>");
            assignments.maxPoints("25");
            Locator category = page.locator("#category");
            assertThat(category.locator("option:checked")).hasText("Unassigned");
            category.selectOption(new SelectOption().setLabel(CATEGORY));
            assignments.post();

            assignments.add();
            assignments.title(associated);
            assignments.assignToSite();
            assignments.instructions("<p>Graded in an existing item.</p>");
            assignments.maxPoints("25");
            page.locator("#associate-gradebook-item").check();
            page.locator("#gradebookItemSelect").selectOption(new SelectOption().setLabel(EXISTING_ITEM));
            assignments.post();

            for (String title : List.of(plain, categorised, associated)) {
                submitText(student, title, "<p>Answer for " + title + ".</p>");
            }

            sakai.login("instructor1");
            assignments.open(siteUrl);
            gradeAndRelease(plain, student, "21");
            gradeAndRelease(categorised, student, "22");
            gradeAndRelease(associated, student, "23");

            sakai.login(student.username());
            assignments.openTool(siteUrl, "Gradebook");
            assertThat(gradebookRow(plain)).containsText("21");
            // The rows of a category follow its heading in a tbody of their own.
            Locator homework = page.locator("tbody.gb-summary-category-tbody:has(.gb-summary-category-name:text-is('"
                + CATEGORY + "')) + tbody.gb-summary-assignments-tbody");
            assertThat(homework.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(categorised)))
                .containsText("22");
            assertThat(homework.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(EXISTING_ITEM)))
                .containsText("23");
        }
    }

    /**
     * Grading Options 4.17-4.18: with the submitters' identities hidden, the instructor grades
     * submissions without seeing who made them. Skipped unless the server enables anonymous
     * grading (assignment.anon.grading.enabled), as the form only offers it then.
     */
    @Test
    void hiddenIdentitiesKeepSubmittersAnonymousToTheInstructor() {
        assignments.open(siteUrl);
        assignments.add();
        Locator anonymous = page.locator("#new_assignment_check_anonymous_grading");
        assumeTrue(anonymous.count() > 0, "Anonymous grading is disabled on this server (assignment.anon.grading.enabled=false)");

        String title = "Anonymous " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-anon", "Student", "Hidden")) {
            assignments.title(title);
            assignments.assignToSite();
            assignments.instructions("<p>Graded without names.</p>");
            anonymous.check();
            assignments.maxPoints("25");
            assertThat(page.locator("#new_assignment_send_to_gradebook")).isChecked();
            assignments.post();
            submitText(student, title, "<p>Anonymous answer.</p>");

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            // Every participant is hidden, also the course's enrolled students without a submission.
            Locator submitters = page.locator("td[headers='studentname']");
            assertThat(submitters.first()).isVisible();
            assertThat(submitters.filter(new Locator.FilterOptions().setHasNotText("anonymous"))).hasCount(0);
            assertThat(page.locator("main#content")).not().containsText(student.username());
            assertThat(page.locator("main#content")).not().containsText("Hidden");

            Locator submitted = page.locator("main#content tr").filter(new Locator.FilterOptions()
                .setHas(page.locator("td[headers='status']").filter(new Locator.FilterOptions().setHasText("Submitted"))));
            assertThat(submitted).hasCount(1);
            submitted.locator("td[headers='studentname'] a").first().click();
            Locator grader = page.locator("sakai-grader");
            assertThat(grader).containsText("Anonymous answer.");
            assertThat(grader).not().containsText(student.username());
            assertThat(grader).not().containsText("Hidden");
        }
    }

    /**
     * Ungraded Assignment 1 and 3: comments on an ungraded assignment, saved or released in the
     * grader and in the downloaded archive, until Release Commented returns them all.
     */
    @Test
    void ungradedAssignmentCommentsAreReleasedWithReleaseCommented() {
        String title = "Sakai Grader " + sakai.randomId();
        try (SakaiHelper.TestUser first = assignments.newMember(siteUrl, "asn-ungr-1", "Student", "First");
             SakaiHelper.TestUser second = assignments.newMember(siteUrl, "asn-ungr-2", "Student", "Second");
             SakaiHelper.TestUser third = assignments.newMember(siteUrl, "asn-ungr-3", "Student", "Third")) {
            createUngraded(title);
            for (SakaiHelper.TestUser student : List.of(first, second, third)) {
                submitText(student, title, "<p>Ungraded answer.</p>");
            }

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assertThat(assignments.cell(title, "num_submissions")).containsText("Submissions: 3/Ungraded: 3");
            assignments.assignmentAction(title, "View Submissions");
            for (SakaiHelper.TestUser student : List.of(first, second, third)) {
                assertThat(status(student)).containsText("Ungraded - Submitted");
            }

            assignments.openSubmission(first.username());
            assertThat(page.locator("#score-grade-input")).hasCount(0);
            assignments.graderFeedbackComment("<p>Comment for the first.</p>");
            assignments.graderSelect(second.username());
            assignments.graderFeedbackComment("<p>Comment for the second.</p>");
            assignments.graderSaveAndRelease();
            assignments.graderSelect(third.username());
            assignments.graderFeedbackComment("<p>Comment for the third.</p>");
            assignments.graderReturnToList();

            assertThat(status(first)).containsText("Commented");
            assertThat(status(second)).containsText("Returned");
            assertThat(status(third)).containsText("Commented");
            for (String link : List.of("Download All", "Upload All", "Release Commented")) {
                assertThat(page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(link).setExact(true)))
                    .isVisible();
            }

            AssignmentsArchive archive = AssignmentsArchive.read(assignments.downloadAll(folder.resolve("ungraded.zip")));
            archive.comment(third.username(), "Comment from the archive.");
            archive.write(folder.resolve("commented.zip"));
            assignments.uploadAll(folder.resolve("commented.zip"), false);
            assertThat(status(third)).containsText("Commented");

            page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Release Commented").setExact(true)).click();
            page.waitForLoadState();
            for (SakaiHelper.TestUser student : List.of(first, second, third)) {
                assertThat(status(student)).containsText("Returned");
            }

            sakai.login(third.username());
            assignments.open(siteUrl);
            assertThat(assignments.cell(title, "status")).containsText("Returned");
            assignments.openAssignment(title);
            Locator content = page.locator("main#content");
            assertThat(content).containsText("No Grade");
            assertThat(content).containsText("Comment from the archive.");
        }
    }

    /** Ungraded Assignment 2: the classic grader saves comments with or without releasing them. */
    @Test
    void classicGraderSavesAndReleasesCommentsOnUngradedAssignments() {
        String title = "Classic Grader " + sakai.randomId();
        try (SakaiHelper.TestUser grader = assignments.newMember(siteUrl, "asn-classic-grader", "Instructor", "Classic");
             SakaiHelper.TestUser kept = assignments.newMember(siteUrl, "asn-classic-1", "Student", "Kept");
             SakaiHelper.TestUser returned = assignments.newMember(siteUrl, "asn-classic-2", "Student", "Returned")) {
            createUngraded(title);
            submitText(kept, title, "<p>Classic answer.</p>");
            submitText(returned, title, "<p>Classic answer.</p>");

            // The grader choice is a preference of the user, so it is changed for an instructor of this test only.
            sakai.login(grader.username());
            sakai.setAssignmentGrader(false);
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "View Submissions");
            classicComment(kept, "Kept back for now.", "save");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "View Submissions");
            classicComment(returned, "Released at once.", "save-and-return");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "View Submissions");
            assertThat(status(kept)).containsText("Commented");
            assertThat(status(returned)).containsText("Returned");

            sakai.login(returned.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(page.locator("main#content")).containsText("Released at once.");
            sakai.login(kept.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(page.locator("main#content")).not().containsText("Kept back for now.");
        }
    }

    private void classicComment(SakaiHelper.TestUser student, String comment, String button) {
        assignments.submissionRow(student.username()).locator("td[headers='studentname'] a").first().click();
        page.waitForLoadState();
        assertThat(page.locator("main#content")).containsText("No Grade");
        sakai.typeCkEditor("grade_submission_feedback_comment", "<p>" + comment + "</p>");
        sakai.submitForm(() -> page.locator("#" + button).click());
        assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");
    }

    private void createUngraded(String title) {
        assignments.open(siteUrl);
        assignments.add();
        assignments.title(title);
        assignments.assignToSite();
        assignments.instructions("<p>No grade for this one.</p>");
        assignments.option("gradeAssignment", false);
        assignments.post();
        Locator actions = assignments.assignmentRow(title).locator(".itemAction a");
        for (String action : List.of("Edit", "Duplicate", "View Submissions")) {
            assertThat(actions.filter(new Locator.FilterOptions().setHasText(
                java.util.regex.Pattern.compile("^\\s*" + action + "\\b")))).hasCount(1);
        }
    }

    private Locator status(SakaiHelper.TestUser student) {
        return assignments.submissionRow(student.username()).locator("td[headers='status']");
    }

    private void gradeSelector(String selector, String value) {
        page.locator(selector).selectOption(value);
    }

    private void gradeAndRelease(String title, SakaiHelper.TestUser student, String grade) {
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        assignments.openSubmission(student.username());
        assignments.graderGrade(grade);
        assignments.graderSaveAndRelease();
    }

    private Locator gradebookRow(String title) {
        return page.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title));
    }

    private void submitText(SakaiHelper.TestUser student, String title, String html) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        assignments.submissionText(html);
        assignments.proceedAndSubmit();
    }

    /** Adds the category and the existing item of Grading Options 4.09 and 4.13 to the Gradebook. */
    private void setUpGradebook() {
        assignments.openTool(siteUrl, "Gradebook");
        page.locator(".navIntraTool a").filter(new Locator.FilterOptions().setHasText("Settings")).first().click();
        Locator accordion = page.locator(".accordion button").filter(new Locator.FilterOptions().setHasText("Categories")).first();
        if (!"true".equals(accordion.getAttribute("aria-expanded"))) {
            accordion.click();
        }
        Locator categoriesOnly = page.getByLabel("Categories only", new Page.GetByLabelOptions().setExact(true));
        categoriesOnly.check();
        Locator category = page.locator(".gb-category-row input[name$='name']").first();
        assertThat(category).isVisible();
        category.fill(CATEGORY);
        page.locator(".act button.active").first().click();
        assertThat(page.getByText("The settings were successfully updated", new Page.GetByTextOptions().setExact(true))).isVisible();

        assignments.openTool(siteUrl, "Gradebook");
        page.locator("button.gb-add-gradebook-item-button").click();
        Locator dialog = page.locator(".gb-modal-dialog:visible");
        dialog.locator("input[name$='title']").fill(EXISTING_ITEM);
        dialog.locator("input[name$='points']").fill("25");
        dialog.locator("select[name$='category']").selectOption(new SelectOption().setLabel(CATEGORY));
        dialog.locator("button.gb-create-or-save").click();
        assertThat(page.locator(".tabulator-col").filter(new Locator.FilterOptions().setHasText(EXISTING_ITEM)).first())
            .isVisible();
    }
}
