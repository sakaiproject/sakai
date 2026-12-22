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

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.LoadState;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.sakaiproject.e2e.support.SakaiHelper;

/** Steps shared by the Gradebook tests: the tool, its settings, its items and the grades in its table. */
final class GradebookUi {

    static final String TOOL_ID = "sakai\\.gradebookng";

    /** A save of the grade table, which takes longer than other steps under load. */
    private static final double SAVE_TIMEOUT = 15_000;
    private static final Pattern SELECTED = Pattern.compile("\\btabulator-range-only-cell-selected\\b");
    private static final Pattern SAVE_SUCCESS = Pattern.compile("\\bgb-save-success\\b");
    private static final Pattern REQUEST_ID = Pattern.compile("\"_requestId\":(\\d+)");
    /** The rules of a category in the Categories settings, by their labels, and the name of their fields. */
    private static final Map<String, String> RULE_FIELDS = Map.of("Drop highest", "DropHighest", "Drop lowest", "DropLowest",
        "Keep highest", "KeepHighest");

    /** A Gradebook item as the Add Gradebook Item dialog creates it. */
    record Item(String title, String points, String category, boolean extraCredit, boolean released, boolean counted) {

        /** An item released to students and counted in the course grade, outside any category. */
        static Item of(String title, String points) {
            return new Item(title, points, null, false, true, true);
        }

        Item inCategory(String name) {
            return new Item(title, points, name, extraCredit, released, counted);
        }

        Item asExtraCredit() {
            return new Item(title, points, category, true, released, counted);
        }

        Item hidden() {
            return new Item(title, points, category, extraCredit, false, counted);
        }

        Item notCounted() {
            return new Item(title, points, category, extraCredit, released, false);
        }
    }

    /** A category of the Settings page; the weight, a percentage, only counts with weighting. */
    record Category(String name, String weight, boolean extraCredit) {

        static Category of(String name, String weight) {
            return new Category(name, weight, false);
        }

        static Category extraCredit(String name, String weight) {
            return new Category(name, weight, true);
        }
    }

    private final Page page;
    private final SakaiHelper sakai;

    GradebookUi(Page page, SakaiHelper sakai) {
        this.page = page;
        this.sakai = sakai;
    }

    /** Opens the Gradebook of a site on its grade table. */
    void open(String siteUrl) {
        page.navigate(siteUrl);
        sakai.toolClick("Gradebook");
        page.waitForFunction("() => Boolean(window.Wicket && window.Wicket.Ajax)");
        assertThat(page.locator("button.gb-add-gradebook-item-button")).isVisible();
        settle();
    }

    /** Follows a link of the tool menu (Grades, Settings, Import / Export...) by its text. */
    void menu(String name) {
        Locator link = page.locator(".navIntraTool a").filter(new Locator.FilterOptions().setHasText(name)).first();
        // The link of the page in view is disabled and loads nothing.
        boolean current = "page".equals(link.getAttribute("aria-current"));
        page.evaluate("() => { window.e2eLeavingPage = true; }");
        link.click();
        if (!current) {
            // The controls of the new page show before they work, so the page has to finish loading first.
            page.waitForFunction("() => !window.e2eLeavingPage && document.readyState === 'complete'"
                + " && Boolean(window.Wicket && window.Wicket.Ajax)");
            settle();
        }
    }

    /**
     * Opens a section of the Settings page (Grade Entry, Categories & Weighting, Grade Release Rules...)
     * by the text of its accordion button.
     */
    Locator settingsSection(String name) {
        Locator button = page.locator(".accordion button").filter(new Locator.FilterOptions().setHasText(name)).first();
        assertThat(button).isVisible();
        Locator panel = page.locator("#" + button.getAttribute("aria-controls"));
        if (!"true".equals(button.getAttribute("aria-expanded"))) {
            ElementHandle old = panel.elementHandle();
            button.click();
            // Bootstrap reveals the old panel before Wicket replaces it through AJAX.
            page.waitForFunction("panel => !panel.isConnected", old);
            old.dispose();
        }
        return panel;
    }

