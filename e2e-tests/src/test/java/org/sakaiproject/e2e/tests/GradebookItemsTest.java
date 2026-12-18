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

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.LoadState;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Sections 1 to 3 of the Gradebook regression script, tab "Grades Screen - Basic - Cat &amp; Weight":
 * categories and weighting, the items and their extra credit, release and course grade options, and
 * editing and deleting them.
 */
class GradebookItemsTest extends SakaiUiTestBase {

    private static final String CAT1 = "Cat1";
    private static final String CAT2 = "Cat2";
    private static final String CAT_EC = "Cat-EC";

    /** A course whose Gradebook has the script's categories; each test grades its own students. */
    private static String siteUrl;

    private GradebookUi gradebook;
    private AssignmentsUi members;

    @BeforeEach
    void openCourse() {
        gradebook = new GradebookUi(page, sakai);
        members = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
        if (siteUrl == null) {
            String url = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
            gradebook.open(url);
            gradebook.categories("Categories & weighting", GradebookUi.Category.of(CAT1, "25"),
                GradebookUi.Category.of(CAT2, "75"), GradebookUi.Category.extraCredit(CAT_EC, "25"));
            siteUrl = url;
        }
        gradebook.open(siteUrl);
    }

    /** 1.01-1.07. */
    @Test
    void weightedCategoriesMustAddUpToOneHundredPercent() {
        gradebook.open(sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID)));
        gradebook.menu("Settings");
        Locator panel = gradebook.settingsSection("Categories");
        assertThat(panel.locator("input[type=radio] + label, label:has(input[type=radio])")).hasText(new String[] {
            "No categories", "Categories only", "Categories & weighting"});

        page.getByLabel("Categories & weighting", new Page.GetByLabelOptions().setExact(true)).check();
        assertThat(panel.locator(".gb-category-row input[name$=':weight']").first()).isVisible();
        page.locator(".act button.active").first().click();
        assertThat(page.locator("li.feedbackPanelERROR")).hasText("Weightings for the categories must equal 100%");

        gradebook.categories("Categories & weighting", GradebookUi.Category.of(CAT1, "25"),
            GradebookUi.Category.of(CAT2, "75"), GradebookUi.Category.extraCredit(CAT_EC, "25"));
        assertThat(gradebook.settingsSection("Categories").locator(".sak-banner-success-inline")).hasText("100%");
    }

    /** 1.09-1.11 and 2.01-2.03. */
    @Test
    void newItemNeedsATitleAndPoints() {
        Locator dialog = gradebook.openNewItem();
        Locator create = dialog.locator("button.gb-create-or-save");
        create.click();
        assertThat(gradebook.dialogErrors(dialog)).hasText(new String[] {
            "Title required and must be unique.", "Points required and must be a number greater than zero."});

        dialog.locator("input[name$='title']").fill("Only a title " + sakai.randomId());
        create.click();
        assertThat(gradebook.dialogErrors(dialog)).hasText(new String[] {
            "Points required and must be a number greater than zero."});

        dialog.locator("input[name$='title']").fill("");
        dialog.locator("input[name$='points']").fill("10");
        create.click();
        assertThat(gradebook.dialogErrors(dialog)).hasText(new String[] {"Title required and must be unique."});

        dialog.getByText("Cancel", new Locator.GetByTextOptions().setExact(true)).click();
        assertThat(dialog).isHidden();
    }

    /** 1.12-1.14 and 2.04-2.06. */
    @Test
    void extraCreditTakesTheCourseGradeAboveOneHundredPercent() {
        String id = sakai.randomId();
        try (SakaiHelper.TestUser first = members.newMember(siteUrl, "gb-items-ec1", "Student");
                SakaiHelper.TestUser second = members.newMember(siteUrl, "gb-items-ec2", "Student")) {
            gradebook.open(siteUrl);
            String title = "Full credit " + id;
            Locator dialog = gradebook.openNewItem();
            gradebook.fillItem(dialog, GradebookUi.Item.of(title, "10").inCategory(CAT1));
            Locator due = dialog.locator("input[type=date]");
            due.fill("2030-06-15");
            due.dispatchEvent("change");
            gradebook.saveItem(dialog);
            String item = gradebook.itemId(title);

            dialog = gradebook.editItem(title);
            assertThat(dialog.locator("input[name$='points']")).hasValue("10");
            assertThat(dialog.locator("input[type=date]")).hasValue("2030-06-15");
            assertThat(dialog.locator("select[name$='category'] option:checked")).containsText(CAT1);
            assertThat(dialog.locator("input[name$='released']")).isChecked();
            assertThat(dialog.locator("input[name$='counted']")).isChecked();
            dialog.getByText("Cancel", new Locator.GetByTextOptions().setExact(true)).click();
            assertThat(dialog).isHidden();

            gradebook.grade(first.username(), item, "10");
            assertThat(gradebook.courseGrade()).containsText("(100%)");

            String extraCredit = "Extra credit " + id;
            String extraCreditItem = gradebook.addItem(GradebookUi.Item.of(extraCredit, "10").inCategory(CAT1).asExtraCredit());
            assertThat(gradebook.column(extraCredit).locator(".gb-flag-extra-credit")).hasCount(1);
            gradebook.grade(first.username(), extraCreditItem, "5");
            double withExtraCredit = gradebook.coursePercentage();
            assertTrue(withExtraCredit > 100, () -> "Course grade with an extra credit item: " + withExtraCredit);

            String inExtraCreditCategory = "In Cat-EC " + id;
            String categoryItem = gradebook.addItem(GradebookUi.Item.of(inExtraCreditCategory, "10").inCategory(CAT_EC));
            assertThat(gradebook.column(inExtraCreditCategory).locator(".gb-category .gb-flag-extra-credit")).hasCount(1);
            // Loading the page again drops the scroll to the new item and its popover, which can hide the first item.
            gradebook.open(siteUrl);
            gradebook.grade(second.username(), item, "10");
            assertThat(gradebook.courseGrade()).containsText("(100%)");
            gradebook.grade(second.username(), categoryItem, "10");
            double withCategory = gradebook.coursePercentage();
            assertTrue(withCategory > 100, () -> "Course grade with an extra credit category: " + withCategory);
        }
    }

    /** 1.15-1.16, 2.07-2.08 and 3.10. */
    @Test
    void bulkEditHidesItemsAndLeavesThemOutOfTheCourseGrade() {
        String id = sakai.randomId();
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-items-bulk", "Student")) {
            gradebook.open(siteUrl);
            String full = "Bulk full " + id;
            String half = "Bulk half " + id;
            String fullItem = gradebook.addItem(GradebookUi.Item.of(full, "10").inCategory(CAT1));
            String halfItem = gradebook.addItem(GradebookUi.Item.of(half, "10").inCategory(CAT2));
            gradebook.grade(student.username(), fullItem, "10");
            gradebook.grade(student.username(), halfItem, "5");
            // 25% of 100% and 75% of 50%.
            assertEquals(62.5, gradebook.coursePercentage(), 0.01);

            Locator dialog = gradebook.bulkEdit();
            GradebookUi.bulkEditRow(dialog, full).locator("input.release").uncheck();
            GradebookUi.bulkEditRow(dialog, half).locator("input.include").uncheck();
            gradebook.saveBulkEdit(dialog);
            assertThat(gradebook.column(full).locator(".gb-flag-not-released")).hasCount(1);
            assertThat(gradebook.column(half).locator(".gb-flag-not-counted")).hasCount(1);
            gradebook.filterStudents(student.username());
            assertEquals(100, gradebook.coursePercentage(), 0.01);

            dialog = gradebook.bulkEdit();
            GradebookUi.bulkEditRow(dialog, full).locator("input.release").check();
            GradebookUi.bulkEditRow(dialog, full).locator("input.include").uncheck();
            GradebookUi.bulkEditRow(dialog, half).locator("input.include").check();
            gradebook.saveBulkEdit(dialog);
            assertThat(gradebook.column(full).locator(".gb-flag-released")).hasCount(1);
            assertThat(gradebook.column(full).locator(".gb-flag-not-counted")).hasCount(1);
            assertThat(gradebook.column(half).locator(".gb-flag-counted")).hasCount(1);
            gradebook.filterStudents(student.username());
            assertEquals(50, gradebook.coursePercentage(), 0.01);
        }
    }

    /** 1.17-1.19. */
    @Test
    void createAnotherKeepsTheDialogOpenForTheNextItem() {
        String prefix = "Another " + sakai.randomId() + " ";
        Locator dialog = gradebook.openNewItem();
        Locator another = dialog.locator("#createAnotherCheckbox");
        for (int i = 1; i <= 4; i++) {
            String title = prefix + i;
            gradebook.fillItem(dialog, GradebookUi.Item.of(title, "10").inCategory(CAT2));
            another.setChecked(i < 4);
            dialog.locator("button.gb-create-or-save").click();
            if (i < 4) {
                assertThat(gradebook.message("Gradebook item '" + title + "' has been created.")).isVisible();
                dialog = gradebook.dialog();
                assertThat(dialog.locator("input[name$='title']")).hasValue("");
                assertThat(dialog.locator("input[name$='points']")).hasValue("");
                another = dialog.locator("#createAnotherCheckbox");
                assertThat(another).isChecked();
            }
        }
        assertThat(dialog).isHidden();
        gradebook.settle();
        Locator created = page.locator(".tabulator-col[data-assignment-id]")
            .filter(new Locator.FilterOptions().setHasText(prefix));
        assertThat(created).hasCount(4);
        assertThat(created.filter(new Locator.FilterOptions().setHas(page.locator(".gb-category span[title='" + CAT2 + "']"))))
            .hasCount(4);
    }

    /** 3.01-3.03. */
    @Test
    void gearMenuDeletesAnItem() {
        String id = sakai.randomId();
        String title = "Gear delete " + id;
        // The last item of its category can only move left.
        gradebook.addItem(GradebookUi.Item.of("Gear first " + id, "10").inCategory(CAT_EC));
        gradebook.addItem(GradebookUi.Item.of(title, "10").inCategory(CAT_EC));
        Locator options = gradebook.itemMenu(title);
        assertThat(options).hasText(new String[] {"Edit Item Details", "Quick Entry", "View Grade Statistics",
            "Move Left", "Set Score for Empty Cells", "Hide Column from My View", "Message Students", "Delete Item"});
        options.filter(new Locator.FilterOptions().setHasText("Delete Item")).dispatchEvent("click");

        Locator dialog = gradebook.dialog();
        assertThat(dialog.locator(".sak-banner-warn")).hasText("Are you sure you want to delete '" + title
            + "'? Please be aware that deleting this Gradebook item cannot be undone"
            + " and scores entered will be removed from the gradebook.");
        dialog.locator("input[type=submit][value='Delete']").click();
        assertThat(dialog).isHidden();
        assertThat(gradebook.message("Gradebook item '" + title + "' has been deleted.")).isVisible();
        assertThat(gradebook.column(title)).hasCount(0);
    }

    /** 3.04-3.06. */
    @Test
    void bulkEditDeletesTheCheckedItems() {
        String id = sakai.randomId();
        String deleted = "Bulk delete " + id;
        String kept = "Bulk keep " + id;
        gradebook.addItem(GradebookUi.Item.of(deleted, "10").inCategory(CAT2));
        gradebook.addItem(GradebookUi.Item.of(kept, "10").inCategory(CAT2));

        Locator dialog = gradebook.bulkEdit();
        Locator row = GradebookUi.bulkEditRow(dialog, deleted);
        row.locator("input.deleteBox").check();
        assertThat(row.locator(".itemTitle")).hasCSS("text-decoration-line", "line-through");
        assertThat(row.locator("input.release")).isDisabled();
        assertThat(row.locator("input.include")).isDisabled();

        dialog.locator("#gb-bulk-edit-fake-submit").click();
        Locator confirmation = page.locator(".gb-bulk-edit-confirmation");
        assertThat(confirmation).containsText("Are you sure you want to delete the selected Gradebook items? Please be"
            + " aware that deleting Gradebook items cannot be undone and scores entered will be removed from the gradebook.");
        confirmation.locator(".gb-bulk-edit-continue").click();
        assertThat(dialog).isHidden();
        assertThat(gradebook.message("The gradebook items were successfully updated")).isVisible();
        assertThat(gradebook.message("The following gradebook items were deleted: " + deleted)).isVisible();
        assertThat(gradebook.column(deleted)).hasCount(0);
        assertThat(gradebook.column(kept)).hasCount(1);
    }

    /** 3.07-3.09. */
    @Test
    void editingAnItemSavesScalesOrCancelsItsChanges() {
        String id = sakai.randomId();
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-items-edit", "Student")) {
            gradebook.open(siteUrl);
            String title = "Edit me " + id;
            String item = gradebook.addItem(GradebookUi.Item.of(title, "10").inCategory(CAT1));
            gradebook.grade(student.username(), item, "8");

            String renamed = "Edited " + id;
            Locator dialog = gradebook.editItem(title);
            gradebook.fillItem(dialog, GradebookUi.Item.of(renamed, "20").inCategory(CAT2).asExtraCredit().hidden());
            Locator scale = dialog.locator("input[name$='scaleGrades']");
            assertThat(scale).isVisible();
            assertThat(scale).not().isChecked();
            Locator due = dialog.locator("input[type=date]");
            due.fill("2031-01-20");
            due.dispatchEvent("change");
            gradebook.saveItem(dialog);
            assertThat(gradebook.message("Gradebook item '" + renamed + "' has been updated.")).isVisible();
            gradebook.filterStudents(student.username());
            assertThat(GradebookUi.value(gradebook.cell(item))).hasText("8");

            dialog = gradebook.editItem(renamed);
            assertThat(dialog.locator("input[name$='points']")).hasValue("20");
            assertThat(dialog.locator("input[type=date]")).hasValue("2031-01-20");
            assertThat(dialog.locator("select[name$='category'] option:checked")).containsText(CAT2);
            assertThat(dialog.locator("input[name$='extraCredit']")).isChecked();
            assertThat(dialog.locator("input[name$='released']")).not().isChecked();
            assertThat(dialog.locator("input[name$='counted']")).isChecked();
            dialog.locator("input[name$='points']").fill("40");
            // The new points draw the scale option again through AJAX, which would drop an earlier check.
            page.waitForLoadState(LoadState.NETWORKIDLE);
            scale.check();
            gradebook.saveItem(dialog);
            gradebook.filterStudents(student.username());
            assertThat(GradebookUi.value(gradebook.cell(item))).hasText("16");

            dialog = gradebook.editItem(renamed);
            dialog.locator("input[name$='title']").fill("Cancelled " + id);
            dialog.locator("input[name$='points']").fill("50");
            dialog.getByText("Cancel", new Locator.GetByTextOptions().setExact(true)).click();
            assertThat(dialog).isHidden();
            assertThat(gradebook.column(renamed)).hasCount(1);
            assertThat(gradebook.column("Cancelled " + id)).hasCount(0);
            dialog = gradebook.editItem(renamed);
            assertThat(dialog.locator("input[name$='points']")).hasValue("40");
        }
    }
}
