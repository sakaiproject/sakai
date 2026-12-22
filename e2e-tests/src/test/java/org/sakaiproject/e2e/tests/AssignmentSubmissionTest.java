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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Locator;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Assignments regression script: student submissions ("Basic Functional Testing" section 3,
 * "Submission Types" and "Honor Pledge").
 */
class AssignmentSubmissionTest extends SakaiUiTestBase {

    private static String siteUrl;

    private AssignmentsUi assignments;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID));
        }
    }

    /** Basic Functional Testing 3.01-3.04: drafts and assignments that are not open yet stay hidden from students. */
    @Test
    void studentsOnlySeeOpenPostedAssignments() {
        String id = sakai.randomId();
        String open = "Basic Test1 " + id;
        String draft = "Draft HW1 " + id;
        String future = "Future Open " + id;
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-list-student", "Student")) {
            assignments.open(siteUrl);
            assignments.createAssignment(open, "Inline and Attachments");

            assignments.add();
            assignments.title(draft);
            assignments.assignToSite();
            assignments.instructions("<p>Not ready yet.</p>");
            assignments.maxPoints("10");
            assignments.formButton("save");
            assertThat(assignments.assignmentRow(draft)).hasCount(0);
            Locator draftRow = page.locator("#assignments-list tbody tr").filter(new Locator.FilterOptions().setHasText(draft));
            assertThat(draftRow.locator("td[headers='title']")).containsText("Draft - ");
            assertThat(draftRow.locator("td[headers='status']")).hasText("Draft");

            assignments.add();
            assignments.title(future);
            assignments.assignToSite();
            assignments.instructions("<p>Opens tomorrow.</p>");
            LocalDateTime tomorrow = assignments.now().plusDays(1);
            assignments.date("opendate", tomorrow);
            assignments.date("duedate", tomorrow.plusDays(1));
            assignments.date("closedate", tomorrow.plusDays(2));
            assignments.maxPoints("10");
            assignments.post();
            assertThat(assignments.cell(future, "status")).hasText("Not Open");

            sakai.login(student.username());
            assignments.open(siteUrl);
            assertThat(assignments.cell(open, "status")).hasText("Not Started");
            assertThat(page.locator("#assignments-list")).not().containsText(draft);
            assertThat(page.locator("#assignments-list")).not().containsText(future);
        }
    }

    /** Basic Functional Testing 3.05-3.08: a saved draft with text and a file stays in progress. */
    @Test
    void draftWithTextAndFileStaysInProgress() {
        String title = "Draft Work " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-draft-student", "Student")) {
            assignments.open(siteUrl);
            assignments.createAssignment(title, "Inline and Attachments");

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(page.locator("main#content")).containsText("Instructions for " + title + ".");
            assignments.submissionText("<p>My first thoughts.</p>");
            assignments.attach(AssignmentsUi.textFile("notes.txt", "Some notes"));

            assignments.button("Preview");
            assertThat(page.locator("main#content")).containsText("My first thoughts.");
            assertThat(page.locator("main#content")).containsText("notes.txt");
            assignments.button("Save Draft");
            assertThat(page.locator("main#content")).containsText("You have successfully saved your work but NOT submitted yet. "
                + "To complete submission, you must select the Submit button.");
            assignments.backToList();
            assertThat(assignments.cell(title, "status")).hasText("In progress");
        }
    }

    /** Basic Functional Testing 3.09-3.16: cancelling discards the text, Edit keeps it until it is submitted. */
    @Test
    void cancelDiscardsTheTextAndEditKeepsItUntilSubmitted() {
        String title = "Basic Test " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-cancel-student", "Student")) {
            assignments.open(siteUrl);
            assignments.createAssignment(title, "Inline and Attachments");

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assignments.submissionText("<p>Text to throw away.</p>");
            page.locator("input#cancel:visible").click();
            assertThat(page.locator("#confirmationDialogue")).containsText(
                "Your changes will be discarded. Are you sure you want to cancel?");
            sakai.submitForm(() -> page.locator("#confirmationDialogue input#yes").click());
            assertThat(assignments.cell(title, "status")).hasText("Not Started");

            assignments.openAssignment(title);
            assertFalse(assignments.submissionText().contains("Text to throw away."));

            assignments.submissionText("<p>First answer.</p>");
            assignments.button("Proceed");
            assertThat(page.locator("main#content")).containsText(AssignmentsUi.SUBMIT_CONFIRM_ALERT);
            assignments.button("Edit");
            assertTrue(assignments.submissionText().contains("First answer."));

            assignments.submissionText("<p>Final answer.</p>");
            assignments.proceedAndSubmit();
            assertEquals(List.of("saved draft", "saved draft", "submitted"), assignments.history());
            assignments.backToList();
            assertThat(assignments.cell(title, "status")).hasText(Pattern.compile("^\\s*Submitted\\s+\\S"));
        }
    }

    /** Basic Functional Testing 3.18-3.21: several PDF files without inline text, and the submission history. */
    @Test
    void severalPdfFilesAreSubmittedAndRecordedInTheHistory() {
        String title = "Files Test " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-files-student", "Student")) {
            assignments.open(siteUrl);
            assignments.createAssignment(title, "Inline and Attachments");

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assignments.attach(AssignmentsUi.pdf("essay.pdf"));
            assignments.attach(AssignmentsUi.pdf("figures.pdf"));
            assignments.button("Proceed");
            assertThat(page.locator("main#content")).containsText(AssignmentsUi.SUBMIT_CONFIRM_ALERT);
            assertThat(page.locator("main#content")).containsText("essay.pdf");
            assertThat(page.locator("main#content")).containsText("figures.pdf");
            assignments.button("Submit");
            assertThat(page.locator("main#content")).containsText("You have successfully submitted your work.");
            assertThat(page.locator("main#content")).containsText("essay.pdf");
            assertEquals(List.of("saved draft", "submitted"), assignments.history());
            assignments.backToList();
            assertThat(assignments.cell(title, "status")).hasText(Pattern.compile("^\\s*Submitted\\s+\\S"));
        }
    }

    @Test
    void sortingByStatusKeepsAssignmentsGroupedByStudent() {
        String id = sakai.randomId();
        String title = "Submitted " + id;
        String surname = "Grouping" + id;
        try (SakaiHelper.TestUser first = assignments.newMember(siteUrl, "asn-first", "Student", "Ada", surname);
             SakaiHelper.TestUser second = assignments.newMember(siteUrl, "asn-second", "Student", "Ben", surname)) {
            assignments.open(siteUrl);
            assignments.createAssignment(title, "Inline only");
            assignments.createAssignment("Unsubmitted " + id, "Inline only");

            sakai.login(first.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assignments.submissionText("<p>My answer</p>");
            assignments.proceedAndSubmit();

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.menu("Assignments by Student");
            page.locator("#assignmentsByStudent_wrapper .dt-length select").selectOption("50");
            page.locator("main#content input[type='search']").fill(surname);
            Locator students = page.locator("#assignmentsByStudent .dtrg-group a");
            assertThat(students).hasCount(2);
            Locator status = page.locator("#assignmentsByStudent th#status");
            status.click();
            students.nth(1).click();
            assertThat(students.first()).containsText(first.username());
            assertThat(students.nth(1)).containsText(second.username());
            students.first().click();
            assertThat(page.locator("#assignmentsByStudent td[headers='status']")).containsText(new String[] { "Submitted" });
            assertThat(students).hasCount(2);

            status.click();
            assertThat(students).hasCount(2);
            assertThat(students.first()).containsText(second.username());
        }
    }

    /** Basic Functional Testing 3.22-3.26: an instructor submits on behalf of a student from Assignments by Student. */
    @Test
    void instructorSubmitsOnBehalfOfAStudent() {
        String title = "On Behalf " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-behalf-student", "Student", "Behalf")) {
            assignments.open(siteUrl);
            assignments.createAssignment(title, "Inline and Attachments");
            assignments.menu("Assignments by Student");
            // Students of the course roster join the site too, so look the student up.
            page.locator("main#content input[type='search']").fill(student.username());
            page.locator("main#content a").filter(new Locator.FilterOptions().setHasText(student.username())).first().click();
            page.waitForLoadState();
            page.locator("main#content tr").filter(new Locator.FilterOptions().setHasText(title))
                .locator("a").filter(new Locator.FilterOptions().setHasText("Submit on behalf of Student")).click();
            page.waitForLoadState();
            assertThat(page.locator("main#content")).containsText("This is an example preview of how students will see the assignment. "
                + "You may work through this assignment as a student would, including submitting it.");
            assertThat(page.locator("main#content")).containsText(Pattern.compile("Submit on behalf of Student\\s+Behalf Test"));

            assignments.submissionText("<p>Handed in on paper and typed by the instructor.</p>");
            // For the instructor, Proceed submits straight away.
            assignments.button("Proceed");
            assertThat(page.locator("main#content")).containsText("You have successfully submitted your work.");
            assertThat(page.locator("main#content")).containsText(Pattern.compile("\\(instructor1\\) submitted on behalf of Behalf Test"));
            page.locator("input[type='submit'][value='Back to list']").click();
            page.waitForLoadState();
            Locator row = page.locator("main#content tr").filter(new Locator.FilterOptions().setHasText(title));
            assertThat(row).containsText("Ungraded");
        }
    }

    /** Submission Types 1-4: each type offers only its own way to submit, and the instructor sees the submission. */
    @ParameterizedTest
    @CsvSource({"Attachments only, false, true", "Inline only, true, false", "Inline and Attachments, true, true"})
    void eachSubmissionTypeOffersItsOwnWayToSubmit(String type, boolean inline, boolean attachments) {
        String title = type + " " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-type-student", "Student", "Typed")) {
            assignments.open(siteUrl);
            assignments.createAssignment(title, type);

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(page.locator("#clonableUpload")).hasCount(attachments ? 1 : 0);
            assertThat(page.locator("textarea[id='" + AssignmentsUi.SUBMISSION_TEXT + "']")).hasCount(inline ? 1 : 0);
            if (inline) {
                assignments.submissionText("<p>Typed answer.</p>");
            }
            if (attachments) {
                assignments.attach(AssignmentsUi.textFile("answer.txt", "Attached answer"));
            }
            assignments.proceedAndSubmit();
            if (attachments) {
                assertThat(page.locator("main#content")).containsText("answer.txt");
            }
            assignments.backToList();

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            Locator row = page.locator("main#content tr").filter(new Locator.FilterOptions().setHasText(student.username()));
            assertThat(row).containsText("Submitted");
            row.locator("a").filter(new Locator.FilterOptions().setHasText(student.username())).first().click();
            page.waitForLoadState();
            if (inline) {
                assertThat(page.locator("main#content")).containsText("Typed answer.");
            }
            if (attachments) {
                assertThat(page.locator("main#content")).containsText("answer.txt");
            }
        }
    }

    /** Submission Types 5: students cannot submit a non-electronic assignment. */
    @Test
    void nonElectronicAssignmentsTellStudentsToContactTheInstructor() {
        String title = "Paper Only " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-paper-student", "Student")) {
            assignments.open(siteUrl);
            assignments.createAssignment(title, "Non-electronic");

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(page.locator("main#content")).containsText(
                "This assignment does not accept online submissions. Contact your instructor for additional instructions.");
            assertThat(page.locator("input#confirm, input#post, #clonableUpload")).hasCount(0);
        }
    }

    /** Honor Pledge 1 and 2: students agree once, before they see the assignment, and not again after a draft. */
    @Test
    void honorPledgeIsAgreedOnceBeforeTheAssignmentShows() {
        String title = "Pledged " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-pledge-student", "Student")) {
            createPledgedAssignment(title);

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(page.locator("main#content")).containsText(
                "I have not given, received, or used any unauthorized assistance on this assignment.");
            assertThat(page.locator("textarea[id='" + AssignmentsUi.SUBMISSION_TEXT + "']")).hasCount(0);
            agreeToHonorPledge();
            assignments.submissionText("<p>My own work.</p>");
            assignments.button("Save Draft");
            assignments.backToList();

            assignments.openAssignment(title);
            assertThat(page.locator("main#content")).not().containsText(
                "I have not given, received, or used any unauthorized assistance on this assignment.");
            assertTrue(assignments.submissionText().contains("My own work."));
            assignments.proceedAndSubmit();
        }
    }

    /** Honor Pledge 3: after agreeing, the assignment can be submitted from the preview page. */
    @Test
    void honorPledgedAssignmentCanBeSubmittedFromThePreview() {
        String title = "Pledged Preview " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-pledge-preview", "Student")) {
            createPledgedAssignment(title);

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            agreeToHonorPledge();
            assignments.submissionText("<p>Previewed work.</p>");
            assignments.button("Preview");
            assertThat(page.locator("main#content")).containsText("Previewed work.");
            assignments.proceedAndSubmit();
        }
    }

    private void createPledgedAssignment(String title) {
        assignments.open(siteUrl);
        assignments.add();
        assignments.title(title);
        assignments.assignToSite();
        assignments.instructions("<p>Work on your own.</p>");
        assignments.option("new_assignment_check_add_honor_pledge", true);
        assignments.maxPoints("10");
        assignments.option("new_assignment_send_to_gradebook", false);
        assignments.post();
    }

    private void agreeToHonorPledge() {
        sakai.submitForm(() -> page.locator("main#content input[value='Agree'], main#content button:has-text('Agree')").first().click());
        assertThat(page.locator("textarea[id='" + AssignmentsUi.SUBMISSION_TEXT + "']")).hasCount(1);
    }
}
