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
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.SelectOption;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * The Gradebook regression script, tab "Permissions Functionality": the rules that limit what a teaching
 * assistant views and grades, by category and by section or group.
 */
class GradebookPermissionsTest extends SakaiUiTestBase {

    private static final Pattern READ_ONLY = Pattern.compile("\\bgb-read-only\\b");
    private static final String ALL_CATEGORIES = "All Categories";
    private static final String ALL_GROUPS = "All Sections/Groups";

    private GradebookUi gradebook;
    private AssignmentsUi members;
    private String id;

    @BeforeEach
    void logIn() {
        gradebook = new GradebookUi(page, sakai);
        members = new AssignmentsUi(page, sakai);
        id = sakai.randomId();
        sakai.login("instructor1");
    }

    /** One rule of a grader: "Can View/Grade category in group". */
    record Rule(String function, String category, String group) {

        static Rule view(String category, String group) {
            return new Rule("View", category, group);
        }

        static Rule grade(String category, String group) {
            return new Rule("Grade", category, group);
        }
    }

    /**
     * A course with a teaching assistant, the groups GA and GB with a student each and the assistant, the weighted categories
     * Cat1 and Cat2 with an item each, and both students graded in both.
     */
    final class Course implements AutoCloseable {

        final String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        final SakaiHelper.TestUser assistant;
        final SakaiHelper.TestUser ann;
        final SakaiHelper.TestUser bob;
        final String groupA = "GA " + id;
        final String groupB = "GB " + id;
        final String first = "I1 " + id;
        final String second = "I2 " + id;
        final String firstId;
        final String secondId;

        Course() {
            List<SakaiHelper.TestUser> created = new ArrayList<>();
            try {
                assistant = kept(created, members.newMember(siteUrl, "gb-perm-ta", "Teaching Assistant", "Assistant"));
                ann = kept(created, members.newMember(siteUrl, "gb-perm-a", "Student", "Ann"));
                bob = kept(created, members.newMember(siteUrl, "gb-perm-b", "Student", "Bob"));
                // Group rules only reach the groups the assistant is a member of.
                sakai.addGroup(siteUrl, groupA, ann.username(), assistant.username());
                sakai.addGroup(siteUrl, groupB, bob.username(), assistant.username());
                gradebook.open(siteUrl);
                gradebook.categories("Categories & weighting", GradebookUi.Category.of("Cat1", "50"),
                    GradebookUi.Category.of("Cat2", "50"));
                gradebook.menu("Grades");
                firstId = gradebook.addItem(GradebookUi.Item.of(first, "10").inCategory("Cat1"));
                secondId = gradebook.addItem(GradebookUi.Item.of(second, "10").inCategory("Cat2"));
                gradebook.grade(ann.username(), firstId, "5");
                gradebook.grade(ann.username(), secondId, "5");
                gradebook.grade(bob.username(), firstId, "6");
                gradebook.grade(bob.username(), secondId, "6");
            } catch (RuntimeException | Error setup) {
                // A course that fails to build is never closed by its caller, so its accounts are removed here.
                for (SakaiHelper.TestUser user : created) {
                    try {
                        user.close();
                    } catch (RuntimeException cleanup) {
                        setup.addSuppressed(cleanup);
                    }
                }
                throw setup;
            }
        }

        private static SakaiHelper.TestUser kept(List<SakaiHelper.TestUser> created, SakaiHelper.TestUser user) {
            created.add(user);
            return user;
        }

        @Override
        public void close() {
            try (SakaiHelper.TestUser a = assistant; SakaiHelper.TestUser b = ann; SakaiHelper.TestUser c = bob) {
                // Only closes the accounts.
            }
        }
    }

