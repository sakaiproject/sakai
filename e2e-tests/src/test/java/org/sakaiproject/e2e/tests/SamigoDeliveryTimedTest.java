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
        LocalDateTime due = minutesFromNow(4);
        // The full availability window must fit the timer, even when the student starts late in that window.
        samigo.settingsDate("startDate", due.minusMinutes(15));
        samigo.settingsDate("endDate", due);
        publish(title);

        try (TestUser student = newStudent()) {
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
        timeLimit(3);
        LocalDateTime due = minutesFromNow(3);
        LocalDateTime deadline = due.plusMinutes(3);
        samigo.settingsDate("endDate", due);
        acceptLateUntil(deadline);
        publish(title);

        try (TestUser early = newStudent(); TestUser late = newStudent()) {
            studentList(early);
            assertThat(takeRow(title)).not().containsText("late");
            waitUntil(due.minusMinutes(1));
            samigo.begin(title);
            int left = secondsLeft();
            assertTrue(left > 150 && left <= 180, "The whole time limit is available before the due date, but there are " + left + " s");
            answer(1, true);
            answer(2, true);
            page.locator("[id='takeAssessmentForm:save']").click();
            assertThat(samigo.question(statement(2)).locator("input[type='radio']").first()).isChecked();

            waitUntil(due.plusSeconds(30));
            studentList(late);
            assertThat(takeRow(title)).containsText("late");
            samigo.begin(title);
            assertSecondsLeft(deadline);
            answer(1, true);
            assertSubmitted();

            openScores(title);
            // The student who left is submitted by the server.
            assertScore(scoreRow(early), 20);
            assertThat(scoreRow(early)).containsText("LATE");
            assertScore(scoreRow(late), 10);
            assertThat(scoreRow(late)).containsText("LATE");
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