    /** Saves the Settings page and checks it was saved. */
    void saveSettings() {
        // The save loads the page again, and the message of an earlier save can still be on the page in view, so
        // the new page has to load before the message counts; its controls also only work once it has loaded.
        page.evaluate("() => { window.e2eLeavingPage = true; }");
        page.locator(".act button.active").first().click();
        page.waitForFunction("() => !window.e2eLeavingPage && document.readyState === 'complete'"
            + " && Boolean(window.Wicket && window.Wicket.Ajax)", null,
            new Page.WaitForFunctionOptions().setTimeout(SAVE_TIMEOUT));
        assertThat(page.getByText("The settings were successfully updated", new Page.GetByTextOptions().setExact(true)))
            .isVisible();
        settle();
    }

    /**
     * Sets the categories of the Gradebook from the Settings page and saves them: "No categories",
     * "Categories only" or "Categories & weighting", and the categories in order.
     */
    void categories(String type, Category... categories) {
        menu("Settings");
        Locator panel = settingsSection("Categories");
        page.getByLabel(type, new Page.GetByLabelOptions().setExact(true)).check();
        Locator rows = panel.locator(".gb-category-row");
        // Choosing the type draws the list again; counting its rows before that adds one too many.
        if (!type.startsWith("No")) {
            assertThat(rows.first().locator("input[name$=':name']")).isVisible();
        }
        for (int i = 0; i < categories.length; i++) {
            if (rows.count() <= i) {
                panel.getByText("Add a category", new Locator.GetByTextOptions().setExact(true)).click();
                assertThat(rows).hasCount(i + 1);
            }
            Category category = categories[i];
            Locator row = rows.nth(i);
            row.locator("input[name$=':name']").fill(category.name());
            if (type.contains("weighting")) {
                row.locator("input[name$=':weight']").fill(category.weight());
            }
            row.locator("input[name$=':extraCredit']").setChecked(category.extraCredit());
            // Each field saves through AJAX when it loses the focus and the list is drawn again; a click
            // on Add a category during that is lost, so the last field is left and its save awaited.
            page.keyboard().press("Tab");
            page.waitForLoadState(LoadState.NETWORKIDLE);
        }
        saveSettings();
    }

    /** The Add Gradebook Item dialog, or the dialog of an item being edited. */
    Locator dialog() {
        return page.locator(".gb-modal-dialog:visible");
    }

    /** Opens the Add Gradebook Item dialog once it has focused its title. */
    Locator openNewItem() {
        page.locator("button.gb-add-gradebook-item-button").click();
        Locator dialog = dialog();
        // The dialog focuses its title 500 ms after opening; waiting for it keeps the typing in place.
        assertThat(dialog.locator("input[name$='title']")).isFocused();
        return dialog;
    }

    /** Creates an item from the grade table and returns its id, as the table's columns carry it. */
    String addItem(Item item) {
        Locator dialog = openNewItem();
        fillItem(dialog, item);
        saveItem(dialog);
        return itemId(item.title());
    }

    /** Saves the item dialog, Create or Save Changes, and waits for the grade table to be drawn again. */
    void saveItem(Locator dialog) {
        dialog.locator("button.gb-create-or-save").click();
        assertThat(dialog).isHidden(new LocatorAssertions.IsHiddenOptions().setTimeout(SAVE_TIMEOUT));
        settle();
    }

    /**
     * Waits after a change that loads the grade table again: the portal resets the focus 50 ms after the
     * load, which would close an editor opened before it.
     */
    void settle() {
        page.waitForLoadState(LoadState.LOAD);
        page.waitForTimeout(100);
    }

    /** The validation errors of the item dialog. */
    Locator dialogErrors(Locator dialog) {
        return dialog.locator("li.feedbackPanelERROR");
    }

    /** Opens the gear menu of an item's column and returns its visible options. */
    Locator itemMenu(String title) {
        Locator column = column(title);
        // Bring the column into view; the promise is not awaited, as it never settles for a column already in it.
        column.evaluate("column => { GbGradeTable.instance.scrollToColumn(column.getAttribute('tabulator-field'), 'middle', true); }");
        // Tabulator takes a mouse press on a header as the start of a column move, so Bootstrap gets the click alone.
        column.locator("button.dropdown-toggle").dispatchEvent("click");
        Locator options = column.locator(".dropdown-menu.show a.dropdown-item:visible");
        assertThat(options.first()).isVisible();
        return options;
    }

