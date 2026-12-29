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
import com.microsoft.playwright.Mouse;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.sakaiproject.e2e.support.SakaiHelper;

/** Steps in the Rubrics tool shared by the Rubrics tests: its rubrics, criteria and ratings, and their editors. */
final class RubricsToolUi {

    static final String TOOL_ID = "sakai.rubrics";

    /** The titles of the text nodes of each element, leaving out the editors nested in them. */
    private static final String OWN_TEXT = "els => els.map(el => [...el.childNodes]"
            + ".filter(node => node.nodeType === Node.TEXT_NODE).map(node => node.textContent).join('').trim())";

    private final Page page;
    private final SakaiHelper sakai;

    RubricsToolUi(Page page, SakaiHelper sakai) {
        this.page = page;
        this.sakai = sakai;
    }

    /**
     * Opens the Rubrics tool of the site, as the signed-in user. Its link is taken by its title in English or
     * Spanish, the languages of these tests' sites.
     */
    void open(String siteUrl) {
        sakai.gotoPath(siteUrl);
        page.locator("#portal-nav-sidebar a.btn-nav[href*='/site/" + sakai.siteIdFromUrl(siteUrl) + "/']:visible")
                .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*(Rubrics|Rúbricas)\\s*$")))
                .first().click();
        // The portal moves the focus once the page has loaded, which would interrupt the steps that follow.
        sakai.waitForPortalFocus();
        assertThat(page.locator("#site_rubrics")).isVisible();
    }

    /** Adds a rubric with the title in the open tool, as the Add Rubric button and its title editor do, and returns it expanded. */
    Locator addRubric(String title) {
        page.locator(".add-rubric").click();
        Locator editor = page.locator("#site_rubrics sakai-rubric sakai-rubric-edit .modal.show");
        editor.locator("input").fill(title);
        saved(() -> editor.locator(".modal-footer button.btn-primary").click());
        assertThat(editor).hasCount(0);
        Locator rubric = rubric(title);
        assertThat(rubric).hasCount(1);
        assertThat(rubric.locator(".rubric-details")).isVisible();
        return rubric;
    }

    /** A rubric of the site, by title. */
    Locator rubric(String title) {
        return page.locator("#site_rubrics sakai-rubric").filter(new Locator.FilterOptions()
                .setHas(page.locator(".rubric-name", new Page.LocatorOptions().setHasText(exactly(title)))));
    }

    /** Expands a collapsed rubric and waits for its criteria. */
    static void expand(Locator rubric) {
        Locator toggle = rubric.locator(".rubric-toggle");
        if (!"true".equals(toggle.getAttribute("aria-expanded"))) {
            toggle.click();
        }
        assertThat(rubric.locator(".rubric-details")).isVisible();
    }

    /** The criteria and criterion groups of a rubric, in order. */
    static Locator criteria(Locator rubric) {
        return rubric.locator(".criterion-row");
    }

    /** A criterion or criterion group of a rubric, by title. */
    Locator criterion(Locator rubric, String title) {
        return criteria(rubric).filter(new Locator.FilterOptions()
                .setHas(page.locator("h4.criterion-title > div.ms-1", new Page.LocatorOptions().setHasText(exactly(title)))));
    }

    /** The titles of the criteria and criterion groups of a rubric, in order. */
    static List<String> criterionTitles(Locator rubric) {
        return titles(rubric.locator(".criterion-row h4.criterion-title > div.ms-1"));
    }

    /** The titles of the ratings of a criterion, in order. */
    static List<String> ratingTitles(Locator criterion) {
        return titles(criterion.locator(".rating-item h5.criterion-item-title"));
    }

    /** Checks the titles of the criteria and criterion groups of a rubric, waiting for the list to be drawn. */
    static void assertCriterionTitles(Locator rubric, List<String> expected) {
        assertTitles(expected, () -> criterionTitles(rubric));
    }

    /** Checks the titles of the ratings of a criterion, waiting for the list to be drawn. */
    static void assertRatingTitles(Locator criterion, List<String> expected) {
        assertTitles(expected, () -> ratingTitles(criterion));
    }

    /** Reads the titles again until they are the expected ones or 5 seconds go by, as saving redraws the list later. */
    private static void assertTitles(List<String> expected, Supplier<List<String>> titles) {
        long deadline = System.currentTimeMillis() + 5000;
        List<String> actual = titles.get();
        while (!expected.equals(actual) && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            actual = titles.get();
        }
        assertEquals(expected, actual);
    }

    /** A rating of a criterion, by title. */
    static Locator rating(Locator criterion, String title) {
        int index = ratingTitles(criterion).indexOf(title);
        if (index < 0) {
            throw new AssertionError("No rating titled " + title + " in " + ratingTitles(criterion));
        }
        return criterion.locator(".rating-item").nth(index);
    }

    /** The points a rating shows, e.g. "2 Points". */
    static Locator points(Locator rating) {
        return rating.locator("span.points");
    }

    @SuppressWarnings("unchecked")
    private static List<String> titles(Locator elements) {
        return (List<String>) elements.evaluateAll(OWN_TEXT);
    }

