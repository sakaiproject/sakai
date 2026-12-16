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
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.SelectOption;
import com.microsoft.playwright.options.WaitForSelectorState;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The Gradebook regression script, tab "Quick Entry": scores, comments and excused grades for every student of
 * one item, the bulk fills for empty scores and comments, and the same in a Gradebook entered in percentages.
 * Also the Quick Entry steps of the "Dropdown Menus" tab (2.22-2.28).
 */
class GradebookQuickEntryTest extends SakaiUiTestBase {

    private static final Pattern EXCUSED = Pattern.compile("\\bgb-excused\\b");
    /** Saving every student of a course takes a while. */
    private static final LocatorAssertions.IsVisibleOptions SAVED = new LocatorAssertions.IsVisibleOptions().setTimeout(30_000);

    private GradebookUi gradebook;
    private AssignmentsUi members;
    private String id;

    @BeforeEach
    void logIn() {
        gradebook = new GradebookUi(page, sakai);
        members = new AssignmentsUi(page, sakai);
        id = sakai.randomId();
        sakai.login("instructor1");
    }

    /** Opens Quick Entry on an item and returns its table. */
    private Locator quickEntry(String siteUrl, String title) {
        gradebook.open(siteUrl);
        gradebook.menu("Quick Entry");
        Locator picker = page.locator("select[name='itempicker']");
        // The picker shows before the page has finished loading, and a choice made then is lost, so the page
        // has to load first.
        assertThat(picker).isVisible();
        gradebook.settle();
        picker.selectOption(new SelectOption().setLabel(title));
        assertThat(page.locator("#gbQuickEntryForm h3").nth(1)).hasText(title);
        Locator table = page.locator("#gbQuickEntryForm table");
        assertThat(table).isVisible();
        // The choice loads the page again, and Update is only enabled by changes made once it has finished loading.
        gradebook.settle();
        return table;
    }

    private Locator row(Locator table, SakaiHelper.TestUser student) {
        return table.locator("tbody tr").filter(new Locator.FilterOptions().setHasText("(" + student.username() + ")"));
    }

    private Locator score(Locator table, SakaiHelper.TestUser student) {
        return row(table, student).locator("input[name$='studentGrade']");
    }

    private Locator comment(Locator table, SakaiHelper.TestUser student) {
        return row(table, student).locator("textarea.quickEntryComment");
    }

    private Locator excused(Locator table, SakaiHelper.TestUser student) {
        return row(table, student).locator("input[name$='studentExcuse']");
    }

    private void update(String title) {
        page.locator("#quickentrySubmit").click();
        assertThat(gradebook.message("Scores for item " + title + " have been updated in Quick Entry.")).isVisible(SAVED);
    }

    /** Opens one of the bulk dialogs of Quick Entry by its button. */
    private Locator bulk(String button) {
        page.getByText(button, new Page.GetByTextOptions().setExact(true)).click();
        Locator dialog = gradebook.dialog();
        assertThat(dialog.locator(".gb-modal-title")).hasText(button);
        return dialog;
    }

    /** The Grades view of a student: the cell of an item. */
    private Locator cell(String siteUrl, SakaiHelper.TestUser student, String itemId) {
        gradebook.open(siteUrl);
        gradebook.filterStudents(student.username());
        return gradebook.cell(itemId);
    }

