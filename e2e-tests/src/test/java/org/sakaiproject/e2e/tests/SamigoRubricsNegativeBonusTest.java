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
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics - Samigo regression script, "Negative &amp; Bonus" sheet: adjusted criteria above the highest rating,
 * above the points of the question and below zero, graded alternately from the student's submission and from
 * the Questions view, and the scores each student sees in the feedback.
 */
class SamigoRubricsNegativeBonusTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of("sakai\\.rubrics", SamigoUi.TOOL_ID);
    private static final String POINTS = Integer.toString(RubricsUi.MAX_POINTS);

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
    void adjustsCriteriaAboveTheMaximumAndBelowZero() {
        String id = sakai.randomId();
        String rubric = "Bonus rubric " + id;
        String title = "Bonus test " + id;
        grading.rubrics().createRubric(siteUrl, rubric);
        SamigoUi samigo = grading.samigo();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        grading.addEssay("Bonus essay " + id, POINTS, rubric, true);
        grading.publishWithFeedback(title);

        try (TestUser first = samigo.newMember(siteUrl, "rubrics-bonus", "Student", "First");
             TestUser second = samigo.newMember(siteUrl, "rubrics-bonus", "Student", "Second");
             TestUser third = samigo.newMember(siteUrl, "rubrics-bonus", "Student", "Third");
             TestUser fourth = samigo.newMember(siteUrl, "rubrics-bonus", "Student", "Fourth")) {
            for (TestUser student : List.of(first, second, third, fourth)) {
                sakai.login(student.username());
                grading.submit(siteUrl, title);
            }
            sakai.login(INSTRUCTOR);

            // The first student from their submission, above the highest rating of a criterion but below the
            // points of the question: 1 + 20.5 (adjusted from 15) = 21.5.
            grading.openSubmission(siteUrl, title, first);
            Locator rubricOfFirst = grading.gradingRubric(0);
            RubricsUi.rate(rubricOfFirst, 0, 1);
            RubricsUi.rate(rubricOfFirst, 1, 3);
            SamigoRubricsUi.adjust(rubricOfFirst, 1, "20.5");
            assertThat(SamigoRubricsUi.total(rubricOfFirst)).hasText("21.5");
            grading.update();

            // The third student from their submission, with negative points: -3 (adjusted from 2) + 10 = 7.
            grading.openSubmission(siteUrl, title, third);
            Locator rubricOfThird = grading.gradingRubric(0);
            RubricsUi.rate(rubricOfThird, 0, 2);
            RubricsUi.rate(rubricOfThird, 1, 2);
            SamigoRubricsUi.adjust(rubricOfThird, 0, "-3");
            assertThat(SamigoRubricsUi.total(rubricOfThird)).hasText("7");
            grading.update();

            // The second student from the Questions view, above the points of the question: 2 + 25 (adjusted
            // from 20) = 27.
            grading.openQuestionScores(siteUrl, title);
            Locator dialog = grading.openRubricDialog(second);
            RubricsUi.rate(dialog, 0, 2);
            RubricsUi.rate(dialog, 1, 4);
            SamigoRubricsUi.adjust(dialog, 1, "25");
            assertThat(SamigoRubricsUi.total(dialog)).hasText("27");
            grading.closeRubricDialog(second, "27");

            // The fourth student from the Questions view, below zero: 0 + -8 (adjusted from 5) = -8. A rubric
            // total never goes below 0, so the question gets 0 instead (SAK-45525).
            dialog = grading.openRubricDialog(fourth);
            RubricsUi.rate(dialog, 0, 0);
            RubricsUi.rate(dialog, 1, 1);
            SamigoRubricsUi.adjust(dialog, 1, "-8");
            assertThat(SamigoRubricsUi.total(dialog)).hasText(Pattern.compile("^\\s*(0|-8)\\s*$"));
            grading.closeRubricDialog(fourth, Pattern.compile("^(0|-8)$"));
            grading.saveQuestionScores();

            assertFeedback(first, new int[] {1, 3}, "1", "20.5", "21.5");
            assertFeedback(second, new int[] {2, 4}, "2", "25", "27.0");
            assertFeedback(third, new int[] {2, 2}, "-3", "10", "7.0");
            // The test score of the fourth student is 0 either way.
            assertFeedback(fourth, new int[] {0, 1}, "0", "-8", "0.0");
        }
    }

    /** Checks the rubric a student sees in the feedback: the ratings, the points of each criterion and the score. */
    private void assertFeedback(TestUser student, int[] ratings, String firstPoints, String secondPoints, String score) {
        sakai.login(student.username());
        Locator feedback = grading.openFeedback(siteUrl, 1);
        Locator rubric = grading.feedbackRubric(0);
        RubricsUi.assertRated(rubric, ratings);
        SamigoRubricsUi.assertFeedbackPoints(rubric, firstPoints, secondPoints);
        assertThat(feedback).containsText(score + " / " + POINTS + ".0");
    }
}
