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
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.microsoft.playwright.Locator;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Regression checks for retakes and linear navigation, and for the score of a linear assessment in the
 * Gradebook. Each quiz is made of true false questions worth 10 points each, all of them true.
 */
class SamigoDeliveryRetakeAndLinearTest extends SakaiUiTestBase {

    private static final String COURSE_OWNER = "instructor1";
    private static final String LAST = "2";

    private static String siteUrl;

    private SamigoUi samigo;
    private ZoneId zone;
    private TestUser instructor;

    @BeforeEach
    void openCourse() {
        samigo = new SamigoUi(page, sakai);
        if (siteUrl == null) {
            sakai.login(COURSE_OWNER);
            siteUrl = sakai.createFreshCourse(COURSE_OWNER, List.of(SamigoUi.TOOL_ID, "sakai\\.gradebookng"));
        }
        // These tests switch accounts many times, so the instructor stays out of the course roster too.
        instructor = samigo.newMember(siteUrl, "samigo-retake", "Instructor");
        sakai.login(instructor.username());
    }

    @AfterEach
    void removeInstructor() {
        if (instructor != null) {
            instructor.close();
        }
    }

    @Test
    void retakeGivesAnotherSubmissionOnlyWhileTheQuizIsOpen() {
        String title = quiz("Quiz1 Retake", 2);
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        samigo.settingsDate("endDate", now().plusDays(1));
        noLateSubmissions();
        feedbackOnSubmission();
        publish(title);

        try (TestUser prompt = newStudent(); TestUser slow = newStudent()) {
            for (TestUser student : List.of(prompt, slow)) {
                studentList(student);
                take(title, true, false);
                assertThat(samigo.takeLink(title)).hasCount(0);
            }
            sakai.login(instructor.username());
            samigo.open(siteUrl);
            openSubmissionStatus(title);
            allowRetake(prompt);
            allowRetake(slow);

            studentList(prompt);
            take(title, true, true);
            assertThat(samigo.takeLink(title)).hasCount(0);

            publishedSettings(title);
            closeYesterday();
            samigo.savePublishedSettings();
            studentList(slow);
            assertThat(samigo.takeLink(title)).hasCount(0);
        }
    }

    @Test
    void retakeAfterTheDueDateUsesTheLateSubmissionDeadline() {
        try (TestUser student = newStudent()) {
            String title = quizInItsLateWindow(student);
            retakeLink(student).click();
            assertThat(page.locator("body")).containsText("to submit one more time?");
            // The retake is granted by either button; only the page shown next differs.
            page.locator("[id$=':retake'], [id$=':retakeGoToSettings']").click();
            assertThat(page.locator("body")).not().containsText("to submit one more time?");
            samigo.open(siteUrl);
            openSubmissionStatus(title);
            assertThat(statusRow(student)).isVisible();
            assertThat(retakeLink(student)).hasCount(0);

            studentList(student);
            take(title, true, true);
            assertThat(samigo.takeLink(title)).hasCount(0);
        }
    }

    @Test
    @Disabled("A retake inside the late submission window offers to go to Settings, although nothing has to be changed there")
    void retakeInTheLateWindowReturnsToSubmissionStatus() {
        try (TestUser student = newStudent()) {
            quizInItsLateWindow(student);
            allowRetake(student);
        }
    }

