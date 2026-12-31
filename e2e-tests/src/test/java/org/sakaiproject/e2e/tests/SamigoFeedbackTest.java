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

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

    private static SamigoUi.Course course;

    private SamigoUi samigo;
    private TestUser instructor;

    @BeforeEach
    void openCourse() {
        samigo = new SamigoUi(page, sakai);
        if (course == null) {
            course = samigo.createCourse(COURSE_OWNER);
        }
        instructor = samigo.newMember(course.siteUrl(), "samigo-feedback", "Instructor");
        sakai.login(instructor.username(), course.toolUrl());
    }

    @AfterEach
    void removeInstructor() {
        if (instructor != null) {
            instructor.close();
        }
    }

    @Test
    void gradingCapableTakerCanReviewAnswersThenGrade() {
        String title = quiz("Mixed role");
        publish(title, ON_SUBMISSION, true);
        try (SamigoStudent student = newStudent()) {
            takeQuiz(student, title, false, true);
            student.list();
            assertThat(statisticsLink(student.page)).isVisible();
            try {
                setStudentGrading(true);
                statisticsLink(student.page).click();
                assertThat(student.page.locator("#histogram .stats-correctness").first()).isVisible();
                assertThat(student.page.locator("#histogram [id$=':histogramScoresMenuLink']")).hasCount(0);
                student.list();
                student.ui.assessmentRow(title).locator("a[id$=':authorIndexToScore1']").click();
                assertThat(student.page.locator("[id$=':histogramScoresMenuLink'] a")).isVisible();
                student.page.locator("[id$=':questionScoresMenuLink'] a").click();
                assertThat(student.page.locator("[id$=':histogramScoresMenuLink'] a")).isVisible();
            } finally {
                setStudentGrading(false);
            }
        }
    }

    private void setStudentGrading(boolean grade) {
        samigo.openTool(course.toolUrl());
        page.locator("a[id$=':permissionsLink']").first().click();
        Locator permissions = page.locator("#samigo-permissions");
        permissions.locator("input[data-role='Student'][data-perm='assessment.gradeAssessment.any']").setChecked(grade);
        page.waitForNavigation(() -> permissions.getByRole(AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Save").setExact(true)).click());
    }

    @Test
    void totalScoreOnlyShowsTheScoreWithoutAFeedbackLink() {
        String title = quiz("Quiz Settings 1");
        publish(title, ON_SUBMISSION, false);
        try (SamigoStudent student = newStudent()) {
            takeQuiz(student, title, false, true);
            student.list();
            Locator row = reviewRow(student.page, title);
            assertThat(row).containsText("10 (Highest)");
            assertThat(feedbackLink(student.page)).hasCount(0);
        }
    }

    @Test
    void studentCanViewStatisticsAndReturnToSubmittedAssessments() {
        String title = quiz("Quiz Statistics");
        publish(title, ON_SUBMISSION, true);
        try (SamigoStudent student = newStudent()) {
            takeQuiz(student, title, false, true);
            student.list();
            statisticsLink(student.page).click();
            Locator report = student.page.locator("form#histogram");
            assertThat(report.locator("h1")).containsText(title);
            assertThat(report.locator("[id$=':histogramScoresMenuLink']")).hasCount(0);
            assertThat(report.locator("button[name='Export Button']")).hasCount(0);
            assertThat(report.locator(".stats-correctness").first()).isVisible();
            assertThat(report.locator(".progress-bar.bg-success")).not().hasCount(0);
            report.locator("input[value='Return']").click();
            assertThat(reviewRow(student.page, title)).isVisible();

            changeFeedback(title, ON_SUBMISSION, STATISTICS);
            student.list();
            statisticsLink(student.page).click();
            assertThat(report).containsText(TF_TEXT);
            assertThat(report).containsText("Answered Correctly");
            assertThat(report.locator(".stats-correctness, .answer-bar-label, .progress-bar.bg-success, .progress-bar.bg-danger")).hasCount(0);
            report.locator("input[value='Return']").click();
            assertThat(reviewRow(student.page, title)).isVisible();
        }
    }

    @Test
    void refusedStatisticsRequestPreservesTheOpenReport() {
        String first = quiz("Released Statistics");
        publish(first, ON_SUBMISSION, true);
        String second = quiz("Withdrawn Statistics");
        publish(second, ON_SUBMISSION, true);
        try (SamigoStudent student = newStudent()) {
            takeQuiz(student, first, false, true);
            student.list();
            takeQuiz(student, second, true, false);
            student.list();
            try (Page list = student.page.context().newPage()) {
                list.navigate(course.toolUrl());
                Locator withdrawn = reviewRow(list, second).locator("a[id$=':histogram']");
                assertThat(withdrawn).isVisible();
                reviewRow(student.page, first).locator("a[id$=':histogram']").click();
                assertThat(student.page.locator("#histogram h1")).containsText(first);

                changeFeedback(second, NO_FEEDBACK);
                withdrawn.click();
                assertThat(list.locator("#takeAssessmentForm .sak-banner-error")).isVisible();
                student.page.locator("#histogram input[value='Return']").click();
                assertThat(reviewRow(student.page, first)).isVisible();
            }
        }
    }

    @Test
    void questionScoresAndFeedbackDoNotRevealSubmittedAnswers() {
        String title = quiz("Hidden answers");
        samigo.startQuestion(1, "Calculated Question");
        samigo.points("10");
        samigo.calculated("Add {x} plus {y} plus {z} {{total}}", "{x} + {y} + {z}");
        samigo.saveQuestion();
        samigo.startQuestion(1, "Fill in the Blank");
        samigo.points("10");
        samigo.questionText("The capital of France is {Paris}.");
        samigo.saveQuestion();
        samigo.startQuestion(1, "Hot Spot");
        samigo.points("10");
        page.locator("[id='itemForm:questionRequireAllOk:1']").check();
        samigo.hotSpot("Click the blue square.", "Blue square");
        samigo.saveQuestion();
        publish(title, ON_SUBMISSION, false);
        try (SamigoStudent student = newStudent()) {
            student.ui.begin(title);
            student.ui.question(MC_TEXT).locator("input[type='radio']").nth(1).check();
            student.ui.question(TF_TEXT).locator("input[type='radio']").first().check();
            String prompt = student.page.locator(".calcq-question-text").first().innerText().trim();
            student.page.locator(".calculatedQuestionInput").fill("98765");
            student.ui.question("The capital of France").locator("input[type='text']").fill("Paris");
            Locator hotSpot = student.ui.question("Click the blue square.");
            assertThat(hotSpot).containsText("Blue square");
            hotSpot.locator("#imageMapStudentImg").click(new Locator.ClickOptions().setPosition(50, 50));
            student.ui.submitForGrading();
            changeFeedback(title, ON_SUBMISSION, QUESTION_SCORES, QUESTION_LEVEL);

            Locator feedback = openFeedback(student);
            assertThat(feedback.locator(".calcq-question-text").first()).hasText(prompt);
            assertThat(feedback).not().containsText("98765");
            assertThat(hotSpot).containsText("Blue square");
            assertThat(feedback).containsText(QUESTION_FEEDBACK);
            assertThat(feedback.locator("input.adjustedScore").nth(1)).hasValue(Pattern.compile("^10(\\.0+)?$"));
            assertThat(feedback.locator("input[type='radio']:checked")).hasCount(0);

            changeFeedback(title, ON_SUBMISSION, SELECTION_LEVEL, ANSWER_KEY);
            feedback = openFeedback(student);
            assertThat(feedback).containsText(SELECTION_FEEDBACK);
            assertThat(feedback.locator("input[type='radio']:checked")).hasCount(0);
            assertThat(student.ui.question("The capital of France").locator(".si-check-lg")).hasCount(1);
            assertThat(feedback).not().containsText("Paris");

            changeFeedback(title, ON_SUBMISSION, ANSWER_KEY, CORRECT_ANSWER);
            openFeedback(student);
            assertThat(hotSpot.locator(".image-map-summary th")).hasCount(2);
            assertThat(hotSpot.locator("[id$=':serializedImageMap']")).hasCount(0);

            changeFeedback(title, ON_SUBMISSION, ANSWER_KEY, CORRECT_ANSWER, STUDENT_ANSWERS);
            openFeedback(student);
            assertThat(hotSpot.locator(".image-map-summary .si-check-lg")).hasCount(1);
            assertThat(hotSpot.locator("[id$=':serializedImageMap']")).hasValue(Pattern.compile(".*click.*"));
        }
    }

    @Test
    void feedbackShowsEachComponentTheInstructorTurnsOn() {
        String title = quiz("Quiz Settings 2");
        publish(title, ON_SUBMISSION, false);
        try (SamigoStudent student = newStudent()) {
            takeQuiz(student, title, false, true);
            Page studentPage = student.page;

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS);
            Locator feedback = openFeedback(student);
            assertThat(feedback).containsText(MC_TEXT);
            assertThat(feedback).not().containsText("Answer Key");
            assertThat(feedback).not().containsText(QUESTION_FEEDBACK);
            assertThat(feedback.locator(".si-check-lg, .si-remove")).hasCount(0);
            student.list();
            assertScoreIsHidden(reviewRow(studentPage, title));

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER);
            feedback = openFeedback(student);
            assertThat(feedback).containsText("Answer Key");
            // The wrong multiple choice answer gets a cross and the right true false answer a check.
            assertThat(feedback.locator(".si-remove")).hasCount(1);
            assertThat(feedback.locator(".si-check-lg")).hasCount(1);
            assertThat(feedback).not().containsText(QUESTION_FEEDBACK);

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL);
            feedback = openFeedback(student);
            assertThat(feedback).containsText(QUESTION_FEEDBACK);
            assertThat(feedback).not().containsText(SELECTION_FEEDBACK);

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL);
            feedback = openFeedback(student);
            assertThat(feedback).containsText(SELECTION_FEEDBACK);

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS);
            commentOnSubmission(title, student.user);
            feedback = openFeedback(student);
            assertThat(feedback).containsText(GRADER_COMMENT);
            assertThat(feedback).not().containsText("10.0 / 20.0");
            // Without question scores their boxes are empty.
            assertThat(feedback.locator("input.adjustedScore")).hasCount(2);
            for (Locator questionScore : feedback.locator("input.adjustedScore").all()) {
                assertThat(questionScore).hasValue("");
            }

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS,
                QUESTION_SCORES);
            feedback = openFeedback(student);
            assertThat(feedback).containsText("10.0 / 20.0");
            // The wrong multiple choice answer and the right true false answer.
            Locator questionScores = feedback.locator("input.adjustedScore");
            assertThat(questionScores).hasCount(2);
            assertThat(questionScores.nth(0)).hasValue(Pattern.compile("^0(\\.0+)?$"));
            assertThat(questionScores.nth(1)).hasValue(Pattern.compile("^10(\\.0+)?$"));
            student.list();
            assertScoreIsHidden(reviewRow(studentPage, title));

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS,
                QUESTION_SCORES, TOTAL_SCORE);
            student.list();
            assertThat(reviewRow(studentPage, title)).containsText("10 (Highest)");
            assertThat(statisticsLink(studentPage)).hasCount(0);

            changeFeedback(title, ON_SUBMISSION, STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS,
                QUESTION_SCORES, TOTAL_SCORE, STATISTICS);
            student.list();
            assertThat(statisticsLink(studentPage)).hasCount(1);

            changeFeedback(title, NO_FEEDBACK);
            student.list();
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

        try (SamigoStudent student = newStudent()) {
            takeQuiz(student, title, false, true);
            student.list();
            assertThat(reviewRow(student.page, title)).isVisible();
            assertThat(feedbackLink(student.page)).hasCount(0);
            assertThat(reviewRow(student.page, title)).not().containsText("10 (Highest)");

            closeWithFeedbackDates(title, LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1));
            student.list();
            assertThat(feedbackLink(student.page)).hasCount(1);
            assertThat(statisticsLink(student.page)).hasCount(1);
            assertThat(reviewRow(student.page, title)).containsText("10 (Highest)");

            // The due date has passed, but the feedback does not start until tomorrow.
            closeWithFeedbackDates(title, LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(2));
            student.list();
            assertThat(reviewRow(student.page, title)).isVisible();
            assertThat(feedbackLink(student.page)).hasCount(0);

            closeWithFeedbackDates(title, LocalDateTime.now().minusDays(2), LocalDateTime.now().minusDays(1));
            student.list();
            assertThat(reviewRow(student.page, title)).isVisible();
            assertThat(feedbackLink(student.page)).hasCount(0);
            assertThat(reviewRow(student.page, title)).not().containsText("10 (Highest)");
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

        try (SamigoStudent low = newStudent(); SamigoStudent half = newStudent(); SamigoStudent high = newStudent()) {
            takeQuiz(low, title, false, false);
            takeQuiz(half, title, true, false);
            takeQuiz(high, title, true, true);
            closeWithFeedbackDates(title, LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1));

            low.list();
            assertThat(feedbackLink(low.page)).hasCount(1);
            assertThat(reviewRow(low.page, title).locator("td").nth(2)).hasText("0 (Highest)");

            statisticsLink(low.page).click();
            Locator report = low.page.locator("form#histogram");
            assertThat(report.locator("h1")).containsText(title);

            // A correction to 10/20 closes access even while the date window and report remain open.
            samigo.assessmentRow(title).locator("a[id$=':authorIndexToScore1']").click();
            Locator row = page.locator("tr").filter(new Locator.FilterOptions().setHasText(low.user.username())).first();
            row.locator("input[id$=':adjustTotal']").fill("10");
            sakai.submitForm(() -> samigo.clickSubmit("Update"));
            assertEquals(403, low.page.waitForResponse(response -> response.request().isNavigationRequest()
                && "POST".equals(response.request().method()), () -> report.locator("input[value='Return']").click()).status());

            // Exactly at the threshold is not below it.
            half.list();
            assertThat(reviewRow(half.page, title)).isVisible();
            assertThat(feedbackLink(half.page)).hasCount(0);

            high.list();
            assertThat(reviewRow(high.page, title)).isVisible();
            assertThat(feedbackLink(high.page)).hasCount(0);
            assertThat(reviewRow(high.page, title)).not().containsText("20 (Highest)");
        }
    }

    @Test
    void immediateFeedbackIsShownWhileTakingTheAssessment() {
        String title = quiz("Quiz Settings 5");
        publish(title, IMMEDIATE, true);
        try (SamigoStudent student = newStudent()) {
            student.ui.begin(title);
            Locator showFeedback = student.page.locator("[id='takeAssessmentForm:assessmentDeliveryHeading:showFeedback']");
            showFeedback.click();
            assertThat(student.page.locator("body")).containsText("Answer Key");
            assertThat(student.page.locator("body")).containsText(QUESTION_FEEDBACK);

            student.ui.question(MC_TEXT).locator("input[type='radio']").nth(0).check();
            student.ui.clickSubmit("Save");
            assertThat(student.page.locator("body")).not().containsText("Answer Key");
            showFeedback.click();
            assertThat(student.page.locator("body")).containsText("Correct answer feedback for Mercury.");
        }
    }

    // ---- Authoring ---------------------------------------------------------------------------

    /** Creates a draft with both kinds of feedback boxes and its two questions; returns its title. */
    private String quiz(String name) {
        String title = name + " " + sakai.randomId();
        samigo.importAssessment(SamigoQuiz.feedback(title));
        samigo.editDraft(title);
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
        samigo.openPublishedSettings(title);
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

    /** Sets the feedback of a published assessment to {@code delivery} with exactly the given components. */
    private void changeFeedback(String title, String delivery, String... components) {
        samigo.openPublishedSettings(title);
        page.locator("input[name='assessmentSettingsAction:feedbackDelivery'][value='" + delivery + "']").check();
        if (components.length > 0) {
            page.locator("input[name$=':feedbackComponentOption'][value='2']").check();
            for (String box : List.of(STUDENT_ANSWERS, ANSWER_KEY, CORRECT_ANSWER, QUESTION_LEVEL, SELECTION_LEVEL, GRADER_COMMENTS,
                    QUESTION_SCORES, TOTAL_SCORE, STATISTICS)) {
                // The correct-answer control is hidden when the answer key is off.
                if (CORRECT_ANSWER.equals(box) && !List.of(components).contains(ANSWER_KEY)) {
                    continue;
                }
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
        Locator comment = row.locator("textarea").first();
        // The page sets the comment boxes up once it has loaded; text typed before that can be lost.
        assertThat(comment).hasAttribute("aria-owns", Pattern.compile(".+"),
            new LocatorAssertions.HasAttributeOptions().setTimeout(SakaiHelper.SLOW_STATE_TIMEOUT_MS));
        sakai.retryUntil(() -> comment.fill(GRADER_COMMENT), () -> assertThat(comment).hasValue(GRADER_COMMENT,
            new LocatorAssertions.HasValueOptions().setTimeout(SakaiHelper.RETRY_CHECK_TIMEOUT_MS)));
        sakai.submitForm(() -> samigo.clickSubmit("Update"));
        assertThat(comment).hasValue(GRADER_COMMENT,
            new LocatorAssertions.HasValueOptions().setTimeout(SakaiHelper.SLOW_STATE_TIMEOUT_MS));
        samigo.openTool(course.toolUrl());
    }

    // ---- Student -----------------------------------------------------------------------------

    private SamigoStudent newStudent() {
        return new SamigoStudent(samigo.newMember(course.siteUrl(), "samigo-feedback", "Student"), this::newBrowserContext, course.toolUrl(), true);
    }

    private void takeQuiz(SamigoStudent student, String title, boolean mcRight, boolean tfRight) {
        student.ui.begin(title);
        student.ui.question(MC_TEXT).locator("input[type='radio']").nth(mcRight ? 0 : 1).check();
        student.ui.question(TF_TEXT).locator("input[type='radio']").nth(tfRight ? 0 : 1).check();
        student.ui.submitForGrading();
    }

    private static Locator reviewRow(Page target, String title) {
        return target.locator("[id='selectIndexForm:reviewTable'] tr")
            .filter(new Locator.FilterOptions().setHasText(title)).first();
    }

    private static Locator feedbackLink(Page target) {
        return target.locator("[id='selectIndexForm:reviewTable'] a[title='Review Assessment']");
    }

    private static Locator statisticsLink(Page target) {
        return target.locator("[id='selectIndexForm:reviewTable'] a")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*Statistics\\s*$")));
    }

    private static Locator openFeedback(SamigoStudent student) {
        student.list();
        Page target = student.page;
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
