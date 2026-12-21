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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.FilePayload;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Regression checks for who can take an assessment and when: anonymous link, groups, submission
 * limits, due, late and available dates. Each quiz is made of
 * true false questions worth 10 points each, all of them true.
 */
class SamigoAccessTest extends SakaiUiTestBase {

    private static final String COURSE_OWNER = "instructor1";
    private static final String DESCRIPTION = "Read every question before answering.";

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
        instructor = samigo.newMember(siteUrl, "samigo-access", "Instructor");
        sakai.login(instructor.username());
    }

    @AfterEach
    void removeInstructor() {
        if (instructor != null) {
            instructor.close();
        }
    }

    @Test
    void anonymousLinkCanBeTakenWithoutLoggingIn() {
        String title = quiz("Quiz Anon", 2);
        samigo.openSettings();
        samigo.singlePage();
        Locator disabledInfo = page.locator("[id='assessmentSettingsAction:gradingOptionsDisabledInfo']");
        assertThat(disabledInfo).isHidden();
        page.locator("[id='assessmentSettingsAction:releaseTo']").selectOption("Anonymous Users");
        assertThat(disabledInfo).containsText("The option(s) below are disabled");
        Locator anonymousGrading = page.locator("[id='assessmentSettingsAction:anonymousGrading']");
        assertThat(anonymousGrading).isChecked();
        assertThat(anonymousGrading).isDisabled();
        samigo.honorPledge(true);
        feedbackOnSubmission();
        samigo.saveSettingsAndPublish();
        String path = publishedPath();
        samigo.confirmPublish(title);

        context.clearCookies();
        page.navigate(path);
        assertPledgeIsRequired();
        samigo.beginOpenAssessment();
        page.waitForLoadState();
        sakai.submitForm(() -> page.locator("[id$=':showTOC']").press("Enter"));
        Locator contents = page.locator("#tableOfContentsForm");
        assertThat(contents.locator("h4")).containsText("Table of Contents");
        Locator firstQuestion = contents.locator("a").filter(new Locator.FilterOptions().setHasText("Statement 1")).first();
        sakai.submitForm(firstQuestion::click);
        answer(1, true);
        answer(2, false);
        samigo.submitForGrading();
        assertThat(page.locator("input[type='submit'][value='Continue']")).isVisible();
        page.locator("[id='submittedForm:reviewAssessment']").click();
        assertThat(page.locator(".samigo-question-callout")).hasCount(2);
        assertThat(page.locator("body")).containsText("Answer Key");
        assertThat(page.locator("body")).containsText("10.0 / 20.0");

        openScores(title);
        Locator submission = page.locator("[id='editTotalResults:totalScoreTable'] > tbody > tr");
        assertThat(submission).hasCount(1);
        assertScore(submission, 10);
        submission.locator("a[title='View Student Answer']").click();
        assertThat(page.locator(".samigo-question-callout")).hasCount(2);
        assertThat(page.locator("body")).containsText("Answer Key");
    }

    @Test
    void anonymousLinkDoesNotAskForAnHonorPledgeThatIsNotRequired() {
        String title = quiz("Quiz Anon Pledge", 1);
        samigo.openSettings();
        samigo.honorPledge(false);
        page.locator("[id='assessmentSettingsAction:releaseTo']").selectOption("Anonymous Users");
        samigo.saveSettingsAndPublish();
        String path = publishedPath();
        samigo.confirmPublish(title);

        context.clearCookies();
        page.navigate(path);
        assertThat(page.locator("input[type='submit'][value='Begin Assessment']")).isEnabled();
        assertThat(page.locator("[id='takeAssessmentForm:honor_pledge']")).hasCount(0);
    }

    @Test
    void quizForOneGroupIsOnlyAvailableToItsMembers() {
        try (TestUser member = newStudent(); TestUser other = newStudent()) {
            String group = "Group " + sakai.randomId();
            sakai.addGroup(siteUrl, group, member.username());
            sakai.addGroup(siteUrl, "Other " + sakai.randomId(), other.username());
            String title = quiz("Quiz G1", 2);
            samigo.openSettings();
            samigo.singlePage();
            page.locator("[id='assessmentSettingsAction:releaseTo']").selectOption("Selected Groups");
            page.locator("#groupDiv button.multiselect").click();
            page.locator("#groupDiv .multiselect-container").getByText(group).click();
            samigo.honorPledge(true);
            publish(title);
            Locator row = samigo.assessmentRow(title);
            assertThat(row.locator("td.releaseTo")).containsText("1 Selected Group");
            assertThat(row.locator("td.releaseTo .groupList")).containsText(group);

            studentList(member);
            samigo.takeLink(title).click();
            assertPledgeIsRequired();
            samigo.beginOpenAssessment();
            answer(1, true);
            samigo.submitForGrading();

            studentList(other);
            assertThat(samigo.takeLink(title)).hasCount(0);
        }
    }

    @Test
    void descriptionAndAttachmentAreShownBeforeBeginning() {
        String title = quiz("Quiz About", 2);
        samigo.openSettings();
        page.locator("input[type='submit'][value='Add Attachments']").first().click();
        page.locator("input#upload").setInputFiles(new FilePayload("instructions.txt", "text/plain",
            "Bring a pencil.".getBytes(StandardCharsets.UTF_8)));
        assertThat(page.locator("body")).containsText("instructions.txt");
        page.locator("#attachButton, input[type='button'][value='Continue'], button:has-text('Continue')").first().click();
        samigo.expandSettings();
        page.locator("#assessmentSettingsAction textarea[id$='_textinput']").first().fill(DESCRIPTION);
        samigo.honorPledge(false);
        samigo.singlePage();
        publish(title);

        try (TestUser student = newStudent()) {
            studentList(student);
            samigo.takeLink(title).click();
            assertThat(page.locator("#takeAssessmentForm")).containsText(DESCRIPTION);
            assertThat(page.locator("[id='takeAssessmentForm:honor_pledge']")).hasCount(0);
            Locator attachment = page.locator("#takeAssessmentForm a").filter(new Locator.FilterOptions().setHasText("instructions.txt"));
            assertThat(attachment).isVisible();
            assertTrue(page.request().get(attachment.getAttribute("href")).text().contains("Bring a pencil."));

            samigo.beginOpenAssessment();
            answer(1, true);
            samigo.submitForGrading();
        }
    }

    @Test
    void submissionLimitAndDueDateCloseTheQuiz() {
        String title = quiz("Quiz 2Sub", 2);
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(2);
        samigo.settingsDate("endDate", LocalDateTime.now().plusDays(1));
        noLateSubmissions();
        totalScoreOnly();
        publish(title);

        try (TestUser twice = newStudent(); TestUser once = newStudent(); TestUser interrupted = newStudent(); TestUser late = newStudent()) {
            studentList(twice);
            take(title, true, true);
            assertThat(samigo.takeLink(title)).hasCount(1);
            take(title, true, false);
            assertThat(samigo.takeLink(title)).hasCount(0);
            assertThat(recordedScore(title)).hasText("20 (Highest)");
            Locator cells = page.locator("[id='selectIndexForm:reviewTable'] td");
            assertThat(cells.filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*20\\s*$")))).hasCount(1);
            assertThat(cells.filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*10\\s*$")))).hasCount(1);

            studentList(once);
            take(title, true, true);
            assertThat(samigo.takeLink(title)).hasCount(1);

            studentList(interrupted);
            samigo.begin(title);
            answer(1, true);
            exit();
            samigo.takeLink(title).click();
            assertThat(page.locator("input[type='submit'][value='Continue Assessment']")).isVisible();
            samigo.beginOpenAssessment();
            assertThat(samigo.question(statement(1)).locator("input[type='radio']").first()).isChecked();
            answer(2, true);
            samigo.submitForGrading();
            samigo.open(siteUrl);
            assertThat(samigo.takeLink(title)).hasCount(1);
            take(title, false, true);
            assertThat(samigo.takeLink(title)).hasCount(0);

            publishedSettings(title);
            closeYesterday();
            samigo.savePublishedSettings();
            studentList(once);
            assertThat(samigo.takeLink(title)).hasCount(0);
            studentList(late);
            assertThat(samigo.takeLink(title)).hasCount(0);

            // Accepting late submissions only gives a chance to the students without any submission.
            publishedSettings(title);
            acceptLateUntilTomorrow();
            samigo.savePublishedSettings();
            studentList(once);
            assertThat(samigo.takeLink(title)).hasCount(0);
            studentList(late);
            assertThat(page.locator("[id='selectIndexForm:selectTable'] tr").filter(new Locator.FilterOptions().setHasText(title)))
                .containsText("(late)");
            take(title, true, true);
            assertThat(samigo.takeLink(title)).hasCount(0);
            assertThat(recordedScore(title)).hasText("20 (Highest)");
        }
    }

    @Test
    void quizIsHiddenUntilItsAvailableDate() {
        String title = quiz("Quiz Future", 2);
        samigo.openSettings();
        samigo.singlePage();
        samigo.settingsDate("startDate", LocalDateTime.now().plusDays(1));
        publish(title);

        try (TestUser student = newStudent()) {
            studentList(student);
            assertThat(samigo.takeLink(title)).hasCount(0);

            publishedSettings(title);
            samigo.settingsDate("startDate", LocalDateTime.now().minusDays(1));
            samigo.savePublishedSettings();
            studentList(student);
            take(title, true, true);
            assertThat(recordedScore(title)).isVisible();
        }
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

    /** The path of the link shown on the Publish Assessment page. */
    private String publishedPath() {
        Locator publishPage = page.locator("#publishAssessmentForm");
        assertThat(publishPage).containsText("available on");
        Matcher link = Pattern.compile("https?://\\S+/samigo-app/servlet/Login\\?id=[\\w-]+").matcher(publishPage.innerText());
        assertTrue(link.find(), "The publish page shows the link to the assessment");
        URI uri = URI.create(link.group());
        return uri.getRawPath() + "?" + uri.getRawQuery();
    }

    private void submissionLimit(int limit) {
        samigo.settingsRadio("unlimitedSubmissions", "0");
        page.locator("[id='assessmentSettingsAction:submissions_Allowed']").fill(Integer.toString(limit));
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

    private void publishedSettings(String title) {
        sakai.login(instructor.username());
        samigo.open(siteUrl);
        samigo.openPublishedSettings(title);
    }

    private void closeYesterday() {
        samigo.settingsDate("startDate", LocalDateTime.now().minusDays(3));
        samigo.settingsDate("endDate", LocalDateTime.now().minusDays(1));
    }

    /** New assessments accept late submissions. */
    private void noLateSubmissions() {
        samigo.settingsRadio("lateHandling", "2");
    }

    private void acceptLateUntilTomorrow() {
        samigo.settingsRadio("lateHandling", "1");
        samigo.settingsDate("retractDate", LocalDateTime.now().plusDays(1));
    }

    private void openScores(String title) {
        sakai.login(instructor.username());
        samigo.open(siteUrl);
        samigo.assessmentRow(title).locator("a[id$=':authorIndexToScore1']").click();
        assertThat(page.locator("[id='editTotalResults:totalScoreTable']")).isVisible();
    }

    /** Some cell of the Total Scores row holds exactly that score. */
    private static void assertScore(Locator row, int score) {
        assertThat(row.locator("td").filter(new Locator.FilterOptions()
            .setHasText(Pattern.compile("^\\s*" + score + "(\\.0+)?\\s*$"))).first()).isVisible();
    }

    // ---- Student -----------------------------------------------------------------------------

    private TestUser newStudent() {
        return samigo.newMember(siteUrl, "samigo-access", "Student");
    }

    private void assertPledgeIsRequired() {
        assertThat(page.locator("[id='takeAssessmentForm:honor_pledge']")).not().isChecked();
        assertThat(page.locator("input[type='submit'][value='Begin Assessment']")).isDisabled();
    }

    private void studentList(TestUser student) {
        sakai.login(student.username());
        samigo.open(siteUrl);
    }

    private void answer(int number, boolean value) {
        samigo.question(statement(number)).locator("input[type='radio']").nth(value ? 0 : 1).check();
    }

    /** Takes the quiz from the list, answering its two questions, and returns to the list. */
    private void take(String title, boolean first, boolean second) {
        samigo.begin(title);
        answer(1, first);
        answer(2, second);
        samigo.submitForGrading();
        samigo.open(siteUrl);
    }

    private void exit() {
        page.locator("[id='takeAssessmentForm:saveAndExit']").click();
        confirmExit();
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
