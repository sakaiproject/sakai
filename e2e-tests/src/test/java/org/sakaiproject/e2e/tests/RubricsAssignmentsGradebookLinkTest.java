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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.SelectOption;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Link to Existing GB Item" sheet: assignments sent to a Gradebook item
 * made before them, with a rubric in the assignment, in the item or in both, as the instructor grades them in each
 * tool and the students see them. The grader is a preference of the user, so the grading is done by an instructor
 * made for the test. The rubrics are made through the Rubrics API.
 */
class RubricsAssignmentsGradebookLinkTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");

    /** Criteria of 0 to 20, 0 to 20 and 0 to 10 points: 50 points. */
    private static final double[][] LINKER_1 = {
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 5, 10},
    };

    /** Criteria of 0 to 15, 0 to 15 and 0 to 20 points: 50 points. */
    private static final double[][] LINKER_2 = {
        {0, 5, 10, 15},
        {0, 5, 10, 15},
        {0, 10, 20},
    };

    /** Criteria of 0 to 30, 0 to 10 and 0 to 10 points: 50 points. */
    private static final double[][] LINKER_3 = {
        {0, 15, 30},
        {0, 5, 10},
        {0, 5, 10},
    };

    private AssignmentsUi assignments;
    private RubricsUi rubrics;
    private GradebookUi gradebook;
    private RubricsAssignmentsUi ui;
    private String siteUrl;
    private String id;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        rubrics = new RubricsUi(page);
        gradebook = new GradebookUi(page, sakai);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics, gradebook, siteUrl);
        id = sakai.randomId();
    }

    /** Sections 1 and 2: the rubric only in the assignment, then only in the Gradebook item. */
    @Test
    void rubricInOneToolOnly() {
        String linker1 = "Linker 1 " + id;
        rubrics.createRubricWithCriteria(siteUrl, linker1, LINKER_1);
        try (SakaiHelper.TestUser instructor = assignments.newMember(siteUrl, "rbgl-grader", "Instructor");
                SakaiHelper.TestUser student1 = ui.student("rbgl-a1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbgl-a2", "Student2")) {
            List<SakaiHelper.TestUser> users = List.of(instructor, student1, student2);
            // Section 1: 15, 20 and 10 points in the assignment, 40 points in the Gradebook.
            section(users, "Link A " + id, null, "Linker A " + id, linker1, new int[] {3, 4, 2}, "45", null, "40");
            // Section 2: 40 points in the assignment, 10, 15 and 5 points in the Gradebook.
            section(users, "Link B " + id, linker1, "Linker B " + id, null, null, "40", new int[] {2, 3, 1}, "30");
        }
    }

    /** Sections 3 and 4: a rubric in both tools, the same one and then a different one. */
    @Test
    void rubricInBothTools() {
        String linker1 = "Linker 1 " + id;
        String linker2 = "Linker 2 " + id;
        String linker3 = "Linker 3 " + id;
        rubrics.createRubricWithCriteria(siteUrl, linker1, LINKER_1);
        rubrics.createRubricWithCriteria(siteUrl, linker2, LINKER_2);
        rubrics.createRubricWithCriteria(siteUrl, linker3, LINKER_3);
        try (SakaiHelper.TestUser instructor = assignments.newMember(siteUrl, "rbgl-grader2", "Instructor");
                SakaiHelper.TestUser student1 = ui.student("rbgl-b1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbgl-b2", "Student2")) {
            List<SakaiHelper.TestUser> users = List.of(instructor, student1, student2);
            // Section 3
            section(users, "Link C " + id, linker1, "Linker C " + id, linker1,
                    new int[] {3, 4, 2}, "45", new int[] {2, 3, 1}, "30");
            // Section 4: Linker 3 in the assignment, Linker 2 in the Gradebook item.
            section(users, "Link D " + id, linker2, "Linker D " + id, linker3,
                    new int[] {2, 2, 1}, "45", new int[] {2, 2, 1}, "30");
        }
    }

    /**
     * One section of the sheet: a Gradebook item of 50 points, with a rubric or not, and an assignment sent to it,
     * with a rubric or not. Student 1 is graded in Assignments, with the ratings of its rubric or else the score,
     * and Student 2 in the Gradebook, the same way.
     */
    private void section(List<SakaiHelper.TestUser> users, String item, String itemRubric, String assignment,
            String assignmentRubric, int[] assignmentRatings, String assignmentScore, int[] itemRatings,
            String itemScore) {
        SakaiHelper.TestUser instructor = users.get(0);
        SakaiHelper.TestUser student1 = users.get(1);
        SakaiHelper.TestUser student2 = users.get(2);

        // x.01 - x.02: the Gradebook item, then the assignment sent to it.
        sakai.login(INSTRUCTOR);
        gradebook.open(siteUrl);
        if (itemRubric == null) {
            gradebook.addItem(GradebookUi.Item.of(item, "50"));
        } else {
            addRubricItem(item, itemRubric);
        }
        assignments.open(siteUrl);
        Locator association = new RubricAssociationUi(page, assignments).openForm();
        assignments.title(assignment);
        assignments.instructions("<p>Instructions for " + assignment + ".</p>");
        page.locator("#subType").selectOption("3");
        assignments.maxPoints("50");
        page.locator("#associate-gradebook-item").check();
        page.locator("#gradebookItemSelect").selectOption(new SelectOption().setLabel(item));
        if (assignmentRubric != null) {
            association.locator("#do-associate-radio").check();
            RubricAssociationUi.choose(association, assignmentRubric);
            association.locator("input[name='rbcs-config-fineTunePoints']").check();
        }
        assignments.post();

        // x.03 - x.08: each tool offers the student its own rubric only.
        sakai.login(student1.username());
        Locator row = ui.studentSummaryRow(item);
        assertRubricButton(row, itemRubric);
        assignments.open(siteUrl);
        assertRubricButton(assignments.assignmentRow(assignment), assignmentRubric);
        ui.submit(student1, assignment);
        ui.submit(student2, assignment);

        // x.09 - x.14: Student 1 graded in Assignments.
        sakai.login(instructor.username());
        sakai.setAssignmentGrader(true);
        RubricGraderUi grader = new RubricGraderUi(page, assignments, siteUrl);
        grader.open(assignment, student1);
        if (assignmentRubric == null) {
            assertThat(page.locator("sakai-grader #grader-rubric-button")).hasCount(0);
            assignments.graderGrade(assignmentScore);
        } else {
            Locator grading = grader.openRubric();
            RubricsUi.rateAll(grading, assignmentRatings);
            assertThat(grader.score()).hasValue(assignmentScore);
            grader.closeRubric();
        }
        assignments.graderSaveAndRelease();
        gradebook.open(siteUrl);
        String itemId = gradebook.itemId(item);
        gradebook.filterStudents(student1.username());
        assertThat(GradebookUi.value(gradebook.cell(itemId))).hasText(assignmentScore);

        // x.14 - x.16: Student 2 graded in the Gradebook, with its rubric if the item has one.
        gradebook.filterStudents(student2.username());
        Locator cell = gradebook.cell(itemId);
        cell.locator("button.dropdown-toggle").dispatchEvent("click");
        // The menu holds Grade Rubric hidden for items without a rubric.
        Locator options = page.locator(".dropdown-menu.show a.dropdown-item:visible");
        if (itemRubric == null) {
            assertThat(options).hasText(new String[] {"Grade Log", "Add/Edit Comment", "Excuse/Include Grade"});
            page.keyboard().press("Escape");
            gradebook.grade(student2.username(), itemId, itemScore);
        } else {
            options.getByText("Grade Rubric").dispatchEvent("click");
            Locator dialog = gradebook.dialog();
            Locator grading = dialog.locator("sakai-rubric-grading");
            assertThat(grading.locator(".criterion-ratings").first()).isVisible();
            assertThat(grading.locator("h3").first()).containsText(itemRubric);
            RubricGraderUi.awaitEvaluation(grading);
            RubricsUi.rateAll(grading, itemRatings);
            RubricsUi.assertRated(grading, itemRatings);
            // Release needs a saved draft, and the Gradebook dialog can close before release completes.
            assertThat(grading.getByText("Draft rubric evaluation.")).isVisible();
            Response released = page.waitForResponse(response -> response.url().contains("/rubric-evaluations/")
                    && response.request().method().equals("PUT")
                    && JsonParser.parseString(response.request().postData()).getAsJsonObject().get("status").getAsInt() == 2,
                    () -> dialog.locator("#saverubric").click());
            assertTrue(released.ok(), () -> "Rubric release returned " + released.status());
            assertThat(dialog).isHidden();
            assertThat(GradebookUi.value(gradebook.cell(itemId))).hasText(itemScore);
        }

        // x.16 - x.20: Student 1 sees the evaluation of the assignment with it, and the item's rubric ungraded.
        sakai.login(student1.username());
        if (assignmentRubric == null) {
            assignments.open(siteUrl);
            assignments.openAssignment(assignment);
            assertThat(page.locator("main#content")).containsText(assignmentScore);
            // The page keeps an empty rubric element: without an association it shows nothing.
            assertThat(page.locator("main#content sakai-rubric-student .criterion-ratings")).hasCount(0);
        } else {
            assertNotNull(ui.releasedOrBlank(assignment, null, assignmentRatings), "The evaluation is released");
        }
        assertStudentItem(item, assignmentScore, itemRubric);

        // x.21 - x.24: Student 2 has no grade in Assignments, and sees the Gradebook's grade and evaluation.
        sakai.login(student2.username());
        assignments.open(siteUrl);
        assertThat(assignments.cell(assignment, "grade")).not().containsText(itemScore);
        assertStudentItem(item, itemScore, itemRubric, itemRatings == null ? new int[0] : itemRatings);
    }

    /** The student's row of an item in the Gradebook: the score, and its rubric with these ratings, if any. */
    private void assertStudentItem(String item, String score, String rubric, int... ratings) {
        Locator row = ui.studentSummaryRow(item);
        assertThat(row.locator(".gb-summary-grade-score-raw")).hasText(score);
        assertRubricButton(row, rubric);
        if (rubric != null) {
            rubrics.assertPreview(row, ratings);
        }
    }

    /** A row offers the preview of this rubric, or none. */
    private void assertRubricButton(Locator row, String rubric) {
        Locator button = row.locator("sakai-rubric-student-button a:visible");
        if (rubric == null) {
            assertThat(button).hasCount(0);
            return;
        }
        button.first().click();
        Locator preview = page.locator("#rubric-preview");
        assertThat(preview).isVisible();
        assertThat(preview.locator("sakai-rubric-student h3")).containsText(rubric);
        preview.locator(".btn-close").click();
        assertThat(preview).isHidden();
    }

    /** Adds a Gradebook item of 50 points graded with a rubric. */
    private void addRubricItem(String title, String rubric) {
        Locator dialog = gradebook.openNewItem();
        gradebook.fillItem(dialog, GradebookUi.Item.of(title, "50"));
        dialog.locator("input[name='rbcs-associate'][value='1']").check();
        Locator list = dialog.locator("select[name='rbcs-rubricslist']");
        list.selectOption(list.locator("option").filter(new Locator.FilterOptions().setHasText(rubric)).first()
                .getAttribute("value"));
        gradebook.saveItem(dialog);
        assertThat(gradebook.column(title).locator(".si-sakai-rubrics")).isVisible();
    }
}
