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

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics - Samigo regression script, "Duplicate Tests" sheet: a duplicated test keeps the rubric of each
 * question and its rubric options.
 */
class SamigoRubricsDuplicateTest extends SakaiUiTestBase {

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
    void duplicateKeepsTheRubricsAndTheirOptions() {
        String id = sakai.randomId();
        String first = "Duplicate rubric A " + id;
        String second = "Duplicate rubric B " + id;
        String title = "Duplicate test " + id;
        grading.rubrics().createRubric(siteUrl, first);
        grading.rubrics().createRubric(siteUrl, second);
        SamigoUi samigo = grading.samigo();
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        grading.addRubricQuestion("Short Answer/Essay", "Essay " + id, POINTS, first, true, false);
        grading.addRubricQuestion("File Upload", "Upload " + id, POINTS, second, false, true);
        grading.addRubricQuestion("Student Audio Response", "Audio " + id, POINTS, first, true, true);

        samigo.open(siteUrl);
        samigo.assessmentAction(title, "Duplicate");
        page.locator("[id='CopyAssessmentForm:copy']").click();
        String copy = title + " - Copy #1";
        samigo.editDraft(copy);
        assertThat(page.locator("[id='assessmentForm:parts'] span[id$=':rubrics-question-icon']")).hasCount(3);

        editQuestion(0);
        grading.assertRubricOptions(first, true, false);
        samigo.clickSubmit("Cancel");
        editQuestion(1);
        grading.assertRubricOptions(second, false, true);
        samigo.clickSubmit("Cancel");
        editQuestion(2);
        grading.assertRubricOptions(first, true, true);
        samigo.clickSubmit("Cancel");
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    private void editQuestion(int index) {
        page.locator("[id='assessmentForm:parts:0:parts:" + index + ":modify']").click();
        assertThat(page.locator("select[name='rbcs-rubricslist']")).isVisible();
    }
}