    /** Quick Entry 1.01-2.14, and Dropdown Menus 2.22-2.28. */
    @Test
    void quickEntrySetsScoresCommentsAndExcusedGradesForAnItem() {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser good = members.newMember(siteUrl, "gb-quick-a", "Student");
                SakaiHelper.TestUser fair = members.newMember(siteUrl, "gb-quick-b", "Student");
                SakaiHelper.TestUser absent = members.newMember(siteUrl, "gb-quick-c", "Student")) {
            // 1.01-1.04
            gradebook.open(siteUrl);
            gradebook.categories("Categories only", GradebookUi.Category.of("Cat1", ""), GradebookUi.Category.of("Cat2", ""),
                GradebookUi.Category.extraCredit("Cat-EC", ""));
            gradebook.menu("Grades");
            String title = "Q1 " + id;
            String item = gradebook.addItem(GradebookUi.Item.of(title, "10").inCategory("Cat1"));
            gradebook.addItem(GradebookUi.Item.of("Q2 " + id, "10").inCategory("Cat1"));
            gradebook.addItem(GradebookUi.Item.of("R1 " + id, "10").inCategory("Cat2"));
            gradebook.addItem(GradebookUi.Item.of("R2 " + id, "10").inCategory("Cat2"));
            Locator dialog = gradebook.openNewItem();
            gradebook.fillItem(dialog, GradebookUi.Item.of("EC " + id, "10").inCategory("Cat-EC"));
            assertThat(dialog.locator("input[name$='extraCredit']")).isDisabled();
            gradebook.saveItem(dialog);

            // 2.01-2.04
            gradebook.menu("Quick Entry");
            assertThat(page.locator("select[name='itempicker'] option")).containsText(new String[] {"Select Gradebook item", title});
            Locator table = quickEntry(siteUrl, title);
            assertThat(page.locator("#gbQuickEntryForm .detailsFont")).hasText(" - Points: 10");
            score(table, good).fill("8");
            comment(table, good).fill("Good work");
            score(table, fair).fill("6");
            comment(table, fair).fill("Fair work");
            excused(table, absent).check();
            update(title);

            // 2.05
            Locator cell = cell(siteUrl, good, item);
            assertThat(GradebookUi.value(cell)).hasText("8");
            assertThat(cell.locator(".gb-comment-notification")).isVisible();
            cell = cell(siteUrl, absent, item);
            assertThat(cell).hasClass(EXCUSED);
            cell = cell(siteUrl, fair, item);
            assertThat(cell.locator(".gb-comment-notification")).isVisible();

            // 2.06-2.07
            table = quickEntry(siteUrl, title);
            assertThat(comment(table, fair)).hasValue("Fair work");
            comment(table, fair).fill("");
            update(title);
            cell = cell(siteUrl, fair, item);
            assertThat(GradebookUi.value(cell)).hasText("6");
            assertThat(cell.locator(".gb-comment-notification")).isHidden();

            // 2.08-2.10, reaching Quick Entry from the menu of the item as Dropdown Menus 2.22 does
            gradebook.open(siteUrl);
            gradebook.gearMenu(gradebook.column(title), "Quick Entry");
            assertThat(page.locator("select[name='itempicker'] option[selected]")).hasText(title);
            table = page.locator("#gbQuickEntryForm table");
            assertThat(row(table, absent)).isVisible();
            dialog = bulk("Set Score For Empty Grades");
            assertThat(dialog.locator(".sak-banner-info")).hasText("Use this form to bulk-enter a value for all empty grades in the table.");
            assertThat(dialog).containsText("Set empty scores to:");
            assertThat(dialog).containsText("/ 10");
            dialog.locator("#replacementScore").fill("1");
            dialog.getByText("Set", new Locator.GetByTextOptions().setExact(true)).click();
            assertThat(dialog).isHidden();
            assertThat(score(table, absent)).hasValue("1");
            assertThat(score(table, good)).hasValue("8");

            // 2.11-2.12
            dialog = bulk("Fill Empty Comments");
            assertThat(dialog.locator(".sak-banner-info")).hasText("Use this form to set the text for all students with no comment.");
            dialog.locator("#replacementComment").fill("Keep going");
            dialog.getByText("Set", new Locator.GetByTextOptions().setExact(true)).click();
            assertThat(comment(table, fair)).hasValue("Keep going");
            assertThat(comment(table, absent)).hasValue("Keep going");
            assertThat(comment(table, good)).hasValue("Good work");
            // The dialog stays open after Set, a known bug, so it is closed by hand when it does.
            try {
                dialog.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN).setTimeout(3_000));
            } catch (TimeoutError stillOpen) {
                dialog.locator(".gb-modal-close").click();
                assertThat(dialog).isHidden();
            }

            // 2.13-2.14
            update(title);
            cell = cell(siteUrl, absent, item);
            assertThat(GradebookUi.value(cell)).hasText("1");
            assertThat(cell).hasClass(EXCUSED);
            assertThat(cell.locator(".gb-comment-notification")).isVisible();
            cell = cell(siteUrl, fair, item);
            assertThat(GradebookUi.value(cell)).hasText("6");
            assertThat(cell.locator(".gb-comment-notification")).isVisible();
            cell = cell(siteUrl, good, item);
            assertThat(GradebookUi.value(cell)).hasText("8");
            table = quickEntry(siteUrl, title);
            assertThat(comment(table, fair)).hasValue("Keep going");
            assertThat(comment(table, absent)).hasValue("Keep going");
            assertThat(comment(table, good)).hasValue("Good work");
        }
    }

    /** Quick Entry 3.01-3.13. */
    @Test
    void quickEntryInPercentagesExcusesAndIncludesGradesBack() {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser kept = members.newMember(siteUrl, "gb-quick-pct-a", "Student");
                SakaiHelper.TestUser excusedStudent = members.newMember(siteUrl, "gb-quick-pct-b", "Student")) {
            // 3.01-3.03
            gradebook.open(siteUrl);
            gradebook.menu("Settings");
            Locator entry = gradebook.settingsSection("Grade Entry");
            entry.getByLabel("Percentages", new Locator.GetByLabelOptions().setExact(true)).check();
            page.waitForLoadState(LoadState.NETWORKIDLE);
            gradebook.saveSettings();
            gradebook.menu("Grades");
            String title = "Item 1 " + id;
            Locator dialog = gradebook.openNewItem();
            assertThat(dialog).containsText("Relative weight");
            gradebook.fillItem(dialog, GradebookUi.Item.of(title, "10"));
            gradebook.saveItem(dialog);
            String item = gradebook.itemId(title);

            // 3.04-3.07
            Locator table = quickEntry(siteUrl, title);
            assertThat(page.locator("#gbQuickEntryForm .detailsFont")).hasText(" - Relative Weight: 10");
            dialog = bulk("Set Score For Empty Grades");
            assertThat(dialog).containsText("%");
            dialog.locator("#replacementScore").fill("99");
            dialog.getByText("Set", new Locator.GetByTextOptions().setExact(true)).click();
            assertThat(dialog).isHidden();
            assertThat(score(table, kept)).hasValue("99");
            assertThat(score(table, excusedStudent)).hasValue("99");
            update(title);

            // 3.08
            Locator cell = cell(siteUrl, excusedStudent, item);
            assertThat(GradebookUi.value(cell)).hasText("99%");
            assertThat(gradebook.courseGrade()).containsText("A");
            assertThat(gradebook.courseGrade()).containsText("(99%)");

            // 3.09-3.11
            table = quickEntry(siteUrl, title);
            assertThat(score(table, excusedStudent)).hasValue("99");
            excused(table, excusedStudent).check();
            update(title);
            cell = cell(siteUrl, excusedStudent, item);
            assertThat(cell).hasClass(EXCUSED);
            assertThat(gradebook.courseGrade()).not().containsText("%");
            cell(siteUrl, kept, item);
            assertThat(gradebook.courseGrade()).containsText("(99%)");

            // 3.12-3.13
            table = quickEntry(siteUrl, title);
            assertThat(excused(table, excusedStudent)).isChecked();
            excused(table, excusedStudent).uncheck();
            update(title);
            cell = cell(siteUrl, excusedStudent, item);
            assertThat(cell).not().hasClass(EXCUSED);
            assertThat(gradebook.courseGrade()).containsText("(99%)");
        }
    }
}
