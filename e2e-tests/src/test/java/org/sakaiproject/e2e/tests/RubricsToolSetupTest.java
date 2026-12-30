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

import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics 1 regression script, "Tool Setup & Permissions" sheet: adding Rubrics to a site, who sees the
 * tool, the tooltips of the rubric, criterion and rating buttons, and using them with the keyboard.
 */
class RubricsToolSetupTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final String TOOL_ID = RubricsToolUi.TOOL_ID;
    private static final String DESCRIPTION = "For creating and managing grading rubrics for use in the Gradebook"
            + " and in individual assessment tools";

    private RubricsToolUi rubrics;

    @Test
    void instructorAddsTheToolThatOnlyInstructorsSee() {
        sakai.login(INSTRUCTOR);
        String siteUrl = sakai.createFreshCourse(INSTRUCTOR, List.of());
        try (SakaiHelper.TestUser assistant = sakai.createUser("rubrics-ta");
                SakaiHelper.TestUser student = sakai.createUser("rubrics-student")) {
            sakai.addMember(siteUrl, assistant.username(), "Teaching Assistant");
            sakai.addMember(siteUrl, student.username(), "Student");

            // 1.01 - 1.03: the tool is listed with its description, and once added only instructors may use it.
            sakai.gotoPath(siteUrl);
            sakai.toolClick("Site Info");
            page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Manage Tools").setExact(true)).click();
            Locator tool = page.locator("[id='" + TOOL_ID + "']");
            assertThat(page.locator("[id='" + TOOL_ID + ".desc']")).containsText(DESCRIPTION);
            tool.check();
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Continue").setExact(true)).click();
            page.locator("#revise").click();
            Locator link = toolLink(siteUrl);
            assertThat(link).isVisible();
            assertThat(link.locator(".bi-lock-fill")).isVisible();
            assertThat(link).hasAttribute("title", "Rubrics: " + DESCRIPTION);

            // 2.03 - 2.04: teaching assistants and students don't see the tool.
            for (String user : List.of(assistant.username(), student.username())) {
                sakai.login(user);
                sakai.gotoPath(siteUrl);
                assertThat(page.locator("#portal-nav-sidebar a.btn-nav[href*='/site/" + sakai.siteIdFromUrl(siteUrl) + "/']")
                        .first()).isVisible();
                assertThat(toolLink(siteUrl)).hasCount(0);
            }
        }
    }

    @Test
    void newRubricOpensItsTitleEditor() {
        sakai.login(INSTRUCTOR);
        String siteUrl = sakai.createFreshCourse(INSTRUCTOR, List.of(TOOL_ID));
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Rubrics");

        // 2.01: the search bar and the empty list of site rubrics.
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Manage Rubrics"))).isVisible();
        assertThat(page.locator("label[for='rubrics-search-bar']")).hasText("Search Rubrics by title, site or author:");
        assertThat(page.locator("#site_rubrics")).isVisible();
        assertThat(page.locator("#site_rubrics sakai-rubric")).hasCount(0);
        assertThat(page.locator("#shared-rubrics-toggle")).isVisible();

        // 2.02: a new rubric with the default criteria and its title editor open.
        page.locator(".add-rubric").click();
        Locator rubric = page.locator("#site_rubrics sakai-rubric");
        assertThat(rubric).hasCount(1);
        assertThat(rubric.locator(".rubric-name")).hasText("New Rubric");
        assertThat(rubric.locator(".criterion-row")).hasCount(2);
        assertThat(rubric.locator("sakai-rubric-edit .modal.show input")).hasValue("New Rubric");
    }

    @Test
    void buttonsExplainWhatTheyDo() {
        Locator rubric = createRubric("General Rubric");

        // 4.04 - 4.05
        assertThat(rubric.locator(".rubric-toggle")).hasAttribute("title", "Toggle details for General Rubric");
        assertThat(rubric.locator("sakai-rubric-edit button.edit-button")).hasAttribute("title", "Edit Rubric General Rubric");

        // 4.06 - 4.08: draft.
        Locator draft = rubric.locator("button.draft");
        assertThat(draft).hasAttribute("title", "Save as Draft");
        patch(() -> draft.click());
        assertThat(draft.locator(".fa")).hasClass(Pattern.compile("\\bfa-eye-slash\\b"));
        assertThat(rubric.locator(".rubric-title span.highlight.bold")).hasText("Draft");
        assertThat(rubric.getByText("While saved as draft, the rubric won't be available from other tools.",
                new Locator.GetByTextOptions().setExact(true))).isVisible();
        assertThat(draft).hasAttribute("title", "Publish Rubric");

        // 4.09 - 4.12: weighted grading.
        Locator weighted = rubric.locator("button.weighted");
        assertThat(weighted).hasAttribute("title", "Switch to Weighted Grading");
        patch(() -> weighted.click());
        assertThat(weighted.locator(".fa")).hasClass(Pattern.compile("\\bfa-percent\\b"));
        assertThat(weighted).hasAttribute("title", "Switch to Standard Grading");
        patch(() -> weighted.click());
        assertThat(weighted.locator(".fa")).hasClass(Pattern.compile("\\bfa-hashtag\\b"));

        // 4.13 - 4.15: public sharing, revoked again to keep the rubric out of other sites.
        Locator share = rubric.locator("button.share");
        assertThat(share).hasAttribute("title", "Make Public General Rubric");
        try {
            patch(() -> share.click());
            assertThat(share.locator(".fa")).hasClass(Pattern.compile("\\bfa-users\\b"));
            assertThat(share).hasAttribute("title", "Revoke public sharing for General Rubric");
            patch(() -> share.click());
            assertThat(share.locator(".fa")).hasClass(Pattern.compile("\\bfa-user\\b"));
        } finally {
            rubrics.makePrivate(rubric);
        }

        // 4.16 - 4.18
        assertThat(rubric.locator(".actions button.clone")).hasAttribute("title", "Copy General Rubric");
        assertThat(rubric.locator(".actions sakai-item-delete button").first()).hasAttribute("title", "Remove General Rubric");
        assertThat(rubric.locator("sakai-rubric-pdf a")).hasAttribute("title", "Export General Rubric");

        // 4.19 - 4.25: the first criterion and its ratings.
        Locator criterion = rubric.locator(".criterion-row").first();
        assertThat(criterion.locator(".criterion-title .drag-handle")).hasAttribute("title", "Drag to reorder");
        assertThat(criterion.locator("sakai-rubric-criterion-edit button").first()).hasAttribute("title", "Edit Criterion Criterion 1");
        Locator rating = criterion.locator(".rating-item").first();
        assertThat(rating.locator("sakai-rubric-criterion-rating-edit button").first()).hasAttribute("title", "Edit Rating Inadequate");
        assertThat(rating.locator(".drag-handle")).hasAttribute("title", "Drag to reorder");
        assertThat(criterion.locator("button[title='Add rating to Criterion 1']").first()).isVisible();
        assertThat(criterion.locator(".criterion-actions button.clone")).hasAttribute("title", "Copy Criterion 1");
        assertThat(criterion.locator(".criterion-actions sakai-item-delete button").first()).hasAttribute("title", "Remove Criterion 1");
    }

    @Test
    void keyboardReachesEveryAction() {
        Locator rubric = createRubric("Keyboard Rubric");

        // 5.01 - 5.02: the sections of site and public rubrics.
        toggleWithEnter(page.locator("#site-rubrics-toggle"), page.locator("#site_rubrics"), true);
        toggleWithEnter(page.locator("#shared-rubrics-toggle"), page.locator("#shared_rubrics"), false);

        // 5.03 - 5.04: the title editor has no Cancel button; its Close button dismisses it.
        Locator edit = rubric.locator("sakai-rubric-edit button.edit-button");
        Locator editor = rubric.locator("sakai-rubric-edit .modal");
        edit.press("Enter");
        // Bootstrap ignores closing a dialog until it is shown, when the title gets the focus.
        assertThat(editor.locator("input")).isFocused();
        editor.locator("button.btn-close").press("Enter");
        assertThat(editor).isHidden();
        // Once the dialog has faded out, the focus goes back to the button that opened it.
        assertThat(edit).isFocused();

        // 5.05 - 5.06: draft.
        Locator draft = rubric.locator("button.draft");
        Locator draftLabel = rubric.locator(".rubric-title span.highlight.bold");
        patch(() -> draft.press("Space"));
        assertThat(draftLabel).hasText("Draft");
        patch(() -> draft.press("Space"));
        assertThat(draftLabel).hasCount(0);

        // 5.07: weighted grading, twice from the same focused button.
        Locator weighted = rubric.locator("button.weighted");
        patch(() -> weighted.press("Space"));
        assertThat(weighted.locator(".fa")).hasClass(Pattern.compile("\\bfa-percent\\b"));
        assertThat(weighted).isFocused();
        // The button ignores the keys until the change is saved.
        assertThat(weighted).hasAttribute("aria-disabled", "false");
        patch(() -> page.keyboard().press("Space"));
        assertThat(weighted.locator(".fa")).hasClass(Pattern.compile("\\bfa-hashtag\\b"));

        // 5.08: public sharing.
        Locator share = rubric.locator("button.share");
        try {
            patch(() -> share.press("Space"));
            assertThat(share.locator(".fa")).hasClass(Pattern.compile("\\bfa-users\\b"));
            patch(() -> share.press("Space"));
            assertThat(share.locator(".fa")).hasClass(Pattern.compile("\\bfa-user\\b"));
        } finally {
            rubrics.makePrivate(rubric);
        }

        // 5.09: copy, which opens the title editor of the copy.
        rubric.locator(".actions button.clone").press("Space");
        Locator copyEditor = page.locator("#site_rubrics sakai-rubric-edit .modal.show");
        assertThat(copyEditor.locator("input")).hasValue("Keyboard Rubric Copy");
        assertThat(copyEditor.locator("input")).isFocused();
        patch(() -> copyEditor.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save").setExact(true))
                .press("Enter"));
        assertThat(copyEditor).hasCount(0);
        assertThat(page.locator("#site_rubrics .rubric-name").filter(new Locator.FilterOptions()
                .setHasText("Keyboard Rubric Copy"))).hasCount(1);

        // 5.10 - 5.11: removing, cancelled.
        Locator remove = rubric.locator(".actions sakai-item-delete button").first();
        Locator confirmation = rubric.locator(".actions sakai-item-delete .modal");
        remove.press("Space");
        assertThat(confirmation).isFocused();
        confirmation.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel")).press("Enter");
        assertThat(confirmation).isHidden();
        assertThat(remove).isFocused();
        assertThat(rubric).isVisible();

        // 5.12: the PDF export.
        Download pdf = page.waitForDownload(() -> rubric.locator("sakai-rubric-pdf a").press("Enter"));
        assertEquals("Keyboard Rubric.pdf", pdf.suggestedFilename());

        // 5.12 (second row): collapsing and expanding the rubric.
        Locator details = rubric.locator(".rubric-details");
        toggleWithEnter(rubric.locator(".rubric-toggle"), rubric.locator("[id^='rubric-collapse-']"), true);
        assertThat(details).isVisible();
    }

    /** The Rubrics link of the site's tool menu, which also lists the pages of other recent sites. */
    private Locator toolLink(String siteUrl) {
        return page.locator("#portal-nav-sidebar a.btn-nav[href*='/site/" + sakai.siteIdFromUrl(siteUrl) + "/']")
                .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*Rubrics\\s*$")));
    }

    /** Creates a rubric with the title in a new site through the tool, as steps 4.02 - 4.03 do, and returns it expanded. */
    private Locator createRubric(String title) {
        rubrics = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        rubrics.open(sakai.createFreshCourse(INSTRUCTOR, List.of(TOOL_ID)));
        return rubrics.addRubric(title);
    }

    /** Runs the action and waits for the rubric change it saves. */
    private void patch(Runnable action) {
        rubrics.saved(action);
    }

    /** Collapses or expands a section with the Enter key, and back again once its transition is over. */
    private void toggleWithEnter(Locator toggle, Locator section, boolean expanded) {
        toggle.press("Enter");
        assertToggled(toggle, section, !expanded);
        toggle.press("Enter");
        assertToggled(toggle, section, expanded);
    }

    private static void assertToggled(Locator toggle, Locator section, boolean expanded) {
        assertThat(toggle).hasAttribute("aria-expanded", Boolean.toString(expanded));
        // Bootstrap marks the section "collapsing" during the transition, and ignores the toggle until it ends.
        assertThat(section).hasClass(Pattern.compile(expanded
                ? "^(?=.*\\bcollapse\\b)(?=.*\\bshow\\b)"
                : "^(?!.*\\bshow\\b)(?=.*\\bcollapse\\b)"));
    }
}