    /** Follows an option of the gear menu of an item's column. */
    void itemMenu(String title, String option) {
        // The menu lies inside the column header, so its options are not pressed with the mouse either.
        itemMenu(title).filter(new Locator.FilterOptions().setHasText(option)).dispatchEvent("click");
    }

    /** Opens the dialog of an existing item through Edit Item Details. */
    Locator editItem(String title) {
        itemMenu(title, "Edit Item Details");
        Locator dialog = dialog();
        assertThat(dialog.locator("input[name$='title']")).hasValue(title);
        return dialog;
    }

    /** Opens the Bulk Edit Items dialog. */
    Locator bulkEdit() {
        page.locator("#bulkEditItemsToolbarItem").click();
        Locator dialog = dialog();
        assertThat(dialog.locator(".gb-modal-title")).hasText("Bulk Edit Items");
        return dialog;
    }

    /** The row of an item in the Bulk Edit Items dialog. */
    static Locator bulkEditRow(Locator dialog, String title) {
        return dialog.locator("tbody tr").filter(new Locator.FilterOptions().setHas(
            dialog.page().locator(".itemTitle").filter(new Locator.FilterOptions().setHasText(exactly(title)))));
    }

    /** Saves the Bulk Edit Items dialog when it deletes nothing. */
    void saveBulkEdit(Locator dialog) {
        dialog.locator("#gb-bulk-edit-fake-submit").click();
        assertThat(dialog).isHidden(new LocatorAssertions.IsHiddenOptions().setTimeout(SAVE_TIMEOUT));
        assertThat(message("The gradebook items were successfully updated")).isVisible();
        settle();
    }

    /** A message of the page, such as the result of a save, by its exact text. */
    Locator message(String text) {
        return page.getByText(text, new Page.GetByTextOptions().setExact(true));
    }

    /** Fills the fields of the item dialog. */
    void fillItem(Locator dialog, Item item) {
        dialog.locator("input[name$='title']").fill(item.title());
        dialog.locator("input[name$='points']").fill(item.points());
        selectCategory(dialog, item.category());
        dialog.locator("input[name$='extraCredit']").setChecked(item.extraCredit());
        dialog.locator("input[name$='released']").setChecked(item.released());
        dialog.locator("input[name$='counted']").setChecked(item.counted());
    }

    /**
     * Chooses the category of an item in its form, if the Gradebook has categories; null leaves the item
     * uncategorized.
     */
    private void selectCategory(Locator form, String name) {
        Locator categories = form.locator("select[name$='category']");
        // A gradebook without categories has no selector. Uncategorized is the empty option, and in a weighted
        // gradebook a category is shown with its weight, such as "Lab (25%)", so the name is matched up to it.
        if (categories.count() > 0) {
            String category = "";
            if (name != null) {
                Pattern label = Pattern.compile("^\\s*" + Pattern.quote(name) + "(\\s+\\(.*\\))?\\s*$");
                List<String> matches = categories.locator("option").all().stream()
                    .filter(option -> label.matcher(option.textContent()).find())
                    .map(option -> option.getAttribute("value"))
                    .toList();
                assertEquals(1, matches.size(), () -> "Category " + name + " matches " + matches);
                category = matches.get(0);
            }
            String chosen = category;
            if (!chosen.equals(categories.inputValue())) {
                // A change of category draws the boxes below again, so they are set once its response comes.
                page.waitForResponse(response -> response.request().headerValue("wicket-ajax") != null,
                    () -> categories.selectOption(chosen));
            }
        }
    }

    /** The column heading of an item in the grade table. */
    Locator column(String title) {
        return page.locator(".tabulator-col[data-assignment-id]").filter(new Locator.FilterOptions().setHas(
            page.locator("a.gb-title").filter(new Locator.FilterOptions().setHasText(exactly(title)))));
    }