    /** The editor of a criterion, open or not. */
    static Locator criterionEditor(Locator criterion) {
        return criterion.locator("sakai-rubric-criterion-edit .modal").first();
    }

    /** Opens the editor of a criterion and waits for it to be ready. */
    static Locator openCriterionEditor(Locator criterion) {
        criterion.locator("sakai-rubric-criterion-edit button.edit-criterion-button").first().click();
        Locator editor = criterionEditor(criterion);
        waitForCriterionEditor(editor);
        return editor;
    }

    /**
     * Waits for an opening criterion editor to be ready: once shown it moves the focus to the title, which
     * would take it from the description if that were being written already.
     */
    static void waitForCriterionEditor(Locator editor) {
        assertThat(editor.locator("input[type='text']")).isFocused();
        waitForEditor(editor);
    }

    /** Waits for the description editor of an open criterion editor to be ready. */
    static void waitForEditor(Locator editor) {
        // Rejected after a while, so that an editor that never gets ready fails the test instead of hanging it.
        editor.locator("sakai-editor").evaluate("el => new Promise((resolve, reject) => {"
                + " const deadline = Date.now() + 15000;"
                + " const check = () => el.editor?.status === 'ready' ? resolve()"
                + " : Date.now() > deadline ? reject(new Error('The description editor is not ready')) : setTimeout(check, 100);"
                + " check(); })");
    }

    /** Changes the title of a criterion through its editor. */
    void renameCriterion(Locator criterion, String title) {
        Locator editor = openCriterionEditor(criterion);
        editor.locator("input[type='text']").fill(title);
        saveCriterion(editor);
    }

