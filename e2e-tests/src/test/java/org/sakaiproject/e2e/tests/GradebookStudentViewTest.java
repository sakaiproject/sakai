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
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Section 6 of the Gradebook regression script, tab "Grades Screen - Basic - Cat &amp; Weight", with the
 * Bulk Edit of 5.06 that prepares it: what a student sees of the items, the categories and the course grade.
 */
class GradebookStudentViewTest extends SakaiUiTestBase {

    /** 5.06 and 6.01-6.06. */
    @Test
    void studentSeesOnlyTheReleasedItemsAndTheCourseGradeOnceDisplayed() {
        GradebookUi gradebook = new GradebookUi(page, sakai);
        AssignmentsUi members = new AssignmentsUi(page, sakai);
        String id = sakai.randomId();
        String cat1 = "Cat1 " + id;
        String cat2 = "Cat2 " + id;
        String catEc = "Cat-EC " + id;
        String a1 = "A1 " + id;
        String b1 = "B1 " + id;
        String extra = "EC1 " + id;
        String loose = "Uncategorized " + id;

        sakai.login("instructor1");
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-student-view", "Student")) {
            gradebook.open(siteUrl);
            gradebook.categories("Categories & weighting", GradebookUi.Category.of(cat1, "50"),
                GradebookUi.Category.of(cat2, "50"), GradebookUi.Category.extraCredit(catEc, "25"));
            gradebook.menu("Grades");
            String a1Id = gradebook.addItem(GradebookUi.Item.of(a1, "10").inCategory(cat1));
            String b1Id = gradebook.addItem(GradebookUi.Item.of(b1, "10").inCategory(cat2));
            String extraId = gradebook.addItem(GradebookUi.Item.of(extra, "10").inCategory(catEc));
            String looseId = gradebook.addItem(GradebookUi.Item.of(loose, "10").notCounted());
            gradebook.grade(student.username(), a1Id, "8");
            gradebook.grade(student.username(), b1Id, "6");
            gradebook.grade(student.username(), extraId, "4");

            // 5.06: the categorized items stay released and counted; the extra credit one is neither, and
            // the item outside the categories is not released.
            Locator dialog = gradebook.bulkEdit();
            GradebookUi.bulkEditRow(dialog, extra).locator("input.release").uncheck();
            GradebookUi.bulkEditRow(dialog, extra).locator("input.include").uncheck();
            GradebookUi.bulkEditRow(dialog, loose).locator("input.release").uncheck();
            for (String title : List.of(a1, b1)) {
                assertThat(GradebookUi.bulkEditRow(dialog, title).locator("input.release")).isChecked();
                assertThat(GradebookUi.bulkEditRow(dialog, title).locator("input.include")).isChecked();
            }
            gradebook.saveBulkEdit(dialog);
            gradebook.filterStudents(student.username());
            assertThat(gradebook.courseGrade()).containsText("(70%)");

            // 6.01
            sakai.login(student.username());
            Locator summary = gradebook.openSummary(siteUrl);
            assertThat(summary.locator(".gb-summary-category-name")).hasText(new String[] {cat1, cat2});
            assertThat(summary.locator(".gb-summary-category-weight")).hasText(new String[] {"50%", "50%"});
            assertThat(summary.locator(".gb-summary-grade-title")).hasText(new String[] {a1, b1});
            // The course grade is not worked out for students until it is displayed to them.
            assertThat(summary.locator(".gb-summary-course-grade-value")).hasText("-");

            // 6.02
            assertThat(summary.locator("#toggleCategories")).hasAttribute("aria-pressed", "true");
            summary.locator("#toggleCategories").click();
            assertThat(summary.locator("#toggleCategories")).hasAttribute("aria-pressed", "false");
            assertThat(summary.locator(".gb-summary-category-name")).hasCount(0);
            assertThat(summary.locator("th.category-col")).isVisible();
            assertThat(summary.locator(".gb-summary-grade-title")).hasText(new String[] {a1, b1});
            assertThat(summary.locator("td.gb-summary-grade-category")).hasText(new String[] {cat1, cat2});

            // 6.03
            sakai.login("instructor1");
            gradebook.open(siteUrl);
            dialog = gradebook.bulkEdit();
            GradebookUi.bulkEditRow(dialog, extra).locator("input.release").check();
            GradebookUi.bulkEditRow(dialog, extra).locator("input.include").check();
            gradebook.saveBulkEdit(dialog);

            // 6.04: once in a category the item can count, and it is released so the student sees it.
            dialog = gradebook.editItem(loose);
            Locator categories = dialog.locator("select[name$='category']");
            categories.selectOption(categories.locator("option")
                .filter(new Locator.FilterOptions().setHasText(cat1)).first().getAttribute("value"));
            Locator counted = dialog.locator("input[name$='counted']");
            assertThat(counted).isEnabled();
            counted.check();
            dialog.locator("input[name$='released']").check();
            gradebook.saveItem(dialog);
            gradebook.grade(student.username(), looseId, "10");
            // (8 + 10) / 20 and 6 / 10 weigh half each, and 4 / 10 of the extra credit adds a quarter of it.
            assertThat(gradebook.courseGrade()).containsText("(85%)");
            String courseGrade = gradebook.courseGrade().innerText().trim();

            // 6.05
            gradebook.menu("Settings");
            Locator release = gradebook.settingsSection("Grade Release Rules");
            release.getByLabel("Display final course grade to students",
                new Locator.GetByLabelOptions().setExact(true)).check();
            gradebook.saveSettings();

            // 6.06
            sakai.login(student.username());
            summary = gradebook.openSummary(siteUrl);
            Locator grouping = summary.locator("#toggleCategories");
            if ("false".equals(grouping.getAttribute("aria-pressed"))) {
                grouping.click();
            }
            assertThat(grouping).hasAttribute("aria-pressed", "true");
            assertThat(summary.locator(".gb-summary-category-name")).hasText(new String[] {cat1, cat2, catEc});
            assertThat(summary.locator(".gb-summary-grade-title")).hasText(new String[] {a1, loose, b1, extra});
            assertThat(summary.locator(".gb-summary-course-grade-value")).hasText(courseGrade);
        }
    }
}
