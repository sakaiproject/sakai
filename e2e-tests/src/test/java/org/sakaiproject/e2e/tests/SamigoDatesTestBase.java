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
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.SelectOption;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Shared steps of the tests about when an assessment can be taken. Each quiz is made of two true false
 * questions worth 10 points each, both of them true. Tests that need an already-passed deadline can set
 * that date in the published settings. Tests of a running timer use the next practicable minute.
 */
abstract class SamigoDatesTestBase extends SakaiUiTestBase {

    private static final String COURSE_OWNER = "instructor1";
    private static final Path PARTS_QUIZ = Path.of("src", "test", "resources", "fixtures", "samigo-parts-quiz.zip");
    private static final String JOB = "E2E Auto Submit Assessments";
    /** A successful scheduler probe is shared by the tests in this Maven fork. */
    private static boolean schedulerRuns;
    /**
     * Set this property to true to require the scheduler tests, or false to skip them before browser setup.
     */
    protected static final String SCHEDULER_EXPECTED = "sakai.test.samigoScheduler";
    protected static final String NO_LATE = "The due date for this assessment has passed and late submissions are not allowed.";
    protected static final String RETRACTED = "Submitting this assessment is no longer allowed.";
    protected static final String SUBMITTED = "This assessment has already been submitted and no further amendments are allowed.";

    protected static String siteUrl;
    /** The static site is shared by every subclass, so each of them needs to know whether it is its own. */
    private static Class<?> siteOwner;

    @TempDir
    Path importFolder;

    protected SamigoUi samigo;
    private ZoneId zone;
    protected TestUser instructor;

    @BeforeEach
    void openCourse() {
        samigo = new SamigoUi(page, sakai);
        if (siteUrl == null || siteOwner != getClass()) {
            sakai.login(COURSE_OWNER);
            siteUrl = sakai.createFreshCourse(COURSE_OWNER, tools());
            siteOwner = getClass();
        }
        // These tests switch accounts many times, so the instructor stays out of the course roster too.
        instructor = samigo.newMember(siteUrl, "samigo-dates", "Instructor");
        sakai.login(instructor.username());
    }

    @AfterEach
    void removeInstructor() {
        if (instructor != null) {
            instructor.close();
        }
    }

    protected List<String> tools() {
        return List.of(SamigoUi.TOOL_ID);
    }

    // ---- Authoring ---------------------------------------------------------------------------

    protected static String statement(int number) {
        return "Statement " + number + " is true.";
    }

    protected String quiz(String name) {
        String title = name + " " + sakai.randomId();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        addQuestions();
        return title;
    }

    /** Adds the two questions to the open draft. */
    protected void addQuestions() {
        for (int number = 1; number <= 2; number++) {
            samigo.startQuestion(1, "True False");
            samigo.points("10");
            samigo.questionText(statement(number));
            page.locator("[id='itemForm:TF:0']").check();
            samigo.saveQuestion();
        }
    }

    protected void submissionLimit(int limit) {
        samigo.settingsRadio("unlimitedSubmissions", "0");
        page.locator("[id='assessmentSettingsAction:submissions_Allowed']").fill(Integer.toString(limit));
    }

    /** New assessments accept late submissions. */
    protected void noLateSubmissions() {
        samigo.settingsRadio("lateHandling", "2");
    }

    protected void acceptLateUntil(LocalDateTime deadline) {
        samigo.settingsRadio("lateHandling", "1");
        samigo.settingsDate("retractDate", deadline);
    }

    protected void publish(String title) {
        samigo.saveSettingsAndPublish();
        samigo.confirmPublish(title);
    }

    protected void publishedSettings(String title) {
        sakai.login(instructor.username());
        samigo.open(siteUrl);
        samigo.openPublishedSettings(title);
    }

    /** Moves an open assessment across a date boundary without waiting for the clock. */
    protected void publishedDates(String title, LocalDateTime due, LocalDateTime deadline) {
        publishedSettings(title);
        samigo.settingsDate("endDate", due);
        if (deadline != null) {
            acceptLateUntil(deadline);
        }
        samigo.savePublishedSettings();
    }

    protected void editExceptionDeadline(TestUser student, LocalDateTime deadline) {
        Locator selectedUser = page.locator("select[id$=':extendedTimeUser'] option:checked")
            .filter(new Locator.FilterOptions().setHasText(student.username()));
        page.locator("[id='assessmentSettingsAction:extendedTimeTable'] tbody tr")
            .filter(new Locator.FilterOptions().setHas(selectedUser))
            .locator(".extendedTime-edit input").click();
        samigo.expandSettings();
        samigo.settingsDate("newEntry-retract_date", deadline);
        samigo.clickSubmit("Update Exception");
        samigo.expandSettings();
    }

