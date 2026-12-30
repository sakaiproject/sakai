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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.deque.html.axecore.playwright.AxeBuilder;
import com.deque.html.axecore.results.AxeResults;
import com.deque.html.axecore.results.CheckedNode;
import com.deque.html.axecore.results.Rule;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.LoadState;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class GradebookTest extends SakaiUiTestBase {

    private static String sakaiUrl;

    @Test
    @Order(1)
    void canCreateNewCourse() {
        sakai.login("instructor1");
        sakaiUrl = sakai.createCourse("instructor1", List.of("sakai\\.gradebookng", "sakai\\.rubrics"));
    }

    @Test
    @Order(2)
    void canCreateGradebookCategories() {
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Gradebook");

        page.locator(".navIntraTool a").filter(new Locator.FilterOptions().setHasText("Settings")).first().click();
        ElementHandle categoriesPanel = page.locator("#settingsCategories").elementHandle();
        page.locator(".accordion button").filter(new Locator.FilterOptions().setHasText("Categories")).first().click();
        // Bootstrap reveals the old panel before Wicket replaces it via AJAX.
        page.waitForFunction("panel => !panel.isConnected", categoriesPanel);
        categoriesPanel.dispose();

        assertThat(page.locator("#settingsCategories input[type=\"radio\"]:visible")).hasCount(3);

        Locator weightedCategoryOption = page.getByLabel("Categories & weighting", new Page.GetByLabelOptions().setExact(true));
        assertThat(weightedCategoryOption).isVisible();
        weightedCategoryOption.check();
        assertThat(weightedCategoryOption).isChecked();

        page.locator(".gb-category-row input[name$=\"name\"]").first().fill("A");
        page.locator(".gb-category-weight input[name$=\"weight\"]").first().fill("100");

        page.locator(".act button.active").first().click();
        assertThat(page.getByText("The settings were successfully updated", new Page.GetByTextOptions().setExact(true))).isVisible();
    }

    @Test
    void quickEntrySavesOnTheFirstUpdateClick() {
        sakai.login("instructor1");
        String siteUrl = sakai.createEmptyCourse("instructor1", "sakai.gradebookng");
        sakai.addMemberToSite(siteUrl, "student0011", "Student");
        page.navigate(siteUrl);
        sakai.toolClick("Gradebook");

        String itemTitle = "Quick Entry item";
        page.locator("button.gb-add-gradebook-item-button").click();
        Locator dialog = page.locator(".gb-modal-dialog:visible");
        dialog.locator("input[name$='title']").fill(itemTitle);
        dialog.locator("input[name$='points']").fill("100");
        dialog.locator("button.gb-create-or-save").click();
        assertThat(dialog).isHidden();

        Locator column = page.locator(".tabulator-col[data-assignment-id]")
            .filter(new Locator.FilterOptions().setHasText(itemTitle));
        // Gradebook selects the first score cell after rendering the new column.
        String assignmentId = column.getAttribute("data-assignment-id");
        Locator firstCell = page.locator(".tabulator-cell[data-assignment-id='" + assignmentId + "']").first();
        GradebookUi.assertSelected(firstCell);
        // Tabulator takes a mouse press on a header as the start of a column move, so the menu is opened and
        // followed with a click event alone.
        column.locator(".dropdown-toggle").dispatchEvent("click");
        Locator quickEntry = column.locator(".dropdown-menu.show .gb-quick-entry");
        assertThat(quickEntry).isVisible();
        quickEntry.dispatchEvent("click");
        Locator form = page.locator("#gbQuickEntryForm");
        Locator grade = form.locator("input.enabledGrade").first();
        Locator update = form.locator("#quickentrySubmit");

        assertThat(grade).isVisible();
        sakai.waitForPortalFocus();
        assertThat(update).isDisabled();
        grade.pressSequentially("84");
        assertThat(grade).hasValue("84");
        assertThat(grade).isFocused();
        assertThat(update).isEnabled();
        update.click();
        assertThat(page.getByText("Scores for item " + itemTitle + " have been updated in Quick Entry.")).isVisible();
        assertThat(grade).hasValue("84");
    }

    @Test
    @Order(10)
    void canSwitchBetweenDropAndKeepRulesInOneEdit() {
        sakai.login("instructor1");
        page.navigate(sakai.createFreshCourse("instructor1", List.of("sakai\\.gradebookng")));
        sakai.toolClick("Gradebook");
        page.locator(".navIntraTool a").filter(new Locator.FilterOptions().setHasText("Settings")).first().click();

        ElementHandle categoriesPanel = page.locator("#settingsCategories").elementHandle();
        page.locator(".accordion button").filter(new Locator.FilterOptions().setHasText("Categories")).first().click();
        page.waitForFunction("panel => !panel.isConnected", categoriesPanel);
        categoriesPanel.dispose();
        page.getByLabel("Categories only", new Page.GetByLabelOptions().setExact(true)).check();

        Locator category = page.locator(".gb-category-row").first();
        Locator dropHighest = category.locator(".gb-category-drophighest input");
        Locator dropLowest = category.locator(".gb-category-droplowest input");
        Locator keepHighest = category.locator(".gb-category-keephighest input");
        for (String rule : List.of("Drop highest", "Drop lowest", "Keep highest")) {
            ElementHandle row = category.elementHandle();
            page.getByLabel(rule, new Page.GetByLabelOptions().setExact(true)).check();
            page.waitForFunction("row => !row.isConnected", row);
            row.dispose();
        }

        category.locator("input[name$='name']").fill("Quizzes");
        dropHighest.fill("-1");
        page.waitForResponse(response -> response.url().contains("categoryDropHighest") && response.ok(),
                () -> dropHighest.press("Tab"));
        dropLowest.fill("1");
        page.waitForResponse(response -> response.url().contains("categoryDropLowest") && response.ok(),
                () -> dropLowest.press("Tab"));

        assertThat(keepHighest).isEditable();
        keepHighest.fill("3");
        keepHighest.press("Tab");
        assertThat(dropHighest).hasValue("0");
        assertThat(dropLowest).hasValue("0");
        assertThat(keepHighest).hasValue("3");

        dropLowest.fill("1");
        dropLowest.press("Tab");
        assertThat(keepHighest).hasValue("0");
        assertThat(dropLowest).hasValue("1");

        dropHighest.fill("invalid");
        page.waitForResponse(response -> response.url().contains("categoryDropHighest") && response.ok(),
                () -> dropHighest.press("Tab"));
        assertThat(dropHighest).hasValue("invalid");
        keepHighest.fill("3");
        keepHighest.press("Tab");
        assertThat(dropHighest).hasValue("0");
        assertThat(dropLowest).hasValue("0");

        // Submit conflicting values without the field-change requests clearing either rule.
        dropLowest.evaluate("field => field.value = '1'");
        page.locator(".act button.active").first().click();
        assertThat(page.getByText("The combination of drop highest, drop lowest and keep highest was invalid.",
                new Page.GetByTextOptions().setExact(true))).isVisible();

        keepHighest.evaluate("field => field.value = '0'");
        page.locator(".act button.active").first().click();
        assertThat(page.getByText("The settings were successfully updated", new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(dropLowest).hasValue("1");
    }

    @Test
    @Order(3)
    void canCreateGradebookItems() throws Exception {
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Gradebook");

        Locator dialog = page.locator(".gb-modal-dialog:visible, dialog:visible, div[role=\"dialog\"]:visible, .wicket-modal:visible, .modal:visible").first();
        Locator addButton = page.locator("button.gb-add-gradebook-item-button").first();

        page.waitForLoadState(LoadState.DOMCONTENTLOADED);

        page.waitForFunction("() => Boolean(window.Wicket && window.Wicket.Ajax)");
        addButton.click();
        assertThat(dialog).isVisible();
        // The dialog focuses its first field 500 ms after opening; wait for it before moving focus
        assertThat(dialog.locator("input[name$=\"title\"]")).isFocused();

        Locator closeLink = dialog.locator(".gb-modal-close");
        String originalTheme = page.locator("html").getAttribute("class");
        try (AutoCloseable cleanup = () -> {
            page.locator("html").evaluate("(element, originalTheme) => { if (originalTheme === null) element.removeAttribute('class'); else element.setAttribute('class', originalTheme); }", originalTheme);
        }) {
            for (String theme : List.of("light", "dark")) {
                page.locator("html").evaluate("(element, theme) => { element.classList.remove('sakaiUserTheme-light', 'sakaiUserTheme-dark'); element.classList.add('sakaiUserTheme-' + theme); }", theme);
                String headerColor = (String) dialog.locator(".gb-modal-titlebar")
                    .evaluate("element => getComputedStyle(element).color");
                assertThat(closeLink).hasCSS("color", headerColor);
                assertThat(closeLink).hasCSS("opacity", "1");
                closeLink.hover();
                assertThat(closeLink).hasCSS("color", headerColor);
                closeLink.focus();
                assertThat(closeLink).isFocused();
                assertThat(closeLink).hasCSS("color", headerColor);
            }
        }

        Locator cancelButton = dialog.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName(Pattern.compile("Cancel|Close", Pattern.CASE_INSENSITIVE))).first();
        if (cancelButton.count() > 0) {
            cancelButton.click(new Locator.ClickOptions().setForce(true));
        }
    }

    @Test
    @Order(4)
    void canNavigateToNextStudent() throws Exception {
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Gradebook");

        Locator students = page.locator(".gb-view-grade-summary");
        assertThat(students.nth(1)).isVisible();
        String nextStudentId = students.nth(1).locator("xpath=ancestor::*[@data-student-id][1]")
            .getAttribute("data-student-id");
        students.first().click();
        Locator dialog = page.locator(".gb-modal-dialog:visible");
        assertThat(dialog).hasAttribute("role", "dialog");
        dialog.locator(".gb-summary-next-student").click();
        assertThat(dialog.locator("[data-studentid]").first()).hasAttribute("data-studentid", nextStudentId);
        int originalWidth = page.viewportSize().width;
        int originalHeight = page.viewportSize().height;
        try (AutoCloseable cleanup = () -> {
            page.setViewportSize(originalWidth, originalHeight);
        }) {
            for (int width : List.of(1280, 640)) {
                page.setViewportSize(width, originalHeight);
                assertTrue((Boolean) dialog.evaluate("element => { "
                    + "const navigation = element.querySelector('.gb-summary-previous-student').getBoundingClientRect(); "
                    + "const done = element.querySelector('.gb-summary-close').getBoundingClientRect(); "
                    + "return done.top - navigation.bottom >= 8; }"),
                    "Student navigation and Done should have space between them at width " + width);
                assertTrue((Boolean) dialog.evaluate("element => { "
                    + "const content = element.querySelector('.gb-grade-summary-content').getBoundingClientRect(); "
                    + "const print = element.querySelector('.gb-summary-print').getBoundingClientRect(); "
                    + "const tabs = element.querySelector('.tabpanel').getBoundingClientRect(); "
                    + "return print.bottom <= tabs.top + 2 && Math.abs(print.right - content.right) <= 2; }"),
                    "Print should be above the tabs and aligned to the right at width " + width);
            }
        }
        dialog.locator(".gb-summary-close").click();
        assertThat(dialog).isHidden();
    }

    @Test
    @Order(5)
    void courseGradePreviewHasAccessibleContrast() {
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Gradebook");

        page.locator(".navIntraTool a")
            .filter(new Locator.FilterOptions().setHasText("Settings"))
            .first()
            .click();

        Locator gradeReleaseButton = page.locator(".accordion button")
            .filter(new Locator.FilterOptions().setHasText("Grade Release Rules"))
            .first();
        assertThat(gradeReleaseButton).isVisible();
        if (!"true".equals(gradeReleaseButton.getAttribute("aria-expanded"))) {
            ElementHandle releasePanel = page.locator("#settingsGradeRelease").elementHandle();
            gradeReleaseButton.click();
            // Bootstrap reveals the old panel before Wicket replaces it via AJAX.
            page.waitForFunction("panel => !panel.isConnected", releasePanel);
            releasePanel.dispose();
        }

        Locator displayCourseGrade = page.getByLabel("Display final course grade to students",
            new Page.GetByLabelOptions().setExact(true));
        displayCourseGrade.check();
        assertThat(displayCourseGrade).isChecked();

        Locator preview = page.locator("#settingsGradeRelease .form-group")
            .filter(new Locator.FilterOptions().setHasText("Preview"))
            .locator("span")
            .nth(1);
        assertThat(preview).isVisible();

        page.evaluate("() => document.documentElement.classList.add('sakaiUserTheme-dark')");
        assertThat(preview).isVisible();
        assertNoAxeContrastViolations("dark mode");

        page.evaluate("() => document.documentElement.classList.remove('sakaiUserTheme-dark')");
        assertNoAxeContrastViolations("light mode");
    }

    @Test
    @Order(6)
    void rubricPreviewOpensAboveStudentSummary() {
        String rubricTitle = "Summary rubric " + System.currentTimeMillis();
        String itemTitle = "Rubric item " + System.currentTimeMillis();
        sakai.createRubric("instructor1", sakaiUrl);
        page.locator("input[title=\"Rubric Title\"]:visible").fill(rubricTitle);
        page.locator("sakai-rubric-edit .modal.show .modal-footer .btn-primary").click();
        assertThat(page.locator("sakai-rubric .rubric-name")
            .filter(new Locator.FilterOptions().setHasText(rubricTitle))).hasText(rubricTitle);

        sakai.toolClick("Gradebook");
        page.locator("button.gb-add-gradebook-item-button").click();
        Locator dialog = page.locator(".gb-modal-dialog:visible");
        dialog.locator("input[name$=\"title\"]").fill(itemTitle);
        dialog.locator("input[name$=\"points\"]").fill("100");
        dialog.locator("input[name=rbcs-associate][value=\"1\"]").check();
        Locator rubricSelector = dialog.locator("select[name=rbcs-rubricslist]");
        rubricSelector.selectOption(rubricSelector.locator("option")
            .filter(new Locator.FilterOptions().setHasText(rubricTitle)).getAttribute("value"));
        dialog.locator("button.gb-create-or-save").click();
        assertThat(dialog).isHidden();

        // Reproduce Enter on a summary link while the newly created score cell is selected.
        Locator newColumn = page.locator(".tabulator-col[data-assignment-id]")
            .filter(new Locator.FilterOptions().setHasText(itemTitle));
        assertThat(newColumn).isVisible();
        String assignmentId = newColumn.getAttribute("data-assignment-id");
        Locator newCell = page.locator(".tabulator-cell[data-assignment-id=\"" + assignmentId + "\"]").first();
        assertThat(newCell).hasClass(Pattern.compile(".*tabulator-range-only-cell-selected.*"));
        page.locator(".gb-view-grade-summary").first().press("Enter");
        Locator summary = page.locator(".gb-modal-dialog:visible");
        assertThat(summary).isVisible();
        assertThat(summary.locator("button.gb-summary-print")).isVisible();
        // Wait for the modal's initial focus before focusing the rubric opener.
        assertThat(summary.locator(".gb-grade-summary-content :focus")).isVisible();
        Locator rubricLink = summary.locator("tr").filter(new Locator.FilterOptions().setHasText(itemTitle))
            .locator("sakai-rubric-student-button a");
        // Establish the opener's focus before checking that closing the preview restores it.
        rubricLink.focus();
        assertThat(rubricLink).isFocused();
        rubricLink.press("Enter");
        Locator preview = page.locator("#rubric-preview");
        assertThat(preview).isVisible();
        assertThat(preview.locator("sakai-rubric-student h3")).hasText(rubricTitle);
        assertThat(summary.locator("xpath=..")).hasAttribute("inert", "");
        // A normal click verifies that the summary overlay does not intercept the rubric.
        preview.locator(".btn-close").click();
        assertThat(preview).isHidden();
        assertThat(summary).isVisible();
        assertThat(rubricLink).isFocused();
        summary.locator(".gb-summary-close").click();
        assertThat(summary).isHidden();
    }

    @Test
    @Order(7)
    void canCancelAndConfirmBulkItemDeletion() {
        sakai.login("instructor1");
        GradebookUi gradebook = new GradebookUi(page, sakai);
        gradebook.open(sakaiUrl);

        String itemTitle = "Bulk deletion " + System.currentTimeMillis();
        Locator newItem = gradebook.openNewItem();
        newItem.locator("input[name$='title']").fill(itemTitle);
        newItem.locator("input[name$='points']").fill("100");
        gradebook.saveItem(newItem);
        assertThat(gradebook.column(itemTitle)).isVisible();

        Locator dialog = gradebook.bulkEdit();
        Locator itemRow = GradebookUi.bulkEditRow(dialog, itemTitle);
        itemRow.locator(".deleteBox").check();
        dialog.locator("#gb-bulk-edit-fake-submit").click();
        Locator confirmation = page.locator(".gb-bulk-edit-confirmation");
        assertThat(confirmation).isVisible();
        confirmation.locator(".gb-bulk-edit-cancel").click();
        assertThat(confirmation).hasCount(0);
        assertThat(itemRow.locator(".deleteBox")).isChecked();
        assertThat(page.locator(".modal-backdrop")).hasCount(0);

        dialog.locator("#gb-bulk-edit-fake-submit").click();
        assertThat(confirmation).isVisible();
        confirmation.locator(".gb-bulk-edit-continue").click();
        assertThat(dialog).isHidden();
        assertThat(page.locator(".tabulator-col")
            .filter(new Locator.FilterOptions().setHasText(itemTitle))).hasCount(0);
        assertThat(page.locator(".modal-backdrop")).hasCount(0);
    }

    @Test
    @Order(8)
    void clearingTheStudentFilterRestoresAllStudents() {
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Gradebook");
        Locator filter = page.locator("#studentFilterInput");
        Locator students = page.locator(".gb-view-grade-summary");
        assertThat(students.nth(1)).isVisible();
        int all = students.count();

        filter.fill("student0011");
        filter.press("Enter");
        assertThat(students).hasCount(1);
        assertThat(filter).hasValue("student0011");

        // deleting the text, as the native clear button does, shows every student again
        filter.fill("");
        assertThat(students).hasCount(all);
    }

    @Test
    @Order(9)
    void studentCellKeyboardDoesNotThrowOrOpenSummaryTwice() {
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Gradebook");
        List<String> errors = new ArrayList<>();
        List<String> summaryRequests = new ArrayList<>();
        page.onPageError(errors::add);
        page.onRequest(request -> {
            if (request.url().contains("viewGradeSummary")) {
                summaryRequests.add(request.url());
            }
        });

        Locator studentCell = page.locator(".tabulator-cell").filter(new Locator.FilterOptions()
            .setHas(page.locator(".gb-view-grade-summary"))).first();
        // Select the cell's padding without activating its summary link.
        studentCell.click(new Locator.ClickOptions().setPosition(2, 2));
        assertThat(studentCell).hasClass(Pattern.compile(".*tabulator-range-only-cell-selected.*"));
        studentCell.press("Space");
        assertTrue(errors.isEmpty(), "Space on a student cell must not throw: " + errors);
        assertThat(page.locator(".dropdown-menu.show")).hasCount(0);

        studentCell.press("Enter");
        Locator summary = page.locator(".gb-modal-dialog:visible");
        assertThat(summary).isVisible();
        // Count the actual AJAX requests after both keyboard handling and modal loading finish.
        page.waitForLoadState(LoadState.NETWORKIDLE);
        assertEquals(1, summaryRequests.size(), "One Enter must request one student summary");
        summary.locator(".gb-summary-close").click();
        assertThat(summary).isHidden();

        Locator scoreCell = page.locator(".tabulator-cell.tabulator-editable").first();
        int scoreColumn = Integer.parseInt(scoreCell.getAttribute("data-col-index"));
        // The click or some arrow presses can be lost while the closed summary hands the focus back to the grid.
        sakai.retryUntil(() -> {
            studentCell.click(new Locator.ClickOptions().setPosition(2, 2));
            for (int column = 0; column < scoreColumn; column++) {
                page.keyboard().press("ArrowRight");
            }
        }, () -> assertThat(scoreCell).hasClass(Pattern.compile(".*tabulator-range-only-cell-selected.*"),
            new LocatorAssertions.HasClassOptions().setTimeout(SakaiHelper.RETRY_CHECK_TIMEOUT_MS)));
        assertThat(scoreCell).isFocused();
        page.keyboard().press("Space");
        assertThat(scoreCell.locator(".dropdown-toggle")).hasAttribute("aria-expanded", "true");
        assertTrue(errors.isEmpty(), "Score-cell menus must still work: " + errors);
    }

    private void assertNoAxeContrastViolations(String theme) {
        AxeResults results = new AxeBuilder(page)
            .include("#settingsGradeRelease")
            .withRules(List.of("color-contrast"))
            .analyze();

        assertTrue(results.violationFree(),
            "Grade Release Rules should have no axe color-contrast violations in " + theme
                + System.lineSeparator() + formatAxeViolations(results.getViolations()));
    }

    private String formatAxeViolations(List<Rule> violations) {
        return violations.stream()
            .map(rule -> rule.getId() + ": " + rule.getHelp() + System.lineSeparator()
                + rule.getNodes().stream()
                    .map(this::formatAxeNode)
                    .collect(Collectors.joining(System.lineSeparator())))
            .collect(Collectors.joining(System.lineSeparator()));
    }

    private String formatAxeNode(CheckedNode node) {
        return "  " + node.getTarget() + " - " + node.getFailureSummary();
    }
}
