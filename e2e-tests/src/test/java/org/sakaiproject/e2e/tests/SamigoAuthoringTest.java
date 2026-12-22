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

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** Regression checks for building an assessment with every question type, previewing and printing it. */
class SamigoAuthoringTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(SamigoUi.TOOL_ID);

    private static String siteUrl;
    private static String baseQuiz;

    private SamigoUi samigo;

    @BeforeEach
    void openCourse() {
        samigo = new SamigoUi(page, sakai);
        sakai.login(INSTRUCTOR);
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        }
    }

    @Test
    void instructorsCanConfirmPublicationIndependently() {
        String firstTitle = "First pending publication " + sakai.randomId();
        String secondTitle = "Second pending publication " + sakai.randomId();
        String otherSite = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        sakai.addMemberToSite(otherSite, "instructor2", "Instructor");
        try (BrowserContext otherContext = context.browser().newContext(new Browser.NewContextOptions()
                .setBaseURL(SakaiEnvironment.baseUrl()).setIgnoreHTTPSErrors(true))) {
            Page otherPage = otherContext.newPage();
            SakaiHelper otherSakai = new SakaiHelper(otherPage, SakaiEnvironment.baseUrl(), otherPage.request());
            otherSakai.login("instructor2");
            SamigoUi otherSamigo = new SamigoUi(otherPage, otherSakai);

            preparePublication(page, samigo, siteUrl, firstTitle);
            preparePublication(otherPage, otherSamigo, otherSite, secondTitle);

            samigo.confirmPublish(firstTitle);
            assertThat(samigo.publishedAssessmentRow(firstTitle)).isVisible();
            otherSamigo.confirmPublish(secondTitle);
            assertThat(otherSamigo.publishedAssessmentRow(secondTitle)).isVisible();
        }
    }

    private void preparePublication(Page editorPage, SamigoUi editor, String course, String title) {
        editor.open(course);
        editor.createAssessment(title);
        editor.startQuestion(1, "True False");
        editor.points("1");
        editor.questionText("This assessment is ready to publish.");
        editorPage.locator("[id='itemForm:TF:0']").check();
        editor.saveQuestion();
        editor.openSettings();
        editor.saveSettingsAndPublish();
    }

    /** Question texts of the base quiz, in the order they appear on the Questions page. */
    private static final List<String> QUESTIONS = List.of(
        "Calculated: Kevin has {x} apples and buys {y} more. How many apples does he have?",
        "File upload: attach your lab report.",
        "Fill in the blank: Roses are {red} and violets are {blue}.",
        "Hot spot: click the blue square.",
        "Matching: match each country with its capital.",
        "Single correct: which planet is closest to the sun?",
        "Multiple correct, single selection: pick one even number.",
        "Multiple correct, multiple selection: pick every prime number.",
        "Numeric: 3 * 3 = {9}",
        "Essay: describe the water cycle.",
        "Audio: say your name.",
        "True false: the earth is round.",
        "Survey: did you enjoy this course?",
        "Matrix: rate each topic.");

    private void requireHonorPledge() {
        samigo.openSettings();
        samigo.honorPledge(true);
        samigo.saveSettings();
    }

    /**
     * The base quiz of the regression script: every question type, spread over four parts,
     * with question feedback and answer feedback. It is built once and shared by the tests.
     */
    private String baseQuiz() {
        if (baseQuiz != null) {
            samigo.open(siteUrl);
            samigo.editDraft(baseQuiz);
            return baseQuiz;
        }
        String title = "Base Quiz " + sakai.randomId();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        samigo.openSettings();
        page.locator("[id='assessmentSettingsAction:feedbackAuthoring:2']").check();
        samigo.saveSettings();

        samigo.startQuestion(1, "Calculated Question");
        samigo.points("10");
        samigo.calculated(QUESTIONS.get(0) + " {{total}}", "{x} + {y}");
        samigo.correctFeedback("Calculated correct feedback");
        samigo.incorrectFeedback("Calculated incorrect feedback");
        samigo.saveQuestion();

        samigo.startQuestion(1, "File Upload");
        samigo.points("10");
        samigo.questionText(QUESTIONS.get(1));
        samigo.correctFeedback("File upload feedback");
        samigo.saveQuestion();

        samigo.startQuestion(1, "Fill in the Blank");
        samigo.points("10");
        samigo.questionText(QUESTIONS.get(2));
        samigo.correctFeedback("Blank correct feedback");
        samigo.incorrectFeedback("Blank incorrect feedback");
        samigo.saveQuestion();

        samigo.startQuestion(1, "Hot Spot");
        samigo.points("10");
        page.locator("[id='itemForm:questionRequireAllOk:1']").check();
        samigo.hotSpot(QUESTIONS.get(3), "Blue square");
        samigo.correctFeedback("Hot spot correct feedback");
        samigo.incorrectFeedback("Hot spot incorrect feedback");
        samigo.saveQuestion();

        samigo.addPart("Part 2");
        samigo.startQuestion(2, "Matching");
        samigo.points("10");
        samigo.questionText(QUESTIONS.get(4));
        samigo.matchingPairs(List.of(new String[] {"France", "Paris"}, new String[] {"Spain", "Madrid"}));
        samigo.correctFeedback("Matching correct feedback");
        samigo.incorrectFeedback("Matching incorrect feedback");
        samigo.saveQuestion();

        samigo.startQuestion(2, "Multiple Choice");
        samigo.points("10");
        samigo.multipleChoice("Single Correct", QUESTIONS.get(5), List.of("Mercury", "Venus", "Earth"), List.of(0));
        samigo.correctFeedback("Single correct feedback");
        samigo.incorrectFeedback("Single incorrect feedback");
        samigo.saveQuestion();

        samigo.startQuestion(2, "Multiple Choice");
        samigo.points("10");
        samigo.multipleChoice("Multiple Correct, Single Selection", QUESTIONS.get(6), List.of("2", "3", "4"), List.of(0, 2));
        samigo.correctFeedback("Single selection correct feedback");
        samigo.incorrectFeedback("Single selection incorrect feedback");
        samigo.saveQuestion();

        samigo.startQuestion(2, "Multiple Choice");
        samigo.points("10");
        samigo.multipleChoice("Multiple Correct, Multiple Selection", QUESTIONS.get(7), List.of("2", "4", "5"), List.of(0, 2));
        samigo.correctFeedback("Multiple selection correct feedback");
        samigo.incorrectFeedback("Multiple selection incorrect feedback");
        samigo.saveQuestion();

        samigo.addPart("Part 3");
        samigo.startQuestion(3, "Numeric Response");
        samigo.points("10");
        samigo.questionText(QUESTIONS.get(8));
        samigo.correctFeedback("Numeric correct feedback");
        samigo.incorrectFeedback("Numeric incorrect feedback");
        samigo.saveQuestion();

        samigo.startQuestion(3, "Short Answer/Essay");
        samigo.points("10");
        samigo.questionText(QUESTIONS.get(9));
        page.locator("[id='itemForm:questionFeedbackModel_textinput']").fill("Evaporation, condensation and precipitation.");
        samigo.generalFeedback("Essay feedback");
        samigo.saveQuestion();

        samigo.startQuestion(3, "Student Audio Response");
        samigo.points("10");
        samigo.questionText(QUESTIONS.get(10));
        samigo.generalFeedback("Audio feedback");
        samigo.saveQuestion();

        samigo.startQuestion(3, "True False");
        samigo.points("10");
        samigo.questionText(QUESTIONS.get(11));
        page.locator("[id='itemForm:TF:0']").check();
        samigo.correctFeedback("True false correct feedback");
        samigo.incorrectFeedback("True false incorrect feedback");
        samigo.saveQuestion();

        samigo.addPart("Part 4");
        samigo.startQuestion(4, "Survey");
        samigo.questionText(QUESTIONS.get(12));
        page.locator("[id='itemForm:selectscale:0']").check();
        samigo.generalFeedback("Survey feedback");
        samigo.saveQuestion();

        samigo.startQuestion(4, "Survey - Matrix of Choices");
        samigo.questionText(QUESTIONS.get(13));
        page.locator("[id='itemForm:rowData']").fill("Algebra\nGeometry");
        page.locator("[id='itemForm:columnData']").fill("Easy\nHard");
        samigo.generalFeedback("Matrix feedback");
        samigo.saveQuestion();

        baseQuiz = title;
        return title;
    }

    @Test
    void emptyToolTellsInstructorsAndStudentsThereAreNoAssessments() {
        String emptySite = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        samigo.open(emptySite);
        assertThat(page.locator("#authorIndexForm")).containsText("No assessments found");
        for (String link : List.of("Add", "Question Pools", "Event Log")) {
            assertThat(page.locator("#authorIndexForm a").filter(new Locator.FilterOptions()
                .setHasText(Pattern.compile("^\\s*" + link + "\\s*$")))).isVisible();
        }

        try (TestUser student = samigo.newMember(emptySite, "samigo-empty", "Student")) {
            sakai.login(student.username());
            samigo.open(emptySite);
            Locator index = page.locator("#selectIndexForm");
            assertThat(index).containsText("There are currently no assessments available for you to take.");
            assertThat(index).containsText("You have not yet submitted any assessments.");
        }
    }

    @Test
    void assessmentBuilderAddsEveryQuestionTypeToItsPart() {
        baseQuiz();
        assertThat(samigo.questions()).hasCount(QUESTIONS.size());
        assertThat(samigo.questionSummary()).containsText("14 Existing Questions - 120 total points");
        Locator parts = page.locator("[id='assessmentForm:parts']");
        for (String text : QUESTIONS) {
            // Blanks and variables are shown differently, so only the text before them is compared.
            assertThat(parts).containsText(text.split("\\{")[0].trim());
        }
        assertThat(parts).containsText("Roses are ____ and violets are ____.");
        assertThat(parts).containsText(Pattern.compile("Answer Key:\\s*1:A,\\s*2:B"));
        assertThat(parts).containsText(Pattern.compile("Answer Key:\\s*A,C"));
        for (String feedback : List.of("Matching correct feedback", "Single incorrect feedback", "Essay feedback",
                "Matrix feedback")) {
            assertThat(parts).containsText(feedback);
        }
    }

    @Test
    void honorPledgeIsOptionalByDefault() {
        samigo.open(siteUrl);
        samigo.createAssessment("Honor pledge " + sakai.randomId());
        samigo.openSettings();

        Locator honorPledge = page.locator("[id='assessmentSettingsAction:honor_pledge']");
        assertThat(honorPledge).isVisible();
        assertThat(honorPledge).not().isChecked();

        honorPledge.check();
        samigo.saveSettings();
        samigo.openSettings();
        assertThat(honorPledge).isChecked();
    }

    @Test
    void previewShowsTheQuestionsAfterTheHonorPledge() {
        baseQuiz();
        requireHonorPledge();
        page.locator("#assessmentForm a[title='Preview']").click();
        assertThat(page.locator("#takeAssessmentForm")).containsText("Assessment Preview");
        Locator begin = page.locator("input[type='submit'][value='Begin Assessment']");
        assertThat(begin).isDisabled();
        page.locator("[id='takeAssessmentForm:honor_pledge']").check();
        begin.click();
        Locator form = page.locator("#takeAssessmentForm");
        // The default layout shows one question per page.
        assertThat(form).containsText("Part 1 of 4");
        assertThat(form).containsText("Question 1 of 14");
        assertThat(form).containsText("Kevin has");
        page.locator("input[type='submit'][id$=':next']").click();
        assertThat(form).containsText("Question 2 of 14");
        assertThat(form).containsText(QUESTIONS.get(1));
        assertThat(page.locator("input[type='submit'][value='Exit Preview']")).isVisible();
    }

    @Disabled("Open bug: exiting the preview leaves the assessment and shows the assessment list")
    @Test
    void exitingThePreviewReturnsToTheQuestionsPage() {
        baseQuiz();
        requireHonorPledge();
        page.locator("#assessmentForm a[title='Preview']").click();
        page.locator("[id='takeAssessmentForm:honor_pledge']").check();
        page.locator("input[type='submit'][value='Begin Assessment']").click();
        page.locator("input[type='submit'][value='Exit Preview']").click();
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    @Test
    void printAddsTheAnswerKeyAndFeedbackOnlyWhenAskedTo() {
        baseQuiz();
        samigo.openPrint();
        // The viewer only draws the pages in sight, so the checks use the first questions.
        Locator printed = samigo.printedText();
        // The first PDF after a restart takes a while to be generated.
        assertThat(printed).containsText("Fill in the blank: Roses are",
            new LocatorAssertions.ContainsTextOptions().setTimeout(30_000));
        assertThat(printed).not().containsText("Answer Key");

        page.locator("[id='assessmentForm:showKeys']").check();
        assertThat(printed).containsText("Answer Key: red, blue");
        assertThat(printed).not().containsText("Calculated correct feedback");

        page.locator("[id='assessmentForm:answerKeyFeedbackMode:1']").check();
        assertThat(printed).containsText("Calculated correct feedback");

        Download pdf = page.waitForDownload(() -> page.locator("input[type='submit'][value='Download PDF']").click());
        try {
            byte[] content = Files.readAllBytes(pdf.path());
            assertEquals("%PDF-", new String(content, 0, 5, StandardCharsets.US_ASCII));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void copyToPoolAddsThePartQuestionsToThePool() {
        String quiz = baseQuiz();
        String pool = "Base Pool " + sakai.randomId();
        page.locator("[id='assessmentForm:questionPoolsLink']").click();
        page.locator("[id='questionpool:add']").click();
        page.locator("[id='questionpool:namefield']").fill(pool);
        page.locator("[id='questionpool:submit']").click();
        assertThat(page.locator("[id='questionpool:TreeTable']")).containsText(pool);

        for (int part = 0; part < 4; part++) {
            samigo.open(siteUrl);
            samigo.editDraft(quiz);
            page.locator("[id='assessmentForm:parts:" + part + ":copyToPool']").click();
            samigo.copyToPool(pool);
            assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
        }

        page.locator("[id='assessmentForm:questionPoolsLink']").click();
        page.locator("[id='questionpool:TreeTable'] a").filter(new Locator.FilterOptions().setHasText(pool)).first().click();
        Locator poolQuestions = page.locator("[id='editform:questionpool-questions'] > tbody > tr");
        assertThat(poolQuestions).hasCount(QUESTIONS.size());
        assertThat(page.locator("[id='editform:questionpool-questions']")).containsText("Kevin has");
        assertThat(page.locator("[id='editform:questionpool-questions']")).containsText("rate each topic");
    }
}
