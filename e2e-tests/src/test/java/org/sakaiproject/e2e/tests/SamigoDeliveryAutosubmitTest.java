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
import static org.sakaiproject.e2e.tests.SamigoDatesTestBase.SCHEDULER_EXPECTED;

import com.microsoft.playwright.Locator;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.Test;

/**
 * Regression checks for the automatic submission of saved work with exceptions, Stop Accepting Now,
 * duplicated assessments and several submissions sent to the Gradebook. The job that submits it is run by
 * hand from the Job Scheduler, as a scheduled run would, instead of waiting for it.
 */
@DisabledIfSystemProperty(named = SCHEDULER_EXPECTED, matches = "false")
class SamigoDeliveryAutosubmitTest extends SamigoDatesTestBase {

    @BeforeEach
    void requireScheduler() {
        assumeSchedulerRuns();
    }

    @Test
    void savedWorkIsSubmittedAfterTheLateDeadlineOfEachStudent() {
        String title = autosubmitQuiz("Quiz Autosubmit Late");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        LocalDateTime start = now().minusDays(2);
        LocalDateTime pastDue = start.plusDays(1);
        LocalDateTime pastDeadline = start.plusDays(1).plusHours(1);
        LocalDateTime openDeadline = now().plusDays(1);
        samigo.settingsDate("startDate", start);
        samigo.settingsDate("endDate", openDeadline);
        acceptLateUntil(openDeadline.plusDays(1));
        autosubmit();
        publish(title);

        try (Student beforeJob = new Student(); Student betweenJobs = new Student(); Student tooLate = new Student();
             Student exceptedLate = new Student(); Student exceptedTooLate = new Student()) {
            for (Student student : List.of(beforeJob, betweenJobs, tooLate, exceptedLate, exceptedTooLate)) {
                student.begin(title, true, true);
                student.stopAutosave();
            }
            publishedDates(title, pastDue, openDeadline);
            beforeJob.submit();
            runJob();
            betweenJobs.submit();

            publishedSettings(title);
            samigo.settingsDate("retractDate", pastDeadline);
            exception(exceptedLate.user, null, pastDue, openDeadline);
            exception(exceptedTooLate.user, null, pastDue, openDeadline);
            samigo.savePublishedSettings();
            tooLate.list();
            assertThat(tooLate.ui.takeLink(title)).hasCount(0);
            runJob();
            exceptedLate.resume(title);
            exceptedLate.submit();

            publishedSettings(title);
            editExceptionDeadline(exceptedTooLate.user, pastDeadline.plusHours(1));
            samigo.savePublishedSettings();
            runJob();
            exceptedTooLate.list();
            assertThat(exceptedTooLate.ui.takeLink(title)).hasCount(0);

            openScores(title);
            for (Student student : new Student[] {beforeJob, betweenJobs, exceptedLate}) {
                assertScore(scoreRow(student.user), 20);
                assertThat(scoreRow(student.user)).containsText("LATE");
                assertThat(scoreRow(student.user)).not().containsText("AUTO-SUBMIT");
            }
            for (Student student : new Student[] {tooLate, exceptedTooLate}) {
                assertScore(scoreRow(student.user), 20);
                assertThat(scoreRow(student.user)).containsText("AUTO-SUBMIT");
            }
            assertEventLog(beforeJob.user, title, "No Errors (User submit)");
            assertEventLog(tooLate.user, title, "No Errors (Auto submit)");
        }
    }

    @Test
    void stopAcceptingNowLetsSavedWorkBeSubmitted() {
        String title = autosubmitQuiz("Quiz Autosubmit Stop");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        noLateSubmissions();
        samigo.settingsDate("endDate", now().plusDays(1));
        publish(title);

        try (Student student = new Student()) {
            student.begin(title, true, false);
            student.stopAutosave();
            publishedSettings(title);
            autosubmit();
            samigo.clickSubmit("Stop Accepting Now");
            page.locator("[id='retractAssessmentForm:retract']").click();
            assertThat(samigo.assessmentRow(title).locator("td.inProgress")).hasText("1");
            runJob();
            student.clickSubmit();
            student.sees(SUBMITTED);

            openScores(title);
            assertScore(scoreRow(student.user), 10);
            assertThat(scoreRow(student.user)).containsText("AUTO-SUBMIT");
        }
    }

