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

import com.google.gson.JsonParser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.LoadState;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics 1 regression script, "Share, Copy & Import Rubrics" sheet: the public rubrics of two sites, as a third
 * site sees, sorts, searches and copies them, and the copies imported into other sites, replacing and merging
 * their data.
 */
class RubricsShareCopyImportTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    /** The import runs in the background once Finish is clicked. */
    private static final double IMPORT_TIMEOUT = 120_000;
    private static final List<String> COPIED = List.of("Test 1", "Essay A", "Test 2", "Essay 2", "Draft 1", "Draft 2");

    /**
     * Ends the titles of this run's rubrics, so that a search for it leaves out the public rubrics of others. It's
     * made of letters that site ids don't have, as rubrics are also searched by their site's title.
     */
    private final String run = randomLetters();

    private RubricsToolUi rubrics;
    private String site1;
    private String site2;
    private String site3;
    private TestUser second;
    private TestUser third;
    /** The criteria of Essay 2 once reordered, and the ratings of the one moved up. */
    private List<String> essay2Criteria;
    private List<String> essay2Ratings;

    @Test
    void publicRubricsAreSharedCopiedAndImported() {
        rubrics = new RubricsToolUi(page, sakai);
        try (TestUser benito = sakai.createUser("rubrics-share", "Benito", "Dos" + run);
                TestUser carmen = sakai.createUser("rubrics-share", "Carmen", "Tres" + run)) {
            second = benito;
            third = carmen;
            sakai.login(INSTRUCTOR);
            site1 = sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID));
            site2 = sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID));
            site3 = sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID));
            sakai.addMember(site2, second.username(), "Instructor");
            sakai.addMember(site3, third.username(), "Instructor");
            rubrics.skipTutorial(second);
            rubrics.skipTutorial(third);
            try {
                shareRubrics();
                sortAndSearch();
                copyPublicRubrics();
            } finally {
                // They are made private again, so public rubrics don't pile up on the server.
                sakai.login(INSTRUCTOR);
                try {
                    revokeSharing(site1);
                } finally {
                    revokeSharing(site2);
                }
            }
            importInto(false);
            importInto(true);
        }
    }

    /** Section 1: the public rubrics of Site 1 and Site 2, as Site 3 sees them. */
    private void shareRubrics() {
        // 1.01 - 1.03
        sakai.login(INSTRUCTOR);
        rubrics.open(site1);
        for (String title : List.of("Activity 1", "Essay 1", "Test 1", "Draft 1")) {
            share(rubrics.addRubric(named(title)));
        }
        openPublicRubrics();
        assertThat(publicRubrics()).hasCount(4);
        Locator essay1 = rubrics.rubric(named("Essay 1"));
        RubricsToolUi.expand(essay1);
        rubrics.saved(() -> essay1.locator("button.weighted").click());
        rubrics.saveWeights(essay1, "60", "40");
        Locator draft1 = rubrics.rubric(named("Draft 1"));
        RubricsToolUi.expand(draft1);
        rubrics.saved(() -> draft1.locator("button.draft").click());

        // 1.04 - 1.07
        sakai.login(second.username());
        rubrics.open(site2);
        for (String title : List.of("Activity 2", "Essay 2", "Test 2", "Draft 2")) {
            share(rubrics.addRubric(named(title)));
        }
        openPublicRubrics();
        assertThat(publicRubrics()).hasCount(8);
        Locator test2 = rubrics.rubric(named("Test 2"));
        RubricsToolUi.expand(test2);
        RubricsToolUi.cancel(RubricsToolUi.criterionEditor(rubrics.addCriterion(test2, true)));
        Locator essay2 = rubrics.rubric(named("Essay 2"));
        RubricsToolUi.expand(essay2);
        // The E key moves the focused criterion or rating up, as dragging it does.
        rubrics.saved(() -> RubricsToolUi.handle(rubrics.criterion(essay2, "Criterion 2")).press("e"));
        Locator moved = rubrics.criterion(essay2, "Criterion 2");
        List<String> ratings = RubricsToolUi.ratingTitles(moved);
        rubrics.saved(() -> moved.locator(".rating-item").last().locator(".drag-handle").press("e"));
        essay2Criteria = List.of("Criterion 2", "Criterion 1");
        essay2Ratings = new ArrayList<>(ratings);
        essay2Ratings.add(ratings.size() - 2, essay2Ratings.remove(ratings.size() - 1));
        RubricsToolUi.assertCriterionTitles(essay2, essay2Criteria);
        RubricsToolUi.assertRatingTitles(moved, essay2Ratings);
        Locator draft2 = rubrics.rubric(named("Draft 2"));
        RubricsToolUi.expand(draft2);
        rubrics.saved(() -> draft2.locator("button.draft").click());
        rubrics.saved(() -> draft2.locator("button.weighted").click());
        rubrics.saveWeights(draft2, "60", "30");

        // 1.08
        sakai.login(third.username());
        rubrics.open(site3);
        assertThat(page.locator("#site_rubrics sakai-rubric")).hasCount(0);
        openPublicRubrics();
        assertThat(publicRubrics()).hasCount(8);

        // 1.09 - 1.11
        sakai.login(INSTRUCTOR);
        rubrics.open(site1);
        Locator activity1 = rubrics.rubric(named("Activity 1"));
        share(activity1);
        assertThat(activity1.locator("button.share .fa")).hasClass(Pattern.compile("\\bfa-user\\b"));
        openPublicRubrics();
        assertThat(publicRubric("Activity 1")).hasCount(0);
        rubrics.rubric(named("Essay 1")).locator("sakai-rubric-edit button.edit-button").click();
        Locator titleEditor = page.locator("#site_rubrics sakai-rubric-edit .modal.show");
        assertThat(titleEditor.locator("input")).isFocused();
        titleEditor.locator("input").fill(named("Essay A"));
        rubrics.saved(() -> titleEditor.locator(".modal-footer button.btn-primary").click());
        assertThat(titleEditor).hasCount(0);
        Locator test1 = rubrics.rubric(named("Test 1"));
        RubricsToolUi.expand(test1);
        Locator editor = RubricsToolUi.criterionEditor(rubrics.addCriterion(test1, false));
        editor.locator("input[type='text']").fill("Criterion 3");
        rubrics.saveCriterion(editor);

        // 1.12
        sakai.login(third.username());
        rubrics.open(site3);
        openPublicRubrics();
        assertThat(publicRubrics()).hasCount(7);
        assertThat(publicRubric("Activity 1")).hasCount(0);
        assertThat(publicRubric("Essay 1")).hasCount(0);
        assertThat(publicRubric("Essay A")).hasCount(1);
        Locator sharedTest1 = publicRubric("Test 1");
        sharedTest1.locator(".rubric-toggle").click();
        assertThat(sharedTest1.locator(".criterion-row h4.criterion-title"))
                .hasText(new String[] {"Criterion 1", "Criterion 2", "Criterion 3"});
    }

    /** Section 2: the public rubrics sorted and searched, as Site 3 sees them. */
    private void sortAndSearch() {
        // 2.01 - 2.09: each column sorts them one way and then the other.
        assertSorted("shared-name", ".rubric-name", false);
        assertSorted("shared-name", ".rubric-name", true);
        assertSorted("shared-title", ".rubric-site-title", true);
        assertSorted("shared-title", ".rubric-site-title", false);
        assertSorted("shared-creator", ".rubric-creator-name", true);
        assertSorted("shared-creator", ".rubric-creator-name", false);
        // Rubrics changed in the same second keep the order they had, so the test checks Test 1, changed last.
        sort("shared-modified");
        assertThat(publicRubrics().last().locator(".rubric-name")).hasText(named("Test 1"));
        sort("shared-modified");
        assertThat(publicRubrics().first().locator(".rubric-name")).hasText(named("Test 1"));

        // 2.10 - 2.12: within this run's rubrics.
        String site1Title = publicRubric("Test 1").locator(".rubric-site-title").innerText();
        search("Test ");
        assertThat(ours(publicRubrics())).hasCount(2);
        assertTitles(ours(publicRubrics()).locator(".rubric-name"), List.of("Test 1", "Test 2"), true);
        search("Dos" + run);
        assertTitles(publicRubrics().locator(".rubric-name"), List.of("Activity 2", "Essay 2", "Test 2", "Draft 2"), true);
        search(site1Title.substring(site1Title.lastIndexOf(' ') + 1));
        assertTitles(publicRubrics().locator(".rubric-name"), List.of("Essay A", "Test 1", "Draft 1"), true);
        search(run);
    }

    /** Section 3: the public rubrics copied into Site 3. */
    private void copyPublicRubrics() {
        // 3.01
        assertThat(publicRubrics()).hasCount(7);
        Locator publicTitles = publicRubrics().locator(".rubric-name");
        List<String> sortedTitles = publicTitles.allInnerTexts();

        // 3.02 - 3.07: copies of Site 3, by Instructor 3.
        for (String title : COPIED) {
            Locator copyButton = publicRubric(title).locator(".actions .clone");
            switch (title) {
                case "Test 1" -> copyButton.press("Enter");
                case "Essay A" -> copyButton.press("Space");
                default -> copyButton.click();
            }
            Locator copy = rubrics.rubric(named(title) + " Copy");
            assertThat(copy).hasCount(1);
            assertThat(copy.locator(".rubric-creator-name")).hasText("Carmen Tres" + run);
            assertThat(copy.locator(".rubric-site-title")).not().hasText(publicRubric(title).locator(".rubric-site-title").innerText());
        }
        String site3Title = rubrics.rubric(named("Test 1") + " Copy").locator(".rubric-site-title").innerText();
        for (String title : COPIED) {
            assertThat(rubrics.rubric(named(title) + " Copy").locator(".rubric-site-title")).hasText(site3Title);
        }
        assertCopies(" Copy");
        assertEquals(sortedTitles, publicTitles.allInnerTexts());
    }

    /** Sections 4 and 5: the rubrics of Site 3 imported into a new site, replacing or merging its data. */
    private void importInto(boolean merge) {
        // 4.01 - 4.05: Site 4 has no Rubrics tool, which the import adds. Site 5 has its own rubric.
        sakai.login(INSTRUCTOR);
        String site = sakai.createFreshCourse(INSTRUCTOR, merge ? List.of(RubricsToolUi.TOOL_ID) : List.of(AssignmentsUi.TOOL_ID));
        if (merge) {
            rubrics.open(site);
            rubrics.addRubric(named("Original"));
        }
        page.navigate(site);
        sakai.toolClick("Site Info");
        page.locator(".navIntraTool a, .navIntraTool button")
                .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^Import from Site$", Pattern.CASE_INSENSITIVE)))
                .first().click();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions()
                .setName("I would like to " + (merge ? "merge my data" : "replace my data"))).click();
        String sourceId = sakai.siteIdFromUrl(site3);
        page.locator("input[name='importSites'][value='" + sourceId + "']").check();
        continueOrFinish();
        Locator rubricsTool = page.locator("[id='toolSite-sakai.rubrics-" + sourceId + "']");
        if (!merge) {
            // The + marks a tool that the import adds to the site.
            assertThat(page.locator("tr").filter(new Locator.FilterOptions().setHas(rubricsTool)).locator("h5 sup")).hasText("+");
        }
        rubricsTool.check();
        // Finish asks to confirm the merge or the replacement.
        page.onceDialog(dialog -> dialog.accept());
        continueOrFinish();

        // 4.06 / 5.06: the rubrics of Site 3, with what made each one different.
        int expected = COPIED.size() + (merge ? 1 : 0);
        page.waitForCondition(() -> {
            page.navigate(site);
            Locator tool = page.locator("#portal-nav-sidebar a.btn-nav[href*='/site/" + sakai.siteIdFromUrl(site) + "/']:visible")
                    .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*Rubrics\\s*$")));
            if (tool.count() == 0) {
                return false;
            }
            rubrics.open(site);
            try {
                assertThat(page.locator("#site_rubrics sakai-rubric")).hasCount(expected);
                return true;
            } catch (AssertionError notYet) {
                return false;
            }
        }, new Page.WaitForConditionOptions().setTimeout(IMPORT_TIMEOUT));
        assertCopies(" Copy");
        if (merge) {
            assertThat(rubrics.rubric(named("Original"))).hasCount(1);
        }
    }

    /** Checks the site's copies of the public rubrics: weights, criterion groups, order and draft mode. */
    private void assertCopies(String suffix) {
        Locator essayA = expanded(named("Essay A") + suffix);
        assertThat(RubricsToolUi.weight(RubricsToolUi.criteria(essayA).nth(0))).hasValue("60");
        assertThat(RubricsToolUi.weight(RubricsToolUi.criteria(essayA).nth(1))).hasValue("40");
        RubricsToolUi.assertCriterionTitles(expanded(named("Test 1") + suffix), List.of("Criterion 1", "Criterion 2", "Criterion 3"));
        Locator test2 = expanded(named("Test 2") + suffix);
        assertThat(test2.locator(".criterion-group")).hasCount(1);
        Locator essay2 = expanded(named("Essay 2") + suffix);
        RubricsToolUi.assertCriterionTitles(essay2, essay2Criteria);
        RubricsToolUi.assertRatingTitles(rubrics.criterion(essay2, "Criterion 2"), essay2Ratings);
        Locator draft1 = expanded(named("Draft 1") + suffix);
        assertThat(draft1.locator("span.highlight.bold")).hasText("Draft");
        Locator draft2 = expanded(named("Draft 2") + suffix);
        assertThat(draft2.locator("span.highlight.bold")).hasText("Draft");
        assertThat(RubricsToolUi.weight(RubricsToolUi.criteria(draft2).nth(0))).hasValue("60");
        assertThat(RubricsToolUi.weight(RubricsToolUi.criteria(draft2).nth(1))).hasValue("30");
    }

    private Locator expanded(String title) {
        Locator rubric = rubrics.rubric(title);
        RubricsToolUi.expand(rubric);
        return rubric;
    }

    /** Toggles the public sharing of a rubric. */
    private void share(Locator rubric) {
        rubrics.saved(() -> rubric.locator("button.share").click());
    }

    /** Makes the public rubrics of a site private again, as its instructor. */
    private void revokeSharing(String site) {
        // The list is waited for, as counting the public ones doesn't wait; the site may have no rubrics yet.
        String rubricsUrl = "/api/sites/" + sakai.siteIdFromUrl(site) + "/rubrics";
        Response response = page.waitForResponse(r -> "GET".equals(r.request().method()) && r.url().endsWith(rubricsUrl),
                () -> rubrics.open(site));
        assertThat(page.locator("#site_rubrics sakai-rubric")).hasCount(JsonParser.parseString(response.text()).getAsJsonArray().size());
        Locator shared = page.locator("#site_rubrics sakai-rubric").filter(new Locator.FilterOptions()
                .setHas(page.locator("button.share .fa-users")));
        while (shared.count() > 0) {
            int left = shared.count();
            // By its title, as the list of public ones changes once it's private.
            rubrics.makePrivate(rubrics.rubric(shared.first().locator(".rubric-name").innerText().trim()));
            assertThat(shared).hasCount(left - 1);
        }
    }

    /** Shows this run's public rubrics: they are collapsed at first, and the search leaves out the others. */
    private void openPublicRubrics() {
        Locator section = page.locator("#shared_rubrics");
        if (!Pattern.compile("\\bshow\\b").matcher(String.valueOf(section.getAttribute("class"))).find()) {
            page.locator("#shared-rubrics-toggle").click();
        }
        assertThat(section).hasClass(Pattern.compile("^(?=.*\\bcollapse\\b)(?=.*\\bshow\\b)"));
        search(run);
    }

    private Locator publicRubrics() {
        return page.locator("#shared_rubrics sakai-rubric-readonly");
    }

    private Locator publicRubric(String title) {
        return publicRubrics().filter(new Locator.FilterOptions().setHas(page.locator(".rubric-name",
                new Page.LocatorOptions().setHasText(RubricsToolUi.exactly(named(title))))));
    }

    /** This run's rubrics in a list that may hold the public rubrics of others. */
    private Locator ours(Locator list) {
        return list.filter(new Locator.FilterOptions().setHas(page.locator(".rubric-name",
                new Page.LocatorOptions().setHasText(Pattern.compile(" " + run + "$")))));
    }

    private void sort(String key) {
        page.locator("button[data-key='" + key + "']").click();
    }

    private void search(String term) {
        page.locator("#rubrics-search-bar").fill(term);
    }

    /** Sorts the public rubrics by a column and checks the order of the column's values. */
    private void assertSorted(String key, String column, boolean ascending) {
        Locator values = publicRubrics().locator(column);
        List<String> before = values.allInnerTexts();
        sort(key);
        Collator collator = Collator.getInstance(Locale.US);
        Comparator<String> order = ascending ? collator::compare : (a, b) -> collator.compare(b, a);
        List<String> expected = before.stream().sorted(order).collect(Collectors.toList());
        assertThat(values).hasText(expected.stream().map(RubricsToolUi::exactly).toArray(Pattern[]::new));
    }

    /** Checks the titles of a list, given without this run's ending, in order or in any order. */
    private void assertTitles(Locator names, List<String> titles, boolean anyOrder) {
        List<String> expected = titles.stream().map(this::named).collect(Collectors.toList());
        assertThat(names).hasCount(expected.size());
        List<String> shown = names.allInnerTexts().stream().map(String::trim).collect(Collectors.toList());
        if (anyOrder) {
            assertTrue(shown.containsAll(expected), shown + " are not " + expected);
        } else {
            assertEquals(expected, shown);
        }
    }

    /** A rubric title of the script, with this run's ending. */
    private String named(String title) {
        return title + " " + run;
    }

    /** Six random letters from g to z, none of which is in the hexadecimal ids of sites. */
    private static String randomLetters() {
        Random random = new Random();
        return IntStream.range(0, 6).mapToObj(i -> String.valueOf((char) ('g' + random.nextInt(20))))
                .collect(Collectors.joining());
    }

    private void continueOrFinish() {
        Locator button = page.locator("input[type='submit'][value='Continue'], input[type='submit'][value='Finish'], "
                + "#siteimport-finish-button").first();
        assertThat(button).isVisible();
        button.click();
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);
    }
}