    /** Adds an exception on the Settings of the published quiz; what is null is left as it is for the quiz. */
    protected void exception(TestUser student, Integer minutes, LocalDateTime due, LocalDateTime deadline) {
        Locator user = page.locator("[id='assessmentSettingsAction:newEntry-user']");
        String value = user.locator("option").filter(new Locator.FilterOptions().setHasText(student.username()))
            .first().getAttribute("value");
        user.selectOption(new SelectOption().setValue(value));
        if (minutes != null) {
            page.locator("[id='assessmentSettingsAction:newEntry-mins']").selectOption(Integer.toString(minutes));
        }
        if (due != null) {
            samigo.settingsDate("newEntry-due_date", due);
        }
        if (deadline != null) {
            samigo.settingsDate("newEntry-retract_date", deadline);
        }
        page.locator("[id='assessmentSettingsAction:extendedTimeAdd']").click();
        samigo.expandSettings();
        assertThat(page.locator("[id='assessmentSettingsAction:extendedTimeTable']")).containsText(student.username());
    }

    /**
     * The time in the zone the portal reads the dates of the Settings page in, which may not be the zone the
     * tests run in.
     */
    protected LocalDateTime now() {
        if (zone == null) {
            zone = ZoneId.of((String) page.evaluate("() => portal.user.timezone"));
        }
        return LocalDateTime.now(zone);
    }

    /** The next picker minute with enough time to save settings and open the attempt. */
    protected LocalDateTime upcomingMinute() {
        return now().plusSeconds(85).truncatedTo(ChronoUnit.MINUTES);
    }

    protected void waitUntil(LocalDateTime time) {
        long millis = now().until(time, ChronoUnit.MILLIS);
        assertTrue(millis <= 90_000, "Deadline waits must be at most 90 seconds");
        if (millis > 0) {
            page.waitForTimeout(millis);
        }
    }

    // ---- Scores ------------------------------------------------------------------------------

    protected void openScores(String title) {
        sakai.login(instructor.username());
        samigo.open(siteUrl);
        samigo.assessmentRow(title).locator("a[id$=':authorIndexToScore1']").click();
        assertThat(page.locator("[id='editTotalResults:totalScoreTable']")).isVisible();
    }

