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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics - Samigo regression script, "Delete &amp; Restore" sheet: the rubric of a deleted test, whether it can be
 * edited or deleted meanwhile, and what the restored test keeps, for a test without submissions, a submitted
 * one and a graded one.
 */
class SamigoRubricsDeleteRestoreTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of("sakai\\.rubrics", SamigoUi.TOOL_ID);
    private static final String POINTS = Integer.toString(RubricsUi.MAX_POINTS);

    private static String siteUrl;

    private SamigoRubricsUi grading;
    private SamigoUi samigo;
    private RubricsUi rubrics;

    @BeforeEach
    void openCourse() {
        grading = new SamigoRubricsUi(page, sakai);
        samigo = grading.samigo();
        rubrics = grading.rubrics();
        sakai.login(INSTRUCTOR);
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        }
    }

    /** Test 1 and rubric A: a test without submissions. */
    @Test
    void restoredTestFollowsItsRubricWhileDeleted() {
        String id = sakai.randomId();
        String rubric = "Rubric A " + id;
        String other = "Other rubric A " + id;
        String title = "Test 1 " + id;
        rubrics.createRubric(siteUrl, rubric);
        rubrics.createRubric(siteUrl, other);
        publishedEssayTest(title, rubric);

        deleteDraftAndPublished(title);
        assertFalse(locked(rubric), "A rubric nobody was graded with is not locked");
        restore(title, 2);
        assertDraftRubric(title, rubric);

        // Edited while the test is deleted, the restored test uses the edited rubric.
        deleteDraftAndPublished(title);
        String edited = rubric + " edited";
        rubrics.editRubric(siteUrl, rubric, "/title", edited);
        restore(title, 2);
        assertDraftRubric(title, edited);

        // Deleted while the test is deleted, the restored test uses no rubric and can use another one.
        deleteDraftAndPublished(title);
        assertTrue(rubrics.deleteRubric(siteUrl, edited), "The rubric of a deleted test can be deleted");
        restore(title, 2);
        assertDraftWithoutRubric(title, other);
    }

    /** Test 2 and rubric B: a submitted test, not graded yet. */
    @Test
    void restoredSubmittedTestKeepsItsRubric() {
        String id = sakai.randomId();
        String rubric = "Rubric B " + id;
        String other = "Other rubric B " + id;
        String title = "Test 2 " + id;
        rubrics.createRubric(siteUrl, rubric);
        rubrics.createRubric(siteUrl, other);
        publishedEssayTest(title, rubric);
        try (TestUser student = samigo.newMember(siteUrl, "rubrics-restore", "Student", "Submitted")) {
            sakai.login(student.username());
            grading.submit(siteUrl, title);
            sakai.login(INSTRUCTOR);

            deleteDraftAndPublished(title);
            assertFalse(locked(rubric), "A rubric nobody was graded with is not locked");
            restore(title, 2);
            grading.openSubmission(siteUrl, title, student);
            assertThat(RubricsUi.selected(grading.gradingRubric(0))).hasCount(0);

            deleteDraftAndPublished(title);
            String edited = rubric + " edited";
            rubrics.editRubric(siteUrl, rubric, "/title", edited);
            restore(title, 2);
            assertDraftRubric(title, edited);

            deleteDraftAndPublished(title);
            assertTrue(rubrics.deleteRubric(siteUrl, edited), "The rubric of a deleted test can be deleted");
            restore(title, 2);
            assertDraftWithoutRubric(title, other);
            grading.openSubmissionWithoutRubric(siteUrl, title, student);
            assertThat(page.locator("a.nav-link[href^='#rubric']")).hasCount(0);
            assertThat(page.locator("sakai-rubric-grading")).hasCount(0);
        }
    }

    /** Test 3 and rubric C: a graded test. */
    @Test
    void gradedRubricStaysLockedAndRestoresTheGrading() {
        String id = sakai.randomId();
        String rubric = "Rubric C " + id;
        String title = "Test 3 " + id;
        rubrics.createRubric(siteUrl, rubric);
        publishedEssayTest(title, rubric);
        try (TestUser student = samigo.newMember(siteUrl, "rubrics-restore", "Student", "Graded")) {
            sakai.login(student.username());
            grading.submit(siteUrl, title);
            sakai.login(INSTRUCTOR);
            grading.openSubmission(siteUrl, title, student);
            Locator graded = grading.gradingRubric(0);
            RubricsUi.rate(graded, 0, 1);
            RubricsUi.rate(graded, 1, 3);
            assertThat(SamigoRubricsUi.total(graded)).hasText("16");
            grading.update();
            assertTrue(locked(rubric), "A rubric somebody was graded with is locked");

            // The grading keeps the rubric locked after the test is deleted, so it can be neither edited nor
            // deleted (SAK-48859).
            deleteDraftAndPublished(title);
            assertTrue(locked(rubric), "The rubric of a deleted graded test stays locked");
            assertFalse(rubrics.deleteRubric(siteUrl, rubric), "The rubric of a deleted graded test cannot be deleted");

            restore(title, 2);
            assertDraftRubric(title, rubric);
            grading.openSubmission(siteUrl, title, student);
            Locator restored = grading.gradingRubric(0);
            RubricsUi.assertRated(restored, 1, 3);
            assertThat(SamigoRubricsUi.total(restored)).hasText("16");
        }
    }

    private void publishedEssayTest(String title, String rubric) {
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        grading.addEssay("Essay of " + title, POINTS, rubric, true);
        grading.publishWithFeedback(title);
    }

    private boolean locked(String rubric) {
        return rubrics.findRubric(siteUrl, rubric).get("locked").getAsBoolean();
    }

    /** Deletes the draft and the published version of a test from the list of tests. */
    private void deleteDraftAndPublished(String title) {
        samigo.open(siteUrl);
        Locator rows = page.locator("[id='authorIndexForm:coreAssessments'] > tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(title));
        assertThat(rows).hasCount(2);
        for (Locator checkbox : rows.locator("input.select-checkbox").all()) {
            checkbox.check();
        }
        page.onceDialog(dialog -> dialog.accept());
        page.locator("[id='authorIndexForm:remove-selected']").click();
        assertThat(rows).hasCount(0);
    }

    /** Restores every deleted version of a test from the Trash, expecting as many as given. */
    private void restore(String title, int versions) {
        samigo.open(siteUrl);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Trash").setExact(true)).click();
        // DataTables clears every checkbox when it draws the table, so check them only once it is set up.
        Locator table = page.locator("[id='restoreAssessmentsForm:deletedAssessmentsTable']");
        assertThat(table).hasClass(Pattern.compile("\\bdataTable\\b"));
        Locator rows = table.locator("tbody > tr").filter(new Locator.FilterOptions().setHasText(title));
        assertThat(rows).hasCount(versions);
        for (Locator checkbox : rows.locator("input.select-checkbox").all()) {
            checkbox.check();
        }
        for (Locator checkbox : rows.locator("input.select-checkbox").all()) {
            assertThat(checkbox).isChecked();
        }
        page.locator("[id='restoreAssessmentsForm:restore-selected']").click();
        assertThat(page.locator("[id='authorIndexForm:coreAssessments']")).isVisible();
        samigo.open(siteUrl);
        assertThat(page.locator("[id='authorIndexForm:coreAssessments'] > tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(title))).hasCount(versions);
    }

    /** Opens the question of the draft of a test. */
    private void editDraftQuestion(String title) {
        samigo.open(siteUrl);
        page.waitForLoadState();
        // Once restored, the published version may be listed before the draft.
        Locator draft = page.locator("[id='authorIndexForm:coreAssessments'] > tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(title))
            .filter(new Locator.FilterOptions().setHasNot(page.locator("span[class^='status_published_']")));
        draft.locator("button.dropdown-toggle").click();
        draft.locator("ul li a").filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*Edit\\s*$"))).click();
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
        page.locator("[id='assessmentForm:parts:0:parts:0:modify']").click();
        assertThat(page.locator("sakai-rubric-association")).isVisible();
    }

    private void assertDraftRubric(String title, String rubric) {
        editDraftQuestion(title);
        grading.assertRubricOptions(rubric, true, false);
        samigo.clickSubmit("Cancel");
    }

    /** The question of the draft uses no rubric, and can use another one. */
    private void assertDraftWithoutRubric(String title, String other) {
        editDraftQuestion(title);
        assertThat(page.locator("sakai-rubric-association #dont-associate-radio")).isChecked();
        rubrics.useRubric(other);
        assertThat(page.locator("select[name='rbcs-rubricslist'] option:checked")).containsText(other + " (");
        samigo.clickSubmit("Cancel");
    }
}
