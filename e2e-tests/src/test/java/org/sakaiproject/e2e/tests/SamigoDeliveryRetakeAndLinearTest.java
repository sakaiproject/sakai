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

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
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
        String title = quiz("Quiz1 Retake", 1);
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        samigo.settingsDate("endDate", now().plusDays(1));
        noLateSubmissions();
        publish(title);

        try (Student prompt = new Student(); Student slow = new Student()) {
            for (Student student : List.of(prompt, slow)) {
                student.list();
                student.take(title, true);
                assertThat(student.ui.takeLink(title)).hasCount(0);
            }

            samigo.open(siteUrl);
            openSubmissionStatus(title);
            allowRetake(prompt.user);
            allowRetake(slow.user);

            prompt.list();
            prompt.take(title, true);
            assertThat(prompt.ui.takeLink(title)).hasCount(0);

            publishedSettings(title);
            closeYesterday();
            samigo.savePublishedSettings();
            slow.list();
            assertThat(slow.ui.takeLink(title)).hasCount(0);
        }
    }

    @Test
    void retakeAfterTheDueDateUsesTheLateSubmissionDeadline() {
        String title = quiz("Quiz2 Retake", 1);
        samigo.openSettings();
        samigo.singlePage();
        unlimitedSubmissions();
        samigo.settingsDate("endDate", now().plusDays(1));
        noLateSubmissions();
        publish(title);

        try (Student student = new Student()) {
            student.list();
            student.take(title, true);
            assertThat(student.ui.takeLink(title)).hasCount(1);

            publishedSettings(title);
            closeYesterday();
            acceptLateUntilTomorrow();
            samigo.savePublishedSettings();
            student.list();
            assertThat(student.ui.takeLink(title)).hasCount(0);

            openSubmissionStatus(title);
            allowRetake(student.user);
            student.list();
            student.take(title, true);
            assertThat(student.ui.takeLink(title)).hasCount(0);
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

        try (Student complete = new Student(); Student skipping = new Student(); Student resuming = new Student()) {
            complete.list();
            complete.ui.begin(title);
            for (int number = 1; number <= 3; number++) {
                assertThat(complete.page.locator(".samigo-question-callout")).hasCount(1);
                assertThat(complete.ui.question(statement(number))).isVisible();
                assertThat(complete.page.locator("[id$=':showTOC']")).hasCount(0);
                assertThat(complete.page.locator("[id$=':mark_for_review']")).hasCount(0);
                assertThat(complete.page.locator("[id='takeAssessmentForm:previous']")).hasCount(0);
                assertThat(complete.page.locator("[id='takeAssessmentForm:save']")).isVisible();
                boolean last = number == 3;
                assertThat(complete.page.locator("[id='takeAssessmentForm:next']")).hasCount(last ? 0 : 1);
                assertThat(complete.page.locator("[id='takeAssessmentForm:saveAndExit2']")).hasCount(last ? 0 : 1);
                assertThat(complete.page.locator("[id='takeAssessmentForm:submitForm']")).hasCount(last ? 1 : 0);
                complete.answer(number, true);
                if (!last) {
                    complete.next(number + 1);
                }
            }
            complete.ui.submitForGrading();
            complete.list();
            assertThat(complete.recordedScore(title)).hasText("30");

            skipping.list();
            skipping.ui.begin(title);
            skipping.answer(1, true);
            skipping.next(2);
            skipping.next(3);
            skipping.answer(3, true);
            skipping.ui.submitForGrading();
            skipping.list();
            assertThat(skipping.recordedScore(title)).hasText("20");

            resuming.list();
            resuming.ui.begin(title);
            resuming.answer(1, true);
            resuming.next(2);
            resuming.page.locator("[id='takeAssessmentForm:saveAndExit2']").click();
            resuming.confirmExit();
            resuming.ui.takeLink(title).click();
            assertThat(resuming.page.locator("#takeAssessmentForm")).containsText("You will begin where you last left off.");
            resuming.ui.beginOpenAssessment();
            assertThat(resuming.ui.question(statement(2))).isVisible();
            assertThat(resuming.ui.question(statement(1))).hasCount(0);
            resuming.next(3);
            resuming.answer(3, false);
            resuming.ui.submitForGrading();
            resuming.list();
            assertThat(resuming.recordedScore(title)).hasText("10");

            openScores(title);
            assertScore(scoreRow(complete.user), 30);
            assertScore(scoreRow(skipping.user), 20);
            assertScore(scoreRow(resuming.user), 10);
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

        try (Student student = new Student()) {
            student.list();
            student.takeLinear(title, true, false);
            assertThat(student.recordedScore(title)).hasText("10 (Last)");

            // The dates are read when the student begins, so this one has to pass while the quiz is being taken.
            publishedSettings(title);
            LocalDateTime due = now().plusSeconds(85).truncatedTo(ChronoUnit.MINUTES);
            samigo.settingsDate("endDate", due);
            samigo.savePublishedSettings();
            student.list();
            student.ui.begin(title);
            student.answer(1, false);
            student.next(2);
            student.answer(2, false);
            student.page.waitForTimeout(Math.max(0, now().until(due.plusSeconds(3), ChronoUnit.MILLIS)));
            student.page.locator("[id='takeAssessmentForm:submitForm']").click();
            assertThat(student.page.locator("body")).containsText("The due date for this assessment has passed");
            student.list();
            assertThat(student.ui.takeLink(title)).hasCount(0);
            assertThat(student.recordedScore(title)).hasText("10 (Last)");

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
            Locator submitted = scoreRow(student.user);
            assertThat(submitted).hasCount(1);
            assertScore(submitted, 10);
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

        try (Student student = new Student()) {
            student.list();
            for (boolean second : new boolean[] {true, false}) {
                student.takeLinear(title, true, second);
            }
            assertThat(student.recordedScore(title)).hasText("10 (Last)");
            student.assertGradebookGrade(title, "10");
            assertInstructorGrade(title, student.user, "10");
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

    private void publishedSettings(String title) {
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

    private final class Student implements AutoCloseable {
        private final TestUser user = samigo.newMember(siteUrl, "samigo-retake", "Student");
        private final BrowserContext session = newBrowserContext();
        private final Page page = session.newPage();
        private final SakaiHelper sakai = new SakaiHelper(page, SakaiEnvironment.baseUrl(), session.request());
        private final SamigoUi ui = new SamigoUi(page, sakai);
        private String listUrl;

        private void list() {
            if (listUrl == null) {
                sakai.login(user.username());
                ui.open(siteUrl);
                listUrl = page.url();
            } else {
                page.navigate(listUrl);
            }
        }

        private void answer(int number, boolean value) {
            ui.question(statement(number)).locator("input[type='radio']").nth(value ? 0 : 1).check();
        }

        private void next(int number) {
            page.locator("[id='takeAssessmentForm:next']").click();
            assertThat(ui.question(statement(number))).isVisible();
        }

        private void take(String title, boolean value) {
            ui.begin(title);
            answer(1, value);
            ui.submitForGrading();
            list();
        }

        private void takeLinear(String title, boolean first, boolean second) {
            ui.begin(title);
            answer(1, first);
            next(2);
            answer(2, second);
            ui.submitForGrading();
            list();
        }

        private void confirmExit() {
            page.locator("input[type='submit'][value='Continue']").click();
            assertThat(page.locator("#selectIndexForm")).isVisible();
        }

        private Locator recordedScore(String title) {
            return page.locator("[id='selectIndexForm:reviewTable'] tr").filter(new Locator.FilterOptions().setHasText(title)).first()
                .locator("td").nth(2);
        }

        private void assertGradebookGrade(String title, String score) {
            page.navigate(siteUrl);
            sakai.toolClick("Gradebook");
            Locator row = page.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title));
            assertThat(row.locator(".gb-summary-grade-score-raw")).hasText(score);
        }

        @Override
        public void close() {
            try (TestUser student = user) {
                session.close();
            }
        }
    }
}
