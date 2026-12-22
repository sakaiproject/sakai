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
import com.microsoft.playwright.options.SelectOption;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Sections 4 and 5 of the Gradebook regression script, tab "Grades Screen - Basic - Cat &amp; Weight": the
 * group and student filters, the order of the items, the columns shown and the items without a category.
 */
class GradebookViewTest extends SakaiUiTestBase {

    private GradebookUi gradebook;
    private AssignmentsUi members;

    @BeforeEach
    void logIn() {
        gradebook = new GradebookUi(page, sakai);
        members = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
    }

    /** A course whose Gradebook has two categories with an item each and one item outside them. */
    private String course(String id) {
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        gradebook.open(siteUrl);
        gradebook.categories("Categories & weighting", GradebookUi.Category.of("Cat1", "50"),
            GradebookUi.Category.of("Cat2", "50"));
        gradebook.menu("Grades");
        gradebook.addItem(GradebookUi.Item.of("A1 " + id, "10").inCategory("Cat1"));
        gradebook.addItem(GradebookUi.Item.of("A2 " + id, "10").inCategory("Cat1"));
        gradebook.addItem(GradebookUi.Item.of("B1 " + id, "10").inCategory("Cat2"));
        return siteUrl;
    }

    /** 4.01-4.07. */
    @Test
    void groupAndStudentFiltersShowTheMatchingStudents() {
        String id = sakai.randomId();
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        String first = "Ana" + id;
        try (SakaiHelper.TestUser lopez = members.newMember(siteUrl, "gb-view-lopez", "Student", first, "Lopez" + id);
                SakaiHelper.TestUser ruiz = members.newMember(siteUrl, "gb-view-ruiz", "Student", first, "Ruiz" + id);
                SakaiHelper.TestUser other = members.newMember(siteUrl, "gb-view-eva", "Student", "Eva" + id, "Gil" + id)) {
            sakai.addGroup(siteUrl, "Recitation " + id, lopez.username(), ruiz.username());
            sakai.addGroup(siteUrl, "Lab " + id, other.username());
            gradebook.open(siteUrl);
            Locator count = gradebook.studentCount();
            String everyone = count.innerText();

            Locator groups = page.locator("#filterByGroup");
            // The course may also list the sections of its roster.
            assertThat(groups.locator("option")).containsText(new String[] {
                "All Sections/Groups", "Lab " + id, "Recitation " + id});
            groups.selectOption(new SelectOption().setLabel("Recitation " + id));
            assertThat(count).hasText("Showing 2 students");
            assertThat(gradebook.studentRows()).containsText(new String[] {"Lopez" + id + ", " + first, "Ruiz" + id + ", " + first});
            page.locator("#filterByGroup").selectOption(new SelectOption().setLabel("All Sections/Groups"));
            assertThat(count).hasText(everyone);

            gradebook.filterStudents(lopez.username());
            assertThat(gradebook.studentRows()).hasCount(1);
            assertThat(gradebook.studentRows()).containsText(new String[] {"Lopez" + id + ", " + first});
            gradebook.filterStudents("Eva" + id);
            assertThat(gradebook.studentRows()).hasCount(1);
            assertThat(gradebook.studentRows()).containsText(new String[] {"Gil" + id + ", Eva" + id});
            gradebook.filterStudents("Ruiz" + id);
            assertThat(gradebook.studentRows()).hasCount(1);
            assertThat(gradebook.studentRows()).containsText(new String[] {"Ruiz" + id + ", " + first});
            gradebook.filterStudents(first);
            assertThat(gradebook.studentRows()).hasCount(2);
            assertThat(gradebook.studentRows()).containsText(new String[] {"Lopez" + id + ", " + first, "Ruiz" + id + ", " + first});
        }
    }

    /** 4.08-4.10, with the items out of their categories (5.03) to see their own order. */
    @Test
    void itemOrderByGradeItemMovesTheColumns() {
        String id = sakai.randomId();
        gradebook.open(course(id));
        gradebook.groupByCategory(false);
        assertEquals(List.of("assignment", "assignment", "assignment", "category", "category"), gradebook.columnTypes());
        assertThat(gradebook.itemTitles()).hasText(new String[] {"A1 " + id, "A2 " + id, "B1 " + id});

        Locator dialog = gradebook.itemOrder();
        assertThat(dialog.locator(".nav-link")).hasText(new String[] {"By Category", "By Grade Item"});
        dialog.locator(".nav-link").filter(new Locator.FilterOptions().setHasText("By Grade Item")).click();
        assertThat(dialog.locator("input[name=orderby]")).hasValue("item");
        GradebookUi.moveInOrder(dialog.locator("li").filter(new Locator.FilterOptions().setHasText("B1 " + id))
            .locator(".item-drag-handle"), -2);
        gradebook.saveItemOrder(dialog, "Sort Order Updated");
        assertThat(gradebook.itemTitles()).hasText(new String[] {"B1 " + id, "A1 " + id, "A2 " + id});
    }

