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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.microsoft.playwright.Download;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.SelectOption;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Regression checks for the scores sent to the Gradebook: recorded submission, grading by hand,
 * anonymous grading, changes to a published assessment and categories. Unless told otherwise each
 * quiz is made of true false questions worth 10 points each, all of them true.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SamigoGradebookTest extends SakaiUiTestBase {

    private static final String COURSE_OWNER = "instructor1";
    private static final String HIGHEST = "1";
    private static final String LAST = "2";
    private static final String AVERAGE = "4";
    private static final String ALL_SUBMISSIONS = "3";
    private static final String MISMATCH_CATEGORY = "Keep highest";

    private record Course(String siteUrl, String samigoUrl, String gradebookUrl) {}

    private Course sharedCourse;
    private Boolean averageAvailable;

    private SamigoUi samigo;
    private TestUser instructor;

    @BeforeEach
    void setUp() {
        samigo = new SamigoUi(page, sakai);
    }

    private void openCourse() {
        if (sharedCourse == null) {
            sharedCourse = newCourse();
        }
        instructor = newInstructor(sharedCourse);
        sakai.login(instructor.username(), sharedCourse.samigoUrl());
    }

    @AfterEach
    void removeInstructor() {
        TestUser account = instructor;
        instructor = null;
        if (account != null) {
            account.close();
        }
    }

    @Test
    void recordedSubmissionCanBeChangedAfterStudentsSubmit() throws IOException {
        String title = quiz("GB-Quiz1", 1);
        samigo.addPart("Part Two");
        trueFalse(2, statement(2), "10");
        samigo.openSettings();
        // Each part on a separate web page.
        samigo.settingsRadio("assessmentFormat", "2");
        unlimitedSubmissions();
        showScoreOnSubmission();
        sendToGradebook();
        publish(title);

        try (Student several = new Student(); Student once = new Student()) {
            several.takeByParts(title, true, true);
            several.list();
            assertThat(several.recordedScore(title)).hasText("20 (Highest)");
            several.takeByParts(title, true, false);
            several.list();
            several.takeByParts(title, false, false);
            several.list();
            assertThat(several.recordedScore(title)).hasText("20 (Highest)");
            several.assertStudentGrade(title, "20");
            once.takeByParts(title, true, false);
            once.assertStudentGrade(title, "10");

            openScores(title);
            assertThat(view().locator("option:checked")).hasText("Highest Submission");
            assertScore(scoreRows(several.user), "20");
            assertScore(scoreRows(once.user), "10");
            view().selectOption(ALL_SUBMISSIONS);
            assertThat(scoreRows(several.user)).hasCount(3);
            for (String score : List.of("20", "10", "0")) {
                assertScore(scoreRows(several.user), score);
            }
            assertThat(scoreRows(once.user)).hasCount(1);
            assertExportedScores(several.user, once.user);
            assertStatistics();
            openGradebook(sharedCourse);
            assertInstructorGrade(title, several.user, "20");
            assertInstructorGrade(title, once.user, "10");

            samigo.openTool(sharedCourse.samigoUrl());
            changeRecordedSubmission(title, LAST);
            openScoresFromList(title);
            assertThat(view().locator("option:checked")).hasText("Last Submission");
            assertThat(scoreRows(several.user)).hasCount(1);
            assertScore(scoreRows(several.user), "0");
            several.list();
            assertThat(several.recordedScore(title)).hasText("0 (Last)");

            if (averageAvailable) {
                samigo.openTool(sharedCourse.samigoUrl());
                changeRecordedSubmission(title, AVERAGE);
                openScoresFromList(title);
                assertThat(view().locator("option:checked")).hasText("Average Submission");
                assertThat(scoreRows(several.user)).hasCount(1);
                assertScore(scoreRows(several.user), "10");
                several.list();
                assertThat(several.recordedScore(title)).hasText("10 (Average)");
            }
        }
    }

    @Test
    void exportedAnswerCountsMatchTotalScores() throws IOException {
        String title = quiz("Export counts", 2);
        samigo.startQuestion(1, "Fill in the Blank");
        samigo.points("10");
        samigo.questionText("Roses are {red} and violets are {blue}.");
        samigo.saveQuestion();
        samigo.openSettings();
        samigo.singlePage();
        publish(title);

        try (Student student = new Student()) {
            student.ui.begin(title);
            student.answer(1, false);
            Locator blanks = student.ui.question("Roses are").locator("input[id$=':fib']");
            blanks.nth(0).fill("red");
            blanks.nth(1).fill("blue");
            student.ui.submitForGrading();

            openScores(title);
            assertThat(scoreRows(student.user)).containsText(Pattern.compile("1\\s*/\\s*1\\s*/\\s*1"));
            page.locator("[id='editTotalResults:exportResponsesMenuLink'] a").click();
            Download download = page.waitForDownload(() -> page.locator("input[id$=':exportButton']").click());
            try (Workbook workbook = WorkbookFactory.create(download.path().toFile())) {
                Sheet responses = workbook.getSheetAt(0);
                Row header = responses.getRow(0);
                Row submission = StreamSupport.stream(responses.spliterator(), false)
                    .skip(1)
                    .filter(row -> student.user.username().equals(row.getCell(2).getStringCellValue()))
                    .findFirst().orElseThrow();
                List<Double> counts = StreamSupport.stream(header.spliterator(), false)
                    .filter(cell -> List.of("Correct Answers", "Incorrect Answers", "Blank Answers").contains(cell.getStringCellValue()))
                    .map(Cell::getColumnIndex)
                    .map(column -> submission.getCell(column).getNumericCellValue())
                    .toList();
                assertEquals(List.of(1.0, 1.0, 1.0), counts);
            }
        }
    }

    @Test
    void gradebookFollowsTheSubmissionThatIsRecorded() {
        String title = quiz("GB-Changed", 2);
        samigo.openSettings();
        samigo.singlePage();
        unlimitedSubmissions();
        showScoreOnSubmission();
        sendToGradebook();
        publish(title);

        try (Student student = new Student()) {
            student.take(title, true, true);
            student.list();
            student.take(title, true, false);
            student.assertStudentGrade(title, "20");

            changeRecordedSubmission(title, LAST);
            openGradebook(sharedCourse);
            assertInstructorGrade(title, student.user, "10");
            student.list();
            assertThat(student.recordedScore(title)).hasText("10 (Last)");
            student.assertStudentGrade(title, "10");

            if (averageAvailable) {
                samigo.openTool(sharedCourse.samigoUrl());
                changeRecordedSubmission(title, AVERAGE);
                openGradebook(sharedCourse);
                assertInstructorGrade(title, student.user, "15");
                student.list();
                assertThat(student.recordedScore(title)).hasText("15 (Average)");
                student.assertStudentGrade(title, "15");
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
        HIGHEST + ", Highest, highest score, 20",
        AVERAGE + ", Average, average score, 15",
        LAST + ", Last, latest score, 10"
    })
    void gradebookKeepsTheScoreOfStudentsWhoSubmittedAndAddsLateOnes(String scoring, String label, String told, String score) {
        requireScoringIfKnown(scoring);
        String title = quiz("Quiz " + label, 2);
        samigo.openSettings();
        samigo.singlePage();
        unlimitedSubmissions();
        recordedSubmission(scoring);
        samigo.settingsDate("endDate", LocalDateTime.now().plusDays(1));
        samigo.settingsRadio("lateHandling", "1");
        samigo.settingsDate("retractDate", LocalDateTime.now().plusDays(2));
        showScoreOnSubmission();
        sendToGradebook();
        publish(title);

        try (Student prompt = new Student(); Student late = new Student()) {
            prompt.ui.takeLink(title).click();
            assertThat(prompt.page.locator("body")).containsText("You can submit this assessment an unlimited number of times.");
            assertThat(prompt.page.locator("body")).containsText("your " + told + " will be recorded.",
                new LocatorAssertions.ContainsTextOptions().setIgnoreCase(true));
            prompt.ui.beginOpenAssessment();
            prompt.submit(true, true);
            prompt.list();
            prompt.take(title, true, false);

            samigo.openPublishedSettings(title);
            samigo.settingsDate("startDate", LocalDateTime.now().minusDays(3));
            samigo.settingsDate("endDate", LocalDateTime.now().minusDays(1));
            samigo.savePublishedSettings();

            prompt.list();
            assertThat(prompt.ui.takeLink(title)).hasCount(0);
            assertThat(prompt.recordedScore(title)).hasText(score + " (" + label + ")");
            prompt.assertStudentGrade(title, score);
            late.list();
            assertThat(late.page.locator("[id='selectIndexForm:selectTable'] tr").filter(new Locator.FilterOptions().setHasText(title)))
                .containsText("(late)");
            late.take(title, false, true);
            late.list();
            assertThat(late.ui.takeLink(title)).hasCount(0);
            late.assertStudentGrade(title, "10");

            openScores(title);
            assertThat(view().locator("option:checked")).hasText(label + " Submission");
            assertScore(scoreRows(prompt.user), score);
            assertScore(scoreRows(late.user), "10");
            openGradebook(sharedCourse);
            assertInstructorGrade(title, prompt.user, score);
            assertInstructorGrade(title, late.user, "10");
        }
    }

    @Test
    void gradingByHandUpdatesTheGradebook() {
        String title = quiz("GB-Manual", 1);
        samigo.startQuestion(1, "Short Answer/Essay");
        samigo.points("10");
        samigo.questionText("Explain your answer.");
        samigo.saveQuestion();
        samigo.openSettings();
        samigo.singlePage();
        showScoreOnSubmission();
        sendToGradebook();
        publish(title);

        try (Student student = new Student()) {
            student.ui.begin(title);
            student.answer(1, true);
            student.ui.question("Explain your answer.").locator("textarea.simple_text_area").fill("Because it says so.");
            student.ui.submitForGrading();
            student.assertStudentGrade(title, "10");

            openScores(title);
            scoreRows(student.user).locator("a[title='View Student Answer']").click();
            Locator scores = page.locator("input[id$=':adjustedScore']");
            assertThat(scores).hasCount(2);
            assertThat(page.locator("body")).containsText("Because it says so.");
            scores.nth(1).fill("6.5");
            page.locator("#editStudentResults input[type='submit'][value^='Update']").first().click();
            assertThat(scores.nth(1)).hasValue("6.5");

            openScores(title);
            assertScore(scoreRows(student.user), "16.5");
            openGradebook(sharedCourse);
            assertInstructorGrade(title, student.user, "16.5");
            student.list();
            assertThat(student.recordedScore(title)).hasText("16.5 (Highest)");
            student.assertStudentGrade(title, "16.5");
        }
    }

    @Test
    void anonymousGradingHidesTheStudentsButSendsTheirAverage() {
        requireScoringIfKnown(AVERAGE);
        String title = quiz("GB-Quiz2", 2);
        samigo.openSettings();
        samigo.singlePage();
        unlimitedSubmissions();
        recordedSubmission(AVERAGE);
        page.locator("[id='assessmentSettingsAction:anonymousGrading']").check();
        showScoreOnSubmission();
        sendToGradebook();
        publish(title);

        try (Student first = new Student(); Student second = new Student()) {
            first.take(title, true, true);
            first.list();
            first.take(title, false, false);
            second.take(title, true, true);
            second.assertStudentGrade(title, "20");

            openScores(title);
            Locator rows = page.locator("[id='editTotalResults:totalScoreTable'] > tbody > tr");
            assertScore(rows, "10");
            assertScore(rows, "20");
            assertNoStudentIsNamed(first.user, second.user);
            view().selectOption(ALL_SUBMISSIONS);
            // Only a single submission can be opened, not an average.
            Locator submissions = page.locator("[id='editTotalResults:totalScoreTable'] a[title='View Student Answer']");
            assertThat(submissions).hasCount(3);
            assertNoStudentIsNamed(first.user, second.user);
            submissions.first().click();
            assertThat(page.locator("input[id$=':adjustedScore']")).hasCount(2);
            assertThat(page.locator("body")).containsText(statement(1));
            assertNoStudentIsNamed(first.user, second.user);

            openGradebook(sharedCourse);
            assertInstructorGrade(title, first.user, "10");
            assertInstructorGrade(title, second.user, "20");
        }
    }

    @Test
    void changesToAPublishedQuizReachTheGradebook() {
        openCourse();
        String title = "Quiz-A " + sakai.randomId();
        samigo.createAssessment(title);
        trueFalse(1, statement(1), "50");
        samigo.openSettings();
        showScoreOnSubmission();
        sendToGradebook();
        publish(title);
        openGradebook(sharedCourse);
        assertGradebookPoints(title, "50");

        Locator column = gradebookColumn(title);
        column.locator(".dropdown-toggle").click();
        column.locator(".edit-assignment-details").click();
        Locator itemDialog = page.locator(".gb-modal-dialog:visible");
        assertThat(itemDialog.locator("button.gb-create-or-save")).isVisible();
        assertThat(itemDialog.locator("sakai-rubric-association")).hasCount(0);

        samigo.openTool(sharedCourse.samigoUrl());
        samigo.assessmentAction(title, "Edit");
        assertThat(page.locator("body")).containsText("This assessment has already been published.");
        samigo.clickSubmit("Edit");
        page.locator("[id='assessmentForm:parts:0:parts:0:modify']").click();
        samigo.points("60");
        samigo.saveQuestion();
        assertThat(samigo.questionSummary()).containsText("60 total points");
        page.locator("input[type='submit'][value*='epublish'], a:has-text('Republish')").first().click();
        page.locator("#publishAssessmentForm input[type='submit'][value*='epublish'], [id='publishAssessmentForm:publish']").first().click();
        assertThat(page.locator("[id='authorIndexForm:coreAssessments']")).containsText(title);
        openGradebook(sharedCourse);
        assertGradebookPoints(title, "60");

        String renamed = "Quiz-Mod " + sakai.randomId();
        samigo.openTool(sharedCourse.samigoUrl());
        samigo.openPublishedSettings(title);
        page.locator("[id='assessmentSettingsAction:assessment_title']").fill(renamed);
        samigo.savePublishedSettings();
        assertThat(page.locator("[id='authorIndexForm:coreAssessments']")).containsText(renamed);
        openGradebook(sharedCourse);
        assertGradebookPoints(renamed, "60");
        assertThat(gradebookTitle(title)).hasCount(0);
    }

    @Test
    void quizWithTheSamePointsIsAddedToAKeepHighestCategory() {
        Course course = newCourse();
        try (TestUser staff = newInstructor(course)) {
            sakai.login(staff.username(), course.gradebookUrl());
            addCategory(course);
            String title = publishedQuiz(course, "3");
            samigo.openPublishedSettings(title);
            chooseCategory();
            samigo.savePublishedSettings();
            openGradebook(course);
            assertGradebookPoints(title, "3");
            assertThat(gradebookTitle(title)).hasCount(1);
        }
    }

    @Test
    void quizWithOtherPointsIsNotAddedToAKeepHighestCategory() {
        Course course = newCourse();
        try (TestUser staff = newInstructor(course)) {
            sakai.login(staff.username(), course.gradebookUrl());
            addCategory(course);
            String title = sendToCategoryWithOtherPoints(course);
            openGradebook(course);
            assertThat(gradebookTitle("Item1")).hasCount(1);
            assertThat(gradebookTitle(title)).hasCount(0);
        }
    }

    @Test
    @Disabled("Settings are saved without a message although the quiz is not added to the category")
    void quizWithOtherPointsIsRejectedNamingThePoints() {
        Course course = newCourse();
        try (TestUser staff = newInstructor(course)) {
            sakai.login(staff.username(), course.gradebookUrl());
            addCategory(course);
            String title = sendToCategoryWithOtherPoints(course);
            assertThat(page.locator("h1").filter(new Locator.FilterOptions().setHasText("Settings - " + title))).isVisible();
            assertThat(page.locator(".portletBody table.sak-banner-error, .portletBody table.sak-banner-warn").first())
                .containsText(Pattern.compile("points", Pattern.CASE_INSENSITIVE));
        }
    }

    // ---- Authoring ---------------------------------------------------------------------------

    private Course newCourse() {
        String siteUrl = sakai.createEmptyCourse(COURSE_OWNER, "sakai.samigo", "sakai.gradebookng");
        // Gradebook needs a student to display the grid even in the category-only tests.
        sakai.addMemberToSite(siteUrl, "student0011", "Student");
        sakai.login(COURSE_OWNER, siteUrl);
        String samigoUrl = samigo.toolUrlFromSidebar();
        Locator gradebook = page.locator("li.site-list-item.is-current-site a.btn-nav")
            .filter(new Locator.FilterOptions().setHasText("Gradebook")).first();
        assertThat(gradebook).hasAttribute("href", Pattern.compile("\\S"));
        String gradebookUrl = gradebook.getAttribute("href").replace("/tool/", "/tool-reset/");
        return new Course(siteUrl, samigoUrl, gradebookUrl);
    }

    private TestUser newInstructor(Course course) {
        return samigo.newMember(course.siteUrl(), "samigo-gradebook", "Instructor");
    }

    private static String statement(int number) {
        return "Statement " + number + " is true.";
    }

    private void trueFalse(int part, String text, String points) {
        samigo.startQuestion(part, "True False");
        samigo.points(points);
        samigo.questionText(text);
        page.locator("[id='itemForm:TF:0']").check();
        samigo.saveQuestion();
    }

    /** Creates a draft with {@code count} true false questions; returns its title. */
    private String quiz(String name, int count) {
        openCourse();
        String title = name + " " + sakai.randomId();
        samigo.importAssessment(SamigoQuiz.statements(title, count));
        samigo.editDraft(title);
        return title;
    }

    /** Publishes a quiz of one question that is not sent to the Gradebook; returns its title. */
    private String publishedQuiz(Course course, String points) {
        String title = "Quiz-B " + sakai.randomId();
        samigo.openTool(course.samigoUrl());
        samigo.createAssessment(title);
        trueFalse(1, statement(1), points);
        samigo.openSettings();
        publish(title);
        return title;
    }

    /**
     * Saves the settings of a quiz worth 10 points with a category whose items are worth 3; returns its title.
     * They are saved once before, because the first save of a published quiz also counts as a change of its dates.
     */
    private String sendToCategoryWithOtherPoints(Course course) {
        String title = publishedQuiz(course, "10");
        samigo.openPublishedSettings(title);
        samigo.savePublishedSettings();
        samigo.openPublishedSettings(title);
        chooseCategory();
        Locator saveButton = page.locator("input[type='submit'][value='Save']").first();
        page.waitForNavigation(saveButton::click);
        assertThat(page.locator("h1").first()).isAttached();
        return title;
    }

    private void unlimitedSubmissions() {
        samigo.settingsRadio("unlimitedSubmissions", "1");
        if (averageAvailable == null) {
            // Only probe once the scoring controls have loaded. The server setting is common to all quizzes.
            assertThat(scoringOption(HIGHEST)).isAttached();
            averageAvailable = scoringOption(AVERAGE).count() > 0;
        }
    }

    private Locator scoringOption(String scoring) {
        return page.locator("input[name^='assessmentSettingsAction:scoringType'][value='" + scoring + "']");
    }

    /** Only tests dedicated to Average should be skipped when the server disables it. */
    private void requireScoringIfKnown(String scoring) {
        if (AVERAGE.equals(scoring)) {
            assumeTrue(!Boolean.FALSE.equals(averageAvailable), "Average scoring is disabled (samigo.canRecordAverage)");
        }
    }

    private void recordedSubmission(String scoring) {
        requireScoringIfKnown(scoring);
        scoringOption(scoring).check();
    }

    /** Students only see their recorded score when the feedback includes it. */
    private void showScoreOnSubmission() {
        samigo.settingsRadio("feedbackDelivery", "4");
        samigo.settingsRadio("feedbackComponentOption", "1");
    }

    private void sendToGradebook() {
        samigo.settingsRadio("toDefaultGradebook", "1");
    }

    private void chooseCategory() {
        Locator category = page.locator("[id='assessmentSettingsAction:selectCategory']");
        assertThat(category).isHidden();
        sendToGradebook();
        assertThat(category).isVisible();
        assertThat(category.locator("option:checked")).hasText("Uncategorized");
        category.selectOption(new SelectOption().setLabel(MISMATCH_CATEGORY));
    }

    private void publish(String title) {
        samigo.saveSettingsAndPublish();
        samigo.confirmPublish(title);
    }

    private void changeRecordedSubmission(String title, String scoring) {
        samigo.openPublishedSettings(title);
        scoringOption(scoring).check();
        samigo.savePublishedSettings();
    }

    // ---- Scores --------------------------------------------------------------------------------

    private void openScores(String title) {
        samigo.openTool(sharedCourse.samigoUrl());
        openScoresFromList(title);
    }

    private void openScoresFromList(String title) {
        samigo.assessmentRow(title).locator("a[id$=':authorIndexToScore1']").click();
        assertThat(page.locator("[id='editTotalResults:totalScoreTable']")).isVisible();
    }

    /** Which submissions are listed on Total Scores. */
    private Locator view() {
        return page.locator("select[id^='editTotalResults:allSubmissions']").first();
    }

    private Locator scoreRows(TestUser student) {
        return page.locator("[id='editTotalResults:totalScoreTable'] > tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(student.username()));
    }

    /** Some cell of the rows holds exactly that score. */
    /** One of the rows has that score in the Final Score column, whose header sorts by it. */
    private void assertScore(Locator rows, String score) {
        Locator headers = page.locator("[id='editTotalResults:totalScoreTable'] > thead > tr > th");
        int column = ((Number) headers.evaluateAll("cells => cells.findIndex(cell => cell.querySelector(\"a[id$=':finalScore']\"))")).intValue();
        assertTrue(column >= 0, "Total Scores has a Final Score column");
        assertThat(rows.locator(":scope > td:nth-child(" + (column + 1) + ")").filter(new Locator.FilterOptions()
            .setHasText(Pattern.compile("^\\s*" + score.replace(".", "\\.") + "(\\.0+)?\\s*$"))).first()).isVisible();
    }

    private void assertNoStudentIsNamed(TestUser... students) {
        for (TestUser student : students) {
            assertThat(page.locator(".portletBody")).not().containsText(student.username());
        }
        assertThat(page.locator(".portletBody")).not().containsText("Test, E2E");
        assertThat(page.locator(".portletBody")).not().containsText("E2E Test");
    }

    /** The spreadsheet exported from Total Scores names the students. */
    private void assertExportedScores(TestUser... students) throws IOException {
        Download download = page.waitForDownload(() ->
            page.locator("[id='editTotalResults:export-total-scores'] input[type='submit']").click());
        StringBuilder content = new StringBuilder();
        try (ZipFile workbook = new ZipFile(download.path().toFile())) {
            for (ZipEntry entry : Collections.list(workbook.entries())) {
                if (entry.getName().endsWith(".xml")) {
                    try (InputStream in = workbook.getInputStream(entry)) {
                        content.append(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
        }
        for (TestUser student : students) {
            assertTrue(content.indexOf(student.username()) >= 0, "The export lists " + student.username());
        }
    }

    private void assertStatistics() {
        page.locator("[id$=':histogramScoresMenuLink'] a").click();
        assertThat(page.locator("#histogram")).containsText("Total Score Possible");
        assertThat(page.locator("#histogram")).containsText(statement(1));
        page.locator("[id$=':detailedStatisticsMenuLink'] a").click();
        assertThat(page.locator("#histogram h1")).containsText("Item Analysis");
        assertThat(page.locator("#histogram table tbody tr")).hasCount(2);
    }

    // ---- Gradebook -----------------------------------------------------------------------------

    private void openGradebook(Course course) {
        page.navigate(course.gradebookUrl());
        assertThat(page.locator("#gradeTable")).isVisible();
    }

    private Locator gradebookTitle(String title) {
        return page.locator("#gradeTable a.gb-title").filter(new Locator.FilterOptions().setHasText(title));
    }

    /**
     * The header of the item in the Gradebook grid. The grid only renders the columns in sight, so it is scrolled
     * sideways until the column shows up.
     */
    private Locator gradebookColumn(String title) {
        Locator column = page.locator(".tabulator-col[data-assignment-id]").filter(new Locator.FilterOptions().setHasText(title));
        Locator grid = page.locator("#gradeTable .tabulator-tableholder");
        assertThat(grid).isVisible();
        grid.evaluate("grid => grid.scrollLeft = 0");
        for (int step = 0; step < 30 && column.count() == 0; step++) {
            boolean moved = (Boolean) grid.evaluate("grid => { const before = grid.scrollLeft; grid.scrollLeft += grid.clientWidth / 2; return grid.scrollLeft > before; }");
            if (!moved) {
                break;
            }
            page.waitForTimeout(300);
        }
        return column;
    }

    private void assertGradebookPoints(String title, String points) {
        Locator column = gradebookColumn(title);
        assertThat(column.locator(".gb-total-points")).hasText(Pattern.compile("\\s*" + points + "(?:\\.0+)?\\s*"));
    }

    /** The grade the instructor sees in the Gradebook. */
    private void assertInstructorGrade(String title, TestUser student, String score) {
        GradebookUi gradebook = new GradebookUi(page, sakai);
        gradebook.filterStudents(student.username());
        assertThat(gradebook.studentRows()).containsText(new String[] {student.username()});
        Locator column = gradebookColumn(title);
        assertThat(column).hasCount(1);
        String assignmentId = column.getAttribute("data-assignment-id");
        assertNotNull(assignmentId);
        Locator cell = page.locator(".tabulator-cell[data-assignment-id='" + assignmentId + "']");
        assertThat(cell).hasCount(1);
        assertThat(cell.locator(".gb-value")).hasText(score);
    }

    /** Adds a keep highest category with one item worth 3 points to the Gradebook. */
    private void addCategory(Course course) {
        assertThat(page.locator("#gradeTable")).isVisible();
        page.locator(".navIntraTool a").filter(new Locator.FilterOptions().setHasText("Settings")).first().click();
        Locator accordion = page.locator(".accordion button").filter(new Locator.FilterOptions().setHasText("Categories")).first();
        if (!"true".equals(accordion.getAttribute("aria-expanded"))) {
            ElementHandle panel = page.locator("#settingsCategories").elementHandle();
            accordion.click();
            page.waitForFunction("panel => !panel.isConnected", panel);
            panel.dispose();
        }
        page.getByLabel("Categories only", new Page.GetByLabelOptions().setExact(true)).check();
        ElementHandle row = page.locator(".gb-category-row").first().elementHandle();
        page.locator("#settingsCategories .gb-inline-checkbox input[name$='keepHighest']").check();
        page.waitForFunction("row => !row.isConnected", row);
        row.dispose();
        Locator category = page.locator(".gb-category-row").first();
        category.locator("input[name$='name']").fill(MISMATCH_CATEGORY);
        category.locator(".gb-category-keephighest input").fill("1");
        page.locator(".act button.active").first().click();
        assertThat(page.getByText("The settings were successfully updated", new Page.GetByTextOptions().setExact(true))).isVisible();

        openGradebook(course);
        page.locator("button.gb-add-gradebook-item-button").click();
        Locator dialog = page.locator(".gb-modal-dialog:visible");
        dialog.locator("input[name$='title']").fill("Item1");
        dialog.locator("input[name$='points']").fill("3");
        dialog.locator("select[name$='category']").selectOption(new SelectOption().setLabel(MISMATCH_CATEGORY));
        dialog.locator("button.gb-create-or-save").click();
        assertThat(gradebookTitle("Item1")).hasCount(1);
    }

    // ---- Student -----------------------------------------------------------------------------

    private final class Student extends SamigoStudent {
        Student() {
            super(samigo.newMember(sharedCourse.siteUrl(), "samigo-gradebook", "Student"),
                SamigoGradebookTest.this::newBrowserContext, sharedCourse.samigoUrl(), true);
        }

        private void answer(int number, boolean value) {
            ui.question(statement(number)).locator("input[type='radio']").nth(value ? 0 : 1).check();
        }

        private void next(int number) {
            page.locator("[id='takeAssessmentForm:next']").click();
            assertThat(ui.question(statement(number))).isVisible();
        }

        /** Takes a quiz of one page from the list. */
        private void take(String title, boolean first, boolean second) {
            ui.begin(title);
            submit(first, second);
        }

        private void submit(boolean first, boolean second) {
            answer(1, first);
            answer(2, second);
            ui.submitForGrading();
        }

        /** As {@link #take(String, boolean, boolean)}, with each question in a part of its own. */
        private void takeByParts(String title, boolean first, boolean second) {
            ui.begin(title);
            assertThat(page.locator(".samigo-question-callout")).hasCount(1);
            answer(1, first);
            next(2);
            assertThat(page.locator(".samigo-question-callout")).hasCount(1);
            answer(2, second);
            ui.submitForGrading();
        }

        /** The grade the student logged in sees in the Gradebook. */
        private void assertStudentGrade(String title, String score) {
            page.navigate(sharedCourse.gradebookUrl());
            Locator row = page.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title));
            assertThat(row.locator(".gb-summary-grade-score-raw")).hasText(score);
        }
    }
}
