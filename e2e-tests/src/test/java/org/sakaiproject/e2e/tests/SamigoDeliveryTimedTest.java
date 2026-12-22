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
import java.time.LocalDateTime;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;

/**
 * Regression checks for timed assessments: how due dates, late submission
 * deadlines and exceptions change the time a student has.
 */
class SamigoDeliveryTimedTest extends SamigoDatesTestBase {

    @Test
    void timerEndsAtTheDueDateWhenItComesFirst() {
        String title = quiz("Quiz Timed Due");
        samigo.openSettings();
        timeLimit(10);
        noLateSubmissions();
        // The full availability window must fit the configured timer.
        samigo.settingsDate("startDate", now().minusDays(1));
        samigo.settingsDate("endDate", now().plusDays(1));
        publish(title);

        try (TestUser student = newStudent()) {
            publishedSettings(title);
            LocalDateTime due = upcomingMinute();
            samigo.settingsDate("endDate", due);
            samigo.savePublishedSettings();
            studentList(student);
            samigo.takeLink(title).click();
            assertThat(page.locator("#takeAssessmentForm"))
                .containsText(Pattern.compile("you will have\\s+10 minutes or until .* whichever is shorter\\s+to complete this assessment"));
            samigo.beginOpenAssessment();
            assertSecondsLeft(due);
            answer(1, true);
            answer(2, true);
            assertSubmitted();

            openScores(title);
            assertScore(scoreRow(student), 20);
            assertThat(scoreRow(student)).not().containsText("LATE");
        }
    }

    @Test
    void attemptsThatEndAfterTheDueDateAreLate() {
        String title = quiz("Quiz Timed Late");
        samigo.openSettings();
        timeLimit(1);
        samigo.settingsDate("startDate", now().minusDays(1));
        samigo.settingsDate("endDate", now().plusDays(1));
        acceptLateUntil(now().plusDays(2));
        publish(title);

        try (Student early = new Student(); Student late = new Student()) {
            publishedSettings(title);
            LocalDateTime due = upcomingMinute();
            LocalDateTime deadline = due.plusMinutes(1);
            samigo.settingsDate("endDate", due);
            acceptLateUntil(deadline);
            samigo.savePublishedSettings();

            early.list();
            assertThat(early.ui.takeLink(title)).isVisible();
            assertThat(early.ui.takeLink(title).locator("xpath=ancestor::tr")).not().containsText("late");
            // The minute-long attempt must expire after the due date. Start it early enough
            // for the server's 30-second grace period to overlap the second attempt.
            waitUntil(due.minusSeconds(45));
            early.ui.begin(title);
            early.answerAndSave(true, true);
            // Leaving the attempt stops the browser from submitting on expiry.
            early.page.navigate("about:blank");

            waitUntil(due.plusSeconds(25));
            late.list();
            assertThat(late.ui.takeLink(title).locator("xpath=ancestor::tr")).containsText("late");
            late.ui.begin(title);
            assertSecondsLeft(late.page, deadline);
            late.answer(true, false);
            assertSubmitted(late.page);

            openScores(title);
            // The server allows a latency buffer before submitting unattended attempts.
            Locator earlyRow = scoreRow(early.user);
            Locator earlyScore = scoreCell(earlyRow, 20);
            for (int check = 0; check < 30 && !earlyScore.isVisible(); check++) {
                page.waitForTimeout(1_000);
                page.reload();
            }
            assertThat(earlyScore).isVisible();
            assertThat(earlyRow).containsText("LATE");
            assertScore(scoreRow(late.user), 10);
            assertThat(scoreRow(late.user)).containsText("LATE");
        }
    }

    @Test
    void exceptionsGiveStudentsTheirOwnTimeLimitAndDueDate() {
        String title = quiz("Quiz Timed Exception");
        samigo.openSettings();
        timeLimit(2);
        noLateSubmissions();
        samigo.settingsDate("endDate", now().plusDays(1));
        publish(title);

        try (TestUser regular = newStudent(); TestUser longer = newStudent(); TestUser excused = newStudent()) {
            publishedSettings(title);
            exception(longer, 5, null, null);
            exception(excused, 4, now().plusDays(2), null);
            samigo.savePublishedSettings();

            studentList(regular);
            assertTimeLimit(title, "2 minutes");
            studentList(longer);
            assertTimeLimit(title, "5 minutes");
            samigo.beginOpenAssessment();
            int left = secondsLeft();
            assertTrue(left > 240 && left <= 300, "The exception gives five minutes, but there are " + left + " s");
            answer(1, true);
            samigo.submitForGrading();

            publishedSettings(title);
            samigo.settingsDate("startDate", now().minusDays(3));
            samigo.settingsDate("endDate", now().minusDays(1));
            samigo.savePublishedSettings();
            studentList(regular);
            assertThat(samigo.takeLink(title)).hasCount(0);
            studentList(excused);
            assertThat(takeRow(title)).not().containsText("late");
            assertTimeLimit(title, "4 minutes");
            samigo.beginOpenAssessment();
            left = secondsLeft();
            assertTrue(left > 180 && left <= 240, "The exception gives four minutes, but there are " + left + " s");
            answer(1, true);
            answer(2, true);
            samigo.submitForGrading();

            openScores(title);
            assertScore(scoreRow(excused), 20);
            assertThat(scoreRow(excused)).not().containsText("LATE");
            assertThat(scoreRow(longer)).not().containsText("LATE");
        }
    }
}