    @Test
    void duplicatedQuizUsesItsOwnDates() {
        String original = autosubmitQuiz("Quiz Autosubmit Original");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        samigo.settingsDate("startDate", now().minusDays(3));
        samigo.settingsDate("endDate", now().minusDays(1));
        noLateSubmissions();
        autosubmit();
        samigo.saveSettings();
        samigo.open(siteUrl);
        samigo.assessmentAction(original, "Duplicate");
        page.locator("[id='CopyAssessmentForm:copy']").click();
        String title = original + " - Copy #1";
        samigo.editDraft(title);
        samigo.openSettings();
        assertThat(page.locator("[id='assessmentSettingsAction:automaticSubmission']")).isChecked();
        LocalDateTime due = now().plusDays(1);
        samigo.settingsDate("endDate", due);
        publish(title);

        try (Student student = new Student()) {
            student.begin(title, true, false);
            student.stopAutosave();
            publishedDates(title, now().minusHours(1), null);
            runJob();
            student.clickSubmit();
            student.sees(SUBMITTED);
            openScores(title);
            assertScore(scoreRow(student.user), 10);
            assertEventLog(student.user, title, "No Errors (Auto submit)");
        }
    }

    @Test
    void savedWorkOfAnotherAttemptCountsForTheRecordedScore() {
        String highest = autosubmitQuiz("Quiz Autosubmit Highest");
        String last = autosubmitQuiz("Quiz Autosubmit Last");
        String average = autosubmitQuiz("Quiz Autosubmit Average");
        LocalDateTime due = now().plusDays(1);
        publishWithRecordedScore(highest, "1", due);
        publishWithRecordedScore(last, "2", due);
        publishWithRecordedScore(average, "4", due);

        try (Student student = new Student()) {
            student.list();
            for (String title : List.of(highest, last, average)) {
                student.ui.begin(title);
                student.answer(true, false);
                student.submit();
                student.ui.open(siteUrl);
            }
            for (String title : List.of(highest, last, average)) {
                student.ui.takeLink(title).click();
                Locator understand = student.page.locator("[id='takeAssessmentForm:understand_pledge']");
                if (title.equals(highest)) {
                    assertThat(understand).hasCount(0);
                } else {
                    assertThat(student.page.locator("#takeAssessmentForm"))
                        .containsText("If you start another attempt, it will be submitted automatically");
                    understand.check();
                }
                student.ui.beginOpenAssessment();
                student.answerAndSave(true, true);
                student.ui.open(siteUrl);
            }
            for (String title : List.of(highest, last, average)) {
                publishedDates(title, now().minusHours(1), null);
            }
            runJob();

            student.list();
            for (String title : List.of(highest, last, average)) {
                assertThat(student.ui.takeLink(title)).hasCount(0);
            }
            assertThat(student.recordedScore(highest)).hasText("20 (Highest)");
            assertThat(student.recordedScore(last)).hasText("20 (Last)");
            assertThat(student.recordedScore(average)).hasText("15 (Average)");
            student.page.navigate(siteUrl);
            student.sakai.toolClick("Gradebook");
            assertGradebookScore(student, highest, "20");
            assertGradebookScore(student, last, "20");
            assertGradebookScore(student, average, "15");
        }
    }

    @Override
    protected List<String> tools() {
        return List.of(SamigoUi.TOOL_ID, "sakai\\.gradebookng");
    }

    private void publishWithRecordedScore(String title, String scoringType, LocalDateTime due) {
        samigo.open(siteUrl);
        samigo.editDraft(title);
        samigo.openSettings();
        samigo.singlePage();
        samigo.settingsRadio("unlimitedSubmissions", "1");
        samigo.settingsDate("startDate", now().minusDays(1));
        samigo.settingsDate("endDate", due);
        noLateSubmissions();
        autosubmit();
        page.locator("input[name^='assessmentSettingsAction:scoringType'][value='" + scoringType + "']").check();
        samigo.settingsRadio("feedbackDelivery", "4");
        samigo.settingsRadio("feedbackComponentOption", "1");
        samigo.settingsRadio("toDefaultGradebook", "1");
        publish(title);
    }

    private static void assertGradebookScore(Student student, String title, String score) {
        assertThat(student.page.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title))
            .locator(".gb-summary-grade-score-raw")).hasText(score);
    }
}
