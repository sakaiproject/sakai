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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Regression checks for the feedback settings: what a student sees after submitting, depending
 * on the feedback components, the feedback dates, the score threshold and immediate feedback.
 * Each quiz has a multiple choice and a true false question worth 10 points each.
 */
class SamigoFeedbackTest extends SakaiUiTestBase {

    private static final String COURSE_OWNER = "instructor1";

    private static final String MC_TEXT = "Which planet is closest to the sun?";
    private static final String TF_TEXT = "The sky is blue on a clear day.";
    private static final String QUESTION_FEEDBACK = "Mercury orbits closest to the sun.";
    private static final String SELECTION_FEEDBACK = "Venus is the second planet.";
    private static final String GRADER_COMMENT = "Review the order of the planets.";

    /** Feedback delivery options. */
    private static final String NO_FEEDBACK = "3";
    private static final String IMMEDIATE = "1";
    private static final String ON_SUBMISSION = "4";
    private static final String BY_DATE = "2";

    /** Feedback components, by their checkbox id on the settings of a published assessment. */
    private static final String STUDENT_ANSWERS = "11";
    private static final String ANSWER_KEY = "13";
    /** "Show the correct answer", under the answer key: without it only the student's choices are marked. */
    private static final String CORRECT_ANSWER = "19";
    private static final String QUESTION_LEVEL = "12";
    private static final String SELECTION_LEVEL = "14";
    private static final String GRADER_COMMENTS = "16";
    private static final String QUESTION_SCORES = "17";
    private static final String TOTAL_SCORE = "15";
    private static final String STATISTICS = "18";

    /** Every feedback component, by its checkbox id on the settings of a draft. */
    private static final List<String> DRAFT_COMPONENTS = List.of("1", "3", "9", "2", "4", "6", "7", "5", "8");

    private static String siteUrl;

    private SamigoUi samigo;
    private TestUser instructor;

    @BeforeEach
    void openCourse() {
        samigo = new SamigoUi(page, sakai);
        if (siteUrl == null) {
            sakai.login(COURSE_OWNER);
            siteUrl = sakai.createFreshCourse(COURSE_OWNER, List.of(SamigoUi.TOOL_ID));
        }
        // These tests switch accounts many times, so the instructor stays out of the course roster too.
        instructor = samigo.newMember(siteUrl, "samigo-feedback", "Instructor");
        sakai.login(instructor.username());
    }

    @AfterEach
    void removeInstructor() {
        if (instructor != null) {
            instructor.close();
        }
    }

    @Test
    void totalScoreOnlyShowsTheScoreWithoutAFeedbackLink() {
        String title = quiz("Quiz Settings 1");
        publish(title, ON_SUBMISSION, false);
        try (TestUser student = newStudent()) {
            takeQuiz(student, title, false, true);
            Locator row = reviewRow(title);
            assertThat(row).containsText("10 (Highest)");
            assertThat(feedbackLink()).hasCount(0);
        }
    }

    @Test
    void studentCanViewStatisticsAndReturnToSubmittedAssessments() {
        String title = quiz("Quiz Statistics");
        publish(title, ON_SUBMISSION, true);
        try (TestUser student = newStudent()) {
            takeQuiz(student, title, false, true);
            statisticsLink().click();
            Locator report = page.locator("form#histogram");
            assertThat(report.locator("h1")).containsText(title);
            assertThat(report.locator("button[name='Export Button']")).hasCount(0);
            report.locator("input[value='Return']").click();
            assertThat(reviewRow(title)).isVisible();
        }
    }

