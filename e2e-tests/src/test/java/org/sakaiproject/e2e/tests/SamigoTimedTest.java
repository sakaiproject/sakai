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

import com.microsoft.playwright.assertions.LocatorAssertions;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;

/**
 * Regression checks for timed assessments: the timer bar and what happens when time is up.
 */
class SamigoTimedTest extends SamigoDatesTestBase {

    @Test
    void timerKeepsRunningWhileAwayAndSubmitsWhenTimeIsUp() {
        String title = quiz("Quiz Timed");
        samigo.openSettings();
        timeLimit(2);
        publish(title);

        try (TestUser student = newStudent()) {
            studentList(student);
            samigo.takeLink(title).click();
            assertThat(page.locator("#takeAssessmentForm")).containsText("There is no due date for this assessment.");
            assertThat(page.locator("#takeAssessmentForm")).containsText(Pattern.compile("you will have\\s+2 minutes\\s+to complete this assessment"));
            samigo.beginOpenAssessment();
            assertThat(page.locator("#timerBlock")).containsText("Time remaining for this assessment");
            assertThat(page.locator("#timerBlock .progress-label")).hasText(Pattern.compile("^00:0[12]:[0-9]{2}$"));
            page.locator("#showHide").click();
            assertThat(page.locator("#progressbar")).isHidden();
            assertThat(page.locator("#showHideText")).containsText("Show Time Remaining");
            page.locator("#showHide").click();
            assertThat(page.locator("#progressbar")).isVisible();
            assertThat(page.locator("#showHideText")).containsText("Hide Time Remaining");
            answer(1, true);
            page.locator("[id='takeAssessmentForm:save']").click();
            assertThat(samigo.question(statement(1)).locator("input[type='radio']").first()).isChecked();
            int before = secondsLeft();

            samigo.open(siteUrl);
            page.waitForTimeout(10_000);
            samigo.takeLink(title).click();
            assertThat(page.locator("#takeAssessmentForm")).containsText(Pattern.compile("You started this assessment on .* to complete this assessment"));
            samigo.beginOpenAssessment();
            assertThat(samigo.question(statement(1)).locator("input[type='radio']").first()).isChecked();
            assertTrue(secondsLeft() <= before - 10, "The timer runs while the student is away");
            answer(2, true);

            page.locator("#showHide").click();
            assertThat(page.locator(".warn-banner")).containsText("Time to complete this assignment is over soon!");
            assertThat(page.locator(".warn-banner")).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(AUTOSAVE_MILLIS));
            page.locator("#showHide").click();
            assertThat(page.locator("#progressbar")).hasAttribute("style", Pattern.compile("timer-bar-low-bg"));
            assertSubmitted();

            openScores(title);
            assertScore(scoreRow(student), 20);
            assertThat(scoreRow(student)).not().containsText("LATE");
            assertEventLog(student, title, "No Errors (Timer submit)");
        }
    }
}
