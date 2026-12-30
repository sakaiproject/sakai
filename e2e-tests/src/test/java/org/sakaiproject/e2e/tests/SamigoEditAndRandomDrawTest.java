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
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;
import com.microsoft.playwright.Page;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** Regression checks for editing the questions of an assessment and for random draw parts. */
class SamigoEditAndRandomDrawTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final Path PARTS_QUIZ = Path.of("src", "test", "resources", "fixtures", "samigo-parts-quiz.zip");
    /** The pool created by importing {@link #PARTS_QUIZ}: 54 questions of every type. */
    private static final String PARTS_POOL = "Parts Quiz";

    private static SamigoUi.Course course;

    private SamigoUi samigo;

    @BeforeEach
    void openCourse() {
        samigo = new SamigoUi(page, sakai);
        if (course == null) {
            course = samigo.createCourse(INSTRUCTOR);
        }
    }

    // ---- Edit questions ----------------------------------------------------------------------

    @Test
    void pointsAndOrderUpdatedOnTheQuestionsPageReachTheStudent() {
        String title = "Edit1 " + sakai.randomId();
        sakai.login(INSTRUCTOR, course.toolUrl());
        samigo.createAssessment(title);
        trueFalse(1, "First statement", "1");
        trueFalse(1, "Second statement", "2");
        trueFalse(1, "Third statement", "3");
        assertThat(samigo.questionSummary()).containsText("3 Existing Questions - 6 total points");

        page.locator("[id='assessmentForm:parts:0:parts:0:answerptr']").fill("4");
        page.locator("[id='assessmentForm:parts:0:parts:1:answerptr']").fill("5");
        page.locator("[id='assessmentForm:parts:0:parts:2:answerptr']").fill("6");
        page.locator("[id='assessmentForm:pointsUpdate']").click();
        assertThat(samigo.questionSummary()).containsText("3 Existing Questions - 15 total points");

        page.locator("[id='assessmentForm:parts:0:parts:2:number']").selectOption("1");
        page.locator("[id='assessmentForm:orderUpdate']").click();
        assertThat(samigo.questions().first()).containsText("Third statement");
        assertThat(page.locator("[id='assessmentForm:parts:0:parts:0:answerptr']")).hasValue("6.0");

        publish(title, true);
        try (TestUser student = samigo.newMember(course.siteUrl(), "samigo-edit", "Student")) {
            sakai.login(student.username(), course.toolUrl());
            samigo.begin(title);
            assertEquals(List.of("Third statement", "First statement", "Second statement"), questionTexts());
            assertEquals(List.of("6 Points", "4 Points", "5 Points"), pointLabels());
        }
    }

    @Test
    void editedQuestionKeepsItsNewPointsAndType() {
        String title = "Edit2 " + sakai.randomId();
        sakai.login(INSTRUCTOR, course.toolUrl());
        samigo.createAssessment(title);
        trueFalse(1, "Will become a multiple choice question", "1");

        page.locator("[id='assessmentForm:parts:0:parts:0:modify']").click();
        page.waitForNavigation(() -> page.locator("[id='itemFormHeading:changeQType2']")
            .selectOption(new SelectOption().setLabel("Multiple Choice")));
        samigo.points("7");
        samigo.multipleChoice("Single Correct", "Which planet is the largest?", List.of("Jupiter", "Mars", "Venus"), List.of(0));
        samigo.saveQuestion();

        // The question header names the multiple choice subtype.
        assertThat(page.locator("[id='assessmentForm:parts:0:parts:0:number']").locator("xpath=ancestor::td[1]"))
            .containsText("Single Correct");
        assertThat(samigo.questions().first()).containsText("Which planet is the largest?");
        assertThat(page.locator("[id='assessmentForm:parts:0:parts:0:answerptr']")).hasValue("7.0");
        assertThat(samigo.questionSummary()).containsText("1 Existing Question - 7 total points");

        publish(title, true);
        try (TestUser student = samigo.newMember(course.siteUrl(), "samigo-edit", "Student")) {
            sakai.login(student.username(), course.toolUrl());
            samigo.begin(title);
            assertEquals(List.of("7 Points"), pointLabels());
            Locator delivered = page.locator(".samigo-question-callout").first();
            assertThat(delivered).containsText("Which planet is the largest?");
            assertThat(delivered.locator("input[type='radio']")).hasCount(3);
        }
    }

    @Test
    void submittedAssessmentWarnsBeforeEditingAndKeepsTheQuestionType() {
        String title = "Edit3 " + sakai.randomId();
        sakai.login(INSTRUCTOR, course.toolUrl());
        samigo.createAssessment(title);
        trueFalse(1, "A statement students answer before the edit", "1");
        publish(title, true);
        try (TestUser student = samigo.newMember(course.siteUrl(), "samigo-edit", "Student")) {
            sakai.login(student.username(), course.toolUrl());
            samigo.begin(title);
            submit();

            sakai.login(INSTRUCTOR, course.toolUrl());
            samigo.assessmentAction(title, "Edit");
            assertThat(page.locator("body")).containsText("This assessment has already been published.");
            samigo.clickSubmit("Edit");
            assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();

            page.locator("[id='assessmentForm:parts:0:parts:0:modify']").click();
            assertThat(page.locator("[id='itemForm:answerptr']")).isVisible();
            assertThat(page.locator("[id='itemFormHeading:changeQType2']")).hasCount(0);
        }
    }

    @Test
    void removingQuestionsAndPartsUpdatesTheTotals() {
        String title = "Edit4 " + sakai.randomId();
        sakai.login(INSTRUCTOR, course.toolUrl());
        samigo.createAssessment(title);
        trueFalse(1, "Statement one", "1");
        trueFalse(1, "Statement two", "2");
        samigo.addPart("Second part");
        trueFalse(2, "Statement three", "3");
        trueFalse(2, "Statement four", "4");
        samigo.addPart("Third part");
        trueFalse(3, "Statement five", "5");
        assertThat(samigo.questionSummary()).containsText("5 Existing Questions - 15 total points");

        page.locator("[id='assessmentForm:parts:0:parts:0:deleteitem']").click();
        assertThat(page.locator("body")).containsText("Are you sure you would like to remove this question?");
        samigo.clickSubmit("Remove");
        assertThat(samigo.questionSummary()).containsText("4 Existing Questions - 14 total points");
        assertThat(page.locator("[id='assessmentForm:parts']")).not().containsText("Statement one");

        removePart("Second part", false);
        assertThat(samigo.questionSummary()).containsText("4 Existing Questions - 14 total points");
        assertThat(page.locator("[id='assessmentForm:parts']")).not().containsText("Second part");
        assertThat(page.locator("[id='assessmentForm:parts:0:parts']")).containsText("Statement three");

        removePart("Third part", true);
        assertThat(samigo.questionSummary()).containsText("3 Existing Questions - 9 total points");
        assertThat(page.locator("[id='assessmentForm:parts']")).not().containsText("Statement five");

        page.locator("[id='assessmentForm:parts:0:parts:0:modify']").click();
        samigo.questionText("A change that is cancelled");
        samigo.clickSubmit("Cancel");
        assertThat(samigo.questions().first()).containsText("Statement two");
        assertThat(page.locator("[id='assessmentForm:parts']")).not().containsText("A change that is cancelled");
    }

    // ---- Random draw -------------------------------------------------------------------------

    @Test
    void randomDrawPartDrawsNewQuestionsForEachSubmission() {
        try (TestUser author = samigo.newMember(course.siteUrl(), "samigo-draw", "Instructor")) {
            String title = randomDrawQuiz(author, "Random Draw 1", 0);
            try (TestUser first = samigo.newMember(course.siteUrl(), "samigo-draw", "Student");
                 TestUser second = samigo.newMember(course.siteUrl(), "samigo-draw", "Student")) {
                sakai.login(first.username(), course.toolUrl());
                List<String> attempt1 = drawnQuestions(title);
                samigo.openTool(course.toolUrl());
                List<String> attempt2 = drawnQuestions(title);
                assertNotEquals(attempt1, attempt2);

                sakai.login(second.username(), course.toolUrl());
                assertNotEquals(attempt1, drawnQuestions(title));
            }
        }
    }

    @Test
    void randomDrawOnceKeepsTheSameQuestionsForEverySubmission() {
        try (TestUser author = samigo.newMember(course.siteUrl(), "samigo-draw", "Instructor")) {
            String title = randomDrawQuiz(author, "Random Draw 2", 1);
            try (TestUser first = samigo.newMember(course.siteUrl(), "samigo-draw", "Student");
                 TestUser second = samigo.newMember(course.siteUrl(), "samigo-draw", "Student")) {
                sakai.login(first.username(), course.toolUrl());
                List<String> attempt1 = drawnQuestions(title);
                samigo.openTool(course.toolUrl());
                assertEquals(attempt1, drawnQuestions(title));

                sakai.login(second.username(), course.toolUrl());
                assertNotEquals(attempt1, drawnQuestions(title));
            }
        }
    }

    @Test
    void randomDrawDeductsPointsForWrongTrueFalseAnswers() {
        try (TestUser author = samigo.newMember(course.siteUrl(), "samigo-draw", "Instructor");
             TestUser student = samigo.newMember(course.siteUrl(), "samigo-draw", "Student")) {
            sakai.login(author.username(), course.toolUrl());
            String pool = "True False Pool " + sakai.randomId();
            samigo.openPoolsFromLandingPage();
            samigo.addPool(pool);
            samigo.openPool(pool);
            for (String statement : List.of("The sun is a star.", "Water is wet.", "Two is even.", "Ice is cold.")) {
                page.locator("[id='editform:addQlink']").click();
                page.locator("#selectQuestionType select").selectOption(new SelectOption().setLabel("True False"));
                samigo.clickSubmit("Save");
                samigo.questionText(statement);
                page.locator("[id='itemForm:TF:0']").check();
                samigo.clickSubmit("Save");
            }
            assertThat(samigo.poolQuestions()).hasCount(4);

            String title = "Random Draw 3 " + sakai.randomId();
            samigo.openTool(course.toolUrl());
            samigo.createAssessment(title);
            randomDrawPart(pool, 3, 0, "5", "1");
            assertThat(samigo.questionSummary()).containsText("15 total points");
            samigo.openSettings();
            samigo.singlePage();
            samigo.settingsRadio("feedbackDelivery", "4");
            samigo.settingsRadio("feedbackComponentOption", "2");
            page.locator("[id='assessmentSettingsAction:feedbackCheckbox8']").check();
            samigo.saveSettingsAndPublish();
            samigo.confirmPublish(title);

            sakai.login(student.username(), course.toolUrl());
            samigo.begin(title);
            assertEquals(List.of("5 Points", "5 Points", "5 Points"), pointLabels().stream()
                .map(label -> label.replaceAll("\\..*", "")).toList());
            List<String> drawn = questionTexts();
            Locator questions = page.locator(".samigo-question-callout");
            for (int i = 0; i < 3; i++) {
                questions.nth(i).locator("input[type='radio']").nth(1).check();
            }
            submit();

            // Statistics must show only the three questions the student received.
            samigo.openTool(course.toolUrl());
            page.locator("[id$=':histogram']").click();
            Locator reported = page.locator("#histogram .question-text");
            assertThat(reported).hasCount(3);
            assertEquals(drawn.stream().sorted().toList(), reported.allInnerTexts().stream().map(String::strip).sorted().toList());

            sakai.login(author.username(), course.toolUrl());
            page.locator("[id='authorIndexForm:coreAssessments'] tbody > tr")
                .filter(new Locator.FilterOptions().setHasText(title)).locator("a[id$=':authorIndexToScore1']").click();
            Locator row = page.locator("tr").filter(new Locator.FilterOptions().setHasText(student.username())).first();
            row.locator("a").filter(new Locator.FilterOptions().setHasText("Test, E2E")).first().click();
            Locator scores = page.locator("input[id$=':adjustedScore']");
            assertThat(scores).hasCount(3);
            for (int i = 0; i < 3; i++) {
                assertThat(scores.nth(i)).hasValue("-1.0");
            }
            // Questions keep their negative scores, but the final score of an assessment never drops below 0.
            assertThat(page.locator("body")).containsText("3/3 Answered Question, -3.0 / 15.0 Points");
        }
    }

    // ---- Helpers -----------------------------------------------------------------------------

    private void trueFalse(int part, String text, String points) {
        samigo.startQuestion(part, "True False");
        samigo.points(points);
        samigo.questionText(text);
        page.locator("[id='itemForm:TF:0']").check();
        samigo.saveQuestion();
    }

    /** Opens the Remove Part page of {@code part} and removes it with its questions or moves them to the first part. */
    private void removePart(String part, boolean withQuestions) {
        Locator section = page.locator("[id='assessmentForm:parts'] > tbody > tr, [id='assessmentForm:parts'] > div")
            .filter(new Locator.FilterOptions().setHas(page.locator("[id$=':editPart']")))
            .filter(new Locator.FilterOptions().setHasText(part));
        section.locator("a[title='Remove Part']").first().click();
        page.locator("input[type='radio'][value='" + (withQuestions ? "1" : "0") + "']").check();
        if (!withQuestions) {
            page.locator("select[id$=':sectionId']").selectOption(new SelectOption().setLabel("Default"));
        }
        samigo.clickSubmit("Remove");
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    /** Turns the first, empty part into a random draw from {@code pool}. */
    private void randomDrawPart(String pool, int questions, int randomization, String points, String deduct) {
        page.locator("[id='assessmentForm:parts:0:editPart']").click();
        page.waitForNavigation(() -> page.locator("[id='modifyPartForm:typeTable:1']").check());
        page.locator("[id='modifyPartForm:numSelected']").fill(Integer.toString(questions));
        Locator pools = page.locator("[id='modifyPartForm:assignToPool']");
        String value = pools.locator("option").filter(new Locator.FilterOptions().setHasText(pool + " (")).first().getAttribute("value");
        pools.selectOption(value);
        page.locator("[id='modifyPartForm:randomizationType:" + randomization + "']").check();
        page.locator("[id='modifyPartForm:numPointsRandom']").fill(points);
        page.locator("[id='modifyPartForm:numDiscountRandom']").fill(deduct);
        samigo.clickSubmit("Save");
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    /** Imports the Parts Quiz pool for {@code author} and builds a quiz drawing 4 of its questions. */
    private String randomDrawQuiz(TestUser author, String name, int randomization) {
        sakai.login(author.username(), course.toolUrl());
        samigo.openPoolsFromLandingPage();
        samigo.importPool(PARTS_QUIZ);
        String title = name + " " + sakai.randomId();
        samigo.openTool(course.toolUrl());
        samigo.createAssessment(title);
        randomDrawPart(PARTS_POOL, 4, randomization, "5", "0");
        assertThat(samigo.questionSummary()).containsText("20 total points");
        publish(title, true);
        return title;
    }

    /** Sets the layout and unlimited submissions, then publishes from Settings. */
    private void publish(String title, boolean onePage) {
        samigo.openSettings();
        page.locator("input[name='assessmentSettingsAction:unlimitedSubmissions'][value='1']").check();
        if (onePage) {
            page.locator("input[name='assessmentSettingsAction:assessmentFormat'][value='3']").check();
        }
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save Settings and Publish").setExact(true)).click();
        page.locator("[id='publishAssessmentForm:publish']").click();
        assertThat(page.locator("[id='authorIndexForm:coreAssessments']")).containsText(title);
    }

    private void submit() {
        samigo.submitForGrading();
    }

    /** The first line of each delivered question, in order, once all of them are on the page. */
    private List<String> questionTexts() {
        Matcher total = Pattern.compile("Question 1 of (\\d+)").matcher(page.locator("body").innerText());
        if (total.find()) {
            assertThat(page.locator(".samigo-question-callout")).hasCount(Integer.parseInt(total.group(1)));
        }
        return page.locator(".samigo-question-callout").allInnerTexts().stream()
            .map(text -> text.strip().split("\\n")[0].strip()).toList();
    }

    private List<String> pointLabels() {
        return page.locator("p.input-group-addon").allInnerTexts().stream().map(String::strip).toList();
    }

    /** Takes and submits the quiz, returning the questions it was given. */
    private List<String> drawnQuestions(String title) {
        samigo.begin(title);
        List<String> questions = questionTexts();
        assertEquals(4, questions.size());
        assertEquals(List.of("5 Points", "5 Points", "5 Points", "5 Points"), pointLabels().stream()
            .map(label -> label.replaceAll("\\(Extra Credit\\)|\\..*", "").strip()).toList());
        submit();
        return questions;
    }
}
