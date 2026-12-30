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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.adjust;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.assertPoints;

import com.google.gson.JsonParser;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.Locator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Remove and Restore" sheet: taking the rubric away from a graded
 * assignment and back, and sending assignments with rubrics to the Trash and restoring them. The grading is done
 * in the grader. The rubrics are made through the Rubrics API.
 */
class RubricsAssignmentsRemoveRestoreTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");

    /** Criteria 1 and 2 of 5 to 20 points and Criterion 3 of 5 and 10: 50 points. */
    private static final double[][] MAPLE = {
        {5, 10, 15, 20},
        {5, 10, 15, 20},
        {5, 10},
    };

    private AssignmentsUi assignments;
    private RubricAssociationUi form;
    private RubricsUi rubrics;
    private RubricsAssignmentsUi ui;
    private RubricGraderUi grader;
    private String siteUrl;
    private String id;
    private String maple;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        form = new RubricAssociationUi(page, assignments);
        rubrics = new RubricsUi(page);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics, new GradebookUi(page, sakai), siteUrl);
        grader = new RubricGraderUi(page, assignments, siteUrl);
        id = sakai.randomId();
        maple = "Maple " + id;
        rubrics.createRubricWithCriteria(siteUrl, maple, MAPLE);
    }

    /** Section 1: taking the rubric away keeps the grades, and bringing it back brings its evaluations back. */
    @Test
    void removedRubricComesBackWithItsEvaluations() {
        String destruction = "Destruction " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbrr-a1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbrr-a2", "Student2")) {
            // 1.01 - 1.13
            form.createOfType(siteUrl, destruction, AssignmentsUi.NON_ELECTRONIC, "50", maple, true);
            grade(destruction, student1, student2);

            // 1.14
            assertStudentSeesRubric(student1, destruction, true);

            // 1.15 - 1.17
            sakai.login(INSTRUCTOR);
            Locator association = form.edit(siteUrl, destruction);
            association.locator("#dont-associate-radio").check();
            assignments.post();
            sakai.login(student1.username());
            assignments.open(siteUrl);
            assertThat(assignments.cell(destruction, "grade")).containsText("42");
            assertThat(assignments.assignmentRow(destruction).locator("sakai-rubric-student-button")).hasCount(0);
            assignments.openAssignment(destruction);
            assertThat(page.locator("main#content")).not().containsText("Comment for Criterion 3.");
            // The page keeps an empty rubric element: without an association it shows nothing.
            assertThat(page.locator("main#content")).containsText("42");
            assertThat(page.locator("main#content sakai-rubric-student .criterion-ratings")).hasCount(0);

            // 1.18 - 1.23
            sakai.login(INSTRUCTOR);
            association = form.edit(siteUrl, destruction);
            association.locator("#do-associate-radio").check();
            RubricAssociationUi.choose(association, maple);
            association.locator("input[name='rbcs-config-fineTunePoints']").check();
            assignments.post();
            assertGradedList(destruction, student1, student2);

            // 1.24 - 1.25
            assertStudentSeesRubric(student1, destruction, true);
            assertStudentSeesRubric(student2, destruction, false);
        }
    }

    /** Section 2: an ungraded assignment comes back from the Trash with its rubric settings. */
    @Test
    void ungradedAssignmentIsRestoredWithItsRubric() {
        String destruction = "Destruction 2 " + id;
        // 2.01
        form.createOfType(siteUrl, destruction, "3", "50", maple, true);

        // 2.02 - 2.07
        sendToTrash(destruction);
        restore(destruction);
        assertThat(assignments.assignmentRow(destruction).locator("sakai-rubric-student-button")).hasCount(1);

        // 2.08
        Locator association = form.edit(siteUrl, destruction);
        RubricAssociationUi.assertSettings(association, maple, "50", true, false);
    }

    /** Section 3: a graded assignment comes back from the Trash with its grades and evaluations. */
    @Test
    void gradedAssignmentIsRestoredWithItsEvaluations() {
        String destruction = "Destruction 3 " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbrr-c1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbrr-c2", "Student2")) {
            // 3.01 - 3.13
            form.createOfType(siteUrl, destruction, "3", "50", maple, true);
            ui.submit(student1, destruction);
            ui.submit(student2, destruction);
            sakai.login(INSTRUCTOR);
            grade(destruction, student1, student2);

            // 3.14
            assertStudentSeesRubric(student1, destruction, true);

            // 3.15 - 3.20
            sakai.login(INSTRUCTOR);
            sendToTrash(destruction);
            restore(destruction);
            assertThat(assignments.assignmentRow(destruction).locator("sakai-rubric-student-button")).hasCount(1);

            // 3.21 - 3.25
            assertGradedList(destruction, student1, student2);

            // 3.26
            assertStudentSeesRubric(student1, destruction, true);
        }
    }

    /**
     * Section 4, as Christina's note on the sheet leaves it, without grading: a rubric whose assignment is in the
     * Trash can still be deleted or edited, and the restored assignments follow those changes.
     */
    @Test
    void rubricsOfTrashedAssignmentsCanChange() {
        // 4.01 - 4.02
        String oak = "Oak " + id;
        String willow = "Willow " + id;
        copyRubric(maple, oak);
        copyRubric(maple, willow);

        // 4.03 - 4.05
        String destruction4 = "Destruction 4 " + id;
        String destruction5 = "Destruction 5 " + id;
        form.createOfType(siteUrl, destruction4, "3", "50", oak, true);
        form.createOfType(siteUrl, destruction5, "3", "50", willow, true);

        // 4.30 - 4.34
        sendToTrash(destruction4, destruction5);
        assertTrue(rubrics.deleteRubric(siteUrl, willow), "Willow can be deleted");
        String oakEdited = "Oak edited " + id;
        assertFalse(rubrics.findRubric(siteUrl, oak).get("locked").getAsBoolean(), "Oak is not locked");
        rubrics.editRubric(siteUrl, oak, "/title", oakEdited);

        // 4.35 - 4.38
        restore(destruction4, destruction5);
        assertThat(assignments.assignmentRow(destruction4).locator("sakai-rubric-student-button")).hasCount(1);

        // 4.39 - 4.47: Destruction 4 has the edited Oak, Destruction 5 no rubric at all.
        Locator association = form.edit(siteUrl, destruction4);
        RubricAssociationUi.assertSettings(association, oakEdited, "50", true, false);
        assignments.open(siteUrl);
        assertThat(assignments.assignmentRow(destruction5).locator("sakai-rubric-student-button")).hasCount(0);
        association = form.edit(siteUrl, destruction5);
        RubricAssociationUi.assertNotAssociated(association);
    }

    /**
     * Grades both students in the grader: 15, 20 and 5, adjusted to 7, with a comment for Criterion 3 (42); and
     * 20, 15 and 10 with a comment for Criterion 2 (45).
     */
    private void grade(String title, SakaiHelper.TestUser student1, SakaiHelper.TestUser student2) {
        grader.open(title, student1);
        Locator grading = grader.openRubric();
        RubricsUi.rateAll(grading, 2, 3, 0);
        adjust(grading, 2, "7");
        rubrics.comment(grading, 2, "Comment for Criterion 3.");
        assertThat(grader.score()).hasValue("42");
        grader.closeRubric();
        assignments.graderSaveAndRelease();
        grader.next(student2);
        grading = grader.openRubric();
        RubricsUi.rateAll(grading, 3, 2, 1);
        rubrics.comment(grading, 1, "Comment for Criterion 2.");
        assertThat(grader.score()).hasValue("45");
        grader.closeRubric();
        assignments.graderSaveAndRelease();
        assignments.graderReturnToList();
    }

    /** The submission list shows both grades, and the previews show the graded rubrics. */
    private void assertGradedList(String title, SakaiHelper.TestUser student1, SakaiHelper.TestUser student2) {
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        assertThat(assignments.submissionRow(student1.username()).locator("td[headers='grade']")).containsText("42");
        assertThat(assignments.submissionRow(student2.username()).locator("td[headers='grade']")).containsText("45");
        Locator preview = ui.openListPreview(student1);
        RubricsUi.assertRated(preview, 2, 3, 0);
        assertPoints(preview, "42", "15", "20", "7");
        ui.closeListPreview();
        preview = ui.openListPreview(student2);
        RubricsUi.assertRated(preview, 3, 2, 1);
        assertPoints(preview, "45", "20", "15", "10");
        ui.closeListPreview();
    }

    /** The first or the second student sees their graded rubric with its adjusted points and comment. */
    private void assertStudentSeesRubric(SakaiHelper.TestUser student, String title, boolean first) {
        sakai.login(student.username());
        Locator graded = ui.releasedOrBlank(title, null, first ? new int[] {2, 3, 0} : new int[] {3, 2, 1});
        if (first) {
            assertPoints(graded, "42", "15", "20", "7");
            RubricsAssignmentsUi.assertComments(graded, null, null, "Comment for Criterion 3.");
        } else {
            assertPoints(graded, "45", "20", "15", "10");
            RubricsAssignmentsUi.assertComments(graded, null, "Comment for Criterion 2.", null);
        }
    }

    /** Sends assignments to the Trash from the list. */
    private void sendToTrash(String... titles) {
        assignments.open(siteUrl);
        for (String title : titles) {
            assignments.assignmentRow(title).locator("input[name=selectedAssignments]").check();
        }
        page.locator("#btnRemove").click();
        sakai.submitForm(() -> page.locator("input[name=eventSubmit_doDelete_assignment]").click());
        for (String title : titles) {
            assertThat(assignments.assignmentRow(title)).hasCount(0);
        }
    }

    /** Restores assignments from the Trash, which goes back to the list. */
    private void restore(String... titles) {
        assignments.open(siteUrl);
        assignments.menu("Trash");
        for (String title : titles) {
            // The Trash lists the titles as text, not links.
            page.locator("tr").filter(new Locator.FilterOptions().setHasText(title))
                    .locator("input[name=selectedAssignments]").check();
        }
        page.onceDialog(Dialog::accept);
        sakai.submitForm(() -> page.locator("#btnRestore").click());
        assertThat(page.locator("#assignments-list")).isVisible();
        for (String title : titles) {
            assertThat(assignments.assignmentRow(title)).hasCount(1);
        }
    }

    /** Copies a rubric of the site, as its Copy button does, and gives the copy a title. */
    private void copyRubric(String source, String title) {
        String rubricId = rubrics.findRubric(siteUrl, source).get("id").getAsString();
        APIResponse copy = page.request().get("/api/sites/" + sakai.siteIdFromUrl(siteUrl) + "/rubrics/" + rubricId
                + "/copyToSite");
        assertThat(copy).isOK();
        // The copy is titled after the source in the language of the user.
        rubrics.editRubric(siteUrl, JsonParser.parseString(copy.text()).getAsJsonObject().get("title").getAsString(),
                "/title", title);
    }
}
