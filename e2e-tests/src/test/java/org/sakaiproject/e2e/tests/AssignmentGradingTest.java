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

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Assignments regression script: grading ("Basic Functional Testing" section 4,
 * "Instructor Grading" sections 2 to 4 and "Draft Test").
 */
class AssignmentGradingTest extends SakaiUiTestBase {

    private static String siteUrl;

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
     * Basic Functional Testing 4: the instructor adds the assignment to the Gradebook once it
     * has submissions, grades drafts and submissions in the grader, and releases the grades.
     */
    @Test
    void graderGradesWorkThatStudentsSeeOnceReleased() {
        String title = "Basic Test " + sakai.randomId();
        try (SakaiHelper.TestUser drafter = assignments.newMember(siteUrl, "asn-grade-draft", "Student", "Drafter");
             SakaiHelper.TestUser writer = assignments.newMember(siteUrl, "asn-grade-text", "Student", "Writer");
             SakaiHelper.TestUser uploader = assignments.newMember(siteUrl, "asn-grade-files", "Student", "Uploader");
             SakaiHelper.TestUser absent = assignments.newMember(siteUrl, "asn-grade-none", "Student", "Absent");
             StudentView student = new StudentView()) {
            assignments.open(siteUrl);
            assignments.createAssignment(title, "Inline and Attachments");

            student.openAssignment(drafter, title);
            student.assignments.submissionText("<p>Unfinished draft.</p>");
            student.assignments.attach(AssignmentsUi.textFile("draft.txt", "Draft notes"));
            student.assignments.button("Save Draft");

            student.openAssignment(writer, title);
            student.assignments.submissionText("<p>Written answer.</p>");
            student.assignments.proceedAndSubmit();

            student.openAssignment(uploader, title);
            student.assignments.attach(AssignmentsUi.pdf("part1.pdf"));
            student.assignments.attach(AssignmentsUi.pdf("part2.pdf"));
            student.assignments.proceedAndSubmit();

            assignments.openTool(siteUrl, "Gradebook");
            assertThat(page.locator(".tabulator-col[data-assignment-id]")
                .filter(new Locator.FilterOptions().setHasText(title))).hasCount(0);

            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Edit");
            assertThat(assignments.formAlert()).containsText("Assignment " + title + " has submissions.");
            assertThat(assignments.formAlert()).containsText("You are revising an assignment after the open date.");
            assignments.option("new_assignment_send_to_gradebook", true);
            LocalDateTime due = assignments.now().minusHours(1);
            assignments.date("opendate", due.minusDays(1));
            assignments.postWithPastDueDate(due, due);

            assignments.assignmentAction(title, "Grade");
            assertThat(assignments.submissionRow(drafter.username()).locator("td[headers='status']"))
                .containsText("Ungraded - In progress");
            assertThat(assignments.submissionRow(writer.username()).locator("td[headers='status']"))
                .containsText("Ungraded - Submitted");
            assertThat(assignments.submissionRow(uploader.username()).locator("td[headers='status']"))
                .containsText("Ungraded - Submitted");
            assertThat(assignments.submissionRow(drafter.username()).locator("td[headers='attachment'] img, td[headers='attachment'] i, td[headers='attachment'] span"))
                .not().hasCount(0);
            assertThat(assignments.submissionRow(uploader.username()).locator("td[headers='attachment'] img, td[headers='attachment'] i, td[headers='attachment'] span"))
                .not().hasCount(0);

            assignments.openSubmission(drafter.username());
            Locator grader = page.locator("sakai-grader");
            assertThat(grader).containsText("Draft");
            assertThat(grader).containsText("Unfinished draft.");
            assertThat(grader).containsText("draft.txt");
            assertThat(page.locator("#score-grade-input")).isVisible();
            assertThat(grader).containsText("(max 10.00)");
            for (String control : new String[] {"Add Feedback Comment", "Add Attachments", "Add Private Notes"}) {
                assertThat(grader.locator("button").filter(new Locator.FilterOptions().setHasText(control)).first()).isVisible();
            }
            assertThat(grader.getByLabel("Allow Extension")).isVisible();
            assignments.graderGrade("7");
            assignments.graderSave();

            assignments.graderSubmissionsOnly(true);
            assertThat(grader).containsText("You've applied some settings. Click on the cog icon below to view them.");
            assignments.graderSelect(writer.username());
            assertThat(grader).containsText("Submitted");
            assertThat(grader).containsText("Written answer.");
            assignments.graderGrade("8");
            assignments.graderSave();

            assignments.graderSelect(uploader.username());
            assertThat(grader).containsText("part1.pdf");
            assertThat(grader).containsText("part2.pdf");
            assignments.graderGrade("9");
            assignments.graderSave();
            assertThat(assignments.graderStudents().filter(new Locator.FilterOptions().setHasText(absent.username())))
                .hasCount(0);

            assignments.graderSubmissionsOnly(false);
            assertThat(assignments.graderStudents().filter(new Locator.FilterOptions().setHasText(absent.username())))
                .hasCount(1);
            assignments.graderSelect(absent.username());
            assignments.graderFeedbackComment("<p>Please hand in your work.</p>");

            assignments.graderReturnToList();
            assertThat(assignments.submissionRow(drafter.username()).locator("td[headers='grade']")).containsText("7");
            assertThat(assignments.submissionRow(writer.username()).locator("td[headers='grade']")).containsText("8");
            assertThat(assignments.submissionRow(uploader.username()).locator("td[headers='grade']")).containsText("9");
            assertThat(assignments.submissionRow(writer.username()).locator("td[headers='gradereleased'] .si-check")).hasCount(0);

            assignments.releaseGrades();
            for (SakaiHelper.TestUser graded : List.of(drafter, writer, uploader)) {
                assertThat(assignments.submissionRow(graded.username()).locator("td[headers='gradereleased'] .si-check"))
                    .hasCount(1);
            }

            student.open(writer);
            assertThat(student.assignments.cell(title, "status")).containsText("Returned");
            student.assignments.openAssignment(title);
            assertThat(student.page.locator("main#content")).containsText("8");
            student.assertGradebookGrade(title, "8");

            // Releasing grades also releases feedback given without a grade.
            student.openAssignment(absent, title);
            assertThat(student.page.locator("main#content")).containsText("Please hand in your work.");
        }
    }

