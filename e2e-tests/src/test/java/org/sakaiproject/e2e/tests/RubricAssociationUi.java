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
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** The rubric options of the assignment form, the sakai-rubric-association component. */
class RubricAssociationUi {

    private final Page page;
    private final AssignmentsUi assignments;

    /** Counts, on each set of rubric options, the lists of rubrics it has applied. */
    private static final String TRACK_LISTS = """
            customElements.whenDefined("sakai-rubric-association").then(() => {
              const proto = customElements.get("sakai-rubric-association").prototype;
              if (proto.e2eTracked) return;
              proto.e2eTracked = true;
              const handleRubrics = proto._handleRubrics;
              proto._handleRubrics = function (...args) {
                try {
                  return handleRubrics.apply(this, args);
                } finally {
                  this.e2eLists = (this.e2eLists || 0) + 1;
                }
              };
            });
            """;

    RubricAssociationUi(Page page, AssignmentsUi assignments) {
        this.page = page;
        this.assignments = assignments;
        page.addInitScript(TRACK_LISTS);
    }

    /**
     * Opens the Add form with points and returns its rubric options, once they have asked for the site's rubrics.
     * Without rubrics to offer, the options show nothing at all.
     */
    Locator openForm() {
        return loaded(assignments::add);
    }

    /** Opens the form of an assignment of the list and returns its rubric options, once they have loaded. */
    Locator edit(String siteUrl, String title) {
        assignments.open(siteUrl);
        return loaded(() -> assignments.assignmentAction(title, "Edit"));
    }

    /**
     * Runs an action that shows the form and returns the rubric options, once they have their last list of rubrics.
     * Every list they get selects a rubric again, so choosing one before the last list arrives can be undone. A new
     * assignment gets one list; an association sent with the form brings a second one, and an assignment whose
     * association the options ask for themselves gets two more after it.
     */
    Locator loaded(Runnable action) {
        page.waitForResponse(response -> response.url().contains("/rubrics?withshared=true"), action);
        Locator association = page.locator("sakai-rubric-association");
        int expected = association.getAttribute("association") != null ? 2
                : association.getAttribute("entity-id") != null ? 3 : 1;
        page.waitForCondition(() -> Boolean.TRUE.equals(
                association.evaluate("(el, expected) => el.e2eLists >= expected", expected)));
        association.evaluate("el => el.updateComplete");
        return association;
    }

    /** Adds and posts an assignment of some points graded with a rubric, with its options. */
    void create(String siteUrl, String title, String points, String rubric, boolean adjust, boolean hide) {
        assignments.open(siteUrl);
        Locator association = openForm();
        assignments.title(title);
        assignments.instructions("<p>Instructions for " + title + ".</p>");
        assignments.maxPoints(points);
        association.locator("#do-associate-radio").check();
        choose(association, rubric);
        association.locator("input[name='rbcs-config-fineTunePoints']").setChecked(adjust);
        association.locator("input[name='rbcs-config-hideStudentPreview']").setChecked(hide);
        assignments.post();
    }

    /**
     * Adds and posts an assignment of some points with a submission type, by the value of its option, graded
     * with a rubric whose points can be adjusted or not.
     */
    void createOfType(String siteUrl, String title, String submissionType, String points, String rubric,
            boolean adjust) {
        assignments.open(siteUrl);
        Locator association = openForm();
        assignments.title(title);
        assignments.instructions("<p>Instructions for " + title + ".</p>");
        page.locator("#subType").selectOption(submissionType);
        assignments.maxPoints(points);
        association.locator("#do-associate-radio").check();
        choose(association, rubric);
        association.locator("input[name='rbcs-config-fineTunePoints']").setChecked(adjust);
        assignments.post();
    }

    /** Checks that no rubric is used: the rubric list, its preview and options wait for the rubric to be chosen. */
    static void assertNotAssociated(Locator association) {
        assertThat(association.locator("#dont-associate-radio")).isChecked();
        assertThat(association.locator("#do-associate-radio")).not().isChecked();
        assertThat(association.locator("select[name='rbcs-rubricslist']")).isDisabled();
        assertThat(association.locator(".rubrics-selections button")).isDisabled();
        assertThat(association.locator("input[name='rbcs-config-fineTunePoints']")).isDisabled();
        assertThat(association.locator("input[name='rbcs-config-hideStudentPreview']")).isDisabled();
    }

    /** Checks the rubric chosen, with its points, and that its preview and options can be used. */
    static void assertAssociated(Locator association, String title, String points) {
        assertThat(association.locator("#do-associate-radio")).isChecked();
        Locator list = association.locator("select[name='rbcs-rubricslist']");
        assertThat(list).isEnabled();
        assertThat(list.locator("option:checked")).hasText(Pattern.compile("^\\s*" + AssignmentsUi.literal(title)
                + "\\s*\\(" + points + " Points\\)\\s*$"));
        assertThat(association.locator(".rubrics-selections button")).isEnabled();
        assertThat(association.locator("input[name='rbcs-config-fineTunePoints']")).isEnabled();
        assertThat(association.locator("input[name='rbcs-config-hideStudentPreview']")).isEnabled();
    }

    /** Checks the rubric chosen and its two options. */
    static void assertSettings(Locator association, String title, String points, boolean adjust, boolean hide) {
        assertAssociated(association, title, points);
        Locator adjustBox = association.locator("input[name='rbcs-config-fineTunePoints']");
        Locator hideBox = association.locator("input[name='rbcs-config-hideStudentPreview']");
        if (adjust) {
            assertThat(adjustBox).isChecked();
        } else {
            assertThat(adjustBox).not().isChecked();
        }
        if (hide) {
            assertThat(hideBox).isChecked();
        } else {
            assertThat(hideBox).not().isChecked();
        }
    }

    /** Checks the titles of the rubrics offered, in any order. */
    static void assertOffered(Locator association, String... titles) {
        Locator options = association.locator("select[name='rbcs-rubricslist'] option");
        assertThat(options).hasCount(titles.length);
        List<String> offered = options.allTextContents().stream()
                .map(option -> option.replaceFirst("\\s*\\([^)]*\\)\\s*$", "").trim()).sorted().toList();
        assertEquals(Arrays.stream(titles).sorted().toList(), offered);
    }

    /** Chooses a rubric of the list. */
    static void choose(Locator association, String title) {
        Locator list = association.locator("select[name='rbcs-rubricslist']");
        list.selectOption(list.locator("option").filter(new Locator.FilterOptions().setHasText(title)).first()
                .getAttribute("value"));
    }
}
