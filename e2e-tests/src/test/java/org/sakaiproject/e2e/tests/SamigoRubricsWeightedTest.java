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

import com.google.gson.JsonObject;
import com.microsoft.playwright.Locator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics - Samigo regression script, "Weighted Rubrics" sheet: an essay graded with a weighted rubric and
 * adjusted points, from the student's submission and from the Questions view, the rubric statistics, and
 * what each student sees in the feedback.
 */
class SamigoRubricsWeightedTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of("sakai\\.rubrics", SamigoUi.TOOL_ID);

    /**
     * Criteria weighted 50%, 30% and 20%, worth up to 2, 20 and 2 points: the rubric is worth
     * 2 x 0.5 + 20 x 0.3 + 2 x 0.2 = 7.4 points.
     */
    private static final int[] WEIGHTS = {50, 30, 20};
    private static final String POINTS = "7.4";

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
    void gradesWithAWeightedRubricAndShowsTheWeightedScores() {
        String id = sakai.randomId();
        String rubric = "Weighted rubric " + id;
        String title = "Weighted test " + id;
        JsonObject created = grading.rubrics().createWeightedRubric(siteUrl, rubric, WEIGHTS);
        long firstCriterion = created.getAsJsonArray("criteria").get(0).getAsJsonObject().get("id").getAsLong();
        SamigoUi samigo = grading.samigo();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        grading.addEssay("Weighted essay " + id, POINTS, rubric, true);
        grading.publishWithFeedback(title);

        try (TestUser first = samigo.newMember(siteUrl, "rubrics-weighted", "Student", "First");
             TestUser second = samigo.newMember(siteUrl, "rubrics-weighted", "Student", "Second")) {
            sakai.login(first.username());
            grading.submit(siteUrl, title);
            sakai.login(second.username());
            grading.submit(siteUrl, title);

            // The first student from their submission. In a weighted rubric the points of a criterion, and so the
            // adjusted ones, are already weighted: 2 x 0.5 + 5.4 (adjusted from 15 x 0.3) + 1 x 0.2 = 6.6, which
            // JavaScript adds up to 6.6000000000000005.
            sakai.login(INSTRUCTOR);
            grading.openSubmission(siteUrl, title, first);
            Locator rubricOfFirst = grading.gradingRubric(0);
            RubricsUi.rate(rubricOfFirst, 0, 2);
            RubricsUi.rate(rubricOfFirst, 1, 3);
            RubricsUi.rate(rubricOfFirst, 2, 1);
            SamigoRubricsUi.adjust(rubricOfFirst, 1, "5.4");
            assertThat(SamigoRubricsUi.total(rubricOfFirst)).hasText("6.6");
            grading.update();

            // The second student from the Questions view: 1 x 0.5 + 10 x 0.3 + 0.3 (adjusted from 0) = 3.8.
            grading.openQuestionScores(siteUrl, title);
            Locator dialog = grading.openRubricDialog(second);
            RubricsUi.rate(dialog, 0, 1);
            RubricsUi.rate(dialog, 1, 2);
            RubricsUi.rate(dialog, 2, 0);
            // The statistics below are read from the saved evaluations.
            grading.adjustAndSave(dialog, 2, "0.3");
            assertThat(SamigoRubricsUi.total(dialog)).hasText("3.8");

            // The statistics show the weighted scores at the grading precision, not 6.6000000000000005 (SAK-53263).
            Locator students = SamigoRubricsUi.studentSummary(dialog);
            assertThat(SamigoRubricsUi.summaryRow(students, "First")).containsText("6.6");
            assertThat(SamigoRubricsUi.summaryRow(students, "First")).not().containsText("6.6000");
            assertThat(SamigoRubricsUi.summaryRow(students, "Second")).containsText("3.8");
            assertThat(SamigoRubricsUi.summaryRow(students, "Average")).containsText("5.20");
            Locator criteria = SamigoRubricsUi.criteriaSummary(dialog);
            SamigoRubricsUi.assertRatingCounts(criteria, firstCriterion, "0", "1", "1");
            dialog.locator("select").selectOption("grading-rubric");
            grading.closeRubricDialog(second, "3.8");
            grading.saveQuestionScores();

            sakai.login(first.username());
            Locator feedback = grading.openFeedback(siteUrl, 1);
            RubricsUi.assertRated(grading.feedbackRubric(0), 2, 3, 1);
            assertThat(feedback).containsText("6.6 / 7.4");

            sakai.login(second.username());
            feedback = grading.openFeedback(siteUrl, 1);
            RubricsUi.assertRated(grading.feedbackRubric(0), 1, 2, 0);
            assertThat(feedback).containsText("3.8 / 7.4");
        }
    }
}
