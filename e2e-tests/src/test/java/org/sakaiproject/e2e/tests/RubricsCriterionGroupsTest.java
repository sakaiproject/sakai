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

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics 1 regression script, "Criterion Groups" sheet: adding, reordering, editing, copying and removing
 * criterion groups, copying a rubric with groups, also from the public rubrics, and weights with groups.
 */
class RubricsCriterionGroupsTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final String GROUP = "New Criterion Group";
    private static final String SHORT_DESCRIPTION = "<p>The criteria about the structure of the essay. They are graded together.</p>";
    private static final String LONG_DESCRIPTION = ("<p>" + "The criteria about the sources of the essay, how they are found,"
            + " quoted and listed in the bibliography. ".repeat(6) + "</p>").repeat(4);

    private RubricsToolUi rubrics;

    @Test
    void groupsOrganizeTheCriteria() throws IOException {
        // 1.01. A drag starts only when both of its ends are on the screen, so it's tall enough for the whole rubric.
        page.setViewportSize(1280, 2000);
        rubrics = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        rubrics.open(sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID)));
        Locator rubric = rubrics.addRubric("Organized 1");

        // 1.02 - 1.06: groups and criteria are added to the bottom of the rubric.
        addGroup(rubric);
        addCriterion(rubric, "Criterion 3");
        addGroup(rubric);
        addCriterion(rubric, "Criterion 4");
        addCriterion(rubric, "Criterion 5");
        addGroup(rubric);
        assertEquals(List.of("Criterion 1", "Criterion 2", GROUP, "Criterion 3", GROUP, "Criterion 4", "Criterion 5", GROUP),
                RubricsToolUi.criterionTitles(rubric));

        // 2.01: the last group to the top.
        rubrics.dragAbove(RubricsToolUi.handle(groups(rubric).last()),
                RubricsToolUi.titleColumn(rubrics.criterion(rubric, "Criterion 1")));
        assertEquals(List.of(GROUP, "Criterion 1", "Criterion 2", GROUP, "Criterion 3", GROUP, "Criterion 4", "Criterion 5"),
                RubricsToolUi.criterionTitles(rubric));

        // 2.02: Criterion 2 below the second group.
        rubrics.dragAbove(RubricsToolUi.handle(rubrics.criterion(rubric, "Criterion 2")),
                RubricsToolUi.titleColumn(rubrics.criterion(rubric, "Criterion 3")));
        assertEquals(List.of(GROUP, "Criterion 1", GROUP, "Criterion 2", "Criterion 3", GROUP, "Criterion 4", "Criterion 5"),
                RubricsToolUi.criterionTitles(rubric));

        // 3.01 - 3.02
        Locator editor = RubricsToolUi.openCriterionEditor(groups(rubric).nth(0));
        editor.locator("input[type='text']").fill("Group A");
        RubricsToolUi.cancel(editor);
        assertThat(groups(rubric).nth(0).locator("h4.criterion-title > div.ms-1")).hasText(GROUP);
        rubrics.renameCriterion(groups(rubric).nth(0), "Group 1");

        // 3.03
        editor = RubricsToolUi.openCriterionEditor(groups(rubric).nth(1));
        editor.locator("input[type='text']").fill("Group 2");
        RubricsToolUi.describe(editor, SHORT_DESCRIPTION);
        rubrics.saveCriterion(editor);

        // 3.04 - 3.05: the title takes 255 characters at most.
        editor = RubricsToolUi.openCriterionEditor(groups(rubric).nth(2));
        Locator title = editor.locator("input[type='text']");
        title.fill("");
        title.pressSequentially("x".repeat(260));
        assertEquals(255, title.inputValue().length());
        title.fill("Group 3");
        RubricsToolUi.describe(editor, LONG_DESCRIPTION);
        rubrics.saveCriterion(editor);
        assertEquals(List.of("Group 1", "Criterion 1", "Group 2", "Criterion 2", "Criterion 3", "Group 3", "Criterion 4", "Criterion 5"),
                RubricsToolUi.criterionTitles(rubric));
        String longText = description(rubrics.criterion(rubric, "Group 3")).innerText();

        // 3.06: the copy goes to the bottom, with the description.
        rubrics.saved(() -> rubrics.criterion(rubric, "Group 3").locator(".criterion-actions button.clone").click());
        assertThat(RubricsToolUi.criteria(rubric).last().locator("h4.criterion-title > div.ms-1")).hasText("Group 3 Copy");
        assertEquals(longText, description(rubrics.criterion(rubric, "Group 3 Copy")).innerText());

        // 3.07 - 3.10: removing Group 2, cancelled and then confirmed, leaves its criteria in Group 1.
        Locator group2 = rubrics.criterion(rubric, "Group 2");
        Locator remove = group2.locator(".criterion-actions sakai-item-delete");
        remove.locator("button").first().click();
        Locator confirmation = remove.locator(".modal");
        assertThat(confirmation).containsText("Are you sure you want to remove \"Group 2\" ?");
        confirmation.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel")).click();
        assertThat(confirmation).isHidden();
        assertThat(group2).hasCount(1);
        remove.locator("button").first().click();
        rubrics.saved(() -> confirmation.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Remove")).click());
        assertThat(group2).hasCount(0);
        List<String> organized = List.of("Group 1", "Criterion 1", "Criterion 2", "Criterion 3", "Group 3", "Criterion 4",
                "Criterion 5", "Group 3 Copy");
        assertEquals(organized, RubricsToolUi.criterionTitles(rubric));

        // 4.01 - 4.02: the copy keeps the groups. Its title editor opens by itself, so it's renamed there.
        rubric.locator(".actions button.clone").click();
        Locator copyEditor = page.locator("#site_rubrics sakai-rubric-edit .modal.show");
        assertThat(copyEditor.locator("input")).hasValue("Organized 1 Copy");
        assertThat(copyEditor.locator("input")).isFocused();
        copyEditor.locator("input").fill("Organized 2");
        rubrics.saved(() -> copyEditor.locator(".modal-footer button.btn-primary").click());
        assertThat(copyEditor).hasCount(0);
        Locator organized2 = rubrics.rubric("Organized 2");
        RubricsToolUi.expand(organized2);
        assertEquals(organized, RubricsToolUi.criterionTitles(organized2));

        // 4.03 - 4.04
        editor = RubricsToolUi.openCriterionEditor(rubrics.criterion(organized2, "Group 3"));
        assertThat(editor.locator("input[type='text']")).hasValue("Group 3");
        assertEquals(longText, editorText(editor));
        RubricsToolUi.cancel(editor);

        // 4.05 - 4.06: copied from the public rubrics. It's made private again at the end, so public rubrics don't
        // pile up on the server.
        Locator share = organized2.locator("button.share");
        rubrics.saved(share::click);
        try {
            String siteTitle = organized2.locator(".rubric-site-title").innerText();
            // Other public rubrics may fill the first page of the list, so the search narrows it.
            page.locator("#rubrics-search-bar").fill("Organized 2");
            Locator shared = page.locator("#shared_rubrics sakai-rubric-readonly")
                    .filter(new Locator.FilterOptions().setHas(page.locator(".rubric-name", new Page.LocatorOptions()
                            .setHasText(RubricsToolUi.exactly("Organized 2")))))
                    .filter(new Locator.FilterOptions().setHas(page.locator(".rubric-site-title", new Page.LocatorOptions()
                            .setHasText(RubricsToolUi.exactly(siteTitle)))));
            assertThat(shared).hasCount(1);
            // The public rubrics are collapsed at first.
            page.locator("#shared-rubrics-toggle").click();
            assertThat(page.locator("#shared_rubrics")).hasClass(Pattern.compile("^(?=.*\\bcollapse\\b)(?=.*\\bshow\\b)"));
            shared.locator(".actions .clone").click();
            Locator publicCopy = rubrics.rubric("Organized 2 Copy");
            assertThat(publicCopy).hasCount(1);
            page.locator("#rubrics-search-bar").fill("");
            RubricsToolUi.expand(publicCopy);
            assertEquals(organized, RubricsToolUi.criterionTitles(publicCopy));
            assertThat(description(rubrics.criterion(publicCopy, "Group 3"))).hasText(longText);

            // 5.01 - 5.02: weights for the criteria, not for the groups.
            Locator weighted = rubrics.rubric("Organized 2");
            rubrics.saved(() -> weighted.locator("button.weighted").click());
            assertThat(groups(weighted).locator(".weight-field")).hasCount(0);
            Locator criteria = RubricsToolUi.criteria(weighted).filter(new Locator.FilterOptions().setHas(page.locator(".weight-field")));
            assertThat(criteria).hasCount(5);
            assertThat(weight(criteria.nth(0))).hasValue("100");
            for (int i = 1; i < 5; i++) {
                assertThat(weight(criteria.nth(i))).hasValue("");
            }
            List<String> weights = List.of("10", "50", "10", "5", "25");
            Locator total = weighted.locator(".action-buttons .card .d-flex").first().locator("span").last();
            int sum = 100;
            for (int i = 0; i < weights.size(); i++) {
                // The rubric takes a typed weight half a second later, so each one is waited for in the total.
                sum += Integer.parseInt(weights.get(i)) - (i == 0 ? 100 : 0);
                weight(criteria.nth(i)).fill(weights.get(i));
                assertThat(total).hasText(sum + "%");
            }
            Locator save = weighted.locator("button.save-weights");
            assertThat(save).isEnabled();
            rubrics.saved(save::click);
            assertThat(weighted.locator(".sak-banner-success")).isVisible();
        } finally {
            page.locator("#rubrics-search-bar").fill("");
            rubrics.saved(() -> rubrics.rubric("Organized 2").locator("button.share").click());
        }

        // 6.01 - 6.02: the PDF export.
        rubrics.assertExportsPdf(rubrics.rubric("Organized 1"), "Organized 1.pdf");
    }

    /** Adds a criterion group, keeping its default title. */
    private void addGroup(Locator rubric) {
        Locator group = rubrics.addCriterion(rubric, true);
        assertThat(group).hasClass(Pattern.compile("\\bcriterion-group\\b"));
        RubricsToolUi.cancel(RubricsToolUi.criterionEditor(group));
        // The editor stops the row from being dragged while it's open, until it has faded out.
        assertThat(group).hasAttribute("draggable", "true");
    }

    private void addCriterion(Locator rubric, String title) {
        Locator editor = RubricsToolUi.criterionEditor(rubrics.addCriterion(rubric, false));
        editor.locator("input[type='text']").fill(title);
        rubrics.saveCriterion(editor);
        assertThat(RubricsToolUi.criteria(rubric).last()).hasAttribute("draggable", "true");
    }

    private static Locator groups(Locator rubric) {
        return RubricsToolUi.criteria(rubric).and(rubric.locator(".criterion-group"));
    }

    private static Locator description(Locator criterion) {
        return criterion.locator(".criterion-detail > p").first();
    }

    /** The text of the description in an open criterion editor. */
    private String editorText(Locator editor) {
        String html = (String) editor.locator("sakai-editor").evaluate("el => el.editor.getData()");
        Locator scratch = page.locator("body");
        return (String) scratch.evaluate("(body, html) => { const div = document.createElement('div'); div.innerHTML = html;"
                + " div.style.position = 'absolute'; body.append(div); const text = div.innerText; div.remove(); return text; }", html);
    }

    private static Locator weight(Locator criterion) {
        return criterion.locator(".weight-field input");
    }
}