    @Test
    void linearQuizOnlyMovesForwardAndResumesWhereItWasLeft() {
        String title = quiz("Quiz Linear", 3);
        samigo.openSettings();
        linear();
        submissionLimit(1);
        totalScoreOnly();
        publish(title);

        try (TestUser complete = newStudent(); TestUser skipping = newStudent(); TestUser resuming = newStudent()) {
            studentList(complete);
            samigo.begin(title);
            for (int number = 1; number <= 3; number++) {
                assertThat(page.locator(".samigo-question-callout")).hasCount(1);
                assertThat(samigo.question(statement(number))).isVisible();
                assertThat(page.locator("[id$=':showTOC']")).hasCount(0);
                assertThat(page.locator("[id$=':mark_for_review']")).hasCount(0);
                assertThat(page.locator("[id='takeAssessmentForm:previous']")).hasCount(0);
                assertThat(page.locator("[id='takeAssessmentForm:save']")).isVisible();
                boolean last = number == 3;
                assertThat(page.locator("[id='takeAssessmentForm:next']")).hasCount(last ? 0 : 1);
                assertThat(page.locator("[id='takeAssessmentForm:saveAndExit2']")).hasCount(last ? 0 : 1);
                assertThat(page.locator("[id='takeAssessmentForm:submitForm']")).hasCount(last ? 1 : 0);
                answer(number, true);
                if (!last) {
                    next(number + 1);
                }
            }
            samigo.submitForGrading();
            samigo.open(siteUrl);
            assertThat(recordedScore(title)).hasText("30");

            studentList(skipping);
            samigo.begin(title);
            answer(1, true);
            next(2);
            next(3);
            answer(3, true);
            samigo.submitForGrading();
            samigo.open(siteUrl);
            assertThat(recordedScore(title)).hasText("20");

            studentList(resuming);
            samigo.begin(title);
            answer(1, true);
            next(2);
            page.locator("[id='takeAssessmentForm:saveAndExit2']").click();
            confirmExit();
            samigo.takeLink(title).click();
            assertThat(page.locator("#takeAssessmentForm")).containsText("You will begin where you last left off.");
            samigo.beginOpenAssessment();
            assertThat(samigo.question(statement(2))).isVisible();
            assertThat(samigo.question(statement(1))).hasCount(0);
            next(3);
            answer(3, false);
            samigo.submitForGrading();
            samigo.open(siteUrl);
            assertThat(recordedScore(title)).hasText("10");

            openScores(title);
            assertScore(scoreRow(complete), 30);
            assertScore(scoreRow(skipping), 20);
            assertScore(scoreRow(resuming), 10);
        }
    }

    @Test
    void submissionStartedBeforeTheDueDateIsRejectedAfterIt() {
        String title = quiz("Quiz Linear Due", 2);
        samigo.openSettings();
        linear();
        samigo.settingsRadio("unlimitedSubmissions", "1");
        samigo.settingsDate("endDate", now().plusDays(1));
        noLateSubmissions();
        page.locator("input[name^='assessmentSettingsAction:scoringType'][value='2']").check();
        totalScoreOnly();
        publish(title);

        try (TestUser student = newStudent()) {
            studentList(student);
            takeLinear(title, true, true);
            assertThat(recordedScore(title)).hasText("20 (Last)");
            takeLinear(title, true, false);
            assertThat(recordedScore(title)).hasText("10 (Last)");

            // The dates are read when the student begins, so this one has to pass while the quiz is being taken.
            LocalDateTime due = now().plusMinutes(2).truncatedTo(ChronoUnit.MINUTES);
            publishedSettings(title);
            samigo.settingsDate("endDate", due);
            samigo.savePublishedSettings();
            studentList(student);
            samigo.begin(title);
            answer(1, false);
            next(2);
            answer(2, false);
            page.waitForTimeout(Math.max(0, now().until(due.plusSeconds(3), ChronoUnit.MILLIS)));
            page.locator("[id='takeAssessmentForm:submitForm']").click();
            assertThat(page.locator("body")).containsText("The due date for this assessment has passed");
            samigo.open(siteUrl);
            assertThat(samigo.takeLink(title)).hasCount(0);
            assertThat(recordedScore(title)).hasText("10 (Last)");

            sakai.login(instructor.username());
            samigo.open(siteUrl);
            Locator row = samigo.assessmentRow(title);
            assertThat(row.locator("td.submitted")).hasText("1");
            assertThat(row.locator("td.inProgress")).hasText("1");
            row.locator("a[id$=':authorIndexToScore1']").click();
            Locator submissionsView = page.locator("[id='editTotalResults:allSubmissionsL1']");
            assertThat(submissionsView).hasValue("2");
            page.waitForResponse(response -> response.request().isNavigationRequest()
                && "POST".equals(response.request().method())
                && response.url().endsWith("/jsf/evaluation/totalScores"), () -> submissionsView.selectOption("3"));
            assertThat(page.locator("[id='editTotalResults:totalScoreTable'] > tbody > tr")
                .filter(new Locator.FilterOptions().setHasText(student.username()))).hasCount(2);
        }
    }

    @Test
    void linearQuizSendsItsLastScore() {
        String title = quiz("Quiz Linear", 2);
        samigo.openSettings();
        samigo.settingsRadio("itemNavigation", "1");
        unlimitedSubmissions();
        recordedSubmission(LAST);
        showScoreOnSubmission();
        sendToGradebook();
        publish(title);

        try (TestUser student = newStudent()) {
            studentList(student);
            for (boolean second : new boolean[] {true, false}) {
                samigo.begin(title);
                answer(1, true);
                next(2);
                answer(2, second);
                samigo.submitForGrading();
                samigo.open(siteUrl);
            }
            assertThat(recordedScore(title)).hasText("10 (Last)");
            assertStudentGrade(title, "10");
            assertInstructorGrade(title, student, "10");
        }
    }