    /** Saves an open criterion editor and waits for it to close. */
    void saveCriterion(Locator editor) {
        saved(() -> editor.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save").setExact(true)).click());
        assertThat(editor).isHidden();
    }

    /** Replaces the description in an open criterion editor with the HTML. */
    static void describe(Locator editor, String html) {
        waitForEditor(editor);
        editor.locator("sakai-editor").evaluate("(el, html) => new Promise(resolve => el.editor.setData(html, { callback: resolve }))", html);
    }

    /** The editor of a rating, open or not. */
    static Locator ratingEditor(Locator rating) {
        return rating.locator("sakai-rubric-criterion-rating-edit .modal");
    }

    /** Opens the editor of a rating and waits for its title to get the focus. */
    static Locator openRatingEditor(Locator rating) {
        rating.locator("sakai-rubric-criterion-rating-edit > button").click();
        Locator editor = ratingEditor(rating);
        assertThat(editor.locator("input[id^='rating-title-edit-']")).isFocused();
        return editor;
    }

    /** Fills in an open rating editor; a null field is left as it is. */
    static void fillRating(Locator editor, String title, String points, String description) {
        if (title != null) {
            editor.locator("input[id^='rating-title-edit-']").fill(title);
        }
        if (points != null) {
            editor.locator("input[id^='rating-points-']").fill(points);
        }
        if (description != null) {
            editor.locator("textarea").fill(description);
        }
    }

    /** Saves an open rating editor and waits for it to close. */
    void saveRating(Locator editor) {
        saved(() -> editor.locator("button.btn-primary").click());
        assertThat(editor).isHidden();
    }

    /** Edits a rating; a null field is left as it is. */
    void editRating(Locator rating, String title, String points, String description) {
        Locator editor = openRatingEditor(rating);
        fillRating(editor, title, points, description);
        saveRating(editor);
    }

    /**
     * Adds a criterion, or a criterion group, to the bottom of a rubric and returns it. A new one opens its
     * editor, which is left open for the caller.
     */
    Locator addCriterion(Locator rubric, boolean group) {
        int before = criteria(rubric).count();
        saved(() -> rubric.locator(group ? "button.add-empty-criterion" : "button.add-criterion").click());
        assertThat(criteria(rubric)).hasCount(before + 1);
        Locator added = criteria(rubric).last();
        assertThat(added.locator("h4.criterion-title > div.ms-1")).hasText(group ? "New Criterion Group" : "New Criterion");
        waitForCriterionEditor(criterionEditor(added));
        return added;
    }

    /** Closes an open criterion editor with its Cancel button. */
    static void cancel(Locator editor) {
        editor.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel")).click();
        assertThat(editor).isHidden();
    }

    /** The drag handle of a criterion or criterion group. */
    static Locator handle(Locator criterion) {
        return criterion.locator("h4.criterion-title .drag-handle");
    }

    /**
     * The title column of a criterion, where another one is dropped: its ratings are a list of their own,
     * which doesn't take criteria.
     */
    static Locator titleColumn(Locator criterion) {
        return criterion.locator(".criterion-detail");
    }

    /** Drags an item by its handle to the lower half of another one, and waits for the new order to be saved. */
    void dragBelow(Locator handle, Locator target) {
        drag(handle, target, 0.9);
    }

    /** Drags an item by its handle to the upper or left half of another one, and waits for the new order to be saved. */
    void dragAbove(Locator handle, Locator target) {
        drag(handle, target, 0.1);
    }

    private void drag(Locator handle, Locator target, double fraction) {
        BoundingBox box = target.boundingBox();
        Locator.HoverOptions drop = new Locator.HoverOptions().setPosition(box.width * fraction, box.height * fraction);
        // The browser does not always start a drag from the first press and move. The reorderer marks the dragged item,
        // so the drag is started again until it is; releasing a drag that has not moved anything saves nothing.
        sakai.retryUntil(() -> {
            page.mouse().up();
            handle.hover();
            page.mouse().down();
            BoundingBox start = handle.boundingBox();
            page.mouse().move(start.x + start.width / 2, start.y + start.height / 2 + 5, new Mouse.MoveOptions().setSteps(5));
        }, () -> assertThat(page.locator("[draggable='true'].dragging"))
            .hasCount(1, new LocatorAssertions.HasCountOptions().setTimeout(SakaiHelper.RETRY_CHECK_TIMEOUT_MS)));
        saved(() -> {
            try {
                // The reorderer accepts the drop after dragover, which can require a second move.
                target.hover(drop);
                target.hover(drop);
            } finally {
                page.mouse().up();
            }
        });
    }

    /** Exports a rubric and checks that the download is a PDF with the expected name. */
    void assertExportsPdf(Locator rubric, String filename) throws IOException {
        Download pdf = page.waitForDownload(() -> rubric.locator("sakai-rubric-pdf a").first().click());
        assertEquals(filename, pdf.suggestedFilename());
        byte[] content = Files.readAllBytes(pdf.path());
        assertTrue(new String(content, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF"), filename + " is not a PDF");
    }

    /** The weight field of a criterion in a weighted rubric. */
    static Locator weight(Locator criterion) {
        return criterion.locator(".weight-field input");
    }

    /** The total weight a weighted rubric shows. */
    static Locator total(Locator rubric) {
        return rubric.locator(".action-buttons .card .d-flex").first().locator("span").last();
    }

    /**
     * Types the weight of a criterion. The rubric takes it half a second later, so a weight that changes the total
     * is waited for there before going on.
     */
    static void setWeight(Locator rubric, Locator criterion, String value) {
        Locator input = weight(criterion);
        String current = input.inputValue();
        String before = total(rubric).textContent();
        input.fill(value);
        if (!value.equals(current)) {
            assertThat(total(rubric)).not().hasText(before);
        }
    }

    /** Sets the weights of the criteria of a weighted rubric in order, and saves them. */
    void saveWeights(Locator rubric, String... weights) {
        for (int i = 0; i < weights.length; i++) {
            setWeight(rubric, criteria(rubric).nth(i), weights[i]);
        }
        Locator save = rubric.locator("button.save-weights");
        assertThat(save).isEnabled();
        saved(save::click);
        assertThat(rubric.locator(".sak-banner-success")).isVisible();
    }

    /** Makes a rubric of the site list private, if it's public. */
    void makePrivate(Locator rubric) {
        Locator icon = rubric.locator("button.share .fa");
        if (icon.getAttribute("class").contains("fa-users")) {
            saved(() -> rubric.locator("button.share").click());
        }
        assertThat(icon).hasClass(Pattern.compile("\\bfa-user\\b"));
    }

    /** Signs in as a new account to turn off the Sakai tutorial, which would come up over the rubrics. */
    void skipTutorial(SakaiHelper.TestUser user) {
        sakai.login(user.username());
        String userId = (String) page.evaluate("portal.user.id");
        assertTrue(page.request().put("/direct/userPrefs/updateKey/" + userId
                + "/sakai:portal:tutorialFlag?tutorialFlag=1").ok(), "The tutorial of " + user.username() + " is still on");
    }

    /** Sets the language of a site from Site Info, as its instructor. */
    void siteLanguage(String siteUrl, String locale) {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Site Info");
        page.locator(".navIntraTool a, .navIntraTool button")
                .filter(new Locator.FilterOptions().setHasText("Edit Site Information")).first().click();
        page.locator("#locales").selectOption(locale);
        page.locator("input[type='submit'][name='continue']").click();
        sakai.submitForm(() -> page.locator("input[name='eventSubmit_doSave_siteInfo']").click());
        assertThat(page.locator("html")).hasAttribute("lang", locale.replace('_', '-'));
    }

    /** Runs the action and waits for the change it saves in the Rubrics API. */
    void saved(Runnable action) {
        Response response = page.waitForResponse(result -> result.url().contains("/rubrics")
                && !result.request().method().equals("GET"),
                new Page.WaitForResponseOptions().setTimeout(SakaiHelper.SLOW_STATE_TIMEOUT_MS), action);
        assertTrue(response.ok(), () -> response.request().method() + " " + response.url() + " returned " + response.status());
    }

    /** A pattern matching the whole text, for Playwright filters (JavaScript regular expressions have no \Q...\E quoting). */
    static Pattern exactly(String text) {
        return Pattern.compile("^\\s*" + text.replaceAll("[^\\w\\s]", "\\\\$0") + "\\s*$");
    }
}
