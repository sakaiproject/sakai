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
import com.microsoft.playwright.assertions.LocatorAssertions;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The Gradebook regression script, tab "Keyboard Nav": moving through the grade table, entering scores and
 * comments, and the cell menus, all from the keyboard. Enter moving down a column is checked by
 * {@link GradebookFilteredGradeEntryTest}.
 */
class GradebookKeyboardTest extends SakaiUiTestBase {

    private static final Pattern SAVED = Pattern.compile("\\bgb-save-success\\b");

    /** A course whose Gradebook each test fills with its own items and student. */
    private static String siteUrl;

    private GradebookUi gradebook;
    private AssignmentsUi members;
    private String id;

    @BeforeEach
    void openCourse() {
        gradebook = new GradebookUi(page, sakai);
        members = new AssignmentsUi(page, sakai);
        id = sakai.randomId();
        sakai.login("instructor1");
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        }
        gradebook.open(siteUrl);
    }

    private List<String> items(String... names) {
        return List.of(names).stream().map(name -> gradebook.addItem(GradebookUi.Item.of(name + " " + id, "100"))).toList();
    }

    /** Arrow keys and Tab / Shift+Tab move the selection along a student's row. */
    @Test
    void arrowsTabAndShiftTabMoveAlongTheRow() {
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-kbd-row", "Student")) {
            List<String> ids = items("K1", "K2");
            Locator first = gradebook.select(student.username(), ids.get(0));
            Locator second = gradebook.cell(ids.get(1));

            page.keyboard().press("ArrowRight");
            GradebookUi.assertSelected(second);
            page.keyboard().press("ArrowLeft");
            GradebookUi.assertSelected(first);
            page.keyboard().press("Tab");
            GradebookUi.assertSelected(second);
            page.keyboard().press("Shift+Tab");
            GradebookUi.assertSelected(first);
            assertThat(first.locator("input.tabulator-input")).hasCount(0);
        }
    }

    /** A score typed in a selected cell is saved when Tab leaves it, and so is one typed after Enter and closed with Enter. */
    @Test
    void scoresTypedInACellAreSavedOnTabOrEnter() {
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-kbd-score", "Student")) {
            List<String> ids = items("K1", "K2");
            Locator first = gradebook.select(student.username(), ids.get(0));
            page.keyboard().type("55");
            assertThat(first.locator("input.tabulator-input")).hasValue("55");
            page.keyboard().press("Tab");
            assertThat(first).hasClass(SAVED, new LocatorAssertions.HasClassOptions().setTimeout(15_000));
            assertThat(GradebookUi.value(first)).hasText("55");
            GradebookUi.assertSelected(gradebook.cell(ids.get(1)));

            Locator second = gradebook.select(student.username(), ids.get(1));
            page.keyboard().press("Enter");
            Locator editor = second.locator("input.tabulator-input");
            assertThat(editor).isFocused();
            page.keyboard().type("66");
            page.keyboard().press("Enter");
            assertThat(second).hasClass(SAVED, new LocatorAssertions.HasClassOptions().setTimeout(15_000));
            assertThat(GradebookUi.value(second)).hasText("66");
        }
    }

    /** Space opens the menu of the selected cell, its options follow the arrows, and Tab leaves it for the next cell. */
    @Test
    void spaceOpensTheCellMenuAndTabLeavesIt() {
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-kbd-menu", "Student")) {
            List<String> ids = items("K1", "K2");
            Locator cell = gradebook.select(student.username(), ids.get(0));
            Locator menu = cell.locator(".dropdown-menu");

            page.keyboard().press("Space");
            assertThat(menu).isVisible();
            assertThat(menu.locator("a.dropdown-item:visible")).hasText(new String[] {"Grade Log", "Add/Edit Comment",
                "Excuse/Include Grade"});
            assertThat(menu.locator("a.gb-view-log")).isFocused();
            page.keyboard().press("ArrowDown");
            assertThat(menu.locator("a.gb-edit-comments")).isFocused();
            page.keyboard().press("ArrowDown");
            assertThat(menu.locator("a.gb-excuse-grade")).isFocused();
            page.keyboard().press("ArrowUp");
            assertThat(menu.locator("a.gb-edit-comments")).isFocused();
            // The grade table takes Tab to move to the next cell, which closes the menu.
            page.keyboard().press("Tab");
            assertThat(menu).isHidden();
            GradebookUi.assertSelected(gradebook.cell(ids.get(1)));
        }
    }

    /** Space, then Enter on Add/Edit Comment, writes a comment from the keyboard and leaves the cell selected. */
    @Test
    void aCommentCanBeWrittenFromTheKeyboard() {
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-kbd-comment", "Student")) {
            String item = items("K1").get(0);
            Locator cell = gradebook.select(student.username(), item);

            page.keyboard().press("Space");
            page.keyboard().press("ArrowDown");
            assertThat(cell.locator("a.gb-edit-comments")).isFocused();
            page.keyboard().press("Enter");
            Locator dialog = gradebook.dialog();
            assertThat(dialog.locator(".gb-modal-title")).containsText("Comment for");
            // The comment box takes the focus when the dialog opens.
            Locator comment = dialog.locator("textarea");
            assertThat(comment).isFocused();
            page.keyboard().type("Typed from the keyboard");
            page.keyboard().press("Tab");
            assertThat(dialog.locator("input[value='Save Comment']")).isFocused();
            page.keyboard().press("Enter");
            assertThat(dialog).isHidden();

            assertThat(cell.locator(".gb-comment-notification")).isVisible();
            GradebookUi.assertSelected(cell);
        }
    }
}