    /** A text that is the whole text of an element, so that "Quiz" leaves out "Quiz practice". */
    private static Pattern exactly(String text) {
        // Playwright runs the pattern as a JavaScript one, which has no \Q...\E, so the text is escaped by hand.
        return Pattern.compile("^\\s*" + text.replaceAll("[\\\\^$.|?*+()\\[\\]{}]", "\\\\$0") + "\\s*$");
    }

    String itemId(String title) {
        Locator column = column(title);
        assertThat(column).isVisible();
        return column.getAttribute("data-assignment-id");
    }

    /**
     * Shows only the students matching a text in the grade table, whose rows outside the viewport are
     * not rendered.
     */
    void filterStudents(String text) {
        Locator filter = page.locator("#studentFilterInput");
        // The field shows before the page has finished loading, and a text typed then can be lost, so the table
        // has to be ready first.
        page.waitForFunction("() => Boolean(window.GbGradeTable && GbGradeTable.instance"
            + " && window.Wicket && window.Wicket.Ajax)");
        settle();
        filter.fill(text);
        filter.press("Enter");
        assertThat(filter).hasValue(text);
        // The filter is applied once the table shows just the students the text matches, however many they are.
        page.waitForFunction("() => { const ids = rows => rows.map(row => row[GbGradeTable.STUDENT_COLUMN_INDEX].userId)"
            + ".sort().join(); return ids(GbGradeTable.instance.getData('active')) === ids(GbGradeTable.getFilteredData()); }");
    }

    /** The grade cell of an item for the only student the filter shows. */
    Locator cell(String itemId) {
        return shownCell(page.locator(".tabulator-col[data-assignment-id='" + itemId + "']"),
            page.locator(".tabulator-cell[data-assignment-id='" + itemId + "']"));
    }

    /** The column heading of a category in the grade table. */
    Locator categoryColumn(String name) {
        // The name is the first text of its element, which in a weighted gradebook also holds the weight.
        return page.locator(".tabulator-col[data-column-type='category']").filter(new Locator.FilterOptions().setHas(
            page.locator("xpath=.//span[contains(concat(' ', @class, ' '), ' gb-category ')]"
                + "[normalize-space(text()[normalize-space()][1]) = '" + name + "']")));
    }

    /**
     * The category average cell of a category for the only student the filter shows. While SAK-47558 is open, a
     * category whose items are not next to each other has an average column after each run of them, all with the
     * same average, so the first one is taken.
     */
    Locator categoryCell(String name) {
        Locator header = categoryColumn(name).first();
        String categoryId = header.getAttribute("data-category-id");
        Locator cells = page.locator(".tabulator-cell.gb-category-average[data-category-id='" + categoryId + "']");
        scrollTo(header, cells);
        String average = value(cells.first()).innerText().trim();
        for (Locator cell : cells.all()) {
            assertThat(value(cell)).hasText(average);
        }
        return cells.first();
    }

    /** The only cell of a column for the student the filter shows, once the column is in view. */
    private Locator shownCell(Locator header, Locator cells) {
        scrollTo(header, cells);
        assertThat(cells).hasCount(1);
        return cells.first();
    }

    /** Brings a column into view until a cell of it shows. */
    private void scrollTo(Locator header, Locator cells) {
        // The table draws only the columns in view, and after a new item it scrolls to that item by itself, which
        // can take the column out of view again, so it is brought into view until its cell shows. The promise is
        // not awaited, as it never settles for a column already in view.
        for (int attempt = 0; attempt < 5; attempt++) {
            header.evaluate("column => { GbGradeTable.instance.scrollToColumn(column.getAttribute('tabulator-field'),"
                + " 'middle', false); }");
            try {
                cells.first().waitFor(new Locator.WaitForOptions().setTimeout(1_000));
                break;
            } catch (TimeoutError notDrawn) {
                // The loop scrolls again; the assertion below reports it if the cell never shows.
            }
        }
        assertThat(cells.first()).isVisible();
    }

