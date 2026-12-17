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
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;
import org.sakaiproject.e2e.tests.SamigoRubricsUi.Format;

/**
 * Rubrics - Samigo regression script, "Basic Grading By Student" sheet: grading each question of a
 * student's submission with ratings, adjusted points, criterion comments, question comments and
 * attachments, the rubric statistics, and what each student sees in the feedback.
 */
class SamigoRubricsGradingByStudentTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of("sakai\\.rubrics", SamigoUi.TOOL_ID);
    private static final String POINTS = Integer.toString(RubricsUi.MAX_POINTS);

    /** A long comment, in paragraphs, as the script asks for one criterion. */
    private static final String[] LONG_COMMENT = IntStream.rangeClosed(1, 6)
        .mapToObj(n -> "Paragraph " + n + " of the long comment. " + "The argument needs more evidence. ".repeat(8))
        .toArray(String[]::new);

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
    void gradesEachStudentWithTheRubricAndShowsItInTheFeedback() {
        String id = sakai.randomId();
        String rubric = "By student rubric " + id;
        String title = "By student test " + id;
        grading.rubrics().createRubric(siteUrl, rubric);
        SamigoUi samigo = grading.samigo();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        grading.addEssay("Essay one " + id, POINTS, rubric, true);
        grading.addEssay("Essay two " + id, POINTS, rubric, true);
        grading.addEssay("Essay three " + id, POINTS, rubric, false);
        grading.publishWithFeedback(title);

        try (TestUser first = samigo.newMember(siteUrl, "rubrics-by-student", "Student", "First");
             TestUser second = samigo.newMember(siteUrl, "rubrics-by-student", "Student", "Second")) {
            sakai.login(first.username());
            grading.submit(siteUrl, title);
            sakai.login(second.username());
            grading.submit(siteUrl, title);

            sakai.login(INSTRUCTOR);
            grading.openSubmission(siteUrl, title, first);
            // The file picker reloads the page, so the files go first.
            for (int q = 0; q < 3; q++) {
                grading.attach(q, "first-q" + (q + 1) + ".txt");
            }
            // Q1: ratings, one of them adjusted, and comments formatted with the editor button and with the keyboard.
            Locator q1 = grading.gradingRubric(0);
            RubricsUi.rate(q1, 0, 2);
            RubricsUi.rate(q1, 1, 3);
            SamigoRubricsUi.adjust(q1, 1, "13");
            grading.comment(q1, 0, Format.BOLD_BUTTON, "Clear thesis");
            grading.comment(q1, 1, Format.ITALIC_KEYS, "Needs more sources");
            assertThat(SamigoRubricsUi.total(q1)).hasText("15");
            grading.questionComment(0).fill("First question comment " + id);
            // Q2: no ratings, only adjusted points and comments, one of them long.
            Locator q2 = grading.gradingRubric(1);
            SamigoRubricsUi.adjust(q2, 0, "1.5");
            SamigoRubricsUi.adjust(q2, 1, "18");
            grading.comment(q2, 0, Format.PLAIN, LONG_COMMENT);
            grading.comment(q2, 1, Format.PLAIN, "Good structure");
            assertThat(SamigoRubricsUi.total(q2)).hasText("19.5");
            grading.questionComment(1).fill("Second question comment " + id);
            // Q3: ratings and a very long comment.
            Locator q3 = grading.gradingRubric(2);
            RubricsUi.rate(q3, 0, 1);
            RubricsUi.rate(q3, 1, 4);
            grading.comment(q3, 0, Format.PLAIN, LONG_COMMENT);
            assertThat(SamigoRubricsUi.total(q3)).hasText("21");
            grading.questionComment(2).fill("Third question comment " + id);
            grading.update();

            grading.openSubmission(siteUrl, title, second);
            for (int q = 0; q < 3; q++) {
                grading.attach(q, "second-q" + (q + 1) + ".txt");
            }
            q1 = grading.gradingRubric(0);
            RubricsUi.rate(q1, 0, 1);
            RubricsUi.rate(q1, 1, 2);
            grading.comment(q1, 0, Format.BOLD_BUTTON, "Thesis is vague");
            grading.comment(q1, 1, Format.ITALIC_KEYS, "Few sources");
            grading.questionComment(0).fill("First question comment for the second student " + id);
            q2 = grading.gradingRubric(1);
            SamigoRubricsUi.adjust(q2, 0, "2");
            SamigoRubricsUi.adjust(q2, 1, "7.5");
            grading.comment(q2, 0, Format.PLAIN, "Short answer");
            grading.questionComment(1).fill("Second question comment for the second student " + id);
            q3 = grading.gradingRubric(2);
            RubricsUi.rate(q3, 0, 0);
            RubricsUi.rate(q3, 1, 1);
            grading.comment(q3, 0, Format.PLAIN, LONG_COMMENT);
            grading.questionComment(2).fill("Third question comment for the second student " + id);

            // The statistics of Q1 list both students, the first one already saved.
            Locator summary = SamigoRubricsUi.studentSummary(grading.gradingRubric(0));
            assertThat(SamigoRubricsUi.summaryRow(summary, "First")).containsText("15");
            assertThat(SamigoRubricsUi.summaryRow(summary, "Second")).containsText("11");
            assertThat(SamigoRubricsUi.summaryRow(summary, "Average")).containsText("13.00");
            grading.update();

            // Back on the first rating comment of Q1, edited and saved again.
            grading.comment(grading.gradingRubric(0), 0, Format.BOLD_BUTTON, "Thesis is vague but focused");
            grading.update();

            sakai.login(first.username());
            Locator feedback = grading.openFeedback(siteUrl, 3);
            RubricsUi.assertRated(grading.feedbackRubric(0), 2, 3);
            SamigoRubricsUi.assertFeedbackPoints(grading.feedbackRubric(0), "2", "13");
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(0), 0, "Clear thesis", Format.BOLD_BUTTON);
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(0), 1, "Needs more sources", Format.ITALIC_KEYS);
            assertThat(RubricsUi.selected(grading.feedbackRubric(1))).hasCount(0);
            SamigoRubricsUi.assertFeedbackPoints(grading.feedbackRubric(1), "1.5", "18");
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(1), 0, LONG_COMMENT[5].trim(), Format.PLAIN);
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(1), 1, "Good structure", Format.PLAIN);
            RubricsUi.assertRated(grading.feedbackRubric(2), 1, 4);
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(2), 0, LONG_COMMENT[0].trim(), Format.PLAIN);
            assertQuestionFeedback(feedback, id, "", "first", "55.5");

            sakai.login(second.username());
            feedback = grading.openFeedback(siteUrl, 3);
            RubricsUi.assertRated(grading.feedbackRubric(0), 1, 2);
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(0), 0, "Thesis is vague but focused", Format.BOLD_BUTTON);
            SamigoRubricsUi.assertFeedbackComment(grading.feedbackRubric(0), 1, "Few sources", Format.ITALIC_KEYS);
            SamigoRubricsUi.assertFeedbackPoints(grading.feedbackRubric(1), "2", "7.5");
            RubricsUi.assertRated(grading.feedbackRubric(2), 0, 1);
            assertQuestionFeedback(feedback, id, " for the second student", "second", "25.5");
        }
    }

    /** Checks the question comments, the attached files and the total score of the student's feedback. */
    private static void assertQuestionFeedback(Locator feedback, String id, String commentSuffix, String filePrefix, String total) {
        for (String question : List.of("First", "Second", "Third")) {
            assertThat(feedback).containsText(question + " question comment" + commentSuffix + " " + id);
        }
        List<String> files = IntStream.rangeClosed(1, 3).mapToObj(q -> filePrefix + "-q" + q + ".txt").collect(Collectors.toList());
        for (String file : files) {
            assertThat(feedback.locator("a").filter(new Locator.FilterOptions().setHasText(file))).isVisible();
        }
        assertThat(feedback).containsText(total + " / 66.0");
    }
}
