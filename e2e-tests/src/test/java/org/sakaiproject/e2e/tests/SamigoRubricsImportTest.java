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
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.LoadState;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics - Samigo regression script, "Import From Site" sheet: a test whose questions use rubrics keeps
 * them and their options when Rubrics and Tests & Quizzes are imported into another site, merging and
 * replacing its data.
 */
class SamigoRubricsImportTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of("sakai\\.rubrics", SamigoUi.TOOL_ID);
    private static final String POINTS = Integer.toString(RubricsUi.MAX_POINTS);
    /** The import runs in the background once Finish is clicked. */
    private static final double IMPORT_TIMEOUT = 120_000;

    private static final String ID = Long.toString(System.currentTimeMillis());
    private static final String FIRST_RUBRIC = "Import rubric A " + ID;
    private static final String SECOND_RUBRIC = "Import rubric B " + ID;
    private static final String TITLE = "Import test " + ID;

    /** The site the test is imported from, set once it holds the rubrics and the test. */
    private static String sourceSite;

    private SamigoRubricsUi grading;

    @BeforeEach
    void openCourse() {
        grading = new SamigoRubricsUi(page, sakai);
        sakai.login(INSTRUCTOR);
        if (sourceSite == null) {
            String site = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
            grading.rubrics().createRubric(site, FIRST_RUBRIC);
            grading.rubrics().createRubric(site, SECOND_RUBRIC);
            SamigoUi samigo = grading.samigo();
            samigo.open(site);
            samigo.createAssessment(TITLE);
            grading.addRubricQuestion("Short Answer/Essay", "Essay " + ID, POINTS, FIRST_RUBRIC, true, false);
            grading.addRubricQuestion("File Upload", "Upload " + ID, POINTS, SECOND_RUBRIC, false, true);
            grading.addRubricQuestion("Student Audio Response", "Audio " + ID, POINTS, FIRST_RUBRIC, true, true);
            sourceSite = site;
        }
    }

    @Test
    void mergedTestKeepsItsRubricsAndOptions() {
        String destination = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        importFrom(destination, "merge my data");
        assertImportedRubrics(destination);
    }

    @Test
    void replacedTestKeepsItsRubricsAndOptions() {
        String destination = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        importFrom(destination, "replace my data");
        assertImportedRubrics(destination);
    }

    /** Imports Rubrics and Tests & Quizzes from the source site, merging or replacing the destination's data. */
    private void importFrom(String destination, String choice) {
        page.navigate(destination);
        sakai.toolClick("Site Info");
        page.locator(".navIntraTool a, .navIntraTool button")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^Import from Site$", Pattern.CASE_INSENSITIVE)))
            .first().click();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("I would like to " + choice)).click();
        String sourceId = sakai.siteIdFromUrl(sourceSite);
        page.locator("input[name='importSites'][value='" + sourceId + "']").check();
        continueOrFinish();
        page.locator("[id='toolSite-sakai.rubrics-" + sourceId + "']").check();
        page.locator("[id='toolSite-sakai.samigo-" + sourceId + "']").check();
        // Finish asks to confirm the merge or the replacement.
        page.onceDialog(dialog -> dialog.accept());
        continueOrFinish();
    }

    private void continueOrFinish() {
        Locator button = page.locator("input[type='submit'][value='Continue'], input[type='submit'][value='Finish'], "
            + "#siteimport-finish-button").first();
        assertThat(button).isVisible();
        button.click();
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);
    }

    /** Waits for the imported test and checks the rubric and the rubric options of each of its questions. */
    private void assertImportedRubrics(String destination) {
        SamigoUi samigo = grading.samigo();
        // The import copies the test before it links its questions to the copied rubrics, so the test can be
        // listed, and its draft opened, before the questions use them. Reopen the draft until they do.
        Locator rubricIcons = page.locator("[id='assessmentForm:parts'] span[id$=':rubrics-question-icon']");
        page.waitForCondition(() -> {
            samigo.open(destination);
            if (samigo.assessmentRow(TITLE).count() == 0) {
                return false;
            }
            samigo.editDraft(TITLE);
            return rubricIcons.count() == 3;
        }, new Page.WaitForConditionOptions().setTimeout(IMPORT_TIMEOUT));
        editQuestion(0);
        grading.assertRubricOptions(FIRST_RUBRIC, true, false);
        samigo.clickSubmit("Cancel");
        editQuestion(1);
        grading.assertRubricOptions(SECOND_RUBRIC, false, true);
        samigo.clickSubmit("Cancel");
        editQuestion(2);
        grading.assertRubricOptions(FIRST_RUBRIC, true, true);
        samigo.clickSubmit("Cancel");
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    private void editQuestion(int index) {
        page.locator("[id='assessmentForm:parts:0:parts:" + index + ":modify']").click();
        assertThat(page.locator("select[name='rbcs-rubricslist']")).isVisible();
    }
}
