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

import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.SelectOption;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The Gradebook regression script, tab "ImportExport": the full and custom exports, and importing changed
 * grades, comments and new items back. Its first section, the categories and items, is checked by
 * {@link GradebookItemsTest}.
 */
class GradebookImportExportTest extends SakaiUiTestBase {

    private static final String NO_CHANGES = "The uploaded file contains no changes compared to the existing Gradebook data."
        + " Please review the file and ensure it contains at least one change to column or grade data.";

    @TempDir
    Path files;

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

    /** A Gradebook export: its rows of quoted values, the first one the headings. */
    static final class Csv {

        final List<List<String>> rows;

        Csv(List<List<String>> rows) {
            this.rows = rows;
        }

        static Csv read(Path file) {
            try {
                String text = Files.readString(file, StandardCharsets.UTF_8).replace("﻿", "");
                List<List<String>> rows = new ArrayList<>();
                for (String line : text.split("\r?\n")) {
                    if (!line.isEmpty()) {
                        rows.add(parse(line));
                    }
                }
                return new Csv(rows);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private static List<String> parse(String line) {
            List<String> values = new ArrayList<>();
            StringBuilder value = new StringBuilder();
            boolean quoted = false;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (quoted && c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    value.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = !quoted;
                } else if (c == ',' && !quoted) {
                    values.add(value.toString());
                    value.setLength(0);
                } else {
                    value.append(c);
                }
            }
            values.add(value.toString());
            return values;
        }

        List<String> headings() {
            return rows.get(0);
        }

        int column(String heading) {
            int column = headings().indexOf(heading);
            assertTrue(column >= 0, () -> heading + " is not in " + headings());
            return column;
        }

        List<String> row(String username) {
            return rows.stream().filter(row -> row.get(0).equals(username)).findFirst()
                .orElseThrow(() -> new AssertionError(username + " is not in the export"));
        }

        String get(String username, String heading) {
            return row(username).get(column(heading));
        }

        Csv set(String username, String heading, String value) {
            row(username).set(column(heading), value);
            return this;
        }

        /** Adds a column before the last one, which the Gradebook ignores, with a value for one student. */
        Csv addColumn(String heading, String username, String value) {
            int at = headings().size() - 1;
            for (List<String> row : rows) {
                row.add(at, row == headings() ? heading : row.get(0).equals(username) ? value : "");
            }
            return this;
        }

        Path write(Path file) {
            String text = rows.stream().map(row -> row.stream().map(value -> "\"" + value.replace("\"", "\"\"") + "\"")
                .collect(Collectors.joining(","))).collect(Collectors.joining("\n", "﻿", "\n"));
            try {
                return Files.writeString(file, text, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private void openImportExport(String siteUrl) {
        gradebook.open(siteUrl);
        gradebook.menu("Import / Export");
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.HEADING,
            new Page.GetByRoleOptions().setName("Export").setExact(true))).isVisible();
    }

    private Csv download(Locator button, String name) {
        Download download = page.waitForDownload(button::click);
        Path file = files.resolve(name);
        download.saveAs(file);
        return Csv.read(file);
    }

    private Csv exportGradebook(String name) {
        return download(page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Export Gradebook").setExact(true)), name);
    }

    /** Opens the Custom Export dialog. */
    private Locator customExport() {
        page.locator("button[data-bs-target='#customExportModal']").click();
        Locator dialog = page.locator("#customExportModal");
        assertThat(dialog).isVisible();
        return dialog;
    }

    /** Uploads a file on the Import / Export page and returns the page it leads to. */
    private void upload(Path file) {
        page.locator("input[type=file]").setInputFiles(file);
        page.locator("[name$='continuebutton']").click();
        page.waitForLoadState(LoadState.LOAD);
    }

    private Locator selectionRow(String title) {
        return page.locator("#grade_import_selection tr").filter(new Locator.FilterOptions().setHas(
            page.locator(".item_title").getByText(title, new Locator.GetByTextOptions().setExact(true))));
    }

    /** The comments row of an item, which only says "+ comments" and follows the item's own row. */
    private Locator commentRow(String title) {
        return selectionRow(title).locator("xpath=following-sibling::tr[1][contains(@class, 'comment')]");
    }

    private void next() {
        page.locator("[name$='nextbutton']").click();
        page.waitForLoadState(LoadState.LOAD);
    }

    /** Finishes the import from its confirmation page and checks it went through. */
    private void finish() {
        assertThat(page.getByText("Upon clicking Finish, you will be completing the following actions:")).isVisible();
        page.locator("[name$='finishbutton']").click();
        assertThat(gradebook.message("Gradebook items imported successfully!")).isVisible();
    }

    /** 2.01-2.06. */
    @Test
    void exportsListTheItemsAndTheCustomOneAddsCourseGradesAndCategories() {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser graded = members.newMember(siteUrl, "gb-export-a", "Student");
                SakaiHelper.TestUser other = members.newMember(siteUrl, "gb-export-b", "Student")) {
            String group = "Recitation " + id;
            sakai.addGroup(siteUrl, group, graded.username());
            gradebook.open(siteUrl);
            gradebook.categories("Categories & weighting", GradebookUi.Category.of("Cat1", "25"),
                GradebookUi.Category.of("Cat2", "75"), GradebookUi.Category.extraCredit("Cat-EC", "25"));
            gradebook.menu("Grades");
            String first = gradebook.addItem(GradebookUi.Item.of("IA " + id, "10").inCategory("Cat1"));
            gradebook.addItem(GradebookUi.Item.of("IB " + id, "10").inCategory("Cat2"));
            gradebook.grade(graded.username(), first, "8");

            // 2.01-2.03
            openImportExport(siteUrl);
            Csv full = exportGradebook("full.csv");
            assertEquals(List.of("Student ID", "Name", "IA " + id + " [10]", " * IA " + id, "IB " + id + " [10]",
                " * IB " + id, "# This column will be ignored"), full.headings());
            assertEquals("8", full.get(graded.username(), "IA " + id + " [10]"));
            assertEquals("", full.get(other.username(), "IA " + id + " [10]"));

            // 2.04-2.05
            Locator dialog = customExport();
            for (Locator option : dialog.locator("input[type=checkbox]:visible").all()) {
                if (!option.isChecked()) {
                    option.check();
                    page.waitForLoadState(LoadState.NETWORKIDLE);
                }
            }
            Locator downloadCustom = dialog.getByText("Download Custom Export", new Locator.GetByTextOptions().setExact(true));
            Csv custom = download(downloadCustom, "custom.csv");
            for (String heading : List.of("# Student Display ID", "# Section", "# Course Grade", "# Calculated Grade",
                    "# Grade Override", "# Cat: Cat1 (25%)", "# Cat: Cat2 (75%)")) {
                custom.column(heading);
            }
            assertEquals("B-", custom.get(graded.username(), "# Course Grade"));
            assertEquals("80", custom.get(graded.username(), "# Calculated Grade"));
            assertEquals("80", custom.get(graded.username(), "# Cat: Cat1 (25%)"));
            assertEquals(graded.username(), custom.get(graded.username(), "# Student Display ID"));

            // 2.06
            dialog.locator("select").selectOption(new SelectOption().setLabel(group));
            page.waitForLoadState(LoadState.NETWORKIDLE);
            Csv grouped = download(downloadCustom, "group.csv");
            assertEquals(2, grouped.rows.size(), "The headings and the group member only");
            grouped.row(graded.username());
        }
    }

    /** 3.01-3.13. */
    @Test
    void importedGradesUpdateTheItemsAndTheCategoryAveragesAreRecalculated() {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser graded = members.newMember(siteUrl, "gb-import-a", "Student");
                SakaiHelper.TestUser ungraded = members.newMember(siteUrl, "gb-import-b", "Student")) {
            gradebook.open(siteUrl);
            gradebook.categories("Categories & weighting", GradebookUi.Category.of("Cat1", "25"),
                GradebookUi.Category.of("Cat2", "75"));
            gradebook.menu("Grades");
            String titleA = "IA " + id;
            String titleB = "IB " + id;
            String first = gradebook.addItem(GradebookUi.Item.of(titleA, "10").inCategory("Cat1"));
            String second = gradebook.addItem(GradebookUi.Item.of(titleB, "10").inCategory("Cat2"));
            gradebook.grade(graded.username(), first, "8");

            openImportExport(siteUrl);
            Locator dialog = customExport();
            dialog.getByLabel("Category Averages").check();
            page.waitForLoadState(LoadState.NETWORKIDLE);
            Locator downloadCustom = dialog.getByText("Download Custom Export", new Locator.GetByTextOptions().setExact(true));
            Csv csv = download(downloadCustom, "custom.csv");
            dialog.locator(".btn-close").click();
            String scoreA = titleA + " [10]";
            String scoreB = titleB + " [10]";

            // 3.01-3.04
            upload(csv.set(graded.username(), scoreA, "9").write(files.resolve("changed.csv")));
            assertThat(page.getByText("Gradebook Item Import Selection")).isVisible();
            page.locator("#hideNoChanges").click();
            assertThat(selectionRow(titleA).locator(".item_status")).hasText("Update");
            assertThat(selectionRow(titleB)).isHidden();
            selectionRow(titleA).locator(".import_selection_item").check();
            next();
            finish();
            gradebook.open(siteUrl);
            gradebook.filterStudents(graded.username());
            assertThat(GradebookUi.value(gradebook.cell(first))).hasText("9");
            assertThat(gradebook.courseGrade()).containsText("(90%)");

            // 3.05-3.08
            openImportExport(siteUrl);
            upload(csv.set(ungraded.username(), scoreB, "7").write(files.resolve("new.csv")));
            page.locator("#hideNoChanges").click();
            assertThat(selectionRow(titleB).locator(".item_status")).hasText("Update");
            assertThat(selectionRow(titleA)).isHidden();
            selectionRow(titleB).locator(".import_selection_item").check();
            next();
            finish();
            gradebook.open(siteUrl);
            gradebook.filterStudents(ungraded.username());
            assertThat(GradebookUi.value(gradebook.cell(second))).hasText("7");
            assertThat(gradebook.courseGrade()).containsText("(70%)");

            // 3.09-3.11: the category averages are worked out, not imported, so a file that only changes them has no changes.
            openImportExport(siteUrl);
            upload(csv.set(graded.username(), "# Cat: Cat1 (25%)", "10").set(ungraded.username(), "# Cat: Cat1 (25%)", "50")
                .write(files.resolve("averages.csv")));
            assertThat(page.getByText(NO_CHANGES)).isVisible();
            gradebook.open(siteUrl);
            gradebook.filterStudents(graded.username());
            assertThat(gradebook.courseGrade()).containsText("(90%)");

            // 3.12-3.13
            gradebook.categories("No categories");
            openImportExport(siteUrl);
            dialog = customExport();
            assertThat(dialog.getByText("Category Averages")).hasCount(0);
        }
    }

    /** 4.01-4.14. */
    @Test
    void importRejectsUnchangedFilesAndInvalidGradesAndCreatesNewItems() {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser graded = members.newMember(siteUrl, "gb-break-a", "Student");
                SakaiHelper.TestUser ungraded = members.newMember(siteUrl, "gb-break-b", "Student")) {
            gradebook.open(siteUrl);
            String title = "X1 " + id;
            String item = gradebook.addItem(GradebookUi.Item.of(title, "10"));
            gradebook.grade(graded.username(), item, "5");
            String score = title + " [10]";
            String comments = " * " + title;

            // 4.01-4.03
            openImportExport(siteUrl);
            Csv csv = exportGradebook("full.csv");
            upload(csv.write(files.resolve("unchanged.csv")));
            assertThat(page.getByText(NO_CHANGES)).isVisible();

            // 4.04
            upload(csv.set(ungraded.username(), score, "-3").write(files.resolve("invalid.csv")));
            Locator error = page.getByText("The uploaded file contains invalid grades.");
            assertThat(error).containsText("Item score must be a non-negative number with a maximum of 10 digits before"
                + " and 2 digits after the decimal. Please remove or correct the invalid data and re-upload the file."
                + " The following student/grade pairs in the file are invalid:");
            assertThat(error).containsText(ungraded.username());
            assertThat(error).containsText("-3");

            // 4.05-4.07, with accents in the comment
            String comment = "Buen trabajo, José; sigue así";
            upload(csv.set(ungraded.username(), score, "").set(graded.username(), comments, comment)
                .write(files.resolve("comments.csv")));
            page.locator("#hideNoChanges").click();
            assertThat(selectionRow(title)).isHidden();
            Locator commentItem = commentRow(title);
            assertThat(commentItem.locator(".item_status")).hasText("Update");
            commentItem.locator(".import_selection_comment").check();
            next();
            finish();
            gradebook.open(siteUrl);
            gradebook.filterStudents(graded.username());
            Locator cell = gradebook.cell(item);
            assertThat(cell.locator(".gb-comment-notification")).isVisible();
            // The comment popup of the grade table encodes accents and "&" again, a known bug, so the saved comment is
            // read from its edit dialog.
            gradebook.gearMenu(cell, "Add/Edit Comment");
            Locator dialog = gradebook.dialog();
            assertThat(dialog.locator("textarea")).hasValue(comment);
            dialog.locator("input[value='Cancel']").click();
            assertThat(dialog).isHidden();

            // 4.08-4.09
            openImportExport(siteUrl);
            upload(csv.set(ungraded.username(), score, "7").write(files.resolve("grades.csv")));
            page.locator("#hideNoChanges").click();
            assertThat(selectionRow(title).locator(".item_status")).hasText("Update");
            selectionRow(title).locator(".import_selection_item").check();
            next();
            finish();
            gradebook.open(siteUrl);
            gradebook.filterStudents(ungraded.username());
            assertThat(GradebookUi.value(gradebook.cell(item))).hasText("7");

            // 4.10-4.14
            String created = "New " + id;
            openImportExport(siteUrl);
            upload(csv.addColumn(created + " [20]", graded.username(), "15").addColumn("* " + created, graded.username(), "Nice")
                .write(files.resolve("created.csv")));
            page.locator("#hideNoChanges").click();
            assertThat(selectionRow(created).locator(".item_status")).hasText("New");
            assertThat(selectionRow(created).locator(".item_points")).hasText("20");
            selectionRow(created).locator(".import_selection_item").check();
            commentRow(created).locator(".import_selection_comment").check();
            next();
            assertThat(page.getByText("New Item Creation (1 of 1)")).isVisible();
            assertThat(page.locator("input[name$='title']")).hasValue(created);
            page.locator("input[name$='released']").check();
            page.locator("input[name$='counted']").check();
            next();
            Locator confirmation = page.locator(".grade_import_confirmation").filter(new Locator.FilterOptions().setHasText(created));
            assertThat(confirmation).containsText("20");
            finish();
            gradebook.open(siteUrl);
            gradebook.filterStudents(graded.username());
            assertThat(GradebookUi.value(gradebook.cell(gradebook.itemId(created)))).hasText("15");
        }
    }
}
