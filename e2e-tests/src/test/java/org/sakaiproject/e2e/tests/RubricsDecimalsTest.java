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
 * Rubrics 1 regression script, "Rubrics - Decimals" sheet: rating points with decimals, rounded to two places,
 * with a decimal point and, in a site in Spanish, with a decimal comma.
 */
class RubricsDecimalsTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";

    private RubricsToolUi rubrics;

    @Test
    void pointsWithADecimalPoint() {
        // 1.01
        rubrics = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        rubrics.open(sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID)));
        Locator criterion = RubricsToolUi.criteria(rubrics.addRubric("Decimal 1")).nth(1);

        // 1.02 - 1.11
        assertPoints(criterion, List.of("-1.5", ".25", ".9849", "14.99999", "123456.789"),
                List.of("-1.5", "0.25", "0.98", "15", "123,456.79"));
    }

    @Test
    void pointsWithADecimalCommaInASpanishSite() throws IOException {
        // 2.01 - 2.03: the site in Spanish. Sakai takes the decimal comma of the site's language, whatever the
        // computer's language is.
        rubrics = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        String siteUrl = sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID));
        rubrics.siteLanguage(siteUrl, "es_ES");
        rubrics.open(siteUrl);

        // 2.04 - 2.14: the default criteria and ratings get their titles in Spanish, so they are taken by position.
        Locator rubric = rubrics.addRubric("Decimal 2");
        Locator criterion = RubricsToolUi.criteria(rubric).nth(1);
        assertPoints(criterion, List.of("-1,5", ",25", "0,9849", "14.99999", "123456.789"),
                List.of("-1,5", "0,25", "0,98", "15", "123.456,79"));

        // 3.01 - 3.02: the PDF export.
        Download pdf = page.waitForDownload(() -> rubric.locator("sakai-rubric-pdf a").click());
        assertEquals("Decimal 2.pdf", pdf.suggestedFilename());
        byte[] content = Files.readAllBytes(pdf.path());
        assertTrue(new String(content, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF"), "Decimal 2.pdf is not a PDF");
    }

    /**
     * Types the points of each rating of the second criterion (0, 5, 10, 15 and 20 points) in order, and checks
     * the points each rating then shows.
     */
    private void assertPoints(Locator criterion, List<String> typed, List<String> shown) {
        assertThat(criterion.locator(".rating-item")).hasCount(typed.size());
        for (int i = 0; i < typed.size(); i++) {
            Locator rating = criterion.locator(".rating-item").nth(i);
            rubrics.editRating(rating, null, typed.get(i), null);
            assertThat(RubricsToolUi.points(rating)).hasText(Pattern.compile(
                    "^\\s*" + shown.get(i).replace(".", "\\.") + "\\s+\\S+\\s*$"));
        }
    }
}
