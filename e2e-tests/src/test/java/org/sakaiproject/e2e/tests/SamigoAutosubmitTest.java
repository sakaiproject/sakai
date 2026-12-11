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

import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * Regression checks for the automatic submission of saved work once the due date or the late submission
 * deadline has passed, with one or several submissions allowed. The job that submits it is run by hand
 * from the Job Scheduler, as a scheduled run would, instead of waiting for it.
 */
@DisabledIfSystemProperty(named = SCHEDULER_EXPECTED, matches = "false")
class SamigoAutosubmitTest extends SamigoDatesTestBase {

    @BeforeEach
    void requireScheduler() {
        assumeSchedulerRuns();
    }

    @Test
    void savedWorkIsSubmittedAfterTheDueDate() {
        String title = autosubmitQuiz("Quiz Autosubmit");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        LocalDateTime due = now().plusDays(1);
        samigo.settingsDate("startDate", now().minusDays(1));
        samigo.settingsDate("endDate", due);
        noLateSubmissions();
        autosubmit();
        publish(title);

        try (Student early = new Student(); Student afterJob = new Student(); Student idle = new Student()) {
            early.begin(title, true, true);
            early.stopAutosave();
            afterJob.list();
            afterJob.ui.takeLink(title).click();
            assertThat(afterJob.page.locator("#takeAssessmentForm")).containsText("Any saved work will be automatically submitted after");
            afterJob.ui.beginOpenAssessment();
            afterJob.answerAndSave(true, false);
            afterJob.stopAutosave();
            idle.list();
            idle.ui.begin(title);
            idle.stopAutosave();
            assertCounts(title, 0, 3);

            publishedDates(title, now().minusHours(1), null);
            early.list();
            assertThat(early.ui.takeLink(title)).hasCount(0);
            runJob();
            afterJob.clickSubmit();
            afterJob.sees(SUBMITTED);

            openScores(title);
            assertScore(scoreRow(early.user), 20);
            assertScore(scoreRow(afterJob.user), 10);
            // There was nothing to submit for who had not saved anything.
            assertThat(scoreRow(idle.user)).not().containsText("AUTO-SUBMIT");
            assertEventLog(early.user, title, "No Errors (Auto submit)");
            assertEventLog(afterJob.user, title, "No Errors (Auto submit)");
        }
    }

    @Test
    void savedWorkIsSubmittedAfterTheLateDeadline() {
        String title = autosubmitQuiz("Quiz Autosubmit Late");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        LocalDateTime due = now().plusDays(1);
        samigo.settingsDate("startDate", now().minusDays(1));
        LocalDateTime deadline = due.plusDays(1);
        samigo.settingsDate("endDate", due);
        acceptLateUntil(deadline);
        autosubmit();
        publish(title);

        try (Student beforeJob = new Student(); Student afterJob = new Student(); Student tooLate = new Student();
             Student afterLastJob = new Student()) {
            for (Student student : new Student[] {beforeJob, afterJob, tooLate, afterLastJob}) {
                student.begin(title, true, true);
                student.stopAutosave();
            }
            LocalDateTime pastDue = now().minusHours(2);
            publishedDates(title, pastDue, deadline);
            beforeJob.submit();
            // Before the late deadline the job leaves the saved work alone.
            runJob();
            afterJob.submit();
            runJob();
            publishedDates(title, pastDue, now().minusHours(1));
            tooLate.list();
            assertThat(tooLate.ui.takeLink(title)).hasCount(0);
            runJob();
            afterLastJob.list();
            assertThat(afterLastJob.ui.takeLink(title)).hasCount(0);

            openScores(title);
            for (Student student : new Student[] {beforeJob, afterJob}) {
                assertScore(scoreRow(student.user), 20);
                assertThat(scoreRow(student.user)).containsText("LATE");
                assertThat(scoreRow(student.user)).not().containsText("AUTO-SUBMIT");
            }
            for (Student student : new Student[] {tooLate, afterLastJob}) {
                assertScore(scoreRow(student.user), 20);
                assertThat(scoreRow(student.user)).containsText("AUTO-SUBMIT");
            }
            assertEventLog(beforeJob.user, title, "No Errors (User submit)");
            assertEventLog(afterJob.user, title, "No Errors (User submit)");
            assertEventLog(tooLate.user, title, "No Errors (Auto submit)");
            assertEventLog(afterLastJob.user, title, "No Errors (Auto submit)");
        }
    }

    @Test
    void lateSubmissionEndsTheQuizEvenWithSubmissionsLeft() {
        String title = autosubmitQuiz("Quiz Autosubmit Several");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(3);
        LocalDateTime due = now().plusDays(1);
        samigo.settingsDate("startDate", now().minusDays(1));
        LocalDateTime deadline = due.plusDays(1);
        samigo.settingsDate("endDate", due);
        acceptLateUntil(deadline);
        autosubmit();
        publish(title);

        try (Student beforeJob = new Student(); Student afterJob = new Student(); Student stays = new Student()) {
            for (Student student : new Student[] {beforeJob, afterJob}) {
                student.begin(title, true, true);
                student.stopAutosave();
            }
            stays.begin(title, true, false);
            LocalDateTime pastDue = now().minusHours(2);
            publishedDates(title, pastDue, deadline);
            beforeJob.submit();
            runJob();
            afterJob.submit();
            // Only one late submission is allowed, although there were submissions left.
            for (Student student : new Student[] {beforeJob, afterJob}) {
                student.list();
                assertThat(student.ui.takeLink(title)).hasCount(0);
            }
            publishedDates(title, pastDue, now().minusHours(1));
            runJob();
            stays.list();
            assertThat(stays.ui.takeLink(title)).hasCount(0);
            assertThat(stays.recordedScore(title)).containsText("10");

            openScores(title);
            for (Student student : new Student[] {beforeJob, afterJob}) {
                assertScore(scoreRow(student.user), 20);
                assertThat(scoreRow(student.user)).containsText("LATE");
            }
            assertScore(scoreRow(stays.user), 10);
            assertThat(scoreRow(stays.user)).containsText("AUTO-SUBMIT");
        }
    }

    @Test
    @Disabled("Open bug: after the late deadline the message says that submitting is no longer allowed")
    void attemptSubmittedAfterTheLateDeadlineSaysItWasSubmitted() {
        String title = autosubmitQuiz("Quiz Autosubmit Message");
        samigo.openSettings();
        samigo.singlePage();
        submissionLimit(1);
        LocalDateTime due = now().plusDays(1);
        LocalDateTime deadline = due.plusDays(1);
        samigo.settingsDate("startDate", now().minusDays(1));
        samigo.settingsDate("endDate", due);
        acceptLateUntil(deadline);
        autosubmit();
        publish(title);

        try (Student student = new Student()) {
            student.begin(title, true, true);
            student.stopAutosave();
            publishedDates(title, now().minusHours(2), now().minusHours(1));
            runJob();
            student.clickSubmit();
            student.sees(SUBMITTED);
        }
    }
}
