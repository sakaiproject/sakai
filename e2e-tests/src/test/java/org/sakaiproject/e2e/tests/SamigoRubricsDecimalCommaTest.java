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
 * Rubrics - Samigo regression script, "Decimal Coma" sheet: on a site in Spanish, an essay graded with a
 * rubric with decimal points, adjusted with a decimal comma, from the student's submission and from the
 * Questions view, and the scores each student sees in the feedback.
 */
class SamigoRubricsDecimalCommaTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of("sakai\\.rubrics", SamigoUi.TOOL_ID);

    /** The points of the ratings of each criterion: the rubric is worth 2.5 + 20 = 22.5 points. */
    private static final double[] FIRST_CRITERION = {0, 1.5, 2.5};
    private static final double[] SECOND_CRITERION = {0, 5.5, 10, 15, 20};
    private static final String POINTS = "22.5";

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
    void gradesAndShowsDecimalScoresWithADecimalComma() {
        String id = sakai.randomId();
        String rubric = "Decimal rubric " + id;
        String title = "Decimal test " + id;
        grading.rubrics().createRubric(siteUrl, rubric, FIRST_CRITERION, SECOND_CRITERION);
        SamigoUi samigo = grading.samigo();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        grading.addEssay("Decimal essay " + id, POINTS, rubric, true);
        grading.publishWithFeedback(title);

        try (TestUser first = samigo.newMember(siteUrl, "rubrics-decimal", "Student", "First");
             TestUser second = samigo.newMember(siteUrl, "rubrics-decimal", "Student", "Second")) {
            sakai.login(first.username());
            grading.submit(siteUrl, title);
            sakai.login(second.username());
            grading.submit(siteUrl, title);

            // The site is set to Spanish once the test is written and submitted. The grading and feedback steps
            // below find the tool and its controls without their texts, which then are in Spanish.
            sakai.login(INSTRUCTOR);
            siteLanguage(siteUrl, "es_ES");

            // The first student from their submission: 1,5 + 12,3 (adjusted from 15) = 13,8.
            grading.openSubmission(siteUrl, title, first);
            Locator rubricOfFirst = grading.gradingRubric(0);
            RubricsUi.rate(rubricOfFirst, 0, 1);
            RubricsUi.rate(rubricOfFirst, 1, 3);
            // The field shows the adjusted points with a decimal point once they are typed (SAK-53265).
            grading.adjustAndSave(rubricOfFirst, 1, "12,3", Pattern.compile("^12[.,]3$"), "12.3");
            assertThat(SamigoRubricsUi.total(rubricOfFirst)).hasText("13,8");
            grading.update();

            // The second student from the Questions view: 0,7 (adjusted from 2,5) + 5,5 = 6,2.
            grading.openQuestionScores(siteUrl, title);
            Locator dialog = grading.openRubricDialog(second);
            RubricsUi.rate(dialog, 0, 2);
            RubricsUi.rate(dialog, 1, 1);
            grading.adjustAndSave(dialog, 0, "0,7", Pattern.compile("^0[.,]7$"), "0.7");
            assertThat(SamigoRubricsUi.total(dialog)).hasText("6,2");
            // The score copied into the question score field still shows a decimal point (SAK-53265).
            grading.closeRubricDialog(second, Pattern.compile("^6[.,]2$"));
            grading.saveQuestionScores();

            sakai.login(first.username());
            Locator feedback = grading.openFeedback(siteUrl, 1);
            RubricsUi.assertRated(grading.feedbackRubric(0), 1, 3);
            SamigoRubricsUi.assertFeedbackPoints(grading.feedbackRubric(0), "1,5", "12,3");
            // The header of the feedback still shows a decimal point (SAK-53265).
            assertThat(feedback).containsText(Pattern.compile("13[.,]8 / 22[.,]5"));

            sakai.login(second.username());
            feedback = grading.openFeedback(siteUrl, 1);
            RubricsUi.assertRated(grading.feedbackRubric(0), 2, 1);
            SamigoRubricsUi.assertFeedbackPoints(grading.feedbackRubric(0), "0,7", "5,5");
            assertThat(feedback).containsText(Pattern.compile("6[.,]2 / 22[.,]5"));
        }
    }

    /** Sets the language of a site from Site Info, as its instructor. */
    private void siteLanguage(String site, String locale) {
        page.navigate(site);
        sakai.toolClick("Site Info");
        page.locator(".navIntraTool a, .navIntraTool button")
            .filter(new Locator.FilterOptions().setHasText("Edit Site Information")).first().click();
        page.locator("#locales").selectOption(locale);
        page.locator("input[type='submit'][name='continue']").click();
        sakai.submitForm(() -> page.locator("input[name='eventSubmit_doSave_siteInfo']").click());
        assertThat(page.locator("html")).hasAttribute("lang", locale.replace('_', '-'));
    }
}