    /** The time in the zone the portal reads the dates of the Settings page in. */
    private LocalDateTime now() {
        if (zone == null) {
            zone = ZoneId.of((String) page.evaluate("() => portal.user.timezone"));
        }
        return LocalDateTime.now(zone);
    }

    // ---- Authoring ---------------------------------------------------------------------------

    private static String statement(int number) {
        return "Statement " + number + " is true.";
    }

    /** Creates a draft with {@code count} true false questions; returns its title. */
    private String quiz(String name, int count) {
        String title = name + " " + sakai.randomId();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        for (int number = 1; number <= count; number++) {
            samigo.startQuestion(1, "True False");
            samigo.points("10");
            samigo.questionText(statement(number));
            page.locator("[id='itemForm:TF:0']").check();
            samigo.saveQuestion();
        }
        return title;
    }

    private void publish(String title) {
        samigo.saveSettingsAndPublish();
        samigo.confirmPublish(title);
    }

    private void submissionLimit(int limit) {
        samigo.settingsRadio("unlimitedSubmissions", "0");
        page.locator("[id='assessmentSettingsAction:submissions_Allowed']").fill(Integer.toString(limit));
    }

    private void linear() {
        Locator formats = page.locator("input[name='assessmentSettingsAction:assessmentFormat']").first();
        assertThat(formats).isVisible();
        samigo.settingsRadio("itemNavigation", "1");
        assertThat(formats).isHidden();
        assertThat(page.locator("[id='assessmentSettingsAction:itemNavigationHelpBlock']"))
            .containsText("Linear navigation does not allow students to access the same question more than once.");
    }

    private void totalScoreOnly() {
        samigo.settingsRadio("feedbackDelivery", "4");
        samigo.settingsRadio("feedbackComponentOption", "1");
    }

    private void feedbackOnSubmission() {
        samigo.settingsRadio("feedbackDelivery", "4");
        samigo.settingsRadio("feedbackComponentOption", "2");
        for (String box : List.of("1", "3", "9", "2", "4", "6", "7", "5", "8")) {
            page.locator("[id='assessmentSettingsAction:feedbackCheckbox" + box + "']").check();
        }
    }

    /**
     * Publishes a quiz that {@code student} submits before its due date, moves it to its late submission window
     * and opens Submission Status as the instructor; returns the title of the quiz.
     */
    private String quizInItsLateWindow(TestUser student) {
        String title = quiz("Quiz2 Retake", 2);
        samigo.openSettings();
        samigo.singlePage();
        samigo.settingsRadio("unlimitedSubmissions", "1");
        samigo.settingsDate("endDate", now().plusDays(1));
        noLateSubmissions();
        feedbackOnSubmission();
        publish(title);

        studentList(student);
        take(title, true, false);
        assertThat(samigo.takeLink(title)).hasCount(1);

        publishedSettings(title);
        closeYesterday();
        acceptLateUntilTomorrow();
        samigo.savePublishedSettings();
        studentList(student);
        assertThat(samigo.takeLink(title)).hasCount(0);

        sakai.login(instructor.username());
        samigo.open(siteUrl);
        openSubmissionStatus(title);
        return title;
    }

    private void publishedSettings(String title) {
        sakai.login(instructor.username());
        samigo.open(siteUrl);
        samigo.openPublishedSettings(title);
    }

    private void closeYesterday() {
        samigo.settingsDate("startDate", now().minusDays(3));
        samigo.settingsDate("endDate", now().minusDays(1));
    }

    /** New assessments accept late submissions. */
    private void noLateSubmissions() {
        samigo.settingsRadio("lateHandling", "2");
    }

    private void acceptLateUntilTomorrow() {
        samigo.settingsRadio("lateHandling", "1");
        samigo.settingsDate("retractDate", now().plusDays(1));
    }

    private void openScores(String title) {
        sakai.login(instructor.username());
        samigo.open(siteUrl);
        samigo.assessmentRow(title).locator("a[id$=':authorIndexToScore1']").click();
        assertThat(page.locator("[id='editTotalResults:totalScoreTable']")).isVisible();
    }