    /** Types a grade for a student in the grade table and waits for it to be saved. */
    void grade(String username, String itemId, String score) {
        // The table can mark the cell again with the status of an earlier save before this one ends, so the
        // response to this save is what tells that it was saved. It is told apart from other saves by the
        // student, the item and the score.
        filterStudents(username);
        String userId = (String) page.evaluate("() => GbGradeTable.instance.getData('active')[0][0].userId");
        List<Pattern> fields = List.of(
            Pattern.compile("\"action\":\"setScore\""),
            Pattern.compile("\"studentId\":\"" + Pattern.quote(userId) + "\""),
            Pattern.compile("\"assignmentId\":\"?" + Pattern.quote(itemId) + "\"?[,}]"),
            Pattern.compile("\"newScore\":\"" + Pattern.quote(score) + "\""));
        // The table sends nothing for a score it already holds, so there would be no save to wait for.
        assertTrue(!score.equals(value(cell(itemId)).innerText().trim()),
            () -> "The cell already holds " + score + ", so typing it again saves nothing");
        // The page records the result of each save, as the body of a response is read with no time limit.
        page.evaluate("() => { if (!window.e2eSaves) { window.e2eSaves = {}; const complete = GbGradeTable.ajaxComplete;"
            + " GbGradeTable.ajaxComplete = (id, status, data) => { window.e2eSaves[id] = { status, data };"
            + " return complete(id, status, data); }; } }");
        // The wait covers only the Enter that sends the score, so the time spent finding the cell is not taken from it.
        Locator cell = editGrade(username, itemId, score);
        Response response = page.waitForResponse(saved -> {
            if (saved.request().headerValue("wicket-ajax") == null) {
                return false;
            }
            String request = URLDecoder.decode(saved.request().url() + "&" + saved.request().postData(),
                StandardCharsets.UTF_8);
            return fields.stream().allMatch(field -> field.matcher(request).find());
        }, () -> cell.locator("input.tabulator-input").press("Enter"));
        Matcher requestId = REQUEST_ID.matcher(URLDecoder.decode(response.request().url() + "&"
            + response.request().postData(), StandardCharsets.UTF_8));
        assertTrue(requestId.find(), "The save has no request id");
        int id = Integer.parseInt(requestId.group(1));
        page.waitForFunction("id => window.e2eSaves[id] !== undefined", id,
            new Page.WaitForFunctionOptions().setTimeout(SAVE_TIMEOUT));
        String result = (String) page.evaluate("id => JSON.stringify(window.e2eSaves[id])", id);
        assertTrue(result.contains("\"status\":\"OK\""), "The grade was not saved: " + result);
        assertThat(cell).hasClass(SAVE_SUCCESS, new LocatorAssertions.HasClassOptions().setTimeout(SAVE_TIMEOUT));
    }

    /** Types a grade for a student in the grade table, without waiting for it to be saved, and returns its cell. */
    Locator typeGrade(String username, String itemId, String score) {
        Locator cell = editGrade(username, itemId, score);
        cell.locator("input.tabulator-input").press("Enter");
        return cell;
    }

    /** Types a grade for a student in the editor of its cell, without sending it, and returns the cell. */
    private Locator editGrade(String username, String itemId, String score) {
        filterStudents(username);
        Locator cell = cell(itemId);
        // A save marks the cell for two seconds, so the mark of an earlier save of this cell has to go first,
        // or it could be taken for the result of this one.
        assertThat(cell).not().hasClass(SAVE_SUCCESS, new LocatorAssertions.HasClassOptions().setTimeout(SAVE_TIMEOUT));
        // A click selects a cell, and only a click on the selected cell edits it; Enter edits it either way.
        if (!SELECTED.matcher(String.valueOf(cell.getAttribute("class"))).find()) {
            cell.click();
            assertThat(cell).hasClass(SELECTED);
        }
        cell.press("Enter");
        Locator editor = cell.locator("input.tabulator-input");
        assertThat(editor).isFocused();
        editor.fill(score);
        return cell;
    }

    /** Selects the grade cell of an item for a student, without editing it, for the keyboard to take over. */
    Locator select(String username, String itemId) {
        filterStudents(username);
        Locator cell = cell(itemId);
        // The click edits the cell when the filter left it selected; Escape keeps it selected and closes the editor.
        cell.click();
        if (cell.locator("input.tabulator-input").count() > 0) {
            cell.press("Escape");
        }
        assertThat(cell).hasClass(SELECTED);
        assertThat(cell.locator("input.tabulator-input")).hasCount(0);
        return cell;
    }

