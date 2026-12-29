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
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Keyboard Navigation" sheet: the rubric controls of the Rubrics tool,
 * the assignment list, the grader and the classic grading page work with Enter and Space. The steps that only
 * tab through a page, the assignment form and the public rubrics aren't automated: sharing a rubric would show it
 * to the other tests that count public rubrics. The grader is a preference of the user, so the grading is done by
 * an instructor made for the test.
 */
class RubricsAssignmentsKeyboardTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");
    private static final String COMMENT = "Comment typed with the keyboard.";

    @Test
    void rubricsWorkWithTheKeyboard() {
        AssignmentsUi assignments = new AssignmentsUi(page, sakai);
        RubricsUi rubrics = new RubricsUi(page);
        RubricsToolUi rubricsTool = new RubricsToolUi(page, sakai);
        sakai.login(INSTRUCTOR);
        String siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        RubricsAssignmentsUi ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics,
                new GradebookUi(page, sakai), siteUrl);
        String id = sakai.randomId();
        String keyboard1 = "Keyboard 1 " + id;
        String title = "Key 1 " + id;
        try (SakaiHelper.TestUser instructor = assignments.newMember(siteUrl, "rbkb-grader", "Instructor");
                SakaiHelper.TestUser student1 = ui.student("rbkb-s1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbkb-s2", "Student2")) {
            // 1.01 - 1.04: Add Rubric and its title editor.
            rubricsTool.open(siteUrl);
            page.locator(".add-rubric").press("Enter");
            Locator editor = page.locator("#site_rubrics sakai-rubric sakai-rubric-edit .modal.show");
            Locator name = editor.locator("input");
            // The modal focuses the title when its opening transition completes.
            assertThat(name).isFocused();
            name.fill(keyboard1);
            rubricsTool.saved(() -> editor.locator(".modal-footer button.btn-primary").press("Enter"));
            assertThat(editor).hasCount(0);
            Locator rubric = rubricsTool.rubric(keyboard1);
            assertThat(rubric).hasCount(1);

            // 1.10: Space on Copy makes one copy (it used to make two).
            rubric.locator("button.clone").first().press(" ");
            assertThat(rubricsTool.rubric(keyboard1 + " Copy")).hasCount(1);
            page.keyboard().press("Escape");
            page.waitForTimeout(1_000);
            assertThat(page.locator("#site_rubrics sakai-rubric")
                    .filter(new Locator.FilterOptions().setHasText(keyboard1 + " Copy"))).hasCount(1);

            // 2.01 - 2.09
            new RubricAssociationUi(page, assignments).createOfType(siteUrl, title, AssignmentsUi.INLINE_ONLY,
                    String.valueOf(RubricsUi.MAX_POINTS), keyboard1, true);

            // 3.01 - 3.03: the rubric button of the list opens the rubric; Escape closes it.
            sakai.login(student1.username());
            assignments.open(siteUrl);
            assignments.assignmentRow(title).locator("sakai-rubric-student-button a").first().press("Enter");
            Locator preview = page.locator("#rubric-preview");
            assertThat(preview.locator("sakai-rubric-student h3")).containsText(keyboard1);
            page.keyboard().press("Escape");
            assertThat(preview).isHidden();

            // 3.04 - 3.08: the assignment's Preview Rubric button.
            assignments.assignmentRow(title).locator("td[headers='title'] a").first().press("Enter");
            page.waitForLoadState();
            Locator previewButton = page.locator("main#content sakai-rubric-student-preview-button button");
            previewButton.press("Enter");
            Locator shown = page.locator("main#content #rubric-preview sakai-rubric-student, #rubric-preview sakai-rubric-student").first();
            assertThat(shown.locator(".criterion-ratings").first()).isVisible();
            assertThat(shown.locator("h3")).containsText(keyboard1);
            page.keyboard().press("Escape");
            ui.submit(student1, title);
            ui.submit(student2, title);

            // 4.01 - 4.11: in the grader, the rubric button, the ratings, a comment, an adjusted score and the
            // Done and Save and Release buttons.
            sakai.login(instructor.username());
            sakai.setAssignmentGrader(true);
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            assignments.submissionRow(student1.username()).locator("td[headers='studentname'] a").first().press("Enter");
            assertThat(assignments.graderStudent()).containsText(student1.username());
            page.locator("sakai-grader #grader-rubric-button").press("Enter");
            Locator grading = page.locator("sakai-grader #grader-rubric-block sakai-rubric-grading");
            assertThat(grading.locator(".criterion-ratings").first()).isVisible();
            rate(grading, 0, 1, "Enter");
            rate(grading, 1, 3, " ");
            comment(grading, 0);
            Locator adjusted = grading.locator(".fine-tune-points").nth(1);
            adjusted.focus();
            page.keyboard().press("ControlOrMeta+A");
            page.keyboard().type("4");
            page.keyboard().press("Tab");
            assertThat(grading.locator(".points-display").nth(1)).hasClass(Pattern.compile("\\bstrike\\b"));
            Locator done = page.locator("sakai-grader #grader-rubric-block > button");
            done.press("Enter");
            assertThat(done).isHidden();
            // Save and Release, as AssignmentsUi.graderSaveAndRelease waits for it.
            page.waitForResponse(response -> response.url().contains("/direct/assignment/setGrade.json"),
                    () -> page.locator("sakai-grader button[name='return']").press("Enter"));
            page.waitForFunction("() => { const grader = document.querySelector('sakai-grader');"
                    + " return grader && !grader._saving && !grader.inert; }");
            assignments.graderReturnToList();

            // 4.12 - 4.13: the rubric button of the submission list.
            assignments.submissionRow(student1.username()).locator("td[headers='grade'] sakai-rubric-student-button a")
                    .first().press("Enter");
            Locator graded = page.locator("#rubric-preview sakai-rubric-student");
            assertThat(graded.locator(".criterion-ratings").first()).isVisible();
            RubricsUi.assertRated(graded, 1, 3);
            page.keyboard().press("Escape");
            assertThat(page.locator("#rubric-preview")).isHidden();

            // 5.01 - 5.09: in the classic grading page.
            sakai.setAssignmentGrader(false);
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            assignments.submissionRow(student2.username()).locator("td[headers='studentname'] a").first().press("Enter");
            page.waitForLoadState();
            page.locator("[data-bs-target='#submission-rubric']").press("Enter");
            grading = page.locator("#submission-rubric sakai-rubric-grading");
            assertThat(grading.locator(".criterion-ratings").first()).isVisible();
            rate(grading, 0, 2, " ");
            rate(grading, 1, 2, "Enter");
            comment(grading, 1);
            sakai.submitForm(() -> page.locator("#save-and-return").press("Enter"));
            assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");

            // 6.01 - 6.06: the student opens the comment with the keyboard and closes it with its Done button.
            sakai.login(student1.username());
            graded = ui.releasedOrBlank(title, null, 1, 3);
            Locator comment = graded.locator("sakai-rubric-student-comment").first();
            comment.locator("button[data-bs-toggle='dropdown']").press("Enter");
            assertThat(comment.locator(".rubric-comment-body")).containsText(COMMENT);
            comment.locator(".buttons button").press("Enter");
            assertThat(comment.locator(".rubric-comment-body")).isHidden();
        }
    }

    /** Selects a rating with a key on it. */
    private static void rate(Locator grading, int criterion, int rating, String key) {
        Locator item = grading.locator(".criterion-ratings").nth(criterion).locator(".rating-item").nth(rating);
        item.press(key);
        assertThat(item).hasClass(Pattern.compile("\\bselected\\b"));
    }

    /** Opens the comment of a criterion with Enter, types it and closes it with its Done button. */
    private void comment(Locator grading, int criterion) {
        Locator comment = grading.locator("sakai-rubric-grading-comment").nth(criterion);
        comment.locator("button[data-bs-toggle='dropdown']").press("Enter");
        Locator body = comment.frameLocator("iframe").locator("body");
        assertThat(body).isVisible();
        body.focus();
        page.keyboard().type(COMMENT);
        comment.locator(".buttons button").press("Enter");
        assertThat(comment.locator("i.bi-chat-fill")).isVisible();
    }
}