    protected Locator scoreRow(TestUser student) {
        return page.locator("[id='editTotalResults:totalScoreTable'] > tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(student.username()));
    }

    /** Some cell of the Total Scores row holds exactly that score. */
    protected static void assertScore(Locator row, int score) {
        assertThat(scoreCell(row, score)).isVisible();
    }

    protected static Locator scoreCell(Locator row, int score) {
        return row.locator("td").filter(new Locator.FilterOptions()
            .setHasText(Pattern.compile("^\\s*" + score + "(\\.0+)?\\s*$"))).first();
    }

    /** The numbers of students that have submitted and that are taking the quiz, on the assessment list. */
    protected void assertCounts(String title, int submitted, int inProgress) {
        sakai.login(instructor.username());
        samigo.open(siteUrl);
        Locator row = samigo.assessmentRow(title);
        assertThat(row.locator("td.submitted")).hasText(Integer.toString(submitted));
        assertThat(row.locator("td.inProgress")).hasText(Integer.toString(inProgress));
    }

    protected void assertEventLog(TestUser student, String title, String message) {
        samigo.open(siteUrl);
        page.locator("a").filter(new Locator.FilterOptions().setHasText("Event Log")).first().click();
        assertThat(page.locator("tr").filter(new Locator.FilterOptions().setHasText(title))
            .filter(new Locator.FilterOptions().setHasText(student.username())).last()).containsText(message);
    }

    // ---- Student -----------------------------------------------------------------------------

    protected TestUser newStudent() {
        return samigo.newMember(siteUrl, "samigo-dates", "Student");
    }

    protected void studentList(TestUser student) {
        sakai.login(student.username());
        samigo.open(siteUrl);
    }

    protected Locator takeRow(String title) {
        return page.locator("[id='selectIndexForm:selectTable'] tr").filter(new Locator.FilterOptions().setHasText(title));
    }

    protected void answer(int number, boolean value) {
        samigo.question(statement(number)).locator("input[type='radio']").nth(value ? 0 : 1).check();
    }

    // ---- Timer -----------------------------------------------------------------------------------

    protected void timeLimit(int minutes) {
        samigo.singlePage();
        samigo.settingsRadio("selTimeAssess", "true");
        page.locator("[id='assessmentSettingsAction:timedMinutes']").selectOption(Integer.toString(minutes));
        submissionLimit(1);
    }

    /** The time limit announced on the Begin Assessment page. */
    protected void assertTimeLimit(String title, String limit) {
        samigo.takeLink(title).click();
        assertThat(page.locator("#takeAssessmentForm")).containsText(Pattern.compile("you will have\\s+" + limit + "\\b"));
    }

    protected int secondsLeft() {
        return secondsLeft(page);
    }

    private int secondsLeft(Page attempt) {
        Locator label = attempt.locator("#timerBlock .progress-label");
        assertThat(label).hasText(Pattern.compile("^[0-9]{2}:[0-9]{2}:[0-9]{2}$"));
        String[] parts = label.innerText().trim().split(":");
        return Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60 + Integer.parseInt(parts[2]);
    }

    /** The timer ends at {@code end}, give or take what it takes to load the page. */
    protected void assertSecondsLeft(LocalDateTime end) {
        assertSecondsLeft(page, end);
    }

    protected void assertSecondsLeft(Page attempt, LocalDateTime end) {
        int left = secondsLeft(attempt);
        long expected = now().until(end, ChronoUnit.SECONDS);
        assertTrue(Math.abs(left - expected) <= 15, "The timer shows " + left + " s and the date is in " + expected + " s");
    }

    /** Waits for the timer to run out, which leads to the Submission page. */
    protected void assertSubmitted() {
        assertSubmitted(page);
    }

    protected void assertSubmitted(Page attempt) {
        assertThat(attempt.locator("body")).containsText("Confirmation Number",
            new LocatorAssertions.ContainsTextOptions().setTimeout((secondsLeft(attempt) + 25) * 1000.0));
    }

    // ---- Automatic submission ---------------------------------------------------------------------

    /**
     * Creates a draft whose Settings offer the automatic submission, which the default assessment type of
     * a server may not do. An imported assessment can bring that along.
     */
    protected String autosubmitQuiz(String name) {
        String title = name + " " + sakai.randomId();
        samigo.open(siteUrl);
        samigo.importAssessment(emptyAssessment(title));
        samigo.editDraft(title);
        addQuestions();
        return title;
    }

    protected Path emptyAssessment(String title) {
        try (ZipFile zip = new ZipFile(PARTS_QUIZ.toFile())) {
            String xml;
            try (InputStream entry = zip.getInputStream(zip.getEntry("exportAssessment.xml"))) {
                xml = new String(entry.readAllBytes(), StandardCharsets.UTF_8);
            }
            xml = xml.substring(0, xml.indexOf("<item ")) + "</section></assessment></questestinterop>";
            xml = xml.replaceFirst("title=\"Parts Quiz\"", "title=\"" + title + "\"")
                .replaceFirst("<qtimetadata>", "<qtimetadata><qtimetadatafield>"
                    + "<fieldlabel>automaticSubmission_isInstructorEditable</fieldlabel>"
                    + "<fieldentry>true</fieldentry></qtimetadatafield>");
            return Files.writeString(importFolder.resolve("assessment-" + sakai.randomId() + ".xml"), xml);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    protected void autosubmit() {
        page.locator("[id='assessmentSettingsAction:automaticSubmission']").check();
    }

    /**
     * Runs the job that submits saved work and waits for it to finish. Each run gets a job of its own, deleted
     * afterwards, so the events of another run cannot be mistaken for the ones of this run.
     */
    protected void runJob() {
        String job = JOB + " " + sakai.randomId();
        newJob(job);
        try {
            runAndWait(job);
        } catch (RuntimeException | Error failure) {
            // The job is deleted even if it is still running: Quartz lets the run in progress finish.
            try {
                deleteJob(job);
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        deleteJob(job);
    }

    /**
     * Skips the test when the server does not run scheduled jobs, as when it is started with
     * {@code startScheduler@org.sakaiproject.api.app.scheduler.SchedulerManager=false}: a job run by hand then
     * never starts, so nothing would be submitted. The setting cannot be read from the UI, so a job is run to find
     * out. When the scheduler is explicitly required, the job in the test itself must complete.
     */
    protected void assumeSchedulerRuns() {
        if (Boolean.getBoolean(SCHEDULER_EXPECTED)) {
            return;
        }
        if (!schedulerRuns) {
            String job = JOB + " " + sakai.randomId();
            newJob(job);
            try {
                startRun(job);
                Locator events = jobRow(job);
                boolean started = false;
                for (int checks = 0; checks < 15 && !started; checks++) {
                    openEventLog();
                    started = events.count() > 0;
                    if (!started) {
                        page.waitForTimeout(2_000);
                    }
                }
                schedulerRuns = started;
            } finally {
                deleteJob(job);
            }
            sakai.login(instructor.username());
        }
        assumeTrue(schedulerRuns,
            "A job run by hand did not start within 30 seconds: the server does not seem to run scheduled jobs (startScheduler)");
    }

    private void newJob(String job) {
        sakai.login("admin");
        sakai.gotoPath("/portal/site/!admin");
        sakai.toolClick("Job Scheduler");
        menu("Jobs");
        menu("New Job");
        page.locator("[id$=':job_name']").fill(job);
        page.locator("form select").selectOption("Auto Submit Assessments Job");
        page.locator("input[type='submit'][value='Post']").click();
    }

    private void startRun(String job) {
        Locator row = jobRow(job);
        assertThat(row).isVisible();
        row.locator("a").filter(new Locator.FilterOptions().setHasText("Triggers")).click();
        menu("Run Job Now");
        page.locator("input[type='submit'][value='Run Now']").click();
        assertThat(menuLink("Running Jobs")).isVisible();
    }

    private void runAndWait(String job) {
        startRun(job);

        Locator completed = jobRow(job).filter(new Locator.FilterOptions().setHasText("COMPLETE"));
        for (int checks = 0; checks < 30; checks++) {
            openEventLog();
            if (completed.count() > 0) {
                return;
            }
            page.waitForTimeout(2_000);
        }
        fail("The job has not finished");
    }

    /** Opens the Event Log, newest events first, which is not refreshed by itself. */
    private void openEventLog() {
        if (menuLink("Event Log").count() == 0) {
            menu("Jobs");
        }
        menu("Event Log");
        assertThat(page.locator("body")).containsText("Event type");
    }

    private void deleteJob(String job) {
        menu("Jobs");
        jobRow(job).locator("input[type='checkbox']").check();
        menu("Delete");
        page.locator("input[type='submit'][value='OK']").click();
        assertThat(menuLink("New Job")).isVisible();
        assertThat(jobRow(job)).hasCount(0);
    }

    private void menu(String label) {
        menuLink(label).click();
    }

    private Locator menuLink(String label) {
        return page.locator("a").filter(new Locator.FilterOptions()
            .setHasText(Pattern.compile("^\\s*" + label + "\\s*$"))).first();
    }

    private Locator jobRow(String job) {
        return page.locator("table tr").filter(new Locator.FilterOptions().setHasText(job));
    }

    /** A student with a browser session of their own, so that several can be taking the same quiz. */
    protected final class Student implements AutoCloseable {
        final TestUser user;
        final BrowserContext session;
        final Page page;
        final SamigoUi ui;
        final SakaiHelper sakai;

        Student() {
            user = newStudent();
            session = SamigoDatesTestBase.this.context.browser().newContext(new Browser.NewContextOptions()
                .setIgnoreHTTPSErrors(true).setBaseURL(SakaiEnvironment.baseUrl())
                .setLocale("en-US").setTimezoneId("America/New_York"));
            session.setExtraHTTPHeaders(Map.of("Accept-Language", "en-US,en;q=0.9"));
            session.setDefaultTimeout(15_000);
            session.setDefaultNavigationTimeout(15_000);
            page = session.newPage();
            sakai = new SakaiHelper(page, SakaiEnvironment.baseUrl(), session.request());
            ui = new SamigoUi(page, sakai);
        }

        void list() {
            sakai.login(user.username());
            ui.open(siteUrl);
        }

        void resume(String title) {
            list();
            ui.begin(title);
        }

        /** Begins the quiz from the list, answers both questions and saves them. */
        void begin(String title, boolean first, boolean second) {
            list();
            ui.begin(title);
            answerAndSave(first, second);
        }

        void answer(boolean first, boolean second) {
            ui.question(statement(1)).locator("input[type='radio']").nth(first ? 0 : 1).check();
            ui.question(statement(2)).locator("input[type='radio']").nth(second ? 0 : 1).check();
        }

        void answerAndSave(boolean first, boolean second) {
            answer(first, second);
            page.locator("[id='takeAssessmentForm:save']").click();
            page.waitForLoadState();
            assertThat(ui.question(statement(2)).locator("input[type='radio']").nth(second ? 0 : 1)).isChecked();
        }

        /** The recorded score of the student's submissions, the third column of their list. */
        Locator recordedScore(String title) {
            return page.locator("[id='selectIndexForm:reviewTable'] tr").filter(new Locator.FilterOptions().setHasText(title))
                .first().locator("td").nth(2);
        }

        /** Stops the automatic saving of the open attempt, so that it stays on the screen when the time is over. */
        void stopAutosave() {
            page.evaluate("() => { for (let id = setTimeout(() => {}, 0); id > 0; id--) clearTimeout(id); }");
        }

        void clickSubmit() {
            page.locator("[id$=':submitForGrade']").first().click();
        }

        void submit() {
            ui.submitForGrading();
        }

        void sees(String text) {
            assertThat(page.locator("body")).containsText(text);
        }

        @Override
        public void close() {
            session.close();
            user.close();
        }
    }
}