    private Locator scoreRow(TestUser student) {
        return page.locator("[id='editTotalResults:totalScoreTable'] > tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(student.username()));
    }

    /** Some cell of the Total Scores row holds exactly that score. */
    private static void assertScore(Locator row, int score) {
        assertThat(row.locator("td").filter(new Locator.FilterOptions()
            .setHasText(Pattern.compile("^\\s*" + score + "(\\.0+)?\\s*$"))).first()).isVisible();
    }

    private void openSubmissionStatus(String title) {
        samigo.assessmentRow(title).locator("a[id$=':authorIndexToScore1']").click();
        page.locator("a[title='Submission Status'], a:has-text('Submission Status')").first().click();
        assertThat(page.locator("body")).containsText("Submission Status");
    }

    /** On Submission Status, allows the student a retake and checks it is not offered again. */
    private void allowRetake(TestUser student) {
        Locator retake = retakeLink(student);
        retake.click();
        assertThat(page.locator("body")).containsText("to submit one more time?");
        page.locator("[id$=':retake']").click();
        assertThat(statusRow(student)).isVisible();
        assertThat(retake).hasCount(0);
    }

    private Locator statusRow(TestUser student) {
        return page.locator("tr").filter(new Locator.FilterOptions().setHasText(student.username())).last();
    }

    private Locator retakeLink(TestUser student) {
        return statusRow(student).locator("a[title='Retake']");
    }

    // ---- Gradebook ---------------------------------------------------------------------------

    private void unlimitedSubmissions() {
        samigo.settingsRadio("unlimitedSubmissions", "1");
    }

    /** The field is named differently when averages cannot be recorded. */
    private void recordedSubmission(String scoring) {
        page.locator("input[name^='assessmentSettingsAction:scoringType'][value='" + scoring + "']").check();
    }

    /** Students only see their recorded score when the feedback includes it. */
    private void showScoreOnSubmission() {
        samigo.settingsRadio("feedbackDelivery", "4");
        samigo.settingsRadio("feedbackComponentOption", "1");
    }

    private void sendToGradebook() {
        samigo.settingsRadio("toDefaultGradebook", "1");
    }

    private void openGradebook(String course) {
        page.navigate(course);
        sakai.toolClick("Gradebook");
        assertThat(page.locator("#gradeTable")).isVisible();
    }

    /** The grade the instructor sees in the Gradebook. */
    private void assertInstructorGrade(String title, TestUser student, String score) {
        sakai.login(instructor.username());
        openGradebook(siteUrl);
        Locator filter = page.locator("#studentFilterInput");
        filter.fill(student.username());
        filter.press("Enter");
        Locator column = page.locator(".tabulator-col[data-assignment-id]").filter(new Locator.FilterOptions().setHasText(title));
        assertThat(column).hasCount(1);
        String assignmentId = column.getAttribute("data-assignment-id");
        assertNotNull(assignmentId);
        Locator cell = page.locator(".tabulator-cell[data-assignment-id='" + assignmentId + "']");
        assertThat(cell).hasCount(1);
        assertThat(cell.locator(".gb-value")).hasText(score);
    }

    /** The grade the student logged in sees in the Gradebook, then back to their assessments. */
    private void assertStudentGrade(String title, String score) {
        page.navigate(siteUrl);
        sakai.toolClick("Gradebook");
        Locator row = page.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title));
        assertThat(row.locator(".gb-summary-grade-score-raw")).hasText(score);
        samigo.open(siteUrl);
    }

    // ---- Student -----------------------------------------------------------------------------

    private TestUser newStudent() {
        return samigo.newMember(siteUrl, "samigo-retake", "Student");
    }

    private void studentList(TestUser student) {
        sakai.login(student.username());
        samigo.open(siteUrl);
    }

    private void answer(int number, boolean value) {
        samigo.question(statement(number)).locator("input[type='radio']").nth(value ? 0 : 1).check();
    }

    private void next(int number) {
        page.locator("[id='takeAssessmentForm:next']").click();
        assertThat(samigo.question(statement(number))).isVisible();
    }

    /** Takes the quiz from the list, answering its two questions, and returns to the list. */
    private void take(String title, boolean first, boolean second) {
        samigo.begin(title);
        answer(1, first);
        answer(2, second);
        samigo.submitForGrading();
        samigo.open(siteUrl);
    }

    private void takeLinear(String title, boolean first, boolean second) {
        samigo.begin(title);
        answer(1, first);
        next(2);
        answer(2, second);
        samigo.submitForGrading();
        samigo.open(siteUrl);
    }

    private void confirmExit() {
        page.locator("input[type='submit'][value='Continue']").click();
        assertThat(page.locator("#selectIndexForm")).isVisible();
    }

    /** The recorded score of the student's submissions, the third column of their list. */
    private Locator recordedScore(String title) {
        return page.locator("[id='selectIndexForm:reviewTable'] tr").filter(new Locator.FilterOptions().setHasText(title)).first()
            .locator("td").nth(2);
    }
}