    /** Whether a grade cell is the selected one. */
    static void assertSelected(Locator cell) {
        assertThat(cell).hasClass(SELECTED);
    }

    /** Follows an option of the gear menu of a grade cell, a course grade cell or the Course Grade column. */
    void gearMenu(Locator owner, String option) {
        // As in the item headers, Bootstrap gets the clicks alone so that Tabulator does not select or move anything.
        Locator item = owner.locator(".dropdown-menu.show a.dropdown-item")
            .getByText(option, new Locator.GetByTextOptions().setExact(true));
        // A row drawn again just after a save drops the menu opened on it, so it is opened again then.
        for (int attempt = 0; attempt < 3 && !item.isVisible(); attempt++) {
            owner.locator("button.dropdown-toggle").dispatchEvent("click");
            try {
                item.waitFor(new Locator.WaitForOptions().setTimeout(2_000));
            } catch (TimeoutError dropped) {
                // The loop opens it again; the assertion below reports it if it never shows.
            }
        }
        assertThat(item).isVisible();
        item.dispatchEvent("click");
    }

    /** The heading of the Course Grade column. */
    Locator courseGradeColumn() {
        return page.locator(".tabulator-col[aria-label='Course Grade']");
    }

    /** The summary of the columns the grade table shows, such as "Showing 2 of 3 columns". */
    Locator columnCount() {
        return page.locator("#gradebookGradesToolbar li:has(.gb-item-summary-counts)");
    }

    /**
     * The course grade cell, such as "B- (80%)", of the only student the filter shows. Its text also holds
     * the white space of the cell's markup, so check it with containsText.
     */
    Locator courseGrade() {
        Locator cells = page.locator(".tabulator-cell[data-course-grade-id]");
        assertThat(cells).hasCount(1);
        return cells.first();
    }

    /** The summary of the students the grade table lists, such as "Showing 2 students". */
    Locator studentCount() {
        Locator count = page.locator("li.gb-student-summary");
        assertThat(count).containsText("student");
        return count;
    }

    /** The student names of the grade table, "Last, First (username)", in its order. */
    Locator studentRows() {
        return page.locator(".tabulator-row .gb-view-grade-summary");
    }

    /** Sets the Group By Category button of the toolbar, which loads the page again when it changes. */
    void groupByCategory(boolean grouped) {
        Locator toggle = page.locator("#toggleCategoriesToolbarItem");
        if (!String.valueOf(grouped).equals(toggle.getAttribute("aria-pressed"))) {
            toggle.click();
            assertThat(toggle).hasAttribute("aria-pressed", String.valueOf(grouped));
            page.waitForFunction("() => Boolean(window.Wicket && window.Wicket.Ajax)");
        }
    }

    /** The kinds of the columns after the student and course grade ones, in order: assignment or category. */
    List<String> columnTypes() {
        Locator columns = page.locator(".tabulator-headers > .tabulator-col[data-column-type]");
        assertThat(columns.first()).isVisible();
        @SuppressWarnings("unchecked")
        List<String> types = (List<String>) columns.evaluateAll(
            "columns => columns.map(column => column.getAttribute('data-column-type'))");
        return types;
    }

    /** The titles of the item columns, in order. */
    Locator itemTitles() {
        return page.locator(".tabulator-col[data-column-type='assignment'] a.gb-title");
    }

    /** Opens the Sort Grade Items dialog of the Item Order button. */
    Locator itemOrder() {
        page.locator("#sortGradeItemsToolbarItem").click();
        Locator dialog = dialog();
        assertThat(dialog.locator(".gb-modal-title")).hasText("Sort Grade Items");
        return dialog;
    }

