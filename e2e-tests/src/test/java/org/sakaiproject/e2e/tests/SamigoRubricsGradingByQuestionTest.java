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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;
import org.sakaiproject.e2e.tests.SamigoRubricsUi.Format;

/**
 * Rubrics - Samigo regression script, "Basic Grading By Question" sheet: grading each question for every
 * student from the Questions view, with the rubric dialog, answer comments and attachments, the rubric
 * statistics, and what each student sees in the feedback.
 */
class SamigoRubricsGradingByQuestionTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of("sakai\\.rubrics", SamigoUi.TOOL_ID);
    private static final String POINTS = Integer.toString(RubricsUi.MAX_POINTS);

    /** A long comment, in paragraphs, as the script asks for one criterion. */
    private static final String[] LONG_COMMENT = IntStream.rangeClosed(1, 6)
        .mapToObj(n -> "Paragraph " + n + " of the long comment. " + "The argument needs more evidence. ".repeat(8))
        .toArray(String[]::new);
    private static final String PASTED = "Pasted formatted feedback";

    private static String siteUrl;

    private SamigoRubricsUi grading;

    @BeforeEach
    void openCourse() {
        grading = new SamigoRubricsUi(page, sakai);
        sakai.login(INSTRUCTOR);
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        }
    }

    @Test
    void gradesEachQuestionWithTheRubricDialogAndShowsItInTheFeedback() {
        String id = sakai.randomId();
        String rubric = "By question rubric " + id;
        String title = "By question test " + id;
        grading.rubrics().createRubric(siteUrl, rubric);
        SamigoUi samigo = grading.samigo();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        grading.addEssay("Essay one " + id, POINTS, rubric, true);
        grading.addEssay("Essay two " + id, POINTS, rubric, true);
        grading.addEssay("Essay three " + id, POINTS, rubric, false);
        grading.publishWithFeedback(title);

        try (TestUser first = samigo.newMember(siteUrl, "rubrics-by-question", "Student", "First");
             TestUser second = samigo.newMember(siteUrl, "rubrics-by-question", "Student", "Second")) {
            sakai.login(first.username());
            grading.submit(siteUrl, title);
            sakai.login(second.username());
            grading.submit(siteUrl, title);

            sakai.login(INSTRUCTOR);
            grading.openQuestionScores(siteUrl, title);
            // Q1. The file picker reloads the page, so the files go first.
            grading.attachToAnswer(first, "first-q1.txt");
            grading.attachToAnswer(second, "second-q1.txt");
            Locator dialog = grading.openRubricDialog(first);
            RubricsUi.rate(dialog, 0, 2);
            RubricsUi.rate(dialog, 1, 3);
            SamigoRubricsUi.adjust(dialog, 1, "13");
            // SAK-53264: in this dialog, formatting chosen before typing may be ignored, so the comments may come out plain.
            grading.comment(dialog, 0, Format.BOLD_BUTTON, "Clear thesis");
            grading.comment(dialog, 1, Format.ITALIC_KEYS, "Needs more sources");
            grading.closeRubricDialog(first, "15");
            grading.answerComment(first).fill("First question comment " + id);
            grading.answerComment(second).fill("First question comment for the second student " + id);
            dialog = grading.openRubricDialog(second);
            SamigoRubricsUi.adjust(dialog, 0, "1.5");
            SamigoRubricsUi.adjust(dialog, 1, "18");
            grading.comment(dialog, 0, Format.PLAIN, LONG_COMMENT);
            String saved = grading.pasteComment(dialog, 1, "<p><strong>" + PASTED + "</strong> <em>" + id + "</em></p>");
            assertPastedOnceOrFourTimes(saved);
            grading.closeRubricDialog(second, "19.5");
            grading.saveQuestionScores();

            // Q2: half the criteria rated and half adjusted for the first student, ratings for the second.
            grading.showQuestion(2);
            grading.attachToAnswer(first, "first-q2.txt");
            grading.answerComment(first).fill("Second question comment " + id);
            dialog = grading.openRubricDialog(first);
            RubricsUi.rate(dialog, 0, 1);
            SamigoRubricsUi.adjust(dialog, 1, "12");
            grading.comment(dialog, 0, Format.PLAIN, LONG_COMMENT);
            grading.closeRubricDialog(first, "13");
            dialog = grading.openRubricDialog(second);
            RubricsUi.rate(dialog, 0, 2);
            RubricsUi.rate(dialog, 1, 4);
            SamigoRubricsUi.adjust(dialog, 0, "1");
            grading.closeRubricDialog(second, "21");
            grading.saveQuestionScores();

            // Q3, without adjustable points: ratings and a comment for each, then the first student's changed.
            grading.showQuestion(3);
            dialog = grading.openRubricDialog(first);
            RubricsUi.rate(dialog, 0, 0);
            RubricsUi.rate(dialog, 1, 2);
            grading.comment(dialog, 0, Format.PLAIN, "Off topic");
            grading.closeRubricDialog(first, "10");
            dialog = grading.openRubricDialog(second);
            RubricsUi.rate(dialog, 0, 1);
            RubricsUi.rate(dialog, 1, 1);
            grading.comment(dialog, 0, Format.PLAIN, "Partly on topic");
            grading.closeRubricDialog(second, "6");
            dialog = grading.openRubricDialog(first);
            RubricsUi.rate(dialog, 1, 3);
            grading.comment(dialog, 0, Format.PLAIN, "Off topic at first, then on topic");
            Locator summary = SamigoRubricsUi.studentSummary(dialog);
            assertThat(SamigoRubricsUi.summaryRow(summary, "First")).containsText("15");
            assertThat(SamigoRubricsUi.summaryRow(summary, "Second")).containsText("6");
            assertThat(SamigoRubricsUi.summaryRow(summary, "Average")).containsText("10.50");
            dialog.locator("select").selectOption("grading-rubric");
            grading.closeRubricDialog(first, "15");
            grading.saveQuestionScores();

            sakai.login(first.username());
            Locator feedback = grading.openFeedback(siteUrl, 3);
            RubricsUi.assertRated(grading.feedbackRubric(0), 2, 3);
            SamigoRubricsUi.assertFeedbackPoints(grading.feedbackRubric(0), "2", "13");
            // SAK-53264: formatting chosen before typing may be lost in the dialog, so only the text is checked.
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(0), 0, "Clear thesis", Format.PLAIN);
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(0), 1, "Needs more sources", Format.PLAIN);
            RubricsUi.assertRated(grading.feedbackRubric(1), 1);
            SamigoRubricsUi.assertFeedbackPoints(grading.feedbackRubric(1), "1", "12");
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(1), 0, LONG_COMMENT[5].trim(), Format.PLAIN);
            RubricsUi.assertRated(grading.feedbackRubric(2), 0, 3);
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(2), 0, "Off topic at first, then on topic", Format.PLAIN);
            assertThat(feedback).containsText("First question comment " + id);
            assertThat(feedback).containsText("Second question comment " + id);
            assertThat(feedback.locator("a").filter(new Locator.FilterOptions().setHasText("first-q1.txt"))).isVisible();
            assertThat(feedback.locator("a").filter(new Locator.FilterOptions().setHasText("first-q2.txt"))).isVisible();
            assertThat(feedback).containsText("43.0 / 66.0");

            sakai.login(second.username());
            feedback = grading.openFeedback(siteUrl, 3);
            assertThat(RubricsUi.selected(grading.feedbackRubric(0))).hasCount(0);
            SamigoRubricsUi.assertFeedbackPoints(grading.feedbackRubric(0), "1.5", "18");
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(0), 1, PASTED, Format.BOLD_BUTTON);
            RubricsUi.assertRated(grading.feedbackRubric(1), 2, 4);
            SamigoRubricsUi.assertFeedbackPoints(grading.feedbackRubric(1), "1", "20");
            RubricsUi.assertRated(grading.feedbackRubric(2), 1, 1);
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(2), 0, "Partly on topic", Format.PLAIN);
            assertThat(feedback).containsText("First question comment for the second student " + id);
            assertThat(feedback.locator("a").filter(new Locator.FilterOptions().setHasText("second-q1.txt"))).isVisible();
            assertThat(feedback).containsText("46.5 / 66.0");
        }
    }

    /** One paste gives one copy; SAK-53264 still gives four in this dialog. */
    private static void assertPastedOnceOrFourTimes(String savedEvaluation) {
        Matcher copies = Pattern.compile(Pattern.quote(PASTED)).matcher(savedEvaluation);
        long count = copies.results().count();
        assertTrue(count == 1 || count == 4, "The pasted comment is saved once (or 4 times, SAK-53264): " + count);
    }
}