    @Test
    void feedbackShowsEachComponentTheInstructorTurnsOn() {
        String title = quiz("Quiz Settings 2");
        publish(title, ON_SUBMISSION, false);
        try (TestUser student = newStudent(); BrowserContext studentContext = newBrowserContext()) {
            Page studentPage = studentContext.newPage();
            SakaiHelper studentSakai = new SakaiHelper(studentPage, SakaiEnvironment.baseUrl(), studentContext.request());
            SamigoUi studentSamigo = new SamigoUi(studentPage, studentSakai);
            studentSakai.login(student.username());
            takeQuiz(studentSamigo, title, false, true);
            String studentListUrl = studentPage.url();

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS);
            Locator feedback = openFeedback(studentPage, studentListUrl);
            assertThat(feedback).containsText(MC_TEXT);
            assertThat(feedback).not().containsText("Answer Key");
            assertThat(feedback).not().containsText(QUESTION_FEEDBACK);
            assertThat(feedback.locator(".si-check-lg, .si-remove")).hasCount(0);
            studentPage.navigate(studentListUrl);
            assertScoreIsHidden(reviewRow(studentPage, title));

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER);
            feedback = openFeedback(studentPage, studentListUrl);
            assertThat(feedback).containsText("Answer Key");
            // The wrong multiple choice answer gets a cross and the right true false answer a check.
            assertThat(feedback.locator(".si-remove")).hasCount(1);
            assertThat(feedback.locator(".si-check-lg")).hasCount(1);
            assertThat(feedback).not().containsText(QUESTION_FEEDBACK);

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL);
            feedback = openFeedback(studentPage, studentListUrl);
            assertThat(feedback).containsText(QUESTION_FEEDBACK);
            assertThat(feedback).not().containsText(SELECTION_FEEDBACK);

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL);
            feedback = openFeedback(studentPage, studentListUrl);
            assertThat(feedback).containsText(SELECTION_FEEDBACK);

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS);
            commentOnSubmission(title, student);
            feedback = openFeedback(studentPage, studentListUrl);
            assertThat(feedback).containsText(GRADER_COMMENT);
            assertThat(feedback).not().containsText("10.0 / 20.0");
            // Without question scores their boxes are empty.
            assertThat(feedback.locator("input.adjustedScore")).hasCount(2);
            for (Locator questionScore : feedback.locator("input.adjustedScore").all()) {
                assertThat(questionScore).hasValue("");
            }

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS,
                QUESTION_SCORES);
            feedback = openFeedback(studentPage, studentListUrl);
            assertThat(feedback).containsText("10.0 / 20.0");
            // The wrong multiple choice answer and the right true false answer.
            Locator questionScores = feedback.locator("input.adjustedScore");
            assertThat(questionScores).hasCount(2);
            assertThat(questionScores.nth(0)).hasValue(Pattern.compile("^0(\\.0+)?$"));
            assertThat(questionScores.nth(1)).hasValue(Pattern.compile("^10(\\.0+)?$"));
            studentPage.navigate(studentListUrl);
            assertScoreIsHidden(reviewRow(studentPage, title));

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS,
                QUESTION_SCORES, TOTAL_SCORE);
            studentPage.navigate(studentListUrl);
            assertThat(reviewRow(studentPage, title)).containsText("10 (Highest)");
            assertThat(statisticsLink(studentPage)).hasCount(0);

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS,
                QUESTION_SCORES, TOTAL_SCORE, STATISTICS);
            studentPage.navigate(studentListUrl);
            assertThat(statisticsLink(studentPage)).hasCount(1);

            changeFeedback(title, NO_FEEDBACK);
            studentPage.navigate(studentListUrl);
            assertThat(feedbackLink(studentPage)).hasCount(0);
            assertThat(statisticsLink(studentPage)).hasCount(0);
            assertScoreIsHidden(reviewRow(studentPage, title));
        }
    }

    @Test
    void feedbackOnSpecificDatesIsOnlyAvailableInsideItsWindow() {
        String title = quiz("Quiz Settings 3");
        samigo.openSettings();
        samigo.singlePage();
        LocalDateTime due = LocalDateTime.now().plusDays(3);
        samigo.settingsDate("endDate", due);
        feedbackDates(due.plusDays(2), due.plusDays(1));
        samigo.saveSettingsAndPublish();
        assertThat(page.locator("body")).containsText("The feedback end date can't happen before the feedback start date.");

        // A rejected page comes back folded.
        samigo.expandSettings();
        feedbackDates(due.minusDays(1), due.plusDays(1));
        samigo.saveSettingsAndPublish();
        assertThat(page.locator("body")).containsText("Feedback dates must be on or after the Due Date");

        samigo.expandSettings();
        feedbackDates(due.plusDays(1), due.plusDays(2));
        allComponents("assessmentSettingsAction:feedbackCheckbox", DRAFT_COMPONENTS);
        samigo.saveSettingsAndPublish();
        samigo.confirmPublish(title);

        try (TestUser student = newStudent()) {
            takeQuiz(student, title, false, true);
            assertThat(reviewRow(title)).isVisible();
            assertThat(feedbackLink()).hasCount(0);
            assertThat(reviewRow(title)).not().containsText("10 (Highest)");

            closeWithFeedbackDates(title, LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1));
            studentList(student);
            assertThat(feedbackLink()).hasCount(1);
            assertThat(statisticsLink()).hasCount(1);
            assertThat(reviewRow(title)).containsText("10 (Highest)");

            // The due date has passed, but the feedback does not start until tomorrow.
            closeWithFeedbackDates(title, LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(2));
            studentList(student);
            assertThat(reviewRow(title)).isVisible();
            assertThat(feedbackLink()).hasCount(0);

            closeWithFeedbackDates(title, LocalDateTime.now().minusDays(2), LocalDateTime.now().minusDays(1));
            studentList(student);
            assertThat(reviewRow(title)).isVisible();
            assertThat(feedbackLink()).hasCount(0);
            assertThat(reviewRow(title)).not().containsText("10 (Highest)");
        }
    }

    @Test
    void scoreThresholdOnlyShowsFeedbackToStudentsBelowIt() {
        String title = quiz("Quiz Settings 4");
        samigo.openSettings();
        samigo.singlePage();
        LocalDateTime due = LocalDateTime.now().plusDays(3);
        samigo.settingsDate("endDate", due);
        feedbackDates(due.plusDays(1), due.plusDays(2));
        page.locator("[id='assessmentSettingsAction:feedbackScoreThresholdEnabled']").check();
        page.locator("[id='assessmentSettingsAction:feedbackScoreThreshold']").fill("50");
        allComponents("assessmentSettingsAction:feedbackCheckbox", DRAFT_COMPONENTS);
        samigo.saveSettingsAndPublish();
        samigo.confirmPublish(title);

        try (TestUser low = newStudent(); TestUser half = newStudent(); TestUser high = newStudent()) {
            takeQuiz(low, title, false, false);
            takeQuiz(half, title, true, false);
            takeQuiz(high, title, true, true);
            closeWithFeedbackDates(title, LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1));

            studentList(low);
            assertThat(feedbackLink()).hasCount(1);
            assertThat(reviewRow(title).locator("td").nth(2)).hasText("0 (Highest)");

            // Exactly at the threshold is not below it.
            studentList(half);
            assertThat(reviewRow(title)).isVisible();
            assertThat(feedbackLink()).hasCount(0);

            studentList(high);
            assertThat(reviewRow(title)).isVisible();
            assertThat(feedbackLink()).hasCount(0);
            assertThat(reviewRow(title)).not().containsText("20 (Highest)");
        }
    }

    @Test
    void immediateFeedbackIsShownWhileTakingTheAssessment() {
        String title = quiz("Quiz Settings 5");
        publish(title, IMMEDIATE, true);
        try (TestUser student = newStudent()) {
            sakai.login(student.username());
            samigo.open(siteUrl);
            samigo.begin(title);
            Locator showFeedback = page.locator("[id='takeAssessmentForm:assessmentDeliveryHeading:showFeedback']");
            showFeedback.click();
            assertThat(page.locator("body")).containsText("Answer Key");
            assertThat(page.locator("body")).containsText(QUESTION_FEEDBACK);

            samigo.question(MC_TEXT).locator("input[type='radio']").nth(0).check();
            samigo.clickSubmit("Save");
            assertThat(page.locator("body")).not().containsText("Answer Key");
            showFeedback.click();
            assertThat(page.locator("body")).containsText("Correct answer feedback for Mercury.");
        }
    }

    // ---- Authoring ---------------------------------------------------------------------------

    /** Creates a draft with both kinds of feedback boxes and its two questions; returns its title. */
    private String quiz(String name) {
        String title = name + " " + sakai.randomId();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        samigo.openSettings();
        page.locator("[id='assessmentSettingsAction:feedbackAuthoring:2']").check();
        samigo.saveSettings();

        samigo.startQuestion(1, "Multiple Choice");
        samigo.points("10");
        samigo.multipleChoice("Single Correct", MC_TEXT, List.of("Mercury", "Venus", "Earth"), List.of(0));
        page.locator("textarea[id^='itemForm:mcchoices:1:'][id$='_textinput']").nth(1).fill(SELECTION_FEEDBACK);
        samigo.correctFeedback("Correct answer feedback for Mercury.");
        samigo.incorrectFeedback(QUESTION_FEEDBACK);
        samigo.saveQuestion();

        samigo.startQuestion(1, "True False");
        samigo.points("10");
        samigo.questionText(TF_TEXT);
        page.locator("[id='itemForm:TF:0']").check();
        samigo.saveQuestion();
        return title;
    }

    /** Publishes the open draft with a feedback delivery option, the whole assessment on one page. */
    private void publish(String title, String delivery, boolean allComponents) {
        samigo.openSettings();
        page.locator("input[name='assessmentSettingsAction:unlimitedSubmissions'][value='1']").check();
        samigo.singlePage();
        page.locator("input[name='assessmentSettingsAction:feedbackDelivery'][value='" + delivery + "']").check();
        if (allComponents) {
            allComponents("assessmentSettingsAction:feedbackCheckbox", DRAFT_COMPONENTS);
        } else {
            page.locator("input[name='assessmentSettingsAction:feedbackComponentOption'][value='1']").check();
        }
        samigo.saveSettingsAndPublish();
        samigo.confirmPublish(title);
    }

    /** Chooses to show selected feedback components and ticks the given ones. */
    private void allComponents(String prefix, List<String> boxes) {
        page.locator("input[name$=':feedbackComponentOption'][value='2']").check();
        for (String box : boxes) {
            page.locator("[id='" + prefix + box + "']").check();
        }
    }

    /** Moves the open window of a published assessment to the past, so that its feedback dates can be too. */
    private void closeWithFeedbackDates(String title, LocalDateTime show, LocalDateTime hide) {
        openPublishedSettings(title);
        samigo.settingsDate("startDate", LocalDateTime.now().minusDays(5));
        samigo.settingsDate("endDate", LocalDateTime.now().minusDays(4));
        feedbackDates(show, hide);
        samigo.savePublishedSettings();
    }

    private void feedbackDates(LocalDateTime show, LocalDateTime hide) {
        // The date panel only opens from the radio's click handler.
        page.locator("input[name='assessmentSettingsAction:feedbackDelivery'][value='" + BY_DATE + "']").click();
        samigo.settingsDate("feedbackDate", show);
        samigo.settingsDate("feedbackEndDate", hide);
    }

    private void openPublishedSettings(String title) {
        sakai.login(instructor.username());
        samigo.open(siteUrl);
        samigo.openPublishedSettings(title);
    }

    /** Sets the feedback of a published assessment to {@code delivery} with exactly the given components. */
    private void changeFeedback(String title, String delivery, String... components) {
        samigo.openPublishedSettings(title);
        page.locator("input[name='assessmentSettingsAction:feedbackDelivery'][value='" + delivery + "']").check();
        if (components.length > 0) {
            page.locator("input[name$=':feedbackComponentOption'][value='2']").check();
            for (String box : List.of(STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS,
                    QUESTION_SCORES, TOTAL_SCORE, STATISTICS)) {
                page.locator("[id='assessmentSettingsAction:feedbackCheckbox" + box + "']")
                    .setChecked(List.of(components).contains(box));
            }
        }
        samigo.savePublishedSettings();
    }

    /** Leaves a comment for the student on their submission in Total Scores. */
    private void commentOnSubmission(String title, TestUser student) {
        samigo.assessmentRow(title).locator("a[id$=':authorIndexToScore1']").click();
        Locator row = page.locator("tr").filter(new Locator.FilterOptions().setHasText(student.username())).first();
        row.locator("textarea").first().fill(GRADER_COMMENT);
        sakai.submitForm(() -> samigo.clickSubmit("Update"));
        assertThat(row.locator("textarea").first()).hasValue(GRADER_COMMENT);
        samigo.open(siteUrl);
    }

    // ---- Student -----------------------------------------------------------------------------

    private TestUser newStudent() {
        return samigo.newMember(siteUrl, "samigo-feedback", "Student");
    }

    private void studentList(TestUser student) {
        sakai.login(student.username());
        samigo.open(siteUrl);
    }

    /** Takes the quiz, answering each question right or wrong, submits it and returns to the list. */
    private void takeQuiz(TestUser student, String title, boolean mcRight, boolean tfRight) {
        sakai.login(student.username());
        takeQuiz(samigo, title, mcRight, tfRight);
    }

    private void takeQuiz(SamigoUi attempt, String title, boolean mcRight, boolean tfRight) {
        attempt.open(siteUrl);
        attempt.begin(title);
        attempt.question(MC_TEXT).locator("input[type='radio']").nth(mcRight ? 0 : 1).check();
        attempt.question(TF_TEXT).locator("input[type='radio']").nth(tfRight ? 0 : 1).check();
        attempt.submitForGrading();
        attempt.open(siteUrl);
    }

    private Locator reviewRow(String title) {
        return reviewRow(page, title);
    }

    private static Locator reviewRow(Page target, String title) {
        return target.locator("[id='selectIndexForm:reviewTable'] tr")
            .filter(new Locator.FilterOptions().setHasText(title)).first();
    }

    private Locator feedbackLink() {
        return feedbackLink(page);
    }

    private static Locator feedbackLink(Page target) {
        return target.locator("[id='selectIndexForm:reviewTable'] a[title='Review Assessment']");
    }

    private Locator statisticsLink() {
        return statisticsLink(page);
    }

    private static Locator statisticsLink(Page target) {
        return target.locator("[id='selectIndexForm:reviewTable'] a")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*Statistics\\s*$")));
    }

    private static Locator openFeedback(Page target, String listUrl) {
        target.navigate(listUrl);
        feedbackLink(target).first().click();
        Locator content = target.locator(".portletBody");
        assertThat(content).containsText(MC_TEXT);
        return content;
    }

    /** The Recorded Score column of the submission row shows no score. */
    private static void assertScoreIsHidden(Locator row) {
        assertThat(row.locator("td").nth(2)).not().containsText(Pattern.compile("[0-9]"));
    }

}
