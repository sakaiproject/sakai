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
 * Rubrics 1 regression script, "Creating & Editing Rubrics" sheet: adding, editing, copying, removing and
 * reordering criteria and ratings, their descriptions, the PDF export and removing rubrics.
 */
class RubricsCreateEditTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final String LONG_TEXT = "x".repeat(300);
    private static final String LONG_TITLE = "x".repeat(255);

    /**
     * Formatted text like the script's "Kitchen Sink" sample, which instructors copy from a Lessons page. The
     * description editor only keeps the formatting its toolbar offers, so text colours would be dropped.
     */
    private static final String KITCHEN_SINK = "<h1>Heading One</h1><h2>Heading Two</h2>"
            + "<p>A paragraph with <strong>bold</strong>, <em>italic</em> and <a href=\"https://www.sakailms.org/\">a link</a>.</p>"
            + "<ol><li>First numbered</li><li>Second numbered</li></ol>"
            + "<ul><li>First bullet</li><li>Second bullet</li></ul>"
            + "<blockquote><p>A block quote.</p></blockquote>";

    private RubricsToolUi rubrics;

    /** Opens the Rubrics tool of a new site and adds a rubric with the title, as steps x.01 - x.03 do. */
    private Locator newRubric(String title) {
        rubrics = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        rubrics.open(sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID)));
        return rubrics.addRubric(title);
    }

    @Test
    void criteriaAreAddedEditedCopiedAndRemoved() {
        // 1.01 - 1.03
        Locator rubric = newRubric("Rubric 1");
        RubricsToolUi.assertCriterionTitles(rubric, List.of("Criterion 1", "Criterion 2"));

        // 1.04 - 1.05
        Locator editor = RubricsToolUi.openCriterionEditor(rubrics.criterion(rubric, "Criterion 1"));
        assertThat(editor.locator("input[type='text']")).hasValue("Criterion 1");
        assertThat(editor.locator("sakai-editor")).isVisible();
        assertThat(editor.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel"))).isVisible();
        editor.locator("input[type='text']").fill("Criterion A");
        rubrics.saveCriterion(editor);
        RubricsToolUi.assertCriterionTitles(rubric, List.of("Criterion A", "Criterion 2"));

        // 1.07 - 1.09: copy.
        rubrics.saved(() -> rubrics.criterion(rubric, "Criterion A").locator(".criterion-actions button.clone").click());
        assertThat(rubrics.criterion(rubric, "Criterion A Copy")).hasCount(1);
        rubrics.renameCriterion(rubrics.criterion(rubric, "Criterion A Copy"), "Criterion B");
        RubricsToolUi.assertCriterionTitles(rubric, List.of("Criterion A", "Criterion 2", "Criterion B"));

        // 1.10 - 1.13: a new criterion with three ratings opens its editor; Cancel keeps its title.
        Locator added = rubrics.addCriterion(rubric, false);
        assertThat(added.locator(".rating-item")).hasCount(3);
        editor = RubricsToolUi.criterionEditor(added);
        editor.locator("input[type='text']").fill("Not saved");
        editor.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel")).click();
        assertThat(editor).isHidden();
        assertThat(rubrics.criterion(rubric, "New Criterion")).hasCount(1);
        rubrics.renameCriterion(rubrics.criterion(rubric, "New Criterion"), "Unwanted");

        // 1.14 - 1.17: removing, cancelled and then confirmed.
        Locator unwanted = rubrics.criterion(rubric, "Unwanted");
        Locator remove = unwanted.locator(".criterion-actions sakai-item-delete");
        remove.locator("button").first().click();
        Locator confirmation = remove.locator(".modal");
        assertThat(confirmation).containsText("Are you sure you want to remove \"Unwanted\" ?");
        confirmation.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel")).click();
        assertThat(confirmation).isHidden();
        assertThat(unwanted).hasCount(1);
        remove.locator("button").first().click();
        rubrics.saved(() -> confirmation.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Remove")).click());
        assertThat(unwanted).hasCount(0);

        // 1.18 - 1.19: since SAK-46890 a criterion needs a title, so the editor reports the error and keeps it.
        added = rubrics.addCriterion(rubric, false);
        editor = RubricsToolUi.criterionEditor(added);
        editor.locator("input[type='text']").fill("");
        editor.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save").setExact(true)).click();
        assertThat(editor.locator("[role='alert']")).isVisible();
        editor.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel")).click();
        assertThat(editor).isHidden();
        page.reload();
        Locator reloaded = rubrics.rubric("Rubric 1");
        RubricsToolUi.expand(reloaded);
        RubricsToolUi.assertCriterionTitles(reloaded, List.of("Criterion A", "Criterion 2", "Criterion B", "New Criterion"));

        // 1.20 - 1.21: the title stops at 255 characters.
        editor = RubricsToolUi.openCriterionEditor(rubrics.criterion(reloaded, "New Criterion"));
        editor.locator("input[type='text']").fill(LONG_TEXT);
        assertThat(editor.locator("input[type='text']")).hasValue(LONG_TITLE);
        rubrics.saveCriterion(editor);
        assertThat(rubrics.criterion(reloaded, LONG_TITLE)).hasCount(1);

        // 1.22: many criteria.
        for (int i = 0; i < 30; i++) {
            RubricsToolUi.cancel(RubricsToolUi.criterionEditor(rubrics.addCriterion(reloaded, false)));
        }
        assertThat(RubricsToolUi.criteria(reloaded)).hasCount(34);
        page.reload();
        Locator many = rubrics.rubric("Rubric 1");
        RubricsToolUi.expand(many);
        assertThat(RubricsToolUi.criteria(many)).hasCount(34);
    }

    @Test
    void ratingsAreAddedEditedAndRemoved() {
        // 2.01 - 2.03
        Locator rubric = newRubric("Rubric 2");
        Locator criterion = rubrics.criterion(rubric, "Criterion 1");
        RubricsToolUi.assertRatingTitles(criterion, List.of("Inadequate", "Meets expectations", "Exceeds expectations"));

        // 2.04 - 2.05: opening and cancelling a draft leaves the saved ratings unchanged.
        Locator addFirst = criterion.locator(".criterion-detail .add-criterion-item button");
        Locator editor = openNewRating(addFirst);
        assertThat(editor.locator("input[id^='rating-points-']")).hasValue("0");
        RubricsToolUi.cancel(editor);
        RubricsToolUi.assertRatingTitles(criterion, List.of("Inadequate", "Meets expectations", "Exceeds expectations"));

        // Save inserts the rating at the selected position, and the saved rating can be removed.
        editor = openNewRating(addFirst);
        rubrics.saveRating(editor);
        RubricsToolUi.assertRatingTitles(criterion, List.of("New Rating", "Inadequate", "Meets expectations", "Exceeds expectations"));
        Locator newRating = criterion.locator(".rating-item").first();
        assertThat(RubricsToolUi.points(newRating)).hasText(Pattern.compile("^\\s*0\\s+Points\\s*$"));
        removeRating(RubricsToolUi.openRatingEditor(newRating));
        RubricsToolUi.assertRatingTitles(criterion, List.of("Inadequate", "Meets expectations", "Exceeds expectations"));

        // 2.06: negative points.
        rubrics.editRating(RubricsToolUi.rating(criterion, "Inadequate"), null, "-1", null);
        assertThat(RubricsToolUi.points(RubricsToolUi.rating(criterion, "Inadequate"))).hasText(Pattern.compile("^\\s*-1\\s+Points\\s*$"));

        // 2.07 - 2.08: a rating added to the right of Inadequate.
        editor = openNewRating(RubricsToolUi.rating(criterion, "Inadequate").locator(".add-criterion-item button"));
        RubricsToolUi.fillRating(editor, "Rating 1", "2", null);
        rubrics.saveRating(editor);
        RubricsToolUi.assertRatingTitles(criterion, List.of("Inadequate", "Rating 1", "Meets expectations", "Exceeds expectations"));
        assertThat(RubricsToolUi.points(RubricsToolUi.rating(criterion, "Rating 1"))).hasText(Pattern.compile("^\\s*2\\s+Points\\s*$"));

        // 2.09 - 2.12: a rating added to the right of the last one, and Rating 1, removed from their editors.
        Locator addLast = RubricsToolUi.rating(criterion, "Exceeds expectations").locator(".add-criterion-item button");
        rubrics.saveRating(openNewRating(addLast));
        RubricsToolUi.assertRatingTitles(criterion, List.of("Inadequate", "Rating 1", "Meets expectations", "Exceeds expectations", "New Rating"));
        removeRating(RubricsToolUi.openRatingEditor(criterion.locator(".rating-item").last()));
        removeRating(RubricsToolUi.openRatingEditor(RubricsToolUi.rating(criterion, "Rating 1")));
        RubricsToolUi.assertRatingTitles(criterion, List.of("Inadequate", "Meets expectations", "Exceeds expectations"));

        // 2.13 - 2.14 and 2.16: a rating needs points, and since SAK-46890 a title, so neither empty field is saved.
        addLast = RubricsToolUi.rating(criterion, "Exceeds expectations").locator(".add-criterion-item button");
        editor = openNewRating(addLast);
        RubricsToolUi.fillRating(editor, null, "", null);
        editor.locator("button.btn-primary").click();
        Locator points = editor.locator("input[id^='rating-points-']");
        assertEquals("Enter a point value for this rating.", points.evaluate("input => input.validationMessage"));
        assertThat(editor).isVisible();
        RubricsToolUi.fillRating(editor, "", "0", null);
        editor.locator("button.btn-primary").click();
        assertThat(editor.locator("[role='alert']")).isVisible();
        RubricsToolUi.cancel(editor);
        RubricsToolUi.assertRatingTitles(criterion, List.of("Inadequate", "Meets expectations", "Exceeds expectations"));

        // 2.15: a fresh draft can be saved with valid points.
        editor = openNewRating(addLast);
        assertThat(editor.locator("input[id^='rating-title-edit-']")).hasValue("New Rating");
        RubricsToolUi.fillRating(editor, null, "5", null);
        rubrics.saveRating(editor);
        Locator last = RubricsToolUi.rating(criterion, "New Rating");
        assertThat(RubricsToolUi.points(last)).hasText(Pattern.compile("^\\s*5\\s+Points\\s*$"));

        // 2.17 - 2.18: the title stops at 255 characters.
        editor = RubricsToolUi.openRatingEditor(last);
        editor.locator("input[id^='rating-title-edit-']").fill(LONG_TEXT);
        assertThat(editor.locator("input[id^='rating-title-edit-']")).hasValue(LONG_TITLE);
        rubrics.saveRating(editor);
        page.reload();
        Locator reloaded = rubrics.rubric("Rubric 2");
        RubricsToolUi.expand(reloaded);
        Locator reloadedCriterion = rubrics.criterion(reloaded, "Criterion 1");
        RubricsToolUi.assertRatingTitles(reloadedCriterion, List.of("Inadequate", "Meets expectations", "Exceeds expectations", LONG_TITLE));
        assertThat(RubricsToolUi.points(RubricsToolUi.rating(reloadedCriterion, LONG_TITLE)))
                .hasText(Pattern.compile("^\\s*5\\s+Points\\s*$"));
        assertThat(RubricsToolUi.points(RubricsToolUi.rating(reloadedCriterion, "Inadequate")))
                .hasText(Pattern.compile("^\\s*-1\\s+Points\\s*$"));
    }

    @Test
    void cancelAfterRejectedRatingSaveRestoresSavedValues() {
        Locator rubric = newRubric("Rating validation");
        Locator criterion = rubrics.criterion(rubric, "Criterion 1");
        Locator rating = RubricsToolUi.rating(criterion, "Meets expectations");
        Locator editor = RubricsToolUi.openRatingEditor(rating);
        Locator points = editor.locator("input[id^='rating-points-']");
        Locator description = editor.locator("textarea");
        String savedPoints = points.inputValue();
        String savedDescription = description.inputValue();

        RubricsToolUi.fillRating(editor, "", "7", "Unsaved description");
        editor.locator("button.btn-primary").click();
        assertThat(editor.getByRole(AriaRole.ALERT)).isVisible();
        RubricsToolUi.cancel(editor);

        RubricsToolUi.openRatingEditor(rating);
        assertThat(editor.locator("input[id^='rating-title-edit-']")).hasValue("Meets expectations");
        assertThat(points).hasValue(savedPoints);
        assertThat(description).hasValue(savedDescription);
        assertThat(editor.getByRole(AriaRole.ALERT)).hasCount(0);

        RubricsToolUi.fillRating(editor, "Satisfactory", null, null);
        rubrics.saveRating(editor);
        assertThat(RubricsToolUi.rating(criterion, "Satisfactory")).hasCount(1);
    }

    @Test
    void criteriaAndRatingsAreReordered() throws IOException {
        // 3.01 - 3.04
        Locator rubric = newRubric("Rubric 3");
        rubrics.saved(() -> rubrics.criterion(rubric, "Criterion 2").locator(".criterion-actions button.clone").click());
        rubrics.renameCriterion(rubrics.criterion(rubric, "Criterion 2 Copy"), "Criterion 3");
        RubricsToolUi.assertCriterionTitles(rubric, List.of("Criterion 1", "Criterion 2", "Criterion 3"));

        // 3.05: dragging Criterion 1 to the bottom.
        rubrics.dragBelow(RubricsToolUi.handle(rubrics.criterion(rubric, "Criterion 1")),
                RubricsToolUi.titleColumn(rubrics.criterion(rubric, "Criterion 3")));
        RubricsToolUi.assertCriterionTitles(rubric, List.of("Criterion 2", "Criterion 3", "Criterion 1"));

        // 3.06 - 3.09: the E and D keys move the focused criterion up and down.
        rubrics.saved(() -> RubricsToolUi.handle(rubrics.criterion(rubric, "Criterion 3")).press("e"));
        RubricsToolUi.assertCriterionTitles(rubric, List.of("Criterion 3", "Criterion 2", "Criterion 1"));
        rubrics.saved(() -> RubricsToolUi.handle(rubrics.criterion(rubric, "Criterion 3")).press("d"));
        RubricsToolUi.assertCriterionTitles(rubric, List.of("Criterion 2", "Criterion 3", "Criterion 1"));

        // 3.10
        page.reload();
        Locator reloaded = rubrics.rubric("Rubric 3");
        RubricsToolUi.expand(reloaded);
        RubricsToolUi.assertCriterionTitles(reloaded, List.of("Criterion 2", "Criterion 3", "Criterion 1"));

        // 3.11 - 3.13: a new criterion, dragged to the top and removed.
        RubricsToolUi.cancel(RubricsToolUi.criterionEditor(rubrics.addCriterion(reloaded, false)));
        RubricsToolUi.assertCriterionTitles(reloaded, List.of("Criterion 2", "Criterion 3", "Criterion 1", "New Criterion"));
        // The editor restores dragging only after the modal finishes closing.
        Locator added = rubrics.criterion(reloaded, "New Criterion");
        assertThat(added).hasAttribute("draggable", "true");
        rubrics.dragAbove(RubricsToolUi.handle(added),
                RubricsToolUi.titleColumn(rubrics.criterion(reloaded, "Criterion 2")));
        RubricsToolUi.assertCriterionTitles(reloaded, List.of("New Criterion", "Criterion 2", "Criterion 3", "Criterion 1"));
        Locator remove = added.locator(".criterion-actions sakai-item-delete");
        remove.locator("button").first().click();
        rubrics.saved(() -> remove.locator(".modal").getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Remove")).click());
        RubricsToolUi.assertCriterionTitles(reloaded, List.of("Criterion 2", "Criterion 3", "Criterion 1"));

        // 3.14 - 3.16: the ratings of Criterion 3 from the highest to the lowest, dragging and with the keyboard.
        Locator criterion = rubrics.criterion(reloaded, "Criterion 3");
        RubricsToolUi.assertRatingTitles(criterion, List.of("Inadequate", "Poor", "Fair", "Good", "Exceptional"));
        rubrics.dragAbove(ratingHandle(criterion, "Exceptional"), RubricsToolUi.rating(criterion, "Inadequate"));
        RubricsToolUi.assertRatingTitles(criterion, List.of("Exceptional", "Inadequate", "Poor", "Fair", "Good"));
        for (int i = 0; i < 3; i++) {
            rubrics.saved(() -> ratingHandle(criterion, "Inadequate").press("d"));
        }
        RubricsToolUi.assertRatingTitles(criterion, List.of("Exceptional", "Poor", "Fair", "Good", "Inadequate"));
        for (int i = 0; i < 2; i++) {
            rubrics.saved(() -> ratingHandle(criterion, "Good").press("e"));
        }
        rubrics.saved(() -> ratingHandle(criterion, "Fair").press("e"));
        List<String> highestFirst = List.of("Exceptional", "Good", "Fair", "Poor", "Inadequate");
        RubricsToolUi.assertRatingTitles(criterion, highestFirst);
        page.reload();
        Locator sorted = rubrics.rubric("Rubric 3");
        RubricsToolUi.expand(sorted);
        RubricsToolUi.assertRatingTitles(rubrics.criterion(sorted, "Criterion 3"), highestFirst);

        // 5.01 - 5.02: the PDF export of Rubric 3.
        rubrics.assertExportsPdf(sorted, "Rubric 3.pdf");
    }

    @Test
    void descriptionsKeepTheirFormatting() throws IOException {
        // 4.01 - 4.04: the rubric title stops at 255 characters.
        rubrics = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        rubrics.open(sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID)));
        page.locator(".add-rubric").click();
        Locator titleEditor = page.locator("#site_rubrics sakai-rubric sakai-rubric-edit .modal.show");
        titleEditor.locator("input").fill(LONG_TEXT);
        assertThat(titleEditor.locator("input")).hasValue(LONG_TITLE);
        titleEditor.locator("input").fill("Rubric 4");
        rubrics.saved(() -> titleEditor.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save").setExact(true)).click());
        Locator rubric = rubrics.rubric("Rubric 4");
        assertThat(rubric.locator(".rubric-details")).isVisible();

        // 4.05 - 4.06: the description editor has Bold, Italic and Underline, and counts the words and characters.
        Locator editor = RubricsToolUi.openCriterionEditor(rubrics.criterion(rubric, "Criterion 1"));
        for (String button : List.of("bold", "italic", "underline")) {
            assertThat(editor.locator(".cke_button__" + button)).isVisible();
        }
        Locator body = editor.frameLocator("iframe.cke_wysiwyg_frame").locator("body");
        body.click();
        page.keyboard().type("First paragraph of the long description.");
        // The editor handles Enter itself, so let it take each step before the next one.
        assertThat(body).containsText("description.");
        page.keyboard().press("Enter");
        assertThat(body.locator("p")).hasCount(2);
        page.keyboard().type("Second paragraph.");
        assertThat(body.locator("p").last()).hasText("Second paragraph.");
        assertThat(editor.locator(".cke_wordcount")).containsText("Words: 8,");
        rubrics.saveCriterion(editor);
        assertThat(description(rubric, "Criterion 1").locator("p")).hasCount(2);

        // 4.07 - 4.08: a short description in its place.
        editor = RubricsToolUi.openCriterionEditor(rubrics.criterion(rubric, "Criterion 1"));
        RubricsToolUi.describe(editor, "<p>A short description.</p>");
        rubrics.saveCriterion(editor);
        assertThat(description(rubric, "Criterion 1")).hasText(Pattern.compile("^\\s*A short description\\.\\s*$"));

        // 4.09: formatting with the toolbar buttons.
        editor = RubricsToolUi.openCriterionEditor(rubrics.criterion(rubric, "Criterion 2"));
        body = editor.frameLocator("iframe.cke_wysiwyg_frame").locator("body");
        body.click();
        page.keyboard().press("ControlOrMeta+a");
        page.keyboard().press("Delete");
        for (String button : List.of("bold", "italic", "underline")) {
            editor.locator(".cke_button__" + button).click();
            page.keyboard().type(button);
            editor.locator(".cke_button__" + button).click();
            page.keyboard().type(" ");
        }
        rubrics.saveCriterion(editor);
        assertFormatted(description(rubric, "Criterion 2"));

        // 4.10: formatting with the keyboard shortcuts, in a new criterion.
        Locator added = rubrics.addCriterion(rubric, false);
        editor = RubricsToolUi.criterionEditor(added);
        RubricsToolUi.waitForEditor(editor);
        editor.locator("input[type='text']").fill("Criterion 3");
        editor.frameLocator("iframe.cke_wysiwyg_frame").locator("body").click();
        for (String[] shortcut : new String[][] {{"b", "bold"}, {"i", "italic"}, {"u", "underline"}}) {
            page.keyboard().press("ControlOrMeta+" + shortcut[0]);
            page.keyboard().type(shortcut[1]);
            page.keyboard().press("ControlOrMeta+" + shortcut[0]);
            page.keyboard().type(" ");
        }
        rubrics.saveCriterion(editor);
        assertFormatted(description(rubric, "Criterion 3"));

        // 4.11 - 4.15: formatted text pasted into the description of a new criterion keeps its formatting.
        added = rubrics.addCriterion(rubric, false);
        editor = RubricsToolUi.criterionEditor(added);
        RubricsToolUi.waitForEditor(editor);
        editor.locator("input[type='text']").fill("Criterion 4");
        paste(editor.frameLocator("iframe.cke_wysiwyg_frame").locator("body"), KITCHEN_SINK);
        assertThat(editor.frameLocator("iframe.cke_wysiwyg_frame").locator("blockquote")).isVisible();
        rubrics.saveCriterion(editor);
        Locator sink = description(rubric, "Criterion 4");
        for (String element : List.of("h1", "h2", "strong", "em", "ol > li", "ul > li", "a[href='https://www.sakailms.org/']",
                "blockquote")) {
            assertThat(sink.locator(element).first()).isVisible();
        }

        // 4.16 - 4.17: a rating description has no formatting, so the pasted text loses it.
        Locator criterion = rubrics.criterion(rubric, "Criterion 4");
        Locator zero = criterion.locator(".rating-item").first();
        Locator ratingEditor = RubricsToolUi.openRatingEditor(zero);
        assertThat(ratingEditor.locator(".cke, .cke_toolbar")).hasCount(0);
        // A text area takes only the plain text of what is pasted.
        ratingEditor.locator("textarea").fill(plainText(KITCHEN_SINK));
        assertThat(ratingEditor.locator("textarea")).hasValue(Pattern.compile("Heading One"));
        rubrics.saveRating(ratingEditor);
        Locator zeroDescription = zero.locator(".div-description");
        assertThat(zeroDescription).containsText("Heading One");
        assertThat(zeroDescription.locator("h1, strong, ol, blockquote")).hasCount(0);

        // 4.18: a long rating description.
        String page1 = "A long rating description. ".repeat(120).trim();
        Locator one = criterion.locator(".rating-item").nth(1);
        rubrics.editRating(one, null, null, page1);
        assertThat(one.locator(".div-description")).hasText(page1);

        // 4.19: the keyboard shortcuts don't format a rating description.
        ratingEditor = RubricsToolUi.openRatingEditor(one);
        Locator text = ratingEditor.locator("textarea");
        text.fill("");
        text.click();
        page.keyboard().press("ControlOrMeta+b");
        page.keyboard().type("plain ");
        page.keyboard().press("ControlOrMeta+i");
        page.keyboard().type("words");
        rubrics.saveRating(ratingEditor);
        assertThat(one.locator(".div-description")).hasText("plain words");
        assertThat(one.locator(".div-description strong, .div-description em, .div-description b")).hasCount(0);

        // 5.03 - 5.04: the PDF export of Rubric 4.
        rubrics.assertExportsPdf(rubric, "Rubric 4.pdf");
    }

    @Test
    void rubricsAreRemoved() {
        // 6.01 - 6.03
        rubrics = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        rubrics.open(sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID)));
        for (String title : List.of("Rubric 5", "Rubric 6", "Rubric 7")) {
            rubrics.addRubric(title);
        }

        // 6.04 - 6.07
        for (String title : List.of("Rubric 5", "Rubric 6")) {
            Locator remove = rubrics.rubric(title).locator(".actions sakai-item-delete");
            remove.locator("button").first().click();
            Locator confirmation = remove.locator(".modal");
            assertThat(confirmation).containsText("Are you sure you want to remove \"" + title + "\" ?");
            rubrics.saved(() -> confirmation.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Remove")).click());
            assertThat(rubrics.rubric(title)).hasCount(0);
        }
        page.reload();
        assertThat(rubrics.rubric("Rubric 7")).hasCount(1);
        assertThat(page.locator("#site_rubrics sakai-rubric")).hasCount(1);
    }

    /** Removes the rating of an open rating editor. */
    private Locator openNewRating(Locator addButton) {
        addButton.click();
        Locator editor = page.locator("sakai-rubric-criterion-rating-edit .modal.show");
        assertThat(editor.locator("input[id^='rating-title-edit-']")).isFocused();
        return editor;
    }

    private void removeRating(Locator editor) {
        rubrics.saved(() -> editor.locator("button.delete").click());
        // The editor goes with its rating, so wait for no dialog to be open instead.
        assertThat(page.locator(".modal.show")).hasCount(0);
    }

    private static Locator ratingHandle(Locator criterion, String title) {
        return RubricsToolUi.rating(criterion, title).locator(".drag-handle");
    }

    /** The description of a criterion, as the rubric shows it. */
    private Locator description(Locator rubric, String title) {
        return rubrics.criterion(rubric, title).locator(".criterion-detail > p").first();
    }

    private static void assertFormatted(Locator description) {
        assertThat(description.locator("strong")).hasText("bold");
        assertThat(description.locator("em")).hasText("italic");
        assertThat(description.locator("u")).hasText("underline");
    }

    /**
     * Pastes formatted text into an editor, as copying it from a page and pasting it does. The clipboard API is
     * only available to secure pages, so the paste event carries the text itself.
     */
    private static void paste(Locator editable, String html) {
        editable.click();
        editable.evaluate("(body, html) => {"
                + " const data = new DataTransfer();"
                + " data.setData('text/html', html);"
                + " data.setData('text/plain', new DOMParser().parseFromString(html, 'text/html').body.textContent);"
                + " body.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true })); }", html);
    }

    /** The text of formatted text, without its formatting. */
    private String plainText(String html) {
        return (String) page.evaluate("html => new DOMParser().parseFromString(html, 'text/html').body.textContent", html);
    }
}
