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
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Adjust Grading - Classic" sheet: grading in the classic grading page
 * with a rubric whose points can be adjusted for each student. The grader is a preference of the user, so the
 * grading is done by an instructor made for each test. The rubrics are made through the Rubrics API.
 *
 * <p>Students see only the final score of an adjusted criterion, without the original one struck through
 * (SAK-44472), and criterion scores keep all their decimals while only the total is rounded (SAK-48148).
 */
class RubricsAssignmentsAdjustClassicTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");
    private static final String INLINE = "1";
    private static final String ATTACHMENTS = "2";
    private static final String NON_ELECTRONIC = "4";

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
    private ClassicGradingUi classic;
    private String siteUrl;
    private String id;
    private String green;
    private SakaiHelper.TestUser grader;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        form = new RubricAssociationUi(page, assignments);
        rubrics = new RubricsUi(page);
        gradebook = new GradebookUi(page, sakai);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics, gradebook, siteUrl);
        classic = new ClassicGradingUi(page, sakai, assignments, siteUrl);
        id = sakai.randomId();
        green = "Green " + id;
        rubrics.createRubricWithCriteria(siteUrl, green, GREEN);
        grader = assignments.newMember(siteUrl, "rba-grader", "Instructor");
    }

    @AfterEach
    void removeGrader() {
        if (grader != null) {
            grader.close();
        }
    }

    /** Section 1: adjusted points make the grade, with or without ratings, and students see only the final points. */
    @Test
    void adjustedPointsMakeTheGrade() {
        String adjust = "Adjust C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rba-adj1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rba-adj2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rba-adj3", "Student3")) {
            // 1.01 - 1.03
            create(adjust, INLINE);
            for (SakaiHelper.TestUser student : List.of(student1, student2, student3)) {
                ui.submit(student, adjust);
            }

            // 1.04 - 1.10
            signInAsGrader();
            Locator grading = classic.openGrading(adjust, student1);
            ClassicGradingUi.rateAll(grading, 4, 3, 3, 3, 3);
            assertThat(classic.grade()).hasValue("80");
            adjustAll(grading, "19", "17", "16.5", "13", "0");
            assertThat(classic.grade()).hasValue("65.5");
            assertThat(grading.locator(".points-display.strike")).hasCount(5);
            classic.saveAndRelease();

            // 1.11 - 1.15
            classic.next(student2);
            grading = classic.openRubricTab();
            adjustAll(grading, "15", "20", "18", "12", "0");
            assertThat(classic.grade()).hasValue("65");
            classic.saveAndRelease();

            // 1.16 - 1.20
            classic.next(student3);
            grading = classic.openRubricTab();
            ClassicGradingUi.rateAll(grading, 4, 3, 3);
            assertThat(classic.grade()).hasValue("50");
            adjust(grading, 1, "17");
            adjust(grading, 2, "13");
            adjust(grading, 3, "20");
            adjust(grading, 4, "18");
            assertThat(classic.grade()).hasValue("88");
            classic.saveAndRelease();

            // 1.21 - 1.29: only the final points, none struck through.
            sakai.login(student1.username());
            assertFinalPoints(adjust, new int[] {4, 3, 3, 3, 3}, "65.5", "19", "17", "16.5", "13", "0");
            sakai.login(student2.username());
            assertFinalPoints(adjust, new int[0], "65", "15", "20", "18", "12", "0");
            sakai.login(student3.username());
            assertFinalPoints(adjust, new int[] {4, 3, 3}, "88", "20", "17", "13", "20", "18");
        }
    }

    /** Section 2: comments, summary comments and attachments reach the students with the adjusted grades. */
    @Test
    void commentsAndFeedbackReachTheStudents() {
        String feedback = "Feedback Adjust C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rba-fb1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rba-fb2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rba-fb3", "Student3");
                SakaiHelper.TestUser student4 = ui.student("rba-fb4", "Student4")) {
            // 2.01 - 2.02
            create(feedback, ATTACHMENTS);
            for (SakaiHelper.TestUser student : List.of(student1, student2, student3, student4)) {
                submitFile(student, feedback);
            }

            // 2.03 - 2.13
            signInAsGrader();
            Locator grading = classic.openGrading(feedback, student1);
            ClassicGradingUi.rateAll(grading, 3, 3, 2);
            assertThat(classic.grade()).hasValue("40");
            adjustAll(grading, "13", "18", "10", "19", "8");
            assertThat(classic.grade()).hasValue("68");
            rubrics.comment(grading, 0, "First student, Criterion 1.");
            ui.typeComment(grading, 3, () -> page.keyboard().type("First student, Criterion 4."), false);
            classic.attach("feedback1.txt");
            classic.summaryComment("first");
            classic.next(student2);

            // 2.14 - 2.21
            grading = classic.openRubricTab();
            rubrics.comment(grading, 0, "A medium comment, first paragraph.\nAnd a second paragraph.");
            rubrics.comment(grading, 3, String.join("\n", "Paragraph one of a long comment.",
                    "Paragraph two of a long comment.", "Paragraph three of a long comment.",
                    "Paragraph four of a long comment.", "Paragraph five of a long comment."));
            ClassicGradingUi.rateAll(grading, 3, 2, 2);
            adjustAll(grading, "14", "9", "10", "15", "18");
            assertThat(classic.grade()).hasValue("66");
            classic.summaryComment("second");
            classic.attach("feedback2.txt");
            classic.next(student3);

            // 2.22 - 2.29
            classic.attach("feedback3.txt");
            classic.summaryComment("third");
            grading = classic.openRubricTab();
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
            ClassicGradingUi.rateAll(grading, 2, 3, 3);
            adjust(grading, 0, "11");
            adjust(grading, 1, "16");
            adjust(grading, 3, "16");
            adjust(grading, 4, "18");
            assertThat(classic.grade()).hasValue("76");
            classic.next(student4);

            // 2.30 - 2.38. Pasting formatted text from elsewhere (2.35) isn't checked: it needs the system clipboard.
            classic.summaryComment("fourth");
            classic.attach("feedback4.txt");
            grading = classic.openRubricTab();
            ClassicGradingUi.rateAll(grading, 3, 4, 2);
            adjust(grading, 0, "16");
            adjust(grading, 1, "19");
            adjust(grading, 3, "18");
            adjust(grading, 4, "17");
            assertThat(classic.grade()).hasValue("80");
            rubrics.comment(grading, 0, "Fourth student, Criterion 1.");
            rubrics.comment(grading, 3, "Fourth student, Criterion 4.");
            classic.returnToList();
            assignments.releaseGrades();

            // 2.39 - 2.42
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
        String decimal = "Decimal C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rba-dec1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rba-dec2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rba-dec3", "Student3");
                SakaiHelper.TestUser student4 = ui.student("rba-dec4", "Student4")) {
            // 3.01 - 3.02
            create(decimal, NON_ELECTRONIC);
            signInAsGrader();

            // 3.03 - 3.22
            String[][] points = {
                {"1.3333", "1.33399", "1.335", "1.33499", "1.33456"},
                {"1.33349", "2.9876", "3.1235", "4.123456789", "5.99919991"},
                {"1.5", "1.05", "1.005", "0", "2"},
                {"1.00099", "2.00099", "3.00099", "4.00099", "5.00099"},
            };
            String[] totals = {"6.67", "17.57", "5.56", "15"};
            List<SakaiHelper.TestUser> students = List.of(student1, student2, student3, student4);
            for (int s = 0; s < students.size(); s++) {
                Locator grading = classic.openGrading(decimal, students.get(s));
                adjustAll(grading, points[s]);
                assertThat(grading.locator("#sakai-rubrics-total-points")).hasText(totals[s]);
                classic.returnToList();
                Locator preview = openListPreview(students.get(s));
                assertPoints(preview, totals[s], points[s]);
                closeListPreview();
            }
        }
    }

    /**
     * Section 4: Return to List keeps the released grade and saves the changes. While SAK-53310 is open the
     * student may see the rubric without ratings, which is accepted.
     */
    @Test
    void returnToListKeepsTheReleasedGrade() {
        String edit = "Adjust Edit C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rba-edit1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rba-edit2", "Student2")) {
            // 4.01 - 4.02
            create(edit, ATTACHMENTS);
            submitFile(student1, edit);
            submitFile(student2, edit);

            // 4.03 - 4.08
            signInAsGrader();
            Locator grading = classic.openGrading(edit, student1);
            ClassicGradingUi.rateAll(grading, 3, 3, 3, 4, 2);
            adjust(grading, 0, "16");
            adjust(grading, 1, "17");
            adjust(grading, 2, "18");
            assertThat(classic.grade()).hasValue("81");
            classic.saveAndRelease();

            // 4.09 - 4.13
            classic.next(student2);
            grading = classic.openRubricTab();
            ClassicGradingUi.rateAll(grading, 3, 3, 3, 4, 2);
            adjust(grading, 0, "16");
            adjust(grading, 1, "17");
            adjust(grading, 2, "18");
            classic.save();
            classic.returnToList();

            // 4.14 - 4.18
            grading = classic.openGrading(edit, student1);
            adjust(grading, 0, "16.5");
            assertThat(classic.grade()).hasValue("81.5");
            classic.returnToList();
            assertReleased(student1);
            sakai.login(student1.username());
            Locator graded = ui.releasedOrBlank(edit, null, 3, 3, 3, 4, 2);
            if (graded != null) {
                assertPoints(graded, "81.5", "16.5", "17", "18", "20", "10");
            }
            assignments.open(siteUrl);
            assertThat(assignments.cell(edit, "grade")).containsText("81.5");

            // 4.19 - 4.23: choosing a rating drops the adjusted points of its criterion.
            signInAsGrader();
            grading = classic.openGrading(edit, student1);
            RubricsUi.rate(grading, 2, 4);
            assertThat(classic.grade()).hasValue("83.5");
            classic.returnToList();
            assertReleased(student1);
            sakai.login(student1.username());
            graded = ui.releasedOrBlank(edit, null, 3, 3, 4, 4, 2);
            if (graded != null) {
                assertPoints(graded, "83.5", "16.5", "17", "20", "20", "10");
            }
            assignments.open(siteUrl);
            assertThat(assignments.cell(edit, "grade")).containsText("83.5");
        }
    }

    /**
     * Sections 5 and 6: Cancel Changes drops the unsaved adjustments and keeps what was saved; taking the rubric
     * away and back keeps the grades and evaluations, and turning the adjustments off drops them.
     */
    @Test
    void cancelledChangesAndChangedSettingsKeepTheSavedGrades() {
        String cancel = "Adjust Cancel C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rba-can1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rba-can2", "Student2")) {
            // 5.01 - 5.06
            create(cancel, NON_ELECTRONIC);
            signInAsGrader();
            Locator grading = classic.openGrading(cancel, student1);
            adjustAll(grading, "10", "10", "10", "10", "10");
            assertThat(classic.grade()).hasValue("50");
            classic.cancelChanges();
            assertThat(classic.grade()).hasValue("");
            grading = classic.openRubricTab();
            RubricsUi.assertRated(grading);
            assertAdjusted(grading, "", "", "", "", "");

            // 5.07 - 5.10
            gradeNinety(grading);
            classic.saveAndRelease();

            // 5.11 - 5.16
            classic.next(student2);
            grading = classic.openRubricTab();
            gradeNinety(grading);
            classic.save();
            classic.returnToList();

            // 5.17 - 5.22
            grading = classic.openGrading(cancel, student1);
            changeAndCancel(grading);
            grading = classic.openRubricTab();
            RubricsUi.assertRated(grading, 3, 4, 4);
            assertAdjusted(grading, "16", "19", "", "18", "17");
            // The page shows the saved grade as the server formats it.
            assertThat(classic.grade()).hasValue("90.00");

            // 5.23 - 5.28: the saved, unreleased evaluation is kept too.
            classic.next(student2);
            grading = classic.openRubricTab();
            changeAndCancel(grading);
            grading = classic.openRubricTab();
            RubricsUi.assertRated(grading, 3, 4, 4);
            assertAdjusted(grading, "16", "19", "", "18", "17");
            // The page shows the saved grade as the server formats it.
            assertThat(classic.grade()).hasValue("90.00");

            // 5.29
            sakai.login(student1.username());
            Locator graded = ui.releasedOrBlank(cancel, null, 3, 4, 4);
            assertPoints(graded, "90", "16", "19", "20", "18", "17");

            // 6.01 - 6.03: without a rubric.
            signInAsGrader();
            Locator association = form.edit(siteUrl, cancel);
            association.locator("#dont-associate-radio").check();
            assignments.post();
            assertThat(assignments.assignmentRow(cancel).locator("sakai-rubric-student-button")).hasCount(0);
            assignments.assignmentAction(cancel, "Grade");
            for (SakaiHelper.TestUser student : List.of(student1, student2)) {
                Locator score = assignments.submissionRow(student.username()).locator("td[headers='grade']");
                assertThat(score).containsText("90");
                assertThat(score.locator("sakai-rubric-student-button")).hasCount(0);
            }

            // 6.04 - 6.06: the rubric back, with its evaluations.
            association = form.edit(siteUrl, cancel);
            association.locator("#do-associate-radio").check();
            RubricAssociationUi.choose(association, green);
            association.locator("input[name='rbcs-config-fineTunePoints']").check();
            assignments.post();
            assertThat(assignments.assignmentRow(cancel).locator("sakai-rubric-student-button")).hasCount(1);
            assignments.assignmentAction(cancel, "Grade");
            Locator preview = openListPreview(student1);
            RubricsUi.assertRated(preview, 3, 4, 4);
            assertPoints(preview, "90", "16", "19", "20", "18", "17");
            closeListPreview();

            // 6.07 - 6.11: without adjustments, after the warning.
            association = form.edit(siteUrl, cancel);
            List<String> warnings = new ArrayList<>();
            page.onceDialog(dialog -> {
                warnings.add(dialog.message());
                dialog.accept();
            });
            association.locator("input[name='rbcs-config-fineTunePoints']").uncheck();
            assertEquals(1, warnings.size());
            assignments.post();
            assignments.assignmentAction(cancel, "Grade");
            assertThat(assignments.submissionRow(student1.username()).locator("td[headers='grade']")).containsText("90");
            preview = openListPreview(student1);
            RubricsUi.assertRated(preview, 3, 4, 4);
            // The criteria show the points of their ratings, but the total keeps the adjusted points, like the grade.
            assertPoints(preview, "90", "15", "20", "20", "0", "0");
            closeListPreview();

            // 6.12 - 6.16
            grading = classic.openGrading(cancel, student1);
            assertThat(grading.locator(".fine-tune-points")).hasCount(0);
            // The rating replaces the 18 points of Criterion 4; the other adjusted points still count, though hidden.
            RubricsUi.rate(grading, 3, 2);
            assertThat(classic.grade()).hasValue("82");
            classic.saveAndRelease();
            sakai.login(student1.username());
            graded = ui.releasedOrBlank(cancel, null, 3, 4, 4, 2);
            assertPoints(graded, "82", "15", "20", "20", "10", "0");
            assignments.open(siteUrl);
            assertThat(assignments.cell(cancel, "grade")).containsText("82");
        }
    }

    /** Section 7: adjusted points can go below 0 and above the maximum, where the grade asks to be confirmed. */
    @Test
    void bonusAndNegativePoints() {
        String highLow = "High Low C " + id;
        try (SakaiHelper.TestUser student1 = ui.student("rba-hl1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rba-hl2", "Student2");
                SakaiHelper.TestUser student3 = ui.student("rba-hl3", "Student3")) {
            // 7.01 - 7.05
            create(highLow, NON_ELECTRONIC);
            signInAsGrader();
            Locator grading = classic.openGrading(highLow, student1);
            adjustAll(grading, "-5", "22", "10", "10", "10");
            assertThat(classic.grade()).hasValue("47");

            // 7.06 - 7.08
            classic.next(student2);
            grading = classic.openRubricTab();
            adjustAll(grading, "-25", "5", "0", "0", "0");
            assertThat(classic.grade()).hasValue("0");

            // 7.09 - 7.11: above the maximum, the first Return to List asks to confirm it.
            classic.next(student3);
            grading = classic.openRubricTab();
            adjustAll(grading, "21", "22", "23", "24", "25");
            assertThat(classic.grade()).hasValue("115");
            sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
            // The warning shows the quotes of its message doubled: ''115'' and ''100.00''.
            assertThat(page.locator("main#content")).containsText("is larger than the maximum grade allowed");
            assertThat(page.locator("main#content")).containsText("115");
            classic.returnToList();

            // 7.12 - 7.13
            assignments.releaseGrades();
            gradebook.open(siteUrl);
            String itemId = gradebook.itemId(highLow);
            String[] scores = {"47", "0", "115"};
            List<SakaiHelper.TestUser> students = List.of(student1, student2, student3);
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

    // ---- Setup ------------------------------------------------------------------------------

    /** Adds and posts an assignment of 100 points graded with Green, whose points can be adjusted. */
    private void create(String title, String submissionType) {
        assignments.open(siteUrl);
        Locator association = form.openForm();
        assignments.title(title);
        assignments.instructions("<p>Instructions for " + title + ".</p>");
        page.locator("#subType").selectOption(submissionType);
        assignments.maxPoints("100");
        association.locator("#do-associate-radio").check();
        RubricAssociationUi.choose(association, green);
        association.locator("input[name='rbcs-config-fineTunePoints']").check();
        assignments.post();
    }

    /** The student submits a file to the assignment. */
    private void submitFile(SakaiHelper.TestUser student, String title) {
        sakai.login(student.username());
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        assignments.attach(AssignmentsUi.textFile("answer.txt", "Answer of " + student.username()));
        assignments.proceedAndSubmit();
    }

    // ---- What the students see --------------------------------------------------------------

    /**
     * The signed-in student sees the ratings in the list and the Gradebook, and the final points of each criterion,
     * none struck through, with the assignment.
     */
    private void assertFinalPoints(String title, int[] ratings, String total, String... points) {
        assignments.open(siteUrl);
        rubrics.assertPreview(assignments.assignmentRow(title), ratings);
        rubrics.assertPreview(ui.studentSummaryRow(title), ratings);
        assignments.open(siteUrl);
        assignments.openAssignment(title);
        Locator graded = page.locator("main#content sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        RubricsUi.assertRated(graded, ratings);
        assertPoints(graded, total, points);
        assertThat(graded.locator(".strike")).hasCount(0);
    }

    /** Checks the points shown for each criterion of a graded rubric, and its total. */
    private static void assertPoints(Locator graded, String total, String... points) {
        assertThat(graded.locator(".criterion-actions .points-display")).hasText(points);
        assertThat(graded.locator(".total-points strong")).hasText(total);
    }

    // ---- Grader -----------------------------------------------------------------------------

    /** Signs in as the instructor of the test, who grades in the classic page. */
    private void signInAsGrader() {
        sakai.login(grader.username());
        sakai.setAssignmentGrader(false);
    }

    private static void adjust(Locator grading, int criterion, String points) {
        RubricsAssignmentsUi.adjust(grading, criterion, points);
    }

    /** Adjusts the points of every criterion, in order. */
    private static void adjustAll(Locator grading, String... points) {
        for (int c = 0; c < points.length; c++) {
            adjust(grading, c, points[c]);
        }
    }

    /** Checks the adjusted points of each criterion, empty for those not adjusted. */
    private static void assertAdjusted(Locator grading, String... points) {
        Locator fields = grading.locator(".fine-tune-points");
        for (int c = 0; c < points.length; c++) {
            assertThat(fields.nth(c)).hasValue(points[c]);
        }
    }

    /** Rates 15, 20 and 20 and adjusts the points to 16, 19, 18 and 17 for the other criteria: 90. */
    private void gradeNinety(Locator grading) {
        ClassicGradingUi.rateAll(grading, 3, 4, 4);
        adjust(grading, 0, "16");
        adjust(grading, 1, "19");
        adjust(grading, 3, "18");
        adjust(grading, 4, "17");
        assertThat(classic.grade()).hasValue("90");
    }

    /** Changes two adjusted points and a rating, and drops the changes with Cancel Changes. */
    private void changeAndCancel(Locator grading) {
        adjust(grading, 0, "17");
        adjust(grading, 2, "12");
        RubricsUi.rate(grading, 4, 3);
        classic.cancelChanges();
    }

    /** The released checkmark of a student in the submission list. */
    private void assertReleased(SakaiHelper.TestUser student) {
        assertThat(assignments.submissionRow(student.username()).locator("td[headers='gradereleased'] .si-check"))
                .hasCount(1);
    }

    /** Opens the rubric preview of a student in the submission list and returns the graded rubric. */
    private Locator openListPreview(SakaiHelper.TestUser student) {
        assignments.submissionRow(student.username()).locator("td[headers='grade'] sakai-rubric-student-button a")
                .first().click();
        Locator graded = page.locator("#rubric-preview sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        return graded;
    }

    private void closeListPreview() {
        page.locator("#rubric-preview .btn-close").click();
        assertThat(page.locator("#rubric-preview")).isHidden();
    }
}