    /**
     * Moves an entry of the Sort Grade Items dialog with the keyboard, as its instructions tell: Space grabs it,
     * the arrows move it a number of places (up when negative) and Space drops it.
     */
    static void moveInOrder(Locator handle, int places) {
        // The markup already has aria-pressed. The keyboard sorter adds the role description.
        assertThat(handle).hasAttribute("aria-roledescription", "draggable");
        handle.press(" ");
        assertThat(handle).hasAttribute("aria-pressed", "true");
        for (int i = 0; i < Math.abs(places); i++) {
            handle.press(places < 0 ? "ArrowUp" : "ArrowDown");
        }
        handle.press(" ");
        assertThat(handle).hasAttribute("aria-pressed", "false");
    }

    /** Saves the Sort Grade Items dialog and checks its message. */
    void saveItemOrder(Locator dialog, String success) {
        dialog.locator("button.active").click();
        assertThat(message(success)).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(SAVE_TIMEOUT));
        page.waitForFunction("() => Boolean(window.Wicket && window.Wicket.Ajax)");
        settle();
    }

    /** Opens the View Columns panel. */
    Locator viewColumns() {
        page.locator("#toggleGradeItemsToolbarItem").click();
        Locator panel = page.locator(".gb-toggle-grade-items-panel");
        assertThat(panel).isVisible();
        return panel;
    }

    /** The percentage of the course grade, such as 80 in "B- (80%)", of the only student the filter shows. */
    double coursePercentage() {
        Locator cell = courseGrade();
        assertThat(cell).containsText("%");
        return percentage(cell.innerText());
    }

    /** The first percentage of a text, such as 89.43 in "B+ (89.43%)". */
    static double percentage(String text) {
        // The percentage is grouped by thousands, as in "1,000%".
        Matcher matcher = Pattern.compile("([0-9]{1,3}(?:,[0-9]{3})*(?:\\.[0-9]+)?)%").matcher(text);
        assertTrue(matcher.find(), () -> "No percentage in " + text);
        return Double.parseDouble(matcher.group(1).replace(",", ""));
    }

    /**
     * Imports a file of new items from the Import / Export page: all its items are selected, and each one is
     * released and counted in the course grade.
     */
    void importNewItems(Path file, String... titles) {
        importNewItems(file, title -> null, titles);
    }

    /** As {@link #importNewItems(Path, String...)}, choosing the category of each new item by its title. */
    void importNewItems(Path file, Function<String, String> categories, String... titles) {
        menu("Import / Export");
        page.locator("input[type=file]").setInputFiles(file);
        submitImportStep("continuebutton");
        Locator items = page.locator(".import_selection_item");
        assertThat(items).hasCount(titles.length);
        page.locator("#selectAllNone").check();
        for (Locator item : items.all()) {
            assertThat(item).isChecked();
        }
        submitImportStep("nextbutton");
        List<String> created = new ArrayList<>();
        for (int i = 1; i <= titles.length; i++) {
            assertThat(page.getByText("New Item Creation (" + i + " of " + titles.length + ")")).isVisible();
            String title = page.locator("input[name$='title']").inputValue();
            created.add(title);
            selectCategory(page.locator("body"), categories.apply(title));
            page.locator("input[name$='released']").check();
            page.locator("input[name$='counted']").check();
            submitImportStep("nextbutton");
        }
        assertEquals(Set.of(titles), Set.copyOf(created));
        for (String title : titles) {
            Locator row = page.locator(".grade_import_confirmation tr").filter(new Locator.FilterOptions().setHas(
                page.locator("td:first-child").filter(new Locator.FilterOptions().setHasText(exactly(title)))));
            assertThat(row.locator("td:nth-child(5)")).hasText("Yes");
            assertThat(row.locator("td:nth-child(6)")).hasText("Yes");
        }
        page.locator("[name$='finishbutton']").click();
        assertThat(message("Gradebook items imported successfully!")).isVisible();
        settle();
    }

    /** Submits a step of the import with one of its buttons, and waits for the next step to take its place. */
    private void submitImportStep(String button) {
        // Each step is a panel that the AJAX response of the button replaces with the next one.
        Locator submit = page.locator("[name$='" + button + "']");
        ElementHandle old = submit.elementHandle();
        submit.click();
        page.waitForFunction("button => !button.isConnected", old, new Page.WaitForFunctionOptions().setTimeout(SAVE_TIMEOUT));
        old.dispose();
    }

    /**
     * Writes an import file: the student ID and name, then a column per item, such as "Final [100.0]", with the
     * scores of each student in the order of the items; "" is no score.
     */
    static Path importFile(Path file, List<String> items, List<SakaiHelper.TestUser> students, List<List<String>> scores,
            List<String> names) {
        StringBuilder csv = new StringBuilder("Student ID,Student Name");
        items.forEach(item -> csv.append(",").append(item));
        for (int s = 0; s < students.size(); s++) {
            csv.append("\n").append(students.get(s).username()).append(",\"").append(names.get(s)).append("\"");
            scores.get(s).forEach(score -> csv.append(",").append(score));
        }
        try {
            return Files.writeString(file, csv.append("\n").toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Turns a rule of the Categories settings, "Drop highest", "Drop lowest" or "Keep highest", on or off. Its
     * column of the category list comes and goes with it.
     */
    void categoryRule(String rule, boolean enabled) {
        Locator panel = settingsSection("Categories");
        Locator box = panel.getByLabel(rule, new Locator.GetByLabelOptions().setExact(true));
        if (box.isChecked() != enabled) {
            // The list of categories is drawn again with the column added or taken away.
            ElementHandle list = panel.locator(".gb-category-row").first().elementHandle();
            box.setChecked(enabled);
            page.waitForFunction("row => !row.isConnected", list);
            list.dispose();
        }
        assertThat(box).isChecked(new LocatorAssertions.IsCheckedOptions().setChecked(enabled));
    }

    /** The row of a category in the Categories settings. */
    private Locator categoryRow(String category) {
        Locator row = settingsSection("Categories").locator(".gb-category-row").filter(new Locator.FilterOptions()
            .setHas(page.locator("input[name$=':name'][value='" + category + "']")));
        assertThat(row).hasCount(1);
        return row;
    }

    /**
     * Sets the number of a category rule, "Drop highest", "Drop lowest" or "Keep highest", in the row of a
     * category of the Categories settings. The field saves it through AJAX when it loses the focus.
     */
    void categoryRuleValue(String category, String rule, String value) {
        // The field of the rule is categoryDropHighest, categoryDropLowest or categoryKeepHighest.
        String field = RULE_FIELDS.get(rule);
        assertTrue(field != null, () -> "No category rule " + rule);
        Locator input = categoryRow(category).locator(".gb-category-" + field.toLowerCase(Locale.ROOT) + " input");
        assertThat(input).isEditable();
        input.fill(value);
        page.waitForResponse(response -> response.url().contains("category" + field) && response.ok(),
            () -> input.press("Tab"));
        assertThat(input).hasValue(value);
    }

    /** Turns Equal Weight on for a category of the Categories settings, which saves it through AJAX. */
    void categoryEqualWeight(String category) {
        Locator box = categoryRow(category).locator(".gb-category-equalweight input");
        page.waitForResponse(response -> response.url().contains("equalWeight") && response.ok(), box::check);
        assertThat(box).isChecked();
    }

    /** The figures of a statistics dialog by their labels, such as "Average (mean) grade". */
    static Map<String, String> statistics(Locator dialog) {
        Locator labels = dialog.locator("dt");
        assertThat(labels.first()).isVisible();
        List<String> names = labels.allInnerTexts();
        List<String> values = dialog.locator("dd").allInnerTexts();
        assertEquals(names.size(), values.size(), () -> "Statistics " + names + " and " + values);
        Map<String, String> figures = new LinkedHashMap<>();
        for (int i = 0; i < names.size(); i++) {
            figures.put(names.get(i).trim(), values.get(i).trim());
        }
        return figures;
    }

    /** Opens the Gradebook of a site as a student, on their grade summary. */
    Locator openSummary(String siteUrl) {
        page.navigate(siteUrl);
        sakai.toolClick("Gradebook");
        Locator summary = page.locator(".gb-summary-grade-panel");
        assertThat(summary).isVisible();
        page.waitForFunction("() => Boolean(window.Wicket && window.Wicket.Ajax)");
        settle();
        return summary;
    }

    /** The score shown in a grade cell. */
    static Locator value(Locator cell) {
        return cell.locator(".gb-value");
    }
}