    /** Instructor Grading 2: feedback for several students at once, and releasing the grade of one of them. */
    @Test
    void feedbackForSeveralStudentsAndReleasedGrades() {
        String title = "HW2 " + sakai.randomId();
        try (SakaiHelper.TestUser graded = assignments.newMember(siteUrl, "asn-fb-graded", "Student", "Graded");
             SakaiHelper.TestUser first = assignments.newMember(siteUrl, "asn-fb-first", "Student", "First");
             SakaiHelper.TestUser second = assignments.newMember(siteUrl, "asn-fb-second", "Student", "Second")) {
            assignments.open(siteUrl);
            assignments.createAssignment(title);
            submitText(graded, title, "<p>Graded work.</p>");

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            for (SakaiHelper.TestUser student : List.of(first, second)) {
                assignments.submissionRow(student.username()).locator("input[name='selectedAllowResubmit']").check();
            }
            Locator feedback = page.locator("#sendFeedbackPanelContent");
            assertThat(feedback).isVisible();
            feedback.locator("textarea[name='commentFeedback']").fill("Remember to hand in HW2.");
            sakai.submitForm(() -> feedback.locator("input[name='eventSubmit_doSave_send_feedback']").click());
            assertThat(page.locator("#sendFeedbackPanel")).containsText("Feedback has been saved successfully.");
            for (SakaiHelper.TestUser student : List.of(first, second)) {
                assertThat(assignments.submissionRow(student.username()).locator("td[headers='status']")).containsText("Commented");
            }

            assignments.openSubmission(graded.username());
            assignments.graderGrade("9");
            assignments.graderFeedbackComment("<p>Well argued.</p>");
            assignments.graderReturnToList();
            assignments.releaseGrades();
            assertThat(assignments.submissionRow(graded.username()).locator("td[headers='gradereleased'] .si-check")).hasCount(1);

            sakai.login(graded.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            Locator content = page.locator("main#content");
            assertThat(content).containsText("9");
            assertThat(content).containsText("Additional instructor's comments about your submission");
            assertThat(content).containsText("Well argued.");
        }
    }

    /** Instructor Grading 3: one grade for every participant without a grade, then for those without a submission. */
    @Test
    void defaultGradeForParticipantsWithoutAGradeOrASubmission() {
        String title = "HW3 " + sakai.randomId();
        try (SakaiHelper.TestUser high = assignments.newMember(siteUrl, "asn-def-high", "Student", "High");
             SakaiHelper.TestUser ungraded = assignments.newMember(siteUrl, "asn-def-zero", "Student", "Zero");
             SakaiHelper.TestUser missing = assignments.newMember(siteUrl, "asn-def-missing", "Student", "Missing");
             StudentView student = new StudentView()) {
            assignments.open(siteUrl);
            assignments.createAssignment(title);
            student.submitText(high, title, "<p>Complete answer.</p>");
            student.submitText(ungraded, title, "<p>Partial answer.</p>");
            assignments.assignmentAction(title, "Grade");
            assignments.openSubmission(high.username());
            assignments.graderGrade("6");
            assignments.graderSave();
            assignments.graderReturnToList();

            assignments.defaultGrade("notGrade", "0");
            assertThat(assignments.submissionRow(ungraded.username()).locator("td[headers='grade']")).containsText("0");
            assertThat(assignments.submissionRow(ungraded.username()).locator("td[headers='status']")).containsText("Graded");
            assertThat(assignments.submissionRow(missing.username()).locator("td[headers='grade']")).hasText("");
            assignments.releaseGrades();
            assertThat(assignments.submissionRow(high.username()).locator("td[headers='gradereleased'] .si-check")).hasCount(1);
            assertThat(assignments.submissionRow(ungraded.username()).locator("td[headers='gradereleased'] .si-check")).hasCount(1);

            assignments.defaultGrade("notSubmit", "0");
            Locator missingRow = assignments.submissionRow(missing.username());
            assertThat(missingRow.locator("td[headers='grade']")).containsText("0");
            assertThat(missingRow.locator("td[headers='status']")).containsText("Graded");
            assertThat(missingRow.locator("td[headers='gradereleased'] .si-check")).hasCount(0);
            assignments.releaseGrades();

            student.sakai.login(high.username());
            student.assertGradebookGrade(title, "6");
            student.sakai.login(ungraded.username());
            student.assertGradebookGrade(title, "0");
            student.sakai.login(missing.username());
            student.assertGradebookGrade(title, "0");
        }
    }

    /** Instructor Grading 4: the parts of the grader, and nothing of one student showing for the next. */
    @Test
    void graderOffersFeedbackAttachmentsNotesAndResubmissions() {
        String title = "HW4 " + sakai.randomId();
        try (SakaiHelper.TestUser first = assignments.newMember(siteUrl, "asn-ui-first", "Student", "Alpha");
             SakaiHelper.TestUser second = assignments.newMember(siteUrl, "asn-ui-second", "Student", "Beta")) {
            assignments.open(siteUrl);
            assignments.createAssignment(title);
            submitText(first, title, "<p>Alpha answer.</p>");
            submitText(second, title, "<p>Beta answer.</p>");

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.cell(title, "num_submissions").locator("a").first().click();
            page.waitForLoadState();
            assignments.openSubmission(first.username());
            assignments.graderSubmissionsOnly(true);
            assertThat(assignments.graderStudents()).hasCount(2);

            Locator grader = page.locator("sakai-grader");
            assertThat(grader).containsText("Submitted");
            assertThat(grader).containsText("Alpha answer.");
            assertThat(grader.locator("button").filter(new Locator.FilterOptions().setHasText("Submission History"))).isVisible();
            assertThat(grader).containsText("(max 10.00)");

            assignments.graderInlineFeedback("<p>Alpha answer. {{Cite a source.}}</p>");
            assertThat(page.locator("#grader-feedback-text")).containsText("Cite a source.");

            assignments.graderGrade("10");
            assignments.graderFeedbackComment("<p>Excellent work.</p>");
            assertThat(page.locator("#feedback-snippet")).containsText("Excellent work.");

            // The picker creates its file input when the button is clicked.
            page.waitForFileChooser(() -> page.locator("sakai-grader-file-picker button").click())
                .setFiles(AssignmentsUi.textFile("rubric-notes.txt", "Marked against the rubric"));
            assertThat(grader).containsText("rubric-notes.txt");

            assignments.graderPrivateNotes("<p>Check the sources next time.</p>");
            assertThat(page.locator("#private-notes-snippet")).containsText("Check the sources next time.");

            // Reopen the submission to verify that Done persisted the note and attachment.
            assignments.graderReturnToList();
            assignments.openSubmission(first.username());
            assertThat(page.locator("#private-notes-snippet")).containsText("Check the sources next time.");
            assertThat(grader).containsText("rubric-notes.txt");
            assignments.graderSubmissionsOnly(true);

            grader.getByLabel("Allow Resubmission").check();
            assertThat(grader).containsText("Number of resubmissions allowed");
            assertThat(grader).containsText("Accept Resubmission Until");
            grader.locator("select").filter(new Locator.FilterOptions().setHas(page.locator("option[value='1']")))
                .first().selectOption("1");

            assignments.graderSaveAndRelease();
            assignments.graderNext();
            assertThat(assignments.graderStudent()).containsText(second.username());
            assertThat(page.locator("#score-grade-input")).hasValue("");
            assertThat(page.locator("#feedback-snippet")).isHidden();
            assertThat(page.locator("#private-notes-snippet")).isHidden();
            assertThat(grader).not().containsText("rubric-notes.txt");

            sakai.login(first.username());
            assignments.open(siteUrl);
            assertThat(assignments.cell(title, "status")).containsText("Resubmission Allowed");
            assertThat(assignments.cell(title, "grade")).hasText("10.00/10.00");
            assignments.openAssignment(title);
            Locator content = page.locator("main#content");
            assertThat(content).containsText("Cite a source.");
            assertThat(content).containsText("Excellent work.");
            assertThat(content).containsText("rubric-notes.txt");
            assertThat(content).not().containsText("Check the sources next time.");
        }
    }

    /**
     * Draft Test: drafts left when the accept until date passes show as drafts to the instructor,
     * who can read, grade and return them.
     */
    @Test
    void draftsLeftAtTheAcceptUntilDateCanBeGradedAndReturned() {
        String title = "HW Draft Test " + sakai.randomId();
        try (SakaiHelper.TestUser texter = assignments.newMember(siteUrl, "asn-dt-text", "Student", "Texter");
             SakaiHelper.TestUser uploader = assignments.newMember(siteUrl, "asn-dt-file", "Student", "Filer");
             SakaiHelper.TestUser saver = assignments.newMember(siteUrl, "asn-dt-save", "Student", "Saver");
             StudentView studentView = new StudentView()) {
            assignments.open(siteUrl);
            assignments.add();
            assignments.title(title);
            assignments.instructions("<p>Hand it in before the deadline.</p>");
            LocalDateTime now = assignments.now();
            LocalDateTime due = now.minusHours(2);
            LocalDateTime close = now.minusHours(1);
            LocalDateTime openClose = now.plusDays(1);
            assignments.date("opendate", now.minusDays(1));
            assignments.date("duedate", openClose);
            assignments.date("closedate", openClose);
            assignments.maxPoints("10");
            assignments.assignToSite();
            assignments.post();

            studentView.openAssignment(texter, title);
            studentView.assignments.submissionText("<p>Proceeded text.</p>");
            studentView.assignments.button("Proceed");

            studentView.openAssignment(uploader, title);
            studentView.assignments.attach(AssignmentsUi.textFile("proceeded.txt", "Proceeded file"));
            studentView.assignments.button("Proceed");

            studentView.openAssignment(saver, title);
            studentView.assignments.submissionText("<p>Saved text.</p>");
            studentView.assignments.attach(AssignmentsUi.textFile("saved.txt", "Saved file"));
            studentView.assignments.button("Save Draft");

            assignments.assignmentAction(title, "Edit");
            assignments.postWithPastDueDate(due, openClose);
            assignments.assignmentAction(title, "Grade");
            assignments.openSubmission(texter.username());
            Locator grader = page.locator("sakai-grader");
            assertThat(grader).containsText("Draft");
            assertThat(grader).not().containsText("Proceeded text.");

            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Edit");
            assignments.postWithPastDueDate(due, close);
            assignments.assignmentAction(title, "Grade");
            for (SakaiHelper.TestUser student : List.of(texter, uploader, saver)) {
                assertThat(assignments.submissionRow(student.username()).locator("td[headers='status']"))
                    .containsText("Ungraded - In progress");
            }
            assignments.openSubmission(texter.username());
            assertThat(grader).containsText("Still a draft - not submitted.");
            assertThat(grader).containsText("Proceeded text.");
            assignments.graderGrade("5");
            assignments.graderSave();
            assignments.graderSelect(uploader.username());
            assertThat(grader).containsText("Still a draft - not submitted.");
            assertThat(grader).containsText("proceeded.txt");
            assignments.graderGrade("6");
            assignments.graderSave();
            assignments.graderSelect(saver.username());
            assertThat(grader).containsText("Saved text.");
            assertThat(grader).containsText("saved.txt");
            assignments.graderGrade("7");
            assignments.graderSave();
            assignments.graderReturnToList();
            assignments.releaseGrades();

            studentView.open(saver);
            assertThat(studentView.assignments.cell(title, "status")).containsText("Returned");
            studentView.assignments.openAssignment(title);
            assertThat(studentView.page.locator("main#content")).containsText("7");
        }
    }

    private void submitText(SakaiHelper.TestUser student, String title, String html) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        assignments.submissionText(html);
        assignments.proceedAndSubmit();
    }

    private final class StudentView implements AutoCloseable {
        private final BrowserContext context = newBrowserContext();
        private final Page page = context.newPage();
        private final SakaiHelper sakai = new SakaiHelper(page, SakaiEnvironment.baseUrl(), context.request());
        private final AssignmentsUi assignments = new AssignmentsUi(page, sakai);

        private void open(SakaiHelper.TestUser student) {
            sakai.login(student.username());
            assignments.open(siteUrl);
        }

        private void openAssignment(SakaiHelper.TestUser student, String title) {
            open(student);
            assignments.openAssignment(title);
        }

        private void submitText(SakaiHelper.TestUser student, String title, String html) {
            openAssignment(student, title);
            assignments.submissionText(html);
            assignments.proceedAndSubmit();
        }

        private void assertGradebookGrade(String title, String grade) {
            assignments.openTool(siteUrl, "Gradebook");
            assertThat(page.locator("main#content tr").filter(new Locator.FilterOptions().setHasText(title)))
                .containsText(Pattern.compile("(^|\\s)" + grade + "(\\s|/|$)"));
        }

        @Override
        public void close() {
            context.close();
        }
    }
}