    /** 4.11 and 5.03. */
    @Test
    void itemOrderByCategoryMovesTheCategoriesAndTheirItems() {
        String id = sakai.randomId();
        gradebook.open(course(id));
        assertEquals(List.of("assignment", "assignment", "category", "assignment", "category"), gradebook.columnTypes());

        Locator dialog = gradebook.itemOrder();
        GradebookUi.moveInOrder(dialog.locator(".gb-sorter-category").filter(new Locator.FilterOptions().setHas(
            page.locator(".category-name").filter(new Locator.FilterOptions().setHasText("Cat2"))))
            .locator(".category-drag-handle"), -1);
        GradebookUi.moveInOrder(dialog.locator("li").filter(new Locator.FilterOptions().setHasText("A2 " + id))
            .locator(".category-item-drag-handle"), -1);
        assertThat(dialog.locator(".category-item-drag-handle")).hasText(
            new String[] {"B1 " + id, "A2 " + id, "A1 " + id});
        gradebook.saveItemOrder(dialog, "Categorized Sort Order Updated");
        assertThat(gradebook.itemTitles()).hasText(new String[] {"B1 " + id, "A2 " + id, "A1 " + id});
        assertEquals(List.of("assignment", "category", "assignment", "assignment", "category"), gradebook.columnTypes());

        gradebook.groupByCategory(false);
        assertEquals(List.of("assignment", "assignment", "assignment", "category", "category"), gradebook.columnTypes());
        gradebook.groupByCategory(true);
        assertEquals(List.of("assignment", "category", "assignment", "assignment", "category"), gradebook.columnTypes());
    }

    /** 5.01-5.02. */
    @Test
    void viewColumnsHidesAndShowsItems() {
        String id = sakai.randomId();
        gradebook.open(course(id));
        String hidden = gradebook.itemId("A2 " + id);

        Locator panel = gradebook.viewColumns();
        // The panel lists the categories in an order of its own, so only what it lists is checked.
        for (String name : List.of("Cat1", "Cat2", "A1 " + id, "A2 " + id, "B1 " + id)) {
            assertThat(panel.getByText(name, new Locator.GetByTextOptions().setExact(true))).hasCount(1);
        }
        // The panel draws its own boxes and keeps the checkbox out of view, so its label is pressed.
        panel.getByText("A2 " + id, new Locator.GetByTextOptions().setExact(true)).click();
        assertThat(panel.locator("input[value='" + hidden + "']")).not().isChecked();
        assertThat(gradebook.column("A2 " + id)).isHidden();
        assertThat(gradebook.column("A1 " + id)).isVisible();
        page.locator("#toggleGradeItemsToolbarItem").click();
        assertThat(panel).isHidden();

        Locator cue = page.locator(".tabulator-headers .gb-hidden-column-visual-cue");
        assertThat(cue).hasCount(1);
        cue.dispatchEvent("click");
        assertThat(gradebook.column("A2 " + id)).isVisible();
        assertThat(cue).hasCount(0);
    }

    /** 5.04-5.05. */
    @Test
    void itemsOutsideTheCategoriesDoNotCount() {
        String id = sakai.randomId();
        String siteUrl = course(id);
        try (SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-view-uncat", "Student")) {
            gradebook.open(siteUrl);
            String title = "Uncategorized " + id;
            Locator dialog = gradebook.openNewItem();
            gradebook.fillItem(dialog, GradebookUi.Item.of(title, "10").notCounted());
            assertThat(dialog.locator("select[name$='category'] option:checked")).hasText("Uncategorized");
            assertThat(dialog.locator(".instruction")).hasText(
                "Items not assigned to a category will not count toward the course grade.");
            assertThat(dialog.locator("input[name$='counted']")).isDisabled();
            gradebook.saveItem(dialog);
            Locator column = gradebook.column(title);
            assertThat(column.locator(".gb-uncategorized")).hasText("Uncategorized");
            assertThat(column.locator(".gb-flag-not-counted")).hasCount(1);

            gradebook.grade(student.username(), gradebook.itemId("A1 " + id), "5");
            assertThat(gradebook.courseGrade()).containsText("(50%)");
            gradebook.grade(student.username(), gradebook.itemId(title), "10");
            assertThat(gradebook.courseGrade()).containsText("(50%)");
        }
    }
}
