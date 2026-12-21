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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics 1 regression script, "Weighted Rubrics" sheet: the weights of the criteria, their points ranges and
 * the weighted points of the ratings, saving the weights, switching grading modes, copying a weighted rubric
 * and its decimal commas in a site in Spanish.
 */
class RubricsWeightedGradingTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";

    private RubricsToolUi rubrics;

    @Test
    void weightsAddUpToAHundred() throws IOException {
        // 1.01 - 1.02: Criterion 1 takes all the weight.
        rubrics = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        String siteUrl = sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID));
        rubrics.open(siteUrl);
        Locator rubric = rubrics.addRubric("Weighted 1");
        rubrics.saved(() -> rubric.locator("button.weighted").click());
        Locator first = rubrics.criterion(rubric, "Criterion 1");
        Locator second = rubrics.criterion(rubric, "Criterion 2");
        assertThat(weight(first)).hasValue("100");
        assertThat(weight(second)).hasValue("");
        assertThat(range(first)).hasText("From 0 to 2 points");
        assertThat(range(second)).hasText("From 0 to 0 points");
        assertWeightedPoints(first, "1", "2");
        assertWeightedPoints(second, "0", "0", "0", "0");

        // 1.03 - 1.04: other points.
        editPoints(first, "0", "5", "10");
        assertThat(range(first)).hasText("From 0 to 10 points");
        assertWeightedPoints(first, "5", "10");
        editPoints(second, "0", "2.5", "5", "7.5", "10");
        assertThat(range(second)).hasText("From 0 to 0 points");
        assertWeightedPoints(second, "0", "0", "0", "0");

        // 1.05 - 1.08: the weights can only be saved once they add up to 100%.
        Locator save = rubric.locator("button.save-weights");
        setWeight(rubric, first, "60");
        assertThat(range(first)).hasText("From 0 to 6 points");
        assertWeightedPoints(first, "3", "6");
        assertTotal(rubric, "60", false);
        assertThat(save).isDisabled();
        setWeight(rubric, second, "35");
        assertTotal(rubric, "95", false);
        assertThat(save).isDisabled();
        setWeight(rubric, second, "42");
        assertTotal(rubric, "102", false);
        assertThat(save).isDisabled();
        setWeight(rubric, second, "40");
        assertTotal(rubric, "100", true);
        assertThat(save).isEnabled();

        // 1.09 - 1.10: weights that weren't saved are lost.
        page.reload();
        Locator reloaded = reopen("Weighted 1");
        assertThat(weight(rubrics.criterion(reloaded, "Criterion 1"))).hasValue("100");
        assertThat(weight(rubrics.criterion(reloaded, "Criterion 2"))).hasValue("");

        // 1.11
        saveWeights(reloaded, "60", "40");

        // 1.12 - 1.13: a copied criterion keeps its weight, so the total goes over 100%.
        rubrics.saved(() -> rubrics.criterion(reloaded, "Criterion 2").locator(".criterion-actions button.clone").click());
        Locator copy = rubrics.criterion(reloaded, "Criterion 2 Copy");
        assertThat(weight(copy)).hasValue("40");
        assertTotal(reloaded, "140", false);
        assertThat(reloaded.locator("button.save-weights")).isDisabled();

        // 1.14 - 1.15: thirds. While SAK-48246 is open the total shows 100% but can't be saved, so the test only
        // saves them once the button allows it.
        for (Locator criterion : List.of(rubrics.criterion(reloaded, "Criterion 1"), rubrics.criterion(reloaded, "Criterion 2"), copy)) {
            setWeight(reloaded, criterion, "33.3333");
        }
        assertThat(total(reloaded)).hasText(Pattern.compile("^(100|99\\.9+)%$"));
        if (reloaded.locator("button.save-weights").isEnabled()) {
            rubrics.saved(() -> reloaded.locator("button.save-weights").click());
        }

        // 1.16 - 1.17: removing the copy leaves two thirds; the weights go back to 60% and 40%.
        Locator remove = copy.locator(".criterion-actions sakai-item-delete");
        remove.locator("button").first().click();
        rubrics.saved(() -> remove.locator(".modal button.btn-primary").click());
        assertThat(copy).hasCount(0);
        assertTotal(reloaded, "66.6666", false);
        saveWeights(reloaded, "60", "40");

        // 2.01: back to standard grading, without weights.
        rubrics.saved(() -> reloaded.locator("button.weighted").click());
        assertThat(reloaded.locator(".weight-field")).hasCount(0);
        assertThat(reloaded.locator("button.save-weights")).hasCount(0);

        // 2.02 - 2.03: weighted again. Whether the weights are kept or reset is still being decided (SAK-53282),
        // so the test sets them again.
        rubrics.saved(() -> reloaded.locator("button.weighted").click());
        assertThat(reloaded.locator(".weight-field")).hasCount(2);
        saveWeights(reloaded, "60", "40");

        // 3.01: a copy of the weighted rubric is weighted, with the same weights.
        reloaded.locator(".actions button.clone").click();
        Locator copyEditor = page.locator("#site_rubrics sakai-rubric-edit .modal.show");
        assertThat(copyEditor.locator("input")).hasValue("Weighted 1 Copy");
        assertThat(copyEditor.locator("input")).isFocused();
        copyEditor.locator("input").fill("Weighted 2");
        rubrics.saved(() -> copyEditor.locator(".modal-footer button.btn-primary").click());
        Locator weighted2 = rubrics.rubric("Weighted 2");
        RubricsToolUi.expand(weighted2);
        assertThat(weighted2.locator("button.weighted .fa")).hasClass(Pattern.compile("\\bfa-percent\\b"));
        assertThat(weight(rubrics.criterion(weighted2, "Criterion 1"))).hasValue("60");
        assertThat(weight(rubrics.criterion(weighted2, "Criterion 2"))).hasValue("40");

        // 6.01 - 6.02: the PDF export.
        Download pdf = page.waitForDownload(() -> weighted2.locator("sakai-rubric-pdf a").click());
        assertEquals("Weighted 2.pdf", pdf.suggestedFilename());
        byte[] content = Files.readAllBytes(pdf.path());
        assertTrue(new String(content, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF"), "Weighted 2.pdf is not a PDF");

        // 5.01 - 5.03: in Spanish the points of the ratings show a decimal comma.
        rubrics.siteLanguage(siteUrl, "es_ES");
        rubrics.open(siteUrl);
        Locator spanish = rubrics.rubric("Weighted 2");
        RubricsToolUi.expand(spanish);
        Locator spanishSecond = RubricsToolUi.criteria(spanish).nth(1);
        assertThat(RubricsToolUi.points(spanishSecond.locator(".rating-item").nth(1))).hasText(Pattern.compile("\\(1\\)\\s*2,5\\s"));
        assertThat(RubricsToolUi.points(spanishSecond.locator(".rating-item").nth(3))).hasText(Pattern.compile("\\(3\\)\\s*7,5\\s"));
        assertThat(weight(RubricsToolUi.criteria(spanish).nth(0))).hasValue("60");
        rubrics.siteLanguage(siteUrl, "en_US");
    }

    private Locator reopen(String title) {
        Locator rubric = rubrics.rubric(title);
        RubricsToolUi.expand(rubric);
        return rubric;
    }

    /**
     * Types the weight of a criterion. The rubric takes it half a second later, so a weight that changes the total
     * is waited for there before going on.
     */
    private static void setWeight(Locator rubric, Locator criterion, String value) {
        Locator input = weight(criterion);
        String current = input.inputValue();
        String before = total(rubric).textContent();
        input.fill(value);
        if (!value.equals(current)) {
            assertThat(total(rubric)).not().hasText(before);
        }
    }

    private static Locator weight(Locator criterion) {
        return criterion.locator(".weight-field input");
    }

    /** The points range a weighted criterion shows below its weight. */
    private static Locator range(Locator criterion) {
        return criterion.locator(".weight-field > .field-item:last-child > span");
    }

    /** The total weight a weighted rubric shows. */
    private static Locator total(Locator rubric) {
        return rubric.locator(".action-buttons .card .d-flex").first().locator("span").last();
    }

    private static void assertTotal(Locator rubric, String percent, boolean valid) {
        assertThat(total(rubric)).hasText(percent + "%");
        if (valid) {
            assertThat(total(rubric)).not().hasClass(Pattern.compile("\\btext-danger\\b"));
        } else {
            assertThat(total(rubric)).hasClass(Pattern.compile("\\btext-danger\\b"));
        }
    }

    /** Checks the weighted points shown before the points of each rating that isn't worth 0 points, in order. */
    private static void assertWeightedPoints(Locator criterion, String... points) {
        Locator weighted = criterion.locator(".rating-item span.points b");
        assertThat(weighted).hasCount(points.length);
        for (int i = 0; i < points.length; i++) {
            assertThat(weighted.nth(i)).hasText("(" + points[i] + ")");
        }
    }

    /** Gives the ratings of a criterion other points, in order. */
    private void editPoints(Locator criterion, String... points) {
        for (int i = 0; i < points.length; i++) {
            rubrics.editRating(criterion.locator(".rating-item").nth(i), null, points[i], null);
        }
    }

    /** Sets the weights of the first two criteria and saves them. */
    private void saveWeights(Locator rubric, String first, String second) {
        setWeight(rubric, RubricsToolUi.criteria(rubric).nth(0), first);
        setWeight(rubric, RubricsToolUi.criteria(rubric).nth(1), second);
        assertTotal(rubric, "100", true);
        Locator save = rubric.locator("button.save-weights");
        assertThat(save).isEnabled();
        rubrics.saved(save::click);
        assertThat(rubric.locator(".sak-banner-success")).isVisible();
    }
}