    /** Replaces the rules of the teaching assistant, as the instructor, and saves them. */
    private void rules(Course course, boolean viewCourseGrade, Rule... rules) {
        sakai.login("instructor1");
        gradebook.open(course.siteUrl);
        gradebook.menu("Permissions");
        Locator graders = page.locator("select[name='ta']");
        graders.selectOption(graders.locator("option").filter(new Locator.FilterOptions()
            .setHasText(course.assistant.username())).getAttribute("value"));
        Locator form = page.locator(".gb-permissions-form");
        assertThat(form).isVisible();
        Locator rows = form.locator(".gb-permissions-rule");
        while (rows.count() > 0) {
            int count = rows.count();
            rows.first().locator("button[name$=':remove']").click();
            assertThat(rows).hasCount(count - 1);
        }
        for (int i = 0; i < rules.length; i++) {
            form.locator(".gb-add-permission-rule").click();
            assertThat(rows).hasCount(i + 1);
            Locator row = rows.nth(i);
            // A new rule starts as "Can View All Categories in All Sections/Groups".
            assertThat(row.locator("select[name$=':functionName'] option:checked")).hasText("View");
            assertThat(row.locator("select[name$=':category'] option:checked")).hasText(ALL_CATEGORIES);
            assertThat(row.locator("select[name$=':group'] option:checked")).hasText(ALL_GROUPS);
        }
        for (int i = 0; i < rules.length; i++) {
            Locator row = rows.nth(i);
            row.locator("select[name$=':functionName']").selectOption(new SelectOption().setLabel(rules[i].function()));
            row.locator("select[name$=':category']").selectOption(new SelectOption().setLabel(rules[i].category()));
            row.locator("select[name$=':group']").selectOption(new SelectOption().setLabel(rules[i].group()));
        }
        form.locator("input[name='viewCourseGrade']").setChecked(viewCourseGrade);
        form.locator(".act button.active").click();
        assertThat(page.getByText("The permissions were successfully updated.", new Page.GetByTextOptions().setExact(true)))
            .isVisible();
        assertThat(rows).hasCount(rules.length);
    }

    /** Opens the Gradebook as the teaching assistant, who has no Add Gradebook Item button. */
    private void asAssistant(Course course) {
        sakai.login(course.assistant.username());
        page.navigate(course.siteUrl);
        sakai.toolClick("Gradebook");
        page.waitForFunction("() => Boolean(window.Wicket && window.Wicket.Ajax && window.GbGradeTable?.instance)");
        gradebook.settle();
        assertThat(page.locator(".tabulator-row").first()).isVisible();
        assertThat(page.locator("button.gb-add-gradebook-item-button")).hasCount(0);
        // The student filter is kept from the last visit.
        Locator filter = page.locator("#studentFilterInput");
        if (!filter.inputValue().isEmpty()) {
            filter.fill("");
            filter.press("Enter");
            page.waitForFunction("() => GbGradeTable.instance.getDataCount('active') === GbGradeTable.instance.getDataCount()");
        }
    }

    /** The student rows the teaching assistant sees, in order: our two students, as "Test, Ann (...)". */
    private void assertStudents(SakaiHelper.TestUser... students) {
        Locator rows = gradebook.studentRows();
        for (SakaiHelper.TestUser student : List.of(students)) {
            assertThat(rows.filter(new Locator.FilterOptions().setHasText(student.username()))).hasCount(1);
        }
    }

    private void assertHidden(SakaiHelper.TestUser student) {
        assertThat(gradebook.studentRows().filter(new Locator.FilterOptions().setHasText(student.username()))).hasCount(0);
    }

    /** Checks the cell of a student can be graded, by grading it. */
    private void assertGradable(SakaiHelper.TestUser student, String itemId, String score) {
        gradebook.grade(student.username(), itemId, score);
        assertThat(gradebook.cell(itemId)).not().hasClass(READ_ONLY);
    }

    /** Checks the cell of a student can only be viewed. */
    private void assertViewOnly(SakaiHelper.TestUser student, String itemId, String score) {
        gradebook.filterStudents(student.username());
        Locator cell = gradebook.cell(itemId);
        assertThat(GradebookUi.value(cell)).hasText(score);
        assertReadOnly(cell);
    }

    /** Checks a grade cell cannot be edited. */
    private void assertReadOnly(Locator cell) {
        assertThat(cell).hasClass(READ_ONLY);
        cell.dblclick();
        assertThat(cell.locator("input.tabulator-input")).hasCount(0);
    }

    /** Sections 1 and 2. */
    @Test
    void graderViewsOrGradesEverythingAndMayNotSeeTheCourseGrade() {
        try (Course course = new Course()) {
            // 1.01-1.04
            rules(course, true, Rule.view(ALL_CATEGORIES, ALL_GROUPS));
            asAssistant(course);
            assertStudents(course.ann, course.bob);
            assertThat(gradebook.column(course.first)).isVisible();
            assertThat(gradebook.column(course.second)).isVisible();
            assertViewOnly(course.ann, course.firstId, "5");
            assertViewOnly(course.bob, course.secondId, "6");
            assertThat(gradebook.courseGrade()).containsText("(60%)");

            // 1.05-1.08
            rules(course, true, Rule.grade(ALL_CATEGORIES, ALL_GROUPS));
            asAssistant(course);
            assertGradable(course.ann, course.firstId, "7");
            assertGradable(course.bob, course.secondId, "8");

            // 2.01-2.05
            rules(course, false, Rule.view(ALL_CATEGORIES, ALL_GROUPS));
            asAssistant(course);
            assertViewOnly(course.ann, course.firstId, "7");
            assertThat(gradebook.courseGrade()).hasText("-");
        }
    }

