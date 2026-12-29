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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.adjust;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.adjustAll;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.assertAdjusted;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.assertPoints;

import com.microsoft.playwright.Locator;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Adjust Grading - Grader" sheet: grading in the grader with a rubric
 * whose points can be adjusted for each student. The rubrics are made through the Rubrics API.
 *
 * <p>Students see only the final score of an adjusted criterion, without the original one struck through
 * (SAK-44472), and criterion scores keep all their decimals while only the total is rounded (SAK-48148). The
 * Cancel button of the grader shows only on small screens; moving to another student drops the unsaved changes
 * the same way, after a warning.
 */
class RubricsAssignmentsAdjustGraderTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");

    /** Five criteria of 0, 5, 10, 15 and 20 points: 100 points. */
    private static final double[][] GREEN = {
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
    };

    private AssignmentsUi assignments;
    private RubricAssociationUi form;
    private RubricsUi rubrics;
    private GradebookUi gradebook;
    private RubricsAssignmentsUi ui;
    private RubricGraderUi grader;
    private String siteUrl;
    private String id;
    private String green;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        form = new RubricAssociationUi(page, assignments);
        rubrics = new RubricsUi(page);
        gradebook = new GradebookUi(page, sakai);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics, gradebook, siteUrl);
        grader = new RubricGraderUi(page, assignments, siteUrl);
        id = sakai.randomId();
        green = "Green " + id;
        rubrics.createRubricWithCriteria(siteUrl, green, GREEN);
    }

    /** Section 1: adjusted points make the grade, with or without ratings, and students see only the final points. */
    @Test
    void adjustedPointsMakeTheGrade() {
        String adjust = "Adjust G " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbag-adj1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbag-adj2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rbag-adj3", "Student3")) {
            // 1.01 - 1.03
            form.createOfType(siteUrl, adjust, AssignmentsUi.INLINE_ONLY, "100", green, true);
            for (SakaiHelper.TestUser student : List.of(student1, student2, student3)) {
                ui.submit(student, adjust);
            }

            // 1.04 - 1.11
            sakai.login(INSTRUCTOR);
            grader.open(adjust, student1);
            Locator grading = grader.openRubric();
            RubricsUi.rateAll(grading, 4, 3, 3, 3, 3);
            assertThat(grader.score()).hasValue("80");
            adjustAll(grading, "19", "17", "16.5", "13", "0");
            assertThat(grader.score()).hasValue("65.5");
            assertThat(grading.locator(".points-display.strike")).hasCount(5);
            grader.closeRubric();
            assignments.graderSaveAndRelease();

            // 1.12 - 1.17
            grader.next(student2);
            grading = grader.openRubric();
            adjustAll(grading, "15", "20", "18", "12", "0");
            assertThat(grader.score()).hasValue("65");
            grader.closeRubric();
            assignments.graderSaveAndRelease();

            // 1.18 - 1.23
            grader.next(student3);
            grading = grader.openRubric();
            RubricsUi.rateAll(grading, 4, 3, 3);
            assertThat(grader.score()).hasValue("50");
            adjust(grading, 1, "17");
            adjust(grading, 2, "13");
            adjust(grading, 3, "20");
            adjust(grading, 4, "18");
            assertThat(grader.score()).hasValue("88");
            grader.closeRubric();
            assignments.graderSaveAndRelease();

            // 1.24 - 1.32: only the final points, none struck through.
            sakai.login(student1.username());
            ui.assertFinalPoints(adjust, new int[] {4, 3, 3, 3, 3}, "65.5", "19", "17", "16.5", "13", "0");
            sakai.login(student2.username());
            ui.assertFinalPoints(adjust, new int[0], "65", "15", "20", "18", "12", "0");
            sakai.login(student3.username());
            ui.assertFinalPoints(adjust, new int[] {4, 3, 3}, "88", "20", "17", "13", "20", "18");
        }
    }

    /** Section 2: comments, feedback comments and attachments reach the students with the adjusted grades. */
    @Test
    void commentsAndFeedbackReachTheStudents() {
        String feedback = "Feedback Adjust G " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbag-fb1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbag-fb2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rbag-fb3", "Student3");
                SakaiHelper.TestUser student4 = ui.student("rbag-fb4", "Student4")) {
            // 2.01 - 2.02
            form.createOfType(siteUrl, feedback, AssignmentsUi.ATTACHMENTS_ONLY, "100", green, true);
            for (SakaiHelper.TestUser student : List.of(student1, student2, student3, student4)) {
                ui.submitFile(student, feedback);
            }

            // 2.03 - 2.14
            sakai.login(INSTRUCTOR);
            grader.open(feedback, student1);
            Locator grading = grader.openRubric();
            RubricsUi.rateAll(grading, 3, 3, 2);
            assertThat(grader.score()).hasValue("40");
            adjust(grading, 0, "13");
            adjust(grading, 1, "18");
            adjust(grading, 3, "19");
            adjust(grading, 4, "8");
            assertThat(grader.score()).hasValue("68");
            rubrics.comment(grading, 0, "First student, Criterion 1.");
            ui.typeComment(grading, 3, () -> page.keyboard().type("First student, Criterion 4."), false);
            grader.closeRubric();
            grader.attachFeedback("feedback1.txt");
            assignments.graderFeedbackComment("<p>Feedback for the first student.</p>");
            assignments.graderSave();

            // 2.15 - 2.24
            grader.next(student2);
            grading = grader.openRubric();
            rubrics.comment(grading, 0, "A medium comment, first paragraph.\nAnd a second paragraph.");
            rubrics.comment(grading, 3, String.join("\n", "Paragraph one of a long comment.",
                    "Paragraph two of a long comment.", "Paragraph three of a long comment.",
                    "Paragraph four of a long comment.", "Paragraph five of a long comment."));
            RubricsUi.rateAll(grading, 3, 2, 2);
            adjust(grading, 0, "14");
            adjust(grading, 1, "9");
            adjust(grading, 3, "15");
            adjust(grading, 4, "18");
            assertThat(grader.score()).hasValue("66");
            grader.closeRubric();
            assignments.graderFeedbackComment("<p>Feedback for the second student.</p>");
            grader.attachFeedback("feedback2.txt");
            assignments.graderSave();

            // 2.25 - 2.34
            grader.next(student3);
            grader.attachFeedback("feedback3.txt");
            assignments.graderFeedbackComment("<p>Feedback for the third student.</p>");
            grading = grader.openRubric();
            ui.typeComment(grading, 0, () -> {
                page.keyboard().type("Plain, ");
                ui.formatted("ControlOrMeta+B", "bold");
                page.keyboard().type(", ");
                ui.formatted("ControlOrMeta+I", "italic");
            }, true);
            Locator toolbarComment = grading.locator("sakai-rubric-grading-comment").nth(3);
            ui.typeComment(grading, 3, () -> {
                toolbarComment.locator(".cke_button__underline").click();
                page.keyboard().type("Underlined from the toolbar");
                toolbarComment.locator(".cke_button__underline").click();
            }, true);
            RubricsUi.rateAll(grading, 2, 3, 3);
            adjust(grading, 0, "11");
            adjust(grading, 1, "16");
            adjust(grading, 3, "16");
            adjust(grading, 4, "18");
            assertThat(grader.score()).hasValue("76");
            RubricsUi.assertRated(grading, 2, 3, 3);
            grader.closeRubric();
            assignments.graderSave();

            // 2.35 - 2.46. Pasting formatted text from elsewhere (2.41) isn't checked: it needs the system clipboard.
            grader.next(student4);
            assignments.graderFeedbackComment("<p>Feedback for the fourth student.</p>");
            grader.attachFeedback("feedback4.txt");
            grading = grader.openRubric();
            RubricsUi.rateAll(grading, 3, 4, 2);
            adjust(grading, 0, "16");
            adjust(grading, 1, "19");
            adjust(grading, 3, "18");
            adjust(grading, 4, "17");
            assertThat(grader.score()).hasValue("80");
            rubrics.comment(grading, 0, "Fourth student, Criterion 1.");
            rubrics.comment(grading, 3, "Fourth student, Criterion 4.");
            grader.closeRubric();
            assignments.graderSave();
            assignments.graderReturnToList();
            assignments.releaseGrades();

            // 2.47 - 2.50
            sakai.login(student1.username());
            Locator graded = ui.feedbackOf(feedback, "first", "feedback1.txt", 3, 3, 2);
            RubricsAssignmentsUi.assertComments(graded, "First student, Criterion 1.", null, null,
                    "First student, Criterion 4.", null);
            assertPoints(graded, "68", "13", "18", "10", "19", "8");
            sakai.login(student2.username());
            graded = ui.feedbackOf(feedback, "second", "feedback2.txt", 3, 2, 2);
            RubricsAssignmentsUi.assertComments(graded, "And a second paragraph.", null, null,
                    "Paragraph five of a long comment.", null);
            assertPoints(graded, "66", "14", "9", "10", "15", "18");
            sakai.login(student3.username());
            graded = ui.feedbackOf(feedback, "third", "feedback3.txt", 2, 3, 3);
            RubricsAssignmentsUi.assertComments(graded, "bold", null, null, "Underlined from the toolbar", null);
            assertPoints(graded, "76", "11", "16", "15", "16", "18");
            sakai.login(student4.username());
            graded = ui.feedbackOf(feedback, "fourth", "feedback4.txt", 3, 4, 2);
            RubricsAssignmentsUi.assertComments(graded, "Fourth student, Criterion 1.", null, null,
                    "Fourth student, Criterion 4.", null);
            assertPoints(graded, "80", "16", "19", "10", "18", "17");
        }
    }

    /**
     * Section 3: the total is rounded to 2 decimals. The criterion points keep all their decimals (SAK-48148), so
     * the script's 3-decimal rounding of each criterion isn't checked.
     */
    @Test
    void adjustedDecimalsRoundOnlyTheTotal() {
        String decimal = "Decimal G " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbag-dec1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbag-dec2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rbag-dec3", "Student3");
                SakaiHelper.TestUser student4 = ui.student("rbag-dec4", "Student4")) {
            // 3.01 - 3.02
            form.createOfType(siteUrl, decimal, AssignmentsUi.NON_ELECTRONIC, "100", green, true);

            // 3.03 - 3.30
            String[][] points = {
                {"1.3333", "1.33399", "1.335", "1.33499", "1.33456"},
                {"1.33349", "2.9876", "3.1235", "4.123456789", "5.99919991"},
                {"1.5", "1.05", "1.005", "0", "2"},
                {"1.00099", "2.00099", "3.00099", "4.00099", "5.00099"},
            };
            String[] totals = {"6.67", "17.57", "5.56", "15"};
            List<SakaiHelper.TestUser> students = List.of(student1, student2, student3, student4);
            for (int s = 0; s < students.size(); s++) {
                grader.open(decimal, students.get(s));
                Locator grading = grader.openRubric();
                adjustAll(grading, points[s]);
                assertThat(grading.locator("#sakai-rubrics-total-points")).hasText(totals[s]);
                grader.closeRubric();
                assignments.graderSave();
                assignments.graderReturnToList();
                Locator preview = ui.openListPreview(students.get(s));
                assertPoints(preview, totals[s], points[s]);
                ui.closeListPreview();
            }
        }
    }

    /** Section 4: saving without releasing takes the grade back from the student until it's released again. */
    @Test
    void savingTakesBackTheReleasedGrade() {
        String edit = "Adjust Edit G " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbag-edit1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbag-edit2", "Student2")) {
            // 4.01 - 4.02
            form.createOfType(siteUrl, edit, AssignmentsUi.ATTACHMENTS_ONLY, "100", green, true);
            ui.submitFile(student1, edit);
            ui.submitFile(student2, edit);

            // 4.03 - 4.09
            sakai.login(INSTRUCTOR);
            grader.open(edit, student1);
            Locator grading = grader.openRubric();
            gradeEightyOne(grading);
            grader.closeRubric();
            assignments.graderSaveAndRelease();

            // 4.10 - 4.15
            grader.next(student2);
            grading = grader.openRubric();
            gradeEightyOne(grading);
            grader.closeRubric();
            assignments.graderSave();

            // 4.16 - 4.22
            grader.open(edit, student1);
            grading = grader.openRubric();
            adjust(grading, 0, "16.5");
            assertThat(grader.score()).hasValue("81.5");
            grader.closeRubric();
            assignments.graderSave();
            assignments.graderReturnToList();
            ui.assertReleased(student1, false);
            sakai.login(student1.username());
            assignments.open(siteUrl);
            assertThat(assignments.cell(edit, "grade")).not().containsText("81");
            ui.assertGradedRubric(student1, edit);

            // 4.23 - 4.28: choosing a rating drops the adjusted points of its criterion.
            sakai.login(INSTRUCTOR);
            grader.open(edit, student1);
            grading = grader.openRubric();
            RubricsUi.rate(grading, 2, 4);
            assertThat(grader.score()).hasValue("83.5");
            grader.closeRubric();
            assignments.graderSaveAndRelease();
            sakai.login(student1.username());
            Locator graded = ui.releasedOrBlank(edit, null, 3, 3, 4, 4, 2);
            assertPoints(graded, "83.5", "16.5", "17", "20", "20", "10");
        }
    }

    /**
     * Section 5: unsaved changes are dropped when moving to another student after the warning, and kept when the
     * warning is turned down; saved evaluations stay as they were saved.
     */
    @Test
    void unsavedChangesAreDropped() {
        String cancel = "Adjust Cancel G " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbag-can1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbag-can2", "Student2")) {
            // 5.01 - 5.10: the dropped changes leave the score blank.
            form.createOfType(siteUrl, cancel, AssignmentsUi.NON_ELECTRONIC, "100", green, true);
            sakai.login(INSTRUCTOR);
            grader.open(cancel, student1);
            Locator grading = grader.openRubric();
            RubricsUi.rateAll(grading, 4, 3, 1);
            adjust(grading, 0, "19");
            adjust(grading, 1, "12");
            adjust(grading, 3, "10");
            adjust(grading, 4, "18");
            assertThat(grader.score()).hasValue("64");
            grader.closeRubric();
            grader.nextDroppingChanges(student2);
            grader.open(cancel, student1);
            assertThat(grader.score()).hasValue("");
            grading = grader.openRubric();
            RubricsUi.assertRated(grading);
            assertAdjusted(grading, "", "", "", "", "");

            // 5.11 - 5.15
            gradeEightyFive(grading);
            grader.closeRubric();
            assignments.graderSave();

            // 5.16 - 5.24: turning the warning down keeps the changes, which are then released.
            grader.next(student2);
            grading = grader.openRubric();
            gradeEightyFive(grading);
            grader.closeRubric();
            page.onceDialog(dialog -> dialog.dismiss());
            page.locator("#grader-navigator button[aria-label='View the next submission']").click();
            assertThat(assignments.graderStudent()).containsText(student2.username());
            assertThat(grader.score()).hasValue("85");
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();

            // 5.25 - 5.26
            ui.assertGradedRubric(student1, cancel);
            sakai.login(student2.username());
            Locator graded = ui.releasedOrBlank(cancel, null, 4, 4, 4);
            assertPoints(graded, "85", "19", "18", "20", "10", "18");

            // 5.27 - 5.36: the saved evaluation stays as it was saved.
            sakai.login(INSTRUCTOR);
            grader.open(cancel, student1);
            grading = grader.openRubric();
            changeAndClose(grading);
            grader.nextDroppingChanges(student2);
            grader.open(cancel, student1);
            // The grader shows the saved grade as the server formats it.
            assertThat(grader.score()).hasValue("85.00");
            grading = grader.openRubric();
            RubricsUi.assertRated(grading, 4, 4, 4);
            assertAdjusted(grading, "19", "18", "", "10", "18");
            grader.closeRubric();

            // 5.37 - 5.45: so does the released one.
            grader.next(student2);
            grading = grader.openRubric();
            changeAndClose(grading);
            // Student 2 is the last one, so Return to List drops the changes.
            grader.returnToListDroppingChanges();
            grader.open(cancel, student2);
            // The grader shows the saved grade as the server formats it.
            assertThat(grader.score()).hasValue("85.00");
            grading = grader.openRubric();
            RubricsUi.assertRated(grading, 4, 4, 4);
            assertAdjusted(grading, "19", "18", "", "10", "18");
            sakai.login(student2.username());
            graded = ui.releasedOrBlank(cancel, null, 4, 4, 4);
            assertPoints(graded, "85", "19", "18", "20", "10", "18");
        }
    }

    /** Section 6: adjusted points can go below 0, and above the maximum as extra credit once confirmed. */
    @Test
    void bonusAndNegativePoints() {
        String highLow = "High Low G " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rbag-hl1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbag-hl2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rbag-hl3", "Student3")) {
            // 6.01 - 6.07
            form.createOfType(siteUrl, highLow, AssignmentsUi.NON_ELECTRONIC, "100", green, true);
            sakai.login(INSTRUCTOR);
            String[][] points = {
                {"-5", "22", "10", "10", "10"},
                {"-25", "5", "0", "0", "0"},
                {"21", "22", "23", "24", "25"},
            };
            String[] scores = {"47", "0", "115"};
            List<SakaiHelper.TestUser> students = List.of(student1, student2, student3);
            grader.open(highLow, student1);
            for (int s = 0; s < students.size(); s++) {
                if (s > 0) {
                    // 6.08, 6.13
                    grader.next(students.get(s));
                }
                Locator grading = grader.openRubric();
                adjustAll(grading, points[s]);
                assertThat(grader.score()).hasValue(scores[s]);
                grader.closeRubric();
                if (s < 2) {
                    assignments.graderSave();
                    continue;
                }
                // 6.17: above the maximum, the grader asks to confirm the grade.
                List<String> warnings = new ArrayList<>();
                page.onceDialog(dialog -> {
                    warnings.add(dialog.message());
                    dialog.accept();
                });
                assignments.graderSave();
                assertEquals(1, warnings.size());
                assertTrue(warnings.get(0).startsWith("The grade you entered is greater than the max of 100"),
                        warnings.get(0));
            }

            // 6.18 - 6.20
            assignments.graderReturnToList();
            assignments.releaseGrades();
            gradebook.open(siteUrl);
            String itemId = gradebook.itemId(highLow);
            for (int s = 0; s < students.size(); s++) {
                gradebook.filterStudents(students.get(s).username());
                Locator cell = gradebook.cell(itemId);
                assertThat(GradebookUi.value(cell)).hasText(scores[s]);
                if (s == 2) {
                    assertThat(cell).hasClass(Pattern.compile("\\bgb-extra-credit\\b"));
                    assertThat(cell.locator(".gb-flag-extra-credit")).hasCount(1);
                } else {
                    assertThat(cell).not().hasClass(Pattern.compile("\\bgb-extra-credit\\b"));
                }
            }
        }
    }

    /** Rates 15, 15, 15, 20 and 10 and adjusts the first three criteria to 16, 17 and 18: 81. */
    private void gradeEightyOne(Locator grading) {
        RubricsUi.rateAll(grading, 3, 3, 3, 4, 2);
        adjust(grading, 0, "16");
        adjust(grading, 1, "17");
        adjust(grading, 2, "18");
        assertThat(grader.score()).hasValue("81");
    }

    /** Rates 20, 20 and 20 and adjusts the points to 19, 18, 10 and 18 for the other criteria: 85. */
    private void gradeEightyFive(Locator grading) {
        RubricsUi.rateAll(grading, 4, 4, 4);
        adjust(grading, 0, "19");
        adjust(grading, 1, "18");
        adjust(grading, 3, "10");
        adjust(grading, 4, "18");
        assertThat(grader.score()).hasValue("85");
    }

    /** Changes two adjusted points and a rating, and closes the rubric without saving. */
    private void changeAndClose(Locator grading) {
        adjust(grading, 0, "17");
        adjust(grading, 2, "12");
        RubricsUi.rate(grading, 4, 3);
        grader.closeRubric();
    }
}
