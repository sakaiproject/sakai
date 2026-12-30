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
import com.microsoft.playwright.options.LoadState;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The Gradebook regression script, tab "Rubrics": items graded with a rubric, with adjusted scores or hidden
 * from students, what the student sees of them, and rubric points in a Gradebook entered in percentages. The
 * rubric is Sakai's default one of {@link RubricsUi#MAX_POINTS} points; making it in the Rubrics tool is
 * checked by {@link RubricsTest}.
 */
class GradebookRubricsTest extends SakaiUiTestBase {

    private static final String RUBRICS_TOOL_ID = "sakai.rubrics";

    private GradebookUi gradebook;
    private AssignmentsUi members;
    private RubricsUi rubrics;
    private String id;

    @BeforeEach
    void logIn() {
        gradebook = new GradebookUi(page, sakai);
        members = new AssignmentsUi(page, sakai);
        rubrics = new RubricsUi(page);
        id = sakai.randomId();
        sakai.login("instructor1");
    }

    /** Adds an item of the rubric's points graded with it, with its options, and returns its id. */
    private String addRubricItem(String title, String points, String rubric, boolean adjustScores, boolean hidden) {
        Locator dialog = gradebook.openNewItem();
        gradebook.fillItem(dialog, GradebookUi.Item.of(title, points));
        dialog.locator("input[name='rbcs-associate'][value='1']").check();
        Locator list = dialog.locator("select[name='rbcs-rubricslist']");
        list.selectOption(list.locator("option").filter(new Locator.FilterOptions().setHasText(rubric)).first()
            .getAttribute("value"));
        dialog.locator("input[name='rbcs-config-fineTunePoints']").setChecked(adjustScores);
        dialog.locator("input[name='rbcs-config-hideStudentPreview']").setChecked(hidden);
        gradebook.saveItem(dialog);
        assertThat(gradebook.column(title).locator(".si-sakai-rubrics")).isVisible();
        return gradebook.itemId(title);
    }

    /** Opens Grade Rubric from the menu of a student's cell and returns its rubric. */
    private Locator gradeRubric(SakaiHelper.TestUser student, String itemId) {
        gradebook.filterStudents(student.username());
        gradebook.gearMenu(gradebook.cell(itemId), "Grade Rubric");
        return rubricDialog(student);
    }

    /** The rubric of the Grade Rubric dialog of a student. */
    private Locator rubricDialog(SakaiHelper.TestUser student) {
        Locator dialog = gradebook.dialog();
        assertThat(dialog.locator(".gb-modal-title")).hasText(Pattern.compile("^Grade Rubric for .*\\(" + student.username() + "\\)$"));
        Locator rubric = dialog.locator("sakai-rubric-grading");
        assertThat(rubric.locator(".criterion-ratings").first()).isVisible();
        return rubric;
    }

    /** Saves the rubric grading and checks the score it leaves in the cell. */
    private void saveRubric(String itemId, String score) {
        Locator dialog = gradebook.dialog();
        dialog.locator("#saverubric").click();
        assertThat(dialog).isHidden();
        assertThat(GradebookUi.value(gradebook.cell(itemId))).hasText(score);
    }

