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
import com.microsoft.playwright.options.SelectOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** Assignments regression script: "Date Test" and "Model Answer". */
class AssignmentDatesTest extends SakaiUiTestBase {

    private static final String CLOSED = "The close date of the assignment has passed. You can no longer submit to this assignment.";

    private static String siteUrl;

    private AssignmentsUi assignments;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.schedule"));
        }
    }

    /** Date Test 2: students in other time zones see the due date in their own time. */
    @Test
    void studentsSeeTheDueDateInTheirOwnTimeZone() {
        String title = "Time Zones " + sakai.randomId();
        assignments.open(siteUrl);
        ZoneId instructorZone = ZoneId.of((String) page.evaluate("() => portal.user.timezone"));
        LocalDateTime due = assignments.now().plusDays(3).withHour(15).withMinute(0).withSecond(0).withNano(0);
        // Skips the test if a clock change makes either date ambiguous.
        assignments.instant(due);
        assignments.instant(due.plusDays(1));
        assignments.add();
        assignments.title(title);
        assignments.instructions("<p>Due in three days.</p>");
        assignments.date("duedate", due);
        assignments.date("closedate", due.plusDays(1));
        assignments.maxPoints("10");
        assignments.option("new_assignment_send_to_gradebook", false);
        assignments.post();

        for (String zone : List.of("America/Los_Angeles", "Asia/Tokyo")) {
            try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-tz", "Student")) {
                sakai.login(student.username());
                sakai.setUserTimeZone(student.username(), zone);
                LocalDateTime local = ZonedDateTime.of(due, instructorZone).withZoneSameInstant(ZoneId.of(zone)).toLocalDateTime();
                Pattern shown = Pattern.compile(String.format("%s %d, %d,?\\s*%d:%02d\\s*%s",
                    local.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US),
                    local.getDayOfMonth(), local.getYear(),
                    local.getHour() % 12 == 0 ? 12 : local.getHour() % 12, local.getMinute(),
                    local.getHour() < 12 ? "AM" : "PM"));
                assignments.open(siteUrl);
                assertThat(assignments.cell(title, "dueDate")).containsText(shown);
                assignments.openAssignment(title);
                assertThat(page.locator("main#content")).containsText(shown);
            }
        }
    }

    /**
     * Date Test 3: a student who waits past the close date cannot submit, whether the work was
     * typed before the due date or proceeded between the due and the accept until dates.
     */
    @Test
    void nothingIsSubmittedAfterTheAcceptUntilDate() {
        String sameDate = "Close At Due " + sakai.randomId();
        String laterDate = "Close After Due " + sakai.randomId();
        try (SakaiHelper.TestUser waiter = assignments.newMember(siteUrl, "asn-close-wait", "Student", "Waiter");
             SakaiHelper.TestUser latecomer = assignments.newMember(siteUrl, "asn-close-late", "Student", "Latecomer")) {
            assignments.open(siteUrl);
            LocalDateTime due = assignments.now().plusMinutes(3);
            Instant dueAt = assignments.instant(due);
            Instant laterAt = assignments.instant(due.plusMinutes(2));
            createDated(sameDate, due, due);
            createDated(laterDate, due, due.plusMinutes(2));

            sakai.login(waiter.username());
            assignments.open(siteUrl);
            assignments.openAssignment(sameDate);
            assignments.submissionText("<p>Typed in time.</p>");
            AssignmentsUi.assertBefore(dueAt);
            assignments.waitUntil(dueAt.plusSeconds(5));
            assignments.button("Proceed");
            assertThat(page.locator("main#content")).containsText(CLOSED);

            sakai.login(latecomer.username());
            assignments.open(siteUrl);
            assignments.openAssignment(sameDate);
            // Proceed is a plain button and Submit a submit button: neither may be offered.
            assertThat(page.locator("main#content input[value='Proceed']")).hasCount(0);
            assertThat(page.locator("main#content input[value='Submit']")).hasCount(0);

            sakai.login(waiter.username());
            assignments.open(siteUrl);
            assignments.openAssignment(laterDate);
            assignments.submissionText("<p>Proceeded late.</p>");
            assignments.button("Proceed");
            assignments.waitUntil(laterAt.plusSeconds(5));
            assignments.button("Submit");
            assertThat(page.locator("main#content")).containsText(CLOSED);
        }
    }

    /** Date Test 4.04: without the Calendar tool, the due date cannot be added to the calendar. */
    @Test
    void siteWithoutCalendarDoesNotOfferToAddTheDueDate() {
        String withoutCalendar = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID));
        assignments.open(withoutCalendar);
        assignments.add();
        assertThat(page.locator("#new_assignment_check_add_due_date")).hasCount(0);
        assignments.open(siteUrl);
        assignments.add();
        assertThat(page.locator("#new_assignment_check_add_due_date")).isVisible();
    }

    /** Model Answer 1: shown once the student submits, not with a draft or in the preview. */
    @Test
    void modelAnswerAfterSubmittingIsHiddenInDraftsAndPreviews() {
        String title = "Model After Submit " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-model-sub", "Student")) {
            createWithModelAnswer(title, "After student submits", null);

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(modelAnswer()).hasCount(0);
            assignments.submissionText("<p>Draft answer.</p>");
            assignments.button("Save Draft");
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(modelAnswer()).hasCount(0);
            assignments.button("Proceed");
            assertThat(modelAnswer()).hasCount(0);
            assignments.button("Submit");
            assertThat(page.locator("main#content")).containsText("Submission Confirmation");
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertModelAnswerShown(title);
        }
    }

    /** Model Answer 2: shown before the student starts. */
    @Test
    void modelAnswerBeforeStartingShowsAtOnce() {
        String title = "Model Before Start " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-model-pre", "Student")) {
            createWithModelAnswer(title, "Before student starts assignment", null);
            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertModelAnswerShown(title);
        }
    }

    /** Model Answer 3: shown only once the grade is released, not when it is only saved. */
    @Test
    void modelAnswerAfterReturningWaitsForTheReleasedGrade() {
        String title = "Model After Return " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-model-ret", "Student")) {
            createWithModelAnswer(title, "After submission is graded and returned", null);

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(modelAnswer()).hasCount(0);
            assignments.submissionText("<p>Answer to grade.</p>");
            assignments.proceedAndSubmit();
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(modelAnswer()).hasCount(0);

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            assignments.openSubmission(student.username());
            assignments.graderGrade("8");
            assignments.graderSave();

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(modelAnswer()).hasCount(0);

            sakai.login("instructor1");
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            assignments.openSubmission(student.username());
            assignments.graderSaveAndRelease();

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertModelAnswerShown(title);
        }
    }

    /** Model Answer 4: shown only after the accept until date, not after the due date. */
    @Test
    void modelAnswerAfterTheAcceptUntilDateWaitsForIt() {
        String title = "Model After Close " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-model-close", "Student")) {
            assignments.open(siteUrl);
            LocalDateTime due = assignments.now().plusMinutes(3);
            Instant dueAt = assignments.instant(due);
            Instant closeAt = assignments.instant(due.plusMinutes(2));
            createWithModelAnswer(title, "After accept-until date", due);

            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(modelAnswer()).hasCount(0);
            assignments.submissionText("<p>Answer in time.</p>");
            assignments.proceedAndSubmit();
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            // The page must have been loaded before the due date for the check to mean anything.
            AssignmentsUi.assertBefore(dueAt);
            assertThat(modelAnswer()).hasCount(0);

            assignments.waitUntil(dueAt.plusSeconds(5));
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(modelAnswer()).hasCount(0);

            assignments.waitUntil(closeAt.plusSeconds(5));
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertModelAnswerShown(title);
        }
    }

    private Locator modelAnswer() {
        return page.locator("#toggleModel");
    }

    private void assertModelAnswerShown(String title) {
        assertThat(modelAnswer()).isVisible();
        modelAnswer().click();
        assertThat(page.locator(".toggledContent.model")).containsText("Model answer for " + title + ".");
    }

    private void createDated(String title, LocalDateTime due, LocalDateTime acceptUntil) {
        assignments.add();
        assignments.title(title);
        assignments.instructions("<p>Watch the clock.</p>");
        assignments.date("duedate", due);
        assignments.date("closedate", acceptUntil);
        assignments.maxPoints("10");
        assignments.option("new_assignment_send_to_gradebook", false);
        assignments.post();
    }

    /**
     * Creates an assignment with a model answer shown to students at the given moment; when a
     * due date is given, the accept until date is two minutes later.
     */
    private void createWithModelAnswer(String title, String showTo, LocalDateTime due) {
        assignments.open(siteUrl);
        assignments.add();
        assignments.title(title);
        assignments.instructions("<p>Compare with the model answer.</p>");
        if (due != null) {
            assignments.date("duedate", due);
            assignments.date("closedate", due.plusMinutes(2));
        }
        assignments.maxPoints("10");
        assignments.option("new_assignment_send_to_gradebook", false);
        page.locator("#modelanswer_add").click();
        page.locator("#modelanswer_text").fill("Model answer for " + title + ".");
        page.locator("#modelanswer_to").selectOption(new SelectOption().setLabel(showTo));
        page.locator("#modelanswer_save").click();
        assertThat(page.locator("#hasmodelanswer")).isVisible();
        assignments.post();
    }
}
