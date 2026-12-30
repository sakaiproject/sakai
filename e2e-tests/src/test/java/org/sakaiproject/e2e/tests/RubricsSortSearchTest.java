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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics 1 regression script, "Sort & Search" sheet: the site and public rubrics of three instructors, sorted
 * by name, author, modified date and site, and searched by title and author.
 */
class RubricsSortSearchTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";

    /** The rubrics in the order they are created, by Instructor 1, 2 and 3 in turn. */
    private static final List<String> CREATED = List.of("Assignment 1", "Activity 1", "Zebra 1", "Test 2", "Assignment 10",
            "Activity 2", "Essay 3", "Test 3", "Assignment 2", "Zebra 4", "Essay 4", "Test 4", "Activity 5", "Zebra", "Essay 5");

    private static final List<String> BY_NAME = List.of("Activity 1", "Activity 2", "Activity 5", "Assignment 1",
            "Assignment 10", "Assignment 2", "Essay 3", "Essay 4", "Essay 5", "Test 2", "Test 3", "Test 4", "Zebra", "Zebra 1",
            "Zebra 4");

    /** By author, and by name within each author: the list keeps the order of the previous sort for equal values. */
    private static final List<String> BY_AUTHOR = List.of("Activity 5", "Assignment 1", "Essay 3", "Test 2", "Zebra 4",
            "Activity 1", "Assignment 10", "Essay 4", "Test 3", "Zebra", "Activity 2", "Assignment 2", "Essay 5", "Test 4", "Zebra 1");

    private static final List<String> BY_AUTHOR_DESCENDING = List.of("Activity 2", "Assignment 2", "Essay 5", "Test 4", "Zebra 1",
            "Activity 1", "Assignment 10", "Essay 4", "Test 3", "Zebra", "Activity 5", "Assignment 1", "Essay 3", "Test 2", "Zebra 4");

    private RubricsToolUi rubrics;

    @Test
    void rubricsAreSortedAndSearched() {
        rubrics = new RubricsToolUi(page, sakai);
        // Last names of their own, so that a search for them finds only these instructors' rubrics. They are
        // made of letters that site ids don't have, as rubrics are also searched by their site's title.
        String run = randomLetters();
        try (TestUser first = sakai.createUser("rubrics-sort", "Ana", "Uno" + run);
                TestUser second = sakai.createUser("rubrics-sort", "Benito", "Dos" + run);
                TestUser third = sakai.createUser("rubrics-sort", "Carmen", "Tres" + run)) {
            sakai.login(INSTRUCTOR);
            String site1 = sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID));
            String site2 = sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID));
            List<TestUser> instructors = List.of(first, second, third);
            for (TestUser instructor : instructors) {
                sakai.addMember(site1, instructor.username(), "Instructor");
                rubrics.skipTutorial(instructor);
            }

            // 1.01 - 1.15: the modified times of rubrics are kept to the second, and signing in as the next
            // instructor takes longer than that, so each rubric has a later one.
            for (int i = 0; i < CREATED.size(); i++) {
                sakai.login(instructors.get(i % 3).username());
                rubrics.open(site1);
                rubrics.addRubric(CREATED.get(i));
            }
            sakai.login(first.username());
            rubrics.open(site1);
            assertTitles(siteNames(), CREATED);

            // 2.01 - 2.02
            sort("site-name");
            assertTitles(siteNames(), reversed(BY_NAME));
            sort("site-name");
            assertTitles(siteNames(), BY_NAME);

            // 2.03 - 2.04
            sort("site-creator");
            assertTitles(siteNames(), BY_AUTHOR);
            sort("site-creator");
            assertTitles(siteNames(), BY_AUTHOR_DESCENDING);

            // 2.05 - 2.06: unlike the script, no two rubrics were created in the same second.
            sort("site-modified");
            assertTitles(siteNames(), CREATED);
            sort("site-modified");
            assertTitles(siteNames(), reversed(CREATED));

            // 2.07: all of them come from the same site.
            sort("site-title");
            assertTitles(siteNames(), reversed(CREATED));

            // 2.08 - 2.09: the expanded rubrics stay expanded.
            RubricsToolUi.expand(rubrics.rubric("Essay 5"));
            RubricsToolUi.expand(rubrics.rubric("Activity 5"));
            sort("site-name");
            assertTitles(siteNames(), BY_NAME);
            for (String title : CREATED) {
                boolean expanded = "Essay 5".equals(title) || "Activity 5".equals(title);
                assertThat(rubrics.rubric(title).locator(".rubric-toggle")).hasAttribute("aria-expanded", Boolean.toString(expanded));
            }

            // 3.01 - 3.02: rubrics are searched by title, site and author too, so all of them are found by letters
            // in the site's title ("Playwright Java Testing ...").
            search("e");
            assertTitles(siteNames(), BY_NAME);
            search("es");
            assertTitles(siteNames(), BY_NAME);

            // 3.03 - 3.04
            search("essay 1");
            assertThat(siteNames()).hasCount(0);
            search("essay ");
            assertTitles(siteNames(), List.of("Essay 3", "Essay 4", "Essay 5"));

            // 3.05 - 3.06
            search("Benito");
            assertTitles(siteNames(), List.of("Activity 1", "Assignment 10", "Essay 4", "Test 3", "Zebra"));
            search("Tres" + run);
            assertTitles(siteNames(), List.of("Activity 2", "Assignment 2", "Essay 5", "Test 4", "Zebra 1"));
            search("");

            // 4.01: they are made private again at the end, so public rubrics don't pile up on the server. Sharing
            // a rubric changes its modified time, which is kept to the second, so they are shared a second apart
            // in the order they were created: the public list then sorts them as the site list did.
            String siteTitle = rubrics.rubric("Assignment 1").locator(".rubric-site-title").innerText();
            try {
                for (String title : CREATED) {
                    page.waitForTimeout(1000);
                    rubrics.saved(() -> rubrics.rubric(title).locator("button.share").click());
                }

                // 4.02 - 4.03
                sakai.login(INSTRUCTOR);
                rubrics.open(site2);
                page.locator("#shared-rubrics-toggle").click();
                assertThat(page.locator("#shared_rubrics")).hasClass(Pattern.compile("^(?=.*\\bcollapse\\b)(?=.*\\bshow\\b)"));

                // 4.04: other public rubrics are left out with a search for the id in the title of the first site.
                search(siteTitle.substring(siteTitle.lastIndexOf(' ') + 1));
                assertThat(sharedRubrics()).hasCount(CREATED.size());
                sort("shared-name");
                assertTitles(sharedRubrics().locator(".rubric-name"), reversed(BY_NAME));
                sort("shared-name");
                assertTitles(sharedRubrics().locator(".rubric-name"), BY_NAME);
                sort("shared-creator");
                assertTitles(sharedRubrics().locator(".rubric-name"), BY_AUTHOR);
                sort("shared-modified");
                assertTitles(sharedRubrics().locator(".rubric-name"), CREATED);

                // 4.05
                // Other public rubrics may be called Zebra too.
                search("Zebra");
                Locator ours = sharedRubrics().filter(new Locator.FilterOptions().setHas(page.locator(".rubric-site-title")
                        .filter(new Locator.FilterOptions().setHasText(RubricsToolUi.exactly(siteTitle)))));
                assertThat(ours).hasCount(3);
                assertThat(ours.locator(".rubric-name").filter(new Locator.FilterOptions()
                        .setHasNotText(Pattern.compile("^\\s*Zebra")))).hasCount(0);
                search("Uno" + run);
                assertTitles(sharedRubrics().locator(".rubric-name"), List.of("Assignment 1", "Test 2", "Essay 3", "Zebra 4", "Activity 5"));
            } finally {
                search("");
                sakai.login(first.username());
                rubrics.open(site1);
                for (String title : CREATED) {
                    rubrics.makePrivate(rubrics.rubric(title));
                }
            }
        }
    }

    @Test
    void publicRubricsSortByAuthorAfterAnAccountIsDeleted() {
        rubrics = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        String site = sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID));
        String prefix = "Sort " + randomLetters();
        String missingAuthor = prefix + " Former";
        String knownAuthor = prefix + " Current";

        rubrics.open(site);
        rubrics.addRubric(knownAuthor);
        try {
            rubrics.saved(() -> rubrics.rubric(knownAuthor).locator("button.share").click());
            try (TestUser author = sakai.createUser("rubrics-sort")) {
                sakai.addMember(site, author.username(), "Instructor");
                rubrics.skipTutorial(author);
                rubrics.open(site);
                rubrics.addRubric(missingAuthor);
                rubrics.saved(() -> rubrics.rubric(missingAuthor).locator("button.share").click());
                sakai.login(INSTRUCTOR);
            }

            rubrics.open(site);
            page.locator("#shared-rubrics-toggle").click();
            search(prefix);
            Locator names = sharedRubrics().locator(".rubric-name");
            assertThat(sharedRubrics().filter(new Locator.FilterOptions().setHasText(missingAuthor))
                    .locator(".rubric-creator-name")).hasText("");
            sort("shared-creator");
            assertTitles(names, List.of(missingAuthor, knownAuthor));
            sort("shared-creator");
            assertTitles(names, List.of(knownAuthor, missingAuthor));
        } finally {
            search("");
            rubrics.makePrivate(rubrics.rubric(knownAuthor));
            if (rubrics.rubric(missingAuthor).count() > 0) {
                rubrics.makePrivate(rubrics.rubric(missingAuthor));
            }
        }
    }

    /** Clicks the heading of a column of the site or the public rubrics, by its key such as "site-name". */
    private void sort(String key) {
        page.locator("button[data-key='" + key + "']").click();
    }

    private void search(String term) {
        page.locator("#rubrics-search-bar").fill(term);
    }

    private Locator siteNames() {
        return page.locator("#site_rubrics sakai-rubric .rubric-name");
    }

    private Locator sharedRubrics() {
        return page.locator("#shared_rubrics sakai-rubric-readonly");
    }

    /** Checks the titles of a list, in order, once it has sorted or filtered them. */
    private static void assertTitles(Locator names, List<String> titles) {
        assertThat(names).hasText(titles.stream().map(RubricsToolUi::exactly).toArray(Pattern[]::new));
    }

    private static List<String> reversed(List<String> titles) {
        List<String> reversed = new ArrayList<>(titles);
        Collections.reverse(reversed);
        return reversed;
    }

    /** Six random letters from g to z, none of which is in the hexadecimal ids of sites. */
    private static String randomLetters() {
        Random random = new Random();
        return IntStream.range(0, 6).mapToObj(i -> String.valueOf((char) ('g' + random.nextInt(20))))
                .collect(Collectors.joining());
    }
}
