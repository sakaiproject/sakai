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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PollTest extends SakaiUiTestBase {

    private static String sakaiUrl;
    private static final String POLL_TITLE = "Playwright Poll & Options " + System.currentTimeMillis();
    private static final String LIMITS_POLL_TITLE = "Playwright Poll Limits " + System.currentTimeMillis();
    private static final String DEFAULT_DATES_POLL_TITLE = "Playwright Default Dates Poll & Options " + System.currentTimeMillis();
    private static final String BULK_POLL_TITLE_ONE = "Playwright Bulk Poll & <b>One</b> " + System.currentTimeMillis();
    private static final String BULK_POLL_TITLE_TWO = "Playwright Bulk Poll Two " + System.currentTimeMillis();
    private static boolean pollWithTwoOptionsCreated;

    @Test
    @Order(1)
    void createsSiteWithPolls() {
        if (sakaiUrl != null) {
            return;
        }
        sakai.login("instructor1");
        sakaiUrl = sakai.createCourse("instructor1", List.of("sakai\\.poll"));
    }

    @Test
    @Order(2)
    void canCreatePollWithTwoOptions() {
        ensurePollWithTwoOptionsExists();
    }

    private void ensurePollWithTwoOptionsExists() {
        if (pollWithTwoOptionsCreated) {
            return;
        }

        createsSiteWithPolls();
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Poll");

        page.locator(".navIntraTool").getByRole(AriaRole.LINK,
            new Locator.GetByRoleOptions().setName("Add").setExact(true)).click();

        page.locator("form:visible input[type=\"text\"]").first().fill(POLL_TITLE);

        assertThat(page.locator("#cke_poll-details")).isVisible();
        sakai.typeCkEditor("poll-details", "<strong>Choose one answer.</strong>");

        LocalDateTime now = LocalDateTime.now();
        // Keep poll open regardless of browser/server timezone differences in CI.
        String openDateTime = now.minusDays(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        String closeDateTime = now.plusDays(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));

        page.locator("input[name=\"openDate\"]").fill(openDateTime);
        page.locator("input[name=\"closeDate\"]").fill(closeDateTime);

        page.locator("form:visible").first().locator("button[type=\"submit\"]:has-text(\"Save\"), button[type=\"submit\"]:has-text(\"Add\"), button[type=\"submit\"]:has-text(\"Create\"), button[type=\"submit\"]:has-text(\"Continue\"), input[type=\"submit\"][value*=\"Save\"], input[type=\"submit\"][value*=\"Add\"], input[type=\"submit\"][value*=\"Create\"], input[type=\"submit\"][value*=\"Continue\"], .act button:has-text(\"Save\"), .act button:has-text(\"Add\"), .act button:has-text(\"Create\"), .act button:has-text(\"Continue\"), .act input[value*=\"Save\"], .act input[value*=\"Add\"], .act input[value*=\"Create\"], .act input[value*=\"Continue\"]")
            .first()
            .click(new Locator.ClickOptions().setForce(true));

        assertThat(page.locator("#cke_option-text")).isVisible();
        sakai.typeCkEditor("option-text", "<strong>Yes</strong>");
        page.locator("button:has-text(\"Save\"), input[type=\"submit\"][value*=\"Save\"]").first().click(new Locator.ClickOptions().setForce(true));

        assertThat(page.locator(".sak-banner-success")).isVisible();
        assertThat(page.locator("#poll-text")).hasValue(POLL_TITLE);
        assertThat(page.locator("#poll-details")).hasValue(Pattern.compile("<strong>Choose one answer\\.</strong>"));
        assertThat(page.locator("td strong").filter(new Locator.FilterOptions().setHasText("Yes"))).isVisible();

        Locator addOptionButton = addOptionControl();
        if (!isVisible(addOptionButton, 5_000)) {
            Locator pollLink = page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(Pattern.compile("^" + Pattern.quote(POLL_TITLE) + "$"))).first();
            if (isVisible(pollLink, 5_000)) {
                pollLink.click(new Locator.ClickOptions().setForce(true));
            }
            addOptionButton = addOptionControl();
        }

        assertThat(addOptionButton).isVisible();
        addOptionButton.click(new Locator.ClickOptions().setForce(true));

        sakai.typeCkEditor("option-text", "No");
        page.locator("button:has-text(\"Save\"), input[type=\"submit\"][value*=\"Save\"]").first().click(new Locator.ClickOptions().setForce(true));

        assertThat(page.locator(".sak-banner-success")).isVisible();
        assertThat(page.locator("#poll-text")).hasValue(POLL_TITLE);
        page.locator("button:has-text(\"Save\"), input[type=\"submit\"][value*=\"Save\"]").first().click(new Locator.ClickOptions().setForce(true));

        assertThat(page.locator(".sak-banner-success")).containsText("Poll saved successfully");
        assertThat(page.locator("a[href*='/voteQuestion']")).hasText(POLL_TITLE);
        pollWithTwoOptionsCreated = true;
    }

    @Test
    @Order(3)
    void cannotSavePollWithInvalidMinMaxOptions() {
        createsSiteWithPolls();
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Poll");

        page.locator(".navIntraTool").getByRole(AriaRole.LINK,
            new Locator.GetByRoleOptions().setName("Add").setExact(true)).click();

        page.locator("#poll-text").fill(LIMITS_POLL_TITLE);
        sakai.typeCkEditor("poll-details", "Poll limits regression test");

        LocalDateTime now = LocalDateTime.now();
        page.locator("input[name=\"openDate\"]").fill(now.minusDays(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")));
        page.locator("input[name=\"closeDate\"]").fill(now.plusDays(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")));

        Locator saveButton = page.locator("form:has(#poll-text) input[type=submit]");
        Locator minOptions = page.locator("#min-options");
        Locator maxOptions = page.locator("#max-options");

        // Set the blank value directly so this exercises form validation independently of number input keyboard behavior.
        minOptions.evaluate("input => input.value = ''");
        maxOptions.fill("2");
        assertThat(minOptions).hasValue("");
        sakai.submitForm(saveButton::click);
        assertThat(page.locator("#min-options")).hasClass(Pattern.compile(".*is-invalid.*"));
        assertThat(page.locator("body")).containsText(Pattern.compile("minimum number of options is a required field", Pattern.CASE_INSENSITIVE));

        // blank max
        minOptions.fill("1");
        maxOptions.evaluate("input => input.value = ''");
        assertThat(maxOptions).hasValue("");
        sakai.submitForm(saveButton::click);
        assertThat(page.locator("#max-options")).hasClass(Pattern.compile(".*is-invalid.*"));
        assertThat(page.locator("body")).containsText(Pattern.compile("maximum number of options is a required field", Pattern.CASE_INSENSITIVE));

        // min greater than max
        page.locator("input[name=\"minOptions\"]").fill("5");
        page.locator("input[name=\"maxOptions\"]").fill("2");
        sakai.submitForm(saveButton::click);
        assertThat(page.locator("#min-options")).hasClass(Pattern.compile(".*is-invalid.*"));
        assertThat(page.locator("body")).containsText(Pattern.compile("less than or equal to", Pattern.CASE_INSENSITIVE));

        // fix min/max to values that will exceed the number of available options, then proceed
        page.locator("input[name=\"minOptions\"]").fill("6");
        page.locator("input[name=\"maxOptions\"]").fill("6");
        sakai.submitForm(saveButton::click);

        sakai.typeCkEditor("option-text", "<p>&nbsp;&nbsp;&nbsp;</p>");
        page.locator("button[name='submitAction'][value='save']").click();
        assertThat(page.locator("#option-text ~ .invalid-feedback")).containsText("You must specify some text for the option");

        sakai.typeCkEditor("option-text",
            "<video controls=\"controls\" preload=\"none\"><source src=\"/media/video.mp4\" type=\"video/mp4\"></video>");
        page.locator("button:has-text(\"Save\"), input[type=\"submit\"][value*=\"Save\"]").first().click(new Locator.ClickOptions().setForce(true));
        assertThat(page.locator(".sak-banner-success")).isVisible();
        assertThat(page.locator("td video > source")).hasAttribute("src", "/media/video.mp4");

        Locator addOptionButton = addOptionControl();
        if (!isVisible(addOptionButton, 5_000)) {
            Locator pollLink = page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(Pattern.compile("^" + Pattern.quote(LIMITS_POLL_TITLE) + "$"))).first();
            if (isVisible(pollLink, 5_000)) {
                pollLink.click(new Locator.ClickOptions().setForce(true));
            }
            addOptionButton = addOptionControl();
        }

        assertThat(addOptionButton).isVisible();
        addOptionButton.click(new Locator.ClickOptions().setForce(true));

        sakai.typeCkEditor("option-text", "<img src=\"/library/skin/images/accept.png\" alt=\"Image-only answer\">");
        page.locator("button:has-text(\"Save\"), input[type=\"submit\"][value*=\"Save\"]").first().click(new Locator.ClickOptions().setForce(true));
        assertThat(page.locator(".sak-banner-success")).isVisible();
        assertThat(page.locator("td img[alt='Image-only answer']")).isVisible();

        // min/max of 6 exceeds the 2 available options
        page.locator("button:has-text(\"Save\"), input[type=\"submit\"][value*=\"Save\"]").first().click(new Locator.ClickOptions().setForce(true));
        assertThat(page.locator("#max-options")).hasClass(Pattern.compile(".*is-invalid.*"));
        assertThat(page.locator("body")).containsText(Pattern.compile("add more answer options", Pattern.CASE_INSENSITIVE));
    }

    @Test
    @Order(4)
    void newPollFormPrefillsDatesAndAllowsSave() {
        createsSiteWithPolls();
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Poll");

        page.locator(".navIntraTool").getByRole(AriaRole.LINK,
            new Locator.GetByRoleOptions().setName("Add").setExact(true)).click();

        page.locator("form:visible input[type=\"text\"]").first().fill(DEFAULT_DATES_POLL_TITLE);

        assertThat(page.locator("label[for=\"poll-text\"]")).hasClass(Pattern.compile(".*required.*"));
        assertThat(page.locator("label[for=\"open-date\"]")).hasClass(Pattern.compile(".*required.*"));
        assertThat(page.locator("label[for=\"close-date\"]")).hasClass(Pattern.compile(".*required.*"));
        assertThat(page.locator("label[for=\"min-options\"]")).hasClass(Pattern.compile(".*required.*"));
        assertThat(page.locator("label[for=\"max-options\"]")).hasClass(Pattern.compile(".*required.*"));

        assertThat(page.locator("input[name=\"openDate\"]")).not().hasValue("");
        assertThat(page.locator("input[name=\"closeDate\"]")).not().hasValue("");

        page.locator("form:visible").first().locator("button[type=\"submit\"]:has-text(\"Save\"), button[type=\"submit\"]:has-text(\"Add\"), button[type=\"submit\"]:has-text(\"Create\"), button[type=\"submit\"]:has-text(\"Continue\"), input[type=\"submit\"][value*=\"Save\"], input[type=\"submit\"][value*=\"Add\"], input[type=\"submit\"][value*=\"Create\"], input[type=\"submit\"][value*=\"Continue\"], .act button:has-text(\"Save\"), .act button:has-text(\"Add\"), .act button:has-text(\"Create\"), .act button:has-text(\"Continue\"), .act input[value*=\"Save\"], .act input[value*=\"Add\"], .act input[value*=\"Create\"], .act input[value*=\"Continue\"]")
            .first()
            .click(new Locator.ClickOptions().setForce(true));

        assertThat(page.locator("#cke_option-text")).isVisible();
        assertThat(page.locator("body")).containsText(DEFAULT_DATES_POLL_TITLE);

        page.locator("a[href*='/votePolls']").first().click();
        assertThat(page.getByText(DEFAULT_DATES_POLL_TITLE + " (awaiting options)", new Page.GetByTextOptions().setExact(true))).isVisible();
    }

    @Test
    @Order(5)
    void canBulkImportPollsFromText() {
        createsSiteWithPolls();
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Poll");

        page.locator(".navIntraTool").getByRole(AriaRole.LINK,
            new Locator.GetByRoleOptions().setName("Bulk Creation").setExact(true)).click();

        assertThat(page.locator("#poll-uploaded-text")).isVisible();
        assertThat(page.locator("label[for=\"poll-uploaded-text\"]")).isVisible();
        assertThat(page.locator("label[for=\"poll-upload-file\"]")).isVisible();
        assertThat(page.locator("a[href*='/pollImport/sample']")).isVisible();

        Download sampleDownload = page.waitForDownload(
            () -> page.locator("a[href*='/pollImport/sample']").click(new Locator.ClickOptions().setForce(true))
        );
        assertTrue(sampleDownload.suggestedFilename().endsWith(".csv"));

        LocalDateTime now = LocalDateTime.now();
        String openDate = now.minusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE);
        String closeDate = now.plusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE);
        String csv = String.join("\n",
            "Question,Description,Access,Groups,Opening date,Opening time,Closing date,Closing time,Minimum options,Maximum options,Results visibility,Option 1,Option 2",
            BULK_POLL_TITLE_ONE + ",Bulk import details,site,," + openDate + ",09:00," + closeDate + ",17:00,1,1,1,Alpha,Beta",
            BULK_POLL_TITLE_TWO + ",Bulk import details,site,," + openDate + ",09:00," + closeDate + ",17:00,1,1,1,Yes,No"
        );

        page.locator("#poll-uploaded-text").fill(csv);
        page.locator("form:visible input[type=\"submit\"], form:visible button[type=\"submit\"]").first()
            .click(new Locator.ClickOptions().setForce(true));

        assertThat(page.locator(".sak-banner-success")).containsText("Polls imported successfully");
        assertThat(page.locator("body")).containsText(BULK_POLL_TITLE_ONE);
        assertThat(page.locator("body")).containsText(BULK_POLL_TITLE_TWO);
    }

    @Test
    @Order(6)
    void canVoteAndViewResultsChart() {
        ensurePollWithTwoOptionsExists();
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Poll");

        Locator pollRow = page.locator("tr").filter(new Locator.FilterOptions().setHasText(POLL_TITLE)).first();
        assertThat(pollRow).isVisible();

        pollRow.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(POLL_TITLE))
            .first()
            .click(new Locator.ClickOptions().setForce(true));

        page.locator("input[name=\"selectedOptionIds\"]").first().check();
        page.locator("form:visible input[type=\"submit\"], form:visible button[type=\"submit\"]").first()
            .click(new Locator.ClickOptions().setForce(true));

        page.waitForURL(Pattern.compile(".*/voteThanks\\?voteRef=.*"));
        assertThat(page.locator(".portletBody .fw-bold")).containsText(Pattern.compile(".+"));

        page.locator("input[type=\"button\"][onclick*=\"/votePolls\"], button[onclick*=\"/votePolls\"], .act input[type=\"button\"], .act button").first()
            .click(new Locator.ClickOptions().setForce(true));

        assertThat(pollRow).isVisible();
        pollRow.locator("a[href*='/voteResults']").first()
            .click(new Locator.ClickOptions().setForce(true));

        assertThat(page.locator("#poll-results-chart")).isVisible();
        page.waitForFunction(
            "() => { const canvas = document.querySelector('#poll-results-chart');"
                + " if (!canvas) { return false; }"
                + " const chart = window.Chart && typeof window.Chart.getChart === 'function'"
                + " ? window.Chart.getChart(canvas) : null;"
                + " return Boolean(chart || window.pollResultsChartData); }"
        );
        Boolean chartInitialized = (Boolean) page.evaluate(
            "() => { const canvas = document.querySelector('#poll-results-chart');"
                + " if (!canvas) { return false; }"
                + " const chart = window.Chart && typeof window.Chart.getChart === 'function'"
                + " ? window.Chart.getChart(canvas) : null;"
                + " return Boolean(chart || window.pollResultsChartData); }"
        );
        assertTrue(chartInitialized);
        Locator resultsTable = page.locator(".table-responsive table").first();
        assertThat(resultsTable).containsText("Yes");
        assertThat(resultsTable).containsText(Pattern.compile("100\\s*%"));

        Locator csvExport = page.locator("a[href*='/polls/export/csv/']").first();
        assertThat(csvExport).isVisible();
        Download csvDownload = page.waitForDownload(() -> csvExport.click(new Locator.ClickOptions().setForce(true)));
        assertTrue(csvDownload.suggestedFilename().endsWith(".csv"));

        Locator xlsxExport = page.locator("a[href*='/polls/export/xlsx/']").first();
        assertThat(xlsxExport).isVisible();
        Download xlsxDownload = page.waitForDownload(() -> xlsxExport.click(new Locator.ClickOptions().setForce(true)));
        assertTrue(xlsxDownload.suggestedFilename().endsWith(".xlsx"));
    }

    @Test
    @Order(7)
    void bulkImportShowsRowSpecificErrorForInvalidCsv() {
        createsSiteWithPolls();
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Poll");

        page.locator(".navIntraTool").getByRole(AriaRole.LINK,
            new Locator.GetByRoleOptions().setName("Bulk Creation").setExact(true)).click();

        LocalDateTime now = LocalDateTime.now();
        String openDate = now.minusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE);
        String closeDate = now.plusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE);
        // Row 2 is valid; row 3 has an invalid opening date, so the error must name row 3, not row 2.
        String csv = String.join("\n",
            "Question,Description,Access,Groups,Opening date,Opening time,Closing date,Closing time,Minimum options,Maximum options,Results visibility,Option 1,Option 2",
            "Valid bulk import row,,site,," + openDate + ",09:00," + closeDate + ",17:00,1,1,1,Alpha,Beta",
            "Invalid bulk import row,,site,,not-a-date,09:00," + closeDate + ",17:00,1,1,1,Yes,No"
        );

        page.locator("#poll-uploaded-text").fill(csv);
        page.locator("form:visible input[type=\"submit\"], form:visible button[type=\"submit\"]").first()
            .click(new Locator.ClickOptions().setForce(true));

        assertThat(page.locator("[role=\"alert\"].sak-banner-error")).containsText("Row 3");
    }

    @Test
    @Order(8)
    void canUploadDownloadedCsvTemplate() {
        createsSiteWithPolls();
        sakai.login("instructor1");
        page.navigate(sakaiUrl);
        sakai.toolClick("Poll");

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Bulk Creation")).click();
        Download sample = page.waitForDownload(() -> page.locator("a[href*='/pollImport/sample']").click());
        page.locator("#poll-upload-file").setInputFiles(sample.path());
        page.locator("form:visible input[type=\"submit\"], form:visible button[type=\"submit\"]").first().click();

        assertThat(page.locator(".sak-banner-success")).containsText("Polls imported successfully");
        assertThat(page.locator("body")).containsText("What is your favorite color?");
    }

    private Locator addOptionControl() {
        return page.locator("input[type=\"button\"][value=\"Add option\"], input[type=\"button\"][value=\"Add Option\"], input[type=\"button\"][value*=\"Add option\"], input[type=\"button\"][value*=\"Add Option\"], button:has-text(\"Add option\"), button:has-text(\"Add Option\"), a:has-text(\"Add option\"), a:has-text(\"Add Option\")").first();
    }

    private boolean isVisible(Locator locator, double timeoutMs) {
        try {
            locator.waitFor(new Locator.WaitForOptions().setTimeout(timeoutMs));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
