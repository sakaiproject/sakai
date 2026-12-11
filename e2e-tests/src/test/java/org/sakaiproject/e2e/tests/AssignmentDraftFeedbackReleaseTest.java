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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

class AssignmentDraftFeedbackReleaseTest extends SakaiUiTestBase {

    private static final String FEEDBACK = "Please expand the evidence in your conclusion.";

    private static String siteUrl;

    private AssignmentsUi assignments;

    @TempDir
    Path temporaryDirectory;

    @ParameterizedTest
    @CsvSource({
        "classic,false", "bulk,false", "grader,false", "upload,false",
        "classic,true", "bulk,true", "grader,true", "upload,true"
    })
    void returningGradeAndFeedbackPreservesStudentAccess(String releasePath, boolean afterClose) throws IOException {
        boolean useGrader = "grader".equals(releasePath);
        sakai.login("instructor1");
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID));
        }

        String title = "Draft feedback release " + sakai.randomId();
        assignments = new AssignmentsUi(page, sakai);
        createAssignment(title);
        try (TestUser grader = assignments.newMember(siteUrl, "draft-feedback-grader", "Instructor");
             TestUser draft = assignments.newMember(siteUrl, "draft-feedback", "Student", "Draft");
             TestUser submitted = afterClose ? null : assignments.newMember(siteUrl, "draft-feedback", "Student", "Submitted")) {
            List<TestUser> students = afterClose ? List.of(draft) : List.of(draft, submitted);
            leaveWork(draft, title, false);
            if (submitted != null) {
                leaveWork(submitted, title, true);
            }

            sakai.login(grader.username());
            sakai.setAssignmentGrader(useGrader);
            if (afterClose) {
                closeAssignment(siteUrl, title);
            }
            openSubmissionList(siteUrl, title);
            for (TestUser student : students) {
                gradeStudent(student, title, releasePath, afterClose);
            }

            if ("upload".equals(releasePath)) {
                uploadFeedback(title, students);
            } else if ("bulk".equals(releasePath)) {
                page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Release Grades").setExact(true)).click();
            }
            if (!useGrader) {
                for (TestUser student : students) {
                    assertThat(studentRow(student)).containsText("Returned");
                }
            }

            if (afterClose) {
                sakai.login(draft.username());
                openAssignment(title);
                assertThat(page.locator("body")).containsText(FEEDBACK);
            }
        }
    }

    private void createAssignment(String title) {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Assignments");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Add").setExact(true)).click();
        page.locator("#new_assignment_title").fill(title);
        page.locator("#gradeAssignment").check();
        page.locator("#new_assignment_grade_points").fill("100");
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions()
            .setName("Send notification email to student when the grade is released").setExact(true)).check();
        sakai.typeCkEditor("new_assignment_instructions", "<p>Submit work for instructor feedback.</p>");
        assignments.assignToSite();
        page.locator("input[name=post]").click();
        assertThat(page.locator("#assignments-list")).containsText(title);
    }

    private void openAssignment(String title) {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Assignments");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(title).setExact(true)).click();
    }

    private void leaveWork(TestUser student, String title, boolean submit) {
        sakai.login(student.username());
        openAssignment(title);
        sakai.typeCkEditor("Assignment.view_submission_text", "<p>Student answer for " + title + ".</p>");
        if (submit) {
            page.locator("#confirm").click();
            page.locator("#post").click();
            assertThat(page.locator("body")).containsText("Submission Confirmation");
        } else {
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save Draft").setExact(true)).click();
            assertThat(page.locator("body")).containsText("Saved Assignment Confirmation");
        }
    }

    private void gradeStudent(TestUser student, String title, String releasePath, boolean afterClose) {
        studentRow(student).getByRole(AriaRole.LINK).first().click();
        if ("grader".equals(releasePath)) {
            Locator grader = page.locator("sakai-grader");
            if (afterClose) {
                assertThat(grader).containsText("Student answer for " + title);
            }
            grader.locator("#score-grade-input").fill("86");
            grader.locator("#score-grade-input").press("Tab");
            grader.locator("#grader-feedback-button").click();
            sakai.typeCkEditor("grader-feedback-comment", "<p>" + FEEDBACK + "</p>");
            grader.locator("button[name=return]").click();
            assertThat(grader.locator(".grader-returned")).isVisible();
            assignments.graderReturnToList();
        } else {
            if (afterClose) {
                assertThat(page.frameLocator("iframe[title='Editor, grade_submission_feedback_text']")
                    .locator("body")).containsText("Student answer for " + title);
            }
            page.locator("#grade").fill("86");
            sakai.typeCkEditor("grade_submission_feedback_comment", "<p>" + FEEDBACK + "</p>");
            if ("classic".equals(releasePath)) {
                page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions()
                    .setName("Save and Release to Student").setExact(true)).click();
                assertThat(page.getByRole(AriaRole.TABLE, new Page.GetByRoleOptions()
                    .setName("Assignment Details").setExact(true))).containsText("Returned");
            } else {
                page.locator("#save").click();
            }
            openSubmissionList(siteUrl, title);
        }
    }

    private void uploadFeedback(String title, List<TestUser> students) throws IOException {
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Upload All").setExact(true)).click();
        Path zipFile = temporaryDirectory.resolve("feedback.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipFile))) {
            for (TestUser student : students) {
                String name = student == students.get(0) ? "Draft" : "Submitted";
                zip.putNextEntry(new ZipEntry(title + "/Test, " + name + "(" + student.username() + ")/comments.txt"));
                zip.write(FEEDBACK.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        page.locator("#file").setInputFiles(zipFile);
        page.locator("#selectall").uncheck();
        page.locator("#feedbackComments").check();
        page.locator("#release_true").check();
        page.locator("#uploadButton").click();
    }

    private void closeAssignment(String siteUrl, String title) {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Assignments");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Edit " + title).setExact(true)).click();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        page.getByRole(AriaRole.TEXTBOX, new Page.GetByRoleOptions().setName("Open Date").setExact(true))
            .fill(today.minusDays(4) + "T00:00");
        page.getByRole(AriaRole.TEXTBOX, new Page.GetByRoleOptions().setName("Due Date").setExact(true))
            .fill(today.minusDays(3) + "T00:00");
        page.getByRole(AriaRole.TEXTBOX, new Page.GetByRoleOptions().setName("Accept Until").setExact(true))
            .fill(today.minusDays(2) + "T00:00");
        page.locator("input[name=post]").click();
        assertThat(page.getByRole(AriaRole.ALERT)).containsText("Assignment due date set to be in the past");
        page.locator("input[name=post]").click();
        assertThat(page.locator("#assignments-list")).containsText(title);
    }

    private void openSubmissionList(String siteUrl, String title) {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Assignments");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Grade " + title).setExact(true)).click();
        assertThat(page.locator("#submissionList")).isVisible();
    }

    private Locator studentRow(TestUser student) {
        return page.locator("#submissionList tr").filter(new Locator.FilterOptions().setHasText("(" + student.username() + ")"));
    }
}
