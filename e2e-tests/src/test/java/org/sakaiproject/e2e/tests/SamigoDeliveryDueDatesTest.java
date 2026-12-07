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
import java.time.LocalDateTime;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * Regression checks for assessments without automatic submission whose due date or late submission
 * deadline passes while they are being taken, for the exceptions to those dates and for Stop Accepting Now.
 */
class SamigoDeliveryDueDatesTest extends SamigoDatesTestBase {

    @Test
    void attemptsEndAtTheDueDateUnlessThereIsAnException() {
        LocalDateTime due = minutesFromNow(4);
        String title = quizWithoutLateSubmissions(due);
        try (Student regular = new Student(); Student excepted = new Student()) {
            publishedSettings(title);
            exception(excepted.user, null, due.plusMinutes(5), null);
            samigo.savePublishedSettings();

            regular.begin(title, true, true);
            excepted.begin(title, true, true);
            waitUntil(due.plusSeconds(5));
            excepted.answerAndSave(true, false);
            excepted.submit();
            regular.isThrownOut(due, NO_LATE);
            regular.list();
            assertThat(regular.ui.takeLink(title)).hasCount(0);

            assertCounts(title, 1, 1);
            openScores(title);
            assertScore(scoreRow(excepted.user), 10);
            assertThat(scoreRow(excepted.user)).not().containsText("LATE");
        }
    }

    @Test
    @Disabled("Without a late deadline of its own, an exception accepts late submissions although the quiz does not")
    void exceptionsEndAtTheirDueDateToo() {
        LocalDateTime due = minutesFromNow(3);
        String title = quizWithoutLateSubmissions(due);
        try (Student excepted = new Student()) {
            LocalDateTime exceptionDue = due.plusMinutes(1);
            publishedSettings(title);
            exception(excepted.user, null, exceptionDue, null);
            samigo.savePublishedSettings();

            excepted.begin(title, true, true);
            waitUntil(exceptionDue.plusSeconds(3));
            excepted.clickSubmit();
            excepted.sees(NO_LATE);
        }
    }

    @Test
    void lateSubmissionsAreAcceptedUntilTheDeadlineOfEachStudent() {
        String title = quiz("Quiz Late");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        samigo.settingsDate("endDate", now().plusDays(1));
        acceptLateUntil(now().plusDays(2));
        publish(title);

        try (Student late = new Student(); Student tooLate = new Student();
             Student exceptedLate = new Student(); Student exceptedTooLate = new Student()) {
            LocalDateTime due = minutesFromNow(4);
            LocalDateTime deadline = due.plusMinutes(1);
            LocalDateTime exceptionDue = deadline.plusMinutes(1);
            LocalDateTime exceptionDeadline = exceptionDue.plusMinutes(1);
            publishedSettings(title);
            samigo.settingsDate("endDate", due);
            samigo.settingsDate("retractDate", deadline);
            exception(exceptedLate.user, null, exceptionDue, exceptionDeadline);
            exception(exceptedTooLate.user, null, exceptionDue, exceptionDeadline);
            samigo.savePublishedSettings();

            late.begin(title, true, true);
            tooLate.begin(title, true, true);
            exceptedLate.begin(title, true, false);
            exceptedTooLate.begin(title, true, true);
            tooLate.stopAutosave();
            exceptedTooLate.stopAutosave();
            waitUntil(due.plusSeconds(3));
            late.submit();
            waitUntil(deadline.plusSeconds(3));
            tooLate.clickSubmit();
            tooLate.sees(RETRACTED);
            waitUntil(exceptionDue.plusSeconds(3));
            exceptedLate.submit();
            waitUntil(exceptionDeadline.plusSeconds(3));
            exceptedTooLate.clickSubmit();
            exceptedTooLate.sees(RETRACTED);

            assertCounts(title, 2, 2);
            openScores(title);
            Locator row = scoreRow(late.user);
            assertScore(row, 20);
            assertThat(row).containsText("LATE");
            row = scoreRow(exceptedLate.user);
            assertScore(row, 10);
            assertThat(row).containsText("LATE");
        }
    }

    @Test
    void stopAcceptingNowClosesTheQuiz() {
        String title = quiz("Quiz Stop");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        publish(title);

        try (Student taking = new Student(); Student other = new Student()) {
            taking.begin(title, true, true);
            publishedSettings(title);
            samigo.clickSubmit("Stop Accepting Now");
            assertThat(page.locator("body")).containsText("This assessment will no longer be available to take. "
                + "Stop Accepting Now will override any future Available or Due Date. Are you sure you want to proceed?");
            page.locator("[id='retractAssessmentForm:retract']").click();
            assertThat(samigo.assessmentRow(title).locator("td.inProgress")).hasText("1");

            other.list();
            assertThat(other.ui.takeLink(title)).hasCount(0);
            taking.list();
            assertThat(taking.ui.takeLink(title)).hasCount(0);
        }
    }

    private String quizWithoutLateSubmissions(LocalDateTime due) {
        String title = quiz("Quiz Due");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        samigo.settingsDate("endDate", due);
        noLateSubmissions();
        publish(title);
        return title;
    }
}
