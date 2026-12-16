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
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

class GradebookPermissionsTest extends SakaiUiTestBase {

    @Test
    void viewOnlyAssistantCannotOpenGradeEditor() {
        sakai.login("instructor1");
        String siteUrl = sakai.createEmptyCourse("instructor1", "sakai.gradebookng");
        sakai.addMemberToSite(siteUrl, "student0011", "Student");
        try (SakaiHelper.TestUser assistant = sakai.createUser("gb-view-ta")) {
            sakai.addMember(siteUrl, assistant.username(), "Teaching Assistant");
            sakai.gotoPath(siteUrl);
            sakai.toolClick("Gradebook");

            String title = "View-only grade";
            page.locator("button.gb-add-gradebook-item-button").click();
            Locator dialog = page.locator(".gb-modal-dialog:visible");
            dialog.locator("input[name$='title']").fill(title);
            dialog.locator("input[name$='points']").fill("100");
            dialog.locator("button.gb-create-or-save").click();
            assertThat(dialog).isHidden();

            Locator column = page.locator(".tabulator-col[data-assignment-id]").filter(
                new Locator.FilterOptions().setHasText(title));
            assertThat(column).isVisible();
            String assignmentId = column.getAttribute("data-assignment-id");
            String cellSelector = ".tabulator-cell[data-assignment-id='" + assignmentId + "']";
            Locator instructorCell = page.locator(cellSelector).first();
            // Wait for the new item's automatic selection before opening the editor.
            assertThat(instructorCell).hasClass(Pattern.compile(".*tabulator-range-only-cell-selected.*"));
            instructorCell.click();
            Locator instructorEditor = instructorCell.locator("input.tabulator-input");
            assertThat(instructorEditor).isFocused();
            instructorEditor.fill("85");
            instructorEditor.press("Enter");
            assertThat(instructorCell).hasClass(Pattern.compile(".*\\bgb-save-success\\b.*"));
            String studentId = instructorCell.getAttribute("data-student-id");

            page.locator(".navIntraTool a").filter(new Locator.FilterOptions().setHasText("Permissions")).click();
            Locator grader = page.locator("select[name='ta']");
            Locator assistantOption = grader.locator("option")
                .filter(new Locator.FilterOptions().setHasText("(" + assistant.username() + ")"));
            grader.selectOption(assistantOption.getAttribute("value"));
            page.locator(".gb-add-permission-rule").click();
            Locator rule = page.locator(".gb-permissions-rule");
            assertThat(rule.locator("select[name$='functionName']")).hasValue("view");
            assertThat(rule.locator("select[name$='group'] option:checked")).hasText("All Sections/Groups");
            page.locator(".gb-permissions-form button")
                .filter(new Locator.FilterOptions().setHasText("Save Changes")).click();
            assertThat(page.getByText("The permissions were successfully updated.")).isVisible();

            sakai.login(assistant.username());
            sakai.gotoPath(siteUrl);
            sakai.toolClick("Gradebook");
            Locator readOnlyCell = page.locator(cellSelector + "[data-student-id='" + studentId + "']");
            assertThat(readOnlyCell).hasClass(Pattern.compile(".*\\bgb-read-only\\b.*"));
            Locator editor = readOnlyCell.locator("input.tabulator-input");

            readOnlyCell.dblclick();
            assertThat(editor).hasCount(0);
            readOnlyCell.press("Enter");
            assertThat(editor).hasCount(0);
            readOnlyCell.press("9");
            assertThat(editor).hasCount(0);
            assertThat(readOnlyCell.locator(".gb-value")).hasText("85");
        }
    }
}
