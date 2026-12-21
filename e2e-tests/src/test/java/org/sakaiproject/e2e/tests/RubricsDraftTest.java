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
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics 1 regression script, "Draft Rubrics" sheet: draft rubrics are not offered by Assignments and the
 * Gradebook, a draft weighted rubric can't be published until its weights add up to 100%, and a rubric in use
 * is locked.
 */
class RubricsDraftTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final String DRAFT_INFO = "While saved as draft, the rubric won't be available from other tools.";

    private RubricsToolUi rubrics;
    private AssignmentsUi assignments;
    private GradebookUi gradebook;
    private String siteUrl;

    @Test
    void draftRubricsAreNotOfferedByOtherTools() {
        // 1.01 - 1.02: a new site has no rubrics.
        rubrics = new RubricsToolUi(page, sakai);
        assignments = new AssignmentsUi(page, sakai);
        gradebook = new GradebookUi(page, sakai);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, List.of(RubricsToolUi.TOOL_ID, AssignmentsUi.TOOL_ID, GradebookUi.TOOL_ID));
        rubrics.open(siteUrl);
        Locator hidden = rubrics.addRubric("Hidden 1");

        // 1.03
        toggleDraft(hidden);
        assertDraft(hidden, true);

        // 1.04 - 1.05: no rubric to offer, so no rubric options.
        assertOffered(offeredByAssignments(), List.of());
        assertOffered(offeredByGradebook(), List.of());

        // 1.06 - 1.10
        rubrics.open(siteUrl);
        rubrics.addRubric("Visible");
        assertOffered(offeredByAssignments(), List.of("Visible"));
        assertOffered(offeredByGradebook(), List.of("Visible"));

        // 1.11 - 1.15
        rubrics.open(siteUrl);
        toggleDraft(rubrics.rubric("Hidden 1"));
        assertDraft(rubrics.rubric("Hidden 1"), false);
        assertOffered(offeredByAssignments(), List.of("Hidden 1", "Visible"));
        assertOffered(offeredByGradebook(), List.of("Hidden 1", "Visible"));

        // 1.16 - 1.18
        rubrics.open(siteUrl);
        toggleDraft(rubrics.rubric("Hidden 1"));
        assertDraft(rubrics.rubric("Hidden 1"), true);
        assertOffered(offeredByGradebook(), List.of("Visible"));

        // 1.19 - 1.22: once a Gradebook item uses it, it can't be a draft again. Unlike the script expects, it's
        // only locked once something is graded with it.
        rubrics.open(siteUrl);
        toggleDraft(rubrics.rubric("Hidden 1"));
        assertDraft(rubrics.rubric("Hidden 1"), false);
        gradebook.open(siteUrl);
        Locator dialog = gradebook.openNewItem();
        gradebook.fillItem(dialog, GradebookUi.Item.of("Graded with Hidden 1", "10"));
        dialog.locator("input[name='rbcs-associate'][value='1']").check();
        Locator list = dialog.locator("select[name='rbcs-rubricslist']");
        list.selectOption(list.locator("option").filter(new Locator.FilterOptions().setHasText("Hidden 1")).first()
                .getAttribute("value"));
        gradebook.saveItem(dialog);
        rubrics.open(siteUrl);
        Locator inUse = rubrics.rubric("Hidden 1");
        RubricsToolUi.expand(inUse);
        Locator draft = inUse.locator("button.draft");
        assertThat(draft).hasAttribute("aria-disabled", "true");
        assertThat(draft).hasAttribute("title", "Unlink this rubric from all items before saving it as a draft.");
        // Playwright waits for a button marked disabled to be enabled, while a person can click it anyway.
        draft.click(new Locator.ClickOptions().setForce(true));
        assertDraft(inUse, false);
        assertThat(inUse.locator(".locked")).hasCount(0);

        // 2.01 - 2.02
        Locator hidden2 = rubrics.addRubric("Hidden 2");
        toggleDraft(hidden2);
        assertDraft(hidden2, true);

        // 2.03 - 2.05: a draft keeps weights that don't add up to 100%.
        rubrics.saved(() -> hidden2.locator("button.weighted").click());
        rubrics.saveWeights(hidden2, "60", "30");
        page.reload();
        Locator reloaded = rubrics.rubric("Hidden 2");
        RubricsToolUi.expand(reloaded);
        assertThat(RubricsToolUi.weight(RubricsToolUi.criteria(reloaded).nth(0))).hasValue("60");
        assertThat(RubricsToolUi.weight(RubricsToolUi.criteria(reloaded).nth(1))).hasValue("30");

        // 2.06 - 2.08: it can't be published with them, below or over 100%.
        assertDraftLocked(reloaded);
        rubrics.saveWeights(reloaded, "60", "50");
        assertDraftLocked(reloaded);

        // 2.09 - 2.12
        assertOffered(offeredByAssignments(), List.of("Hidden 1", "Visible"));
        assertOffered(offeredByGradebook(), List.of("Hidden 1", "Visible"));

        // 2.13 - 2.19
        rubrics.open(siteUrl);
        Locator published = rubrics.rubric("Hidden 2");
        RubricsToolUi.expand(published);
        rubrics.saveWeights(published, "60", "40");
        toggleDraft(published);
        assertDraft(published, false);
        assertOffered(offeredByAssignments(), List.of("Hidden 1", "Hidden 2", "Visible"));
        assertOffered(offeredByGradebook(), List.of("Hidden 1", "Hidden 2", "Visible"));

        // 2.20 - 2.24: weights not saved yet don't stop it from becoming a draft, but do from being published.
        rubrics.open(siteUrl);
        Locator again = rubrics.rubric("Hidden 2");
        RubricsToolUi.expand(again);
        RubricsToolUi.setWeight(again, RubricsToolUi.criteria(again).nth(1), "30");
        toggleDraft(again);
        assertDraft(again, true);
        assertDraftLocked(again);
        Locator save = again.locator("button.save-weights");
        assertThat(save).isEnabled();
        rubrics.saved(save::click);
        assertThat(again.locator(".sak-banner-success")).isVisible();
    }

    /** Toggles draft mode, with the rubric expanded to show its draft warning. */
    private void toggleDraft(Locator rubric) {
        RubricsToolUi.expand(rubric);
        Locator draft = rubric.locator("button.draft");
        assertThat(draft).hasAttribute("aria-disabled", "false");
        rubrics.saved(draft::click);
    }

    /** Checks the draft icon, label and warning of a rubric, which is expanded. */
    private static void assertDraft(Locator rubric, boolean draft) {
        Locator icon = rubric.locator("button.draft .fa");
        Locator label = rubric.locator("span.highlight.bold");
        Locator warning = rubric.locator(".sak-banner-warn").filter(new Locator.FilterOptions().setHasText(DRAFT_INFO));
        if (draft) {
            assertThat(icon).hasClass(Pattern.compile("\\bfa-eye-slash\\b"));
            assertThat(label).hasText("Draft");
            assertThat(warning).isVisible();
        } else {
            assertThat(icon).hasClass(Pattern.compile("^(?!.*\\bfa-eye-slash\\b).*\\bfa-eye\\b"));
            assertThat(label).hasCount(0);
            assertThat(warning).hasCount(0);
        }
    }

    /** Checks that a draft rubric can't be published, as its weights don't add up to 100%. */
    private void assertDraftLocked(Locator rubric) {
        Locator draft = rubric.locator("button.draft");
        assertThat(draft).hasAttribute("aria-disabled", "true");
        assertThat(draft).hasClass(Pattern.compile("\\btext-muted\\b"));
        // Playwright waits for a button marked disabled to be enabled, while a person can click it anyway.
        draft.click(new Locator.ClickOptions().setForce(true));
        assertDraft(rubric, true);
    }

    /** The rubric association of the Add form of Assignments, once it has asked for the site's rubrics. */
    private Locator offeredByAssignments() {
        assignments.open(siteUrl);
        page.waitForResponse(response -> response.url().contains("/rubrics?withshared=true"), assignments::add);
        assignments.gradeScale("Points");
        return page.locator("sakai-rubric-association");
    }

    /** The rubric association of the Add Gradebook Item dialog, once it has asked for the site's rubrics. */
    private Locator offeredByGradebook() {
        gradebook.open(siteUrl);
        Locator[] dialog = new Locator[1];
        page.waitForResponse(response -> response.url().contains("/rubrics?withshared=true"),
                () -> dialog[0] = gradebook.openNewItem());
        return dialog[0].locator("sakai-rubric-association");
    }

    /**
     * Checks the titles of the rubrics a rubric association offers, in any order. With none to offer it shows no
     * rubric options at all; otherwise their options are waited for, as the list is drawn once its rubrics load.
     */
    private static void assertOffered(Locator association, List<String> titles) {
        Locator associate = association.locator("input[name='rbcs-associate'][value='1']");
        if (titles.isEmpty()) {
            assertThat(associate).hasCount(0);
            return;
        }
        assertThat(associate).isVisible();
        Locator options = association.locator("select[name='rbcs-rubricslist'] option");
        assertThat(options).hasCount(titles.size());
        List<String> offered = options.allTextContents().stream()
                .map(option -> option.replaceFirst("\\s*\\([^)]*\\)\\s*$", "").trim())
                .sorted()
                .collect(Collectors.toList());
        assertEquals(titles.stream().sorted().collect(Collectors.toList()), offered);
    }
}