    /** Rubrics 1.04-3.03. */
    @Test
    void itemsAreGradedWithTheirRubricAndStudentsSeeTheVisibleOnes() {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID, RUBRICS_TOOL_ID));
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-rubric", "Student")) {
            String rubric = "Rubric 1 " + id;
            rubrics.createRubric(siteUrl, rubric);
            String points = String.valueOf(RubricsUi.MAX_POINTS);

            // 1.04-1.06
            gradebook.open(siteUrl);
            Locator dialog = gradebook.openNewItem();
            dialog.locator("input[name='rbcs-associate'][value='1']").check();
            dialog.getByText("Preview Rubric").click();
            Locator preview = page.locator("#rubric-preview");
            assertThat(preview.locator("sakai-rubric-student h3")).containsText(rubric);
            assertThat(preview.locator(".criterion-ratings")).hasCount(2);
            preview.locator(".btn-close").click();
            assertThat(preview).isHidden();
            dialog.locator("button[name$='cancel']").click();
            assertThat(dialog).isHidden();
            String first = addRubricItem("GB1 " + id, points, rubric, false, false);

            // 1.07-1.08
            String second = addRubricItem("GB2 " + id, points, rubric, true, false);
            String third = addRubricItem("GB3 " + id, points, rubric, false, true);

            // 2.01-2.03: 2 and 15 points, with a comment. Loading the page again drops the popover of the new item.
            gradebook.open(siteUrl);
            gradebook.filterStudents(student.username());
            Locator toggle = gradebook.cell(first).locator("button.dropdown-toggle");
            toggle.dispatchEvent("click");
            assertThat(page.locator(".dropdown-menu.show a.dropdown-item"))
                .hasText(new String[] {"Grade Rubric", "Grade Log", "Add/Edit Comment", "Excuse/Include Grade"});
            page.locator(".dropdown-menu.show a.dropdown-item").getByText("Grade Rubric").dispatchEvent("click");
            Locator grading = rubricDialog(student);
            assertThat(grading.locator(".fine-tune-points")).hasCount(0);
            RubricsUi.rate(grading, 0, 2);
            RubricsUi.rate(grading, 1, 3);
            rubrics.comment(grading, 0, "Clear thesis");
            assertThat(grading.locator("#sakai-rubrics-total-points")).hasText("17");
            saveRubric(first, "17");

            // 2.04-2.05: 1 and 10 points, the second adjusted to 12.
            grading = gradeRubric(student, second);
            assertThat(grading.locator(".fine-tune-points")).hasCount(2);
            RubricsUi.rate(grading, 0, 1);
            RubricsUi.rate(grading, 1, 2);
            Locator adjusted = grading.locator(".fine-tune-points").nth(1);
            adjusted.fill("5abc");
            assertThat(grading.locator("#sakai-rubrics-total-points")).hasText("11");
            adjusted.fill("12");
            assertThat(grading.locator(".points-display").nth(1)).hasClass(Pattern.compile("\\bstrike\\b"));
            assertThat(grading.locator(".points-display").nth(0)).not().hasClass(Pattern.compile("\\bstrike\\b"));
            assertThat(grading.locator("#sakai-rubrics-total-points")).hasText("13");
            saveRubric(second, "13");

            // 2.06
            grading = gradeRubric(student, third);
            RubricsUi.rate(grading, 0, 2);
            RubricsUi.rate(grading, 1, 4);
            saveRubric(third, "22");

            // 3.01-3.03
            sakai.login(student.username());
            Locator summary = gradebook.openSummary(siteUrl);
            Locator rows = summary.locator("#gradeSummaryTable tbody tr");
            Locator rubricButtons = summary.locator("sakai-rubric-student-button a:visible");
            assertThat(rubricButtons).hasCount(2);
            assertThat(rows.filter(new Locator.FilterOptions().setHasText("GB3 " + id))
                .locator("sakai-rubric-student-button a:visible")).hasCount(0);
            Locator row = rows.filter(new Locator.FilterOptions().setHasText("GB1 " + id));
            row.locator("sakai-rubric-student-button a").first().click();
            preview = page.locator("#rubric-preview");
            Locator shown = preview.locator("sakai-rubric-student");
            assertThat(shown.locator(".criterion-ratings").first()).isVisible();
            RubricsUi.assertRated(shown, 2, 3);
            Locator comment = shown.locator("sakai-rubric-student-comment").first();
            assertThat(comment.locator("i.bi-chat-fill")).isVisible();
            comment.locator("button[data-bs-toggle='dropdown']").click();
            assertThat(comment.locator(".rubric-comment-body")).containsText("Clear thesis");
            preview.locator(".btn-close").click();
            assertThat(preview).isHidden();
        }
    }

    /** Rubrics 4.01-4.04. */
    @Test
    void rubricPointsAreConvertedToPercentages() {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID, RUBRICS_TOOL_ID));
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-rubric-pct", "Student")) {
            String rubric = "Rubric 2 " + id;
            rubrics.createRubric(siteUrl, rubric);

            // 4.01
            gradebook.open(siteUrl);
            gradebook.menu("Settings");
            Locator entry = gradebook.settingsSection("Grade Entry");
            entry.getByLabel("Percentages", new Locator.GetByLabelOptions().setExact(true)).check();
            page.waitForLoadState(LoadState.NETWORKIDLE);
            gradebook.saveSettings();
            gradebook.menu("Grades");

            // 4.02-4.04: 1 and 10 of the 22 points are 50%.
            String item = addRubricItem("Item 1 " + id, "10", rubric, false, false);
            gradebook.open(siteUrl);
            Locator grading = gradeRubric(student, item);
            RubricsUi.rate(grading, 0, 1);
            RubricsUi.rate(grading, 1, 2);
            // The rubric shows its total as the percentage too.
            assertThat(grading.locator("#sakai-rubrics-total-points")).hasText(Pattern.compile("^\\s*50\\s*%\\s*$"));
            saveRubric(item, "50%");

            // A rubric with no possible points cannot supply a percentage.
            String zeroRubric = "Zero " + id;
            rubrics.createRubric(siteUrl, zeroRubric, new double[3], new double[5]);
            String empty = addRubricItem("No points " + id, "10", zeroRubric, false, false);
            gradebook.open(siteUrl);
            grading = gradeRubric(student, empty);
            RubricsUi.rate(grading, 0, 0);
            assertThat(grading.locator("#sakai-rubrics-total-points")).hasText("—");
            saveRubric(empty, "");
        }
    }
}