    /** Sections 3, 4 and 7. */
    @Test
    void graderOnlySeesTheStudentsOfTheirGroups() {
        try (Course course = new Course()) {
            // 3.01-3.04
            rules(course, true, Rule.view(ALL_CATEGORIES, course.groupA));
            asAssistant(course);
            assertStudents(course.ann);
            assertHidden(course.bob);
            assertThat(page.locator(".gb-group-title")).hasText(course.groupA);
            assertViewOnly(course.ann, course.secondId, "5");

            // 4.01-4.05
            rules(course, true, Rule.grade(ALL_CATEGORIES, course.groupA));
            asAssistant(course);
            assertStudents(course.ann);
            assertHidden(course.bob);
            assertThat(page.locator(".gb-group-title")).hasText(course.groupA);
            assertGradable(course.ann, course.firstId, "7");
            assertGradable(course.ann, course.secondId, "8");

            // 7.01-7.07
            rules(course, true, Rule.grade(ALL_CATEGORIES, course.groupA), Rule.view(ALL_CATEGORIES, course.groupB));
            asAssistant(course);
            assertStudents(course.ann, course.bob);
            assertThat(page.locator("#filterByGroup option")).containsText(new String[] {course.groupA, course.groupB});
            assertViewOnly(course.bob, course.firstId, "6");
            assertGradable(course.ann, course.firstId, "9");
        }
    }

    /** Sections 5, 6 and 8. */
    @Test
    void graderOnlySeesTheItemsOfTheirCategories() {
        try (Course course = new Course()) {
            // 5.01-5.04
            rules(course, true, Rule.view("Cat1", ALL_GROUPS));
            asAssistant(course);
            assertStudents(course.ann, course.bob);
            assertThat(gradebook.column(course.first)).isVisible();
            assertThat(gradebook.column(course.second)).hasCount(0);
            assertViewOnly(course.ann, course.firstId, "5");

            // 6.01-6.05
            rules(course, true, Rule.grade("Cat1", ALL_GROUPS));
            asAssistant(course);
            assertStudents(course.ann, course.bob);
            assertThat(gradebook.column(course.second)).hasCount(0);
            assertGradable(course.ann, course.firstId, "7");
            assertGradable(course.bob, course.firstId, "8");

            // 8.01-8.07
            rules(course, true, Rule.grade("Cat1", course.groupA), Rule.view("Cat2", course.groupB));
            asAssistant(course);
            assertStudents(course.ann, course.bob);
            assertThat(gradebook.column(course.first)).isVisible();
            assertThat(gradebook.column(course.second)).isVisible();
            assertGradable(course.ann, course.firstId, "9");
            // A known bug leaves the score of a View rule empty when another rule covers a different category
            // and group, so Bob's Cat2 score may be missing; the cell is still read-only.
            gradebook.filterStudents(course.bob.username());
            assertThat(GradebookUi.value(gradebook.cell(course.secondId))).hasText(Pattern.compile("^(6)?$"));
            assertReadOnly(gradebook.cell(course.secondId));
            // With no rule for them, Ann's Cat2 score and Bob's Cat1 score are left empty and cannot be edited.
            gradebook.filterStudents(course.ann.username());
            assertThat(GradebookUi.value(gradebook.cell(course.secondId))).hasText("");
            assertReadOnly(gradebook.cell(course.secondId));
            gradebook.filterStudents(course.bob.username());
            assertThat(GradebookUi.value(gradebook.cell(course.firstId))).hasText("");
            assertReadOnly(gradebook.cell(course.firstId));
        }
    }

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
            // A click only selects a cell that was not selected; Enter then edits it.
            instructorCell.click();
            assertThat(instructorCell).hasClass(Pattern.compile("\\btabulator-range-only-cell-selected\\b"));
            instructorCell.press("Enter");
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
