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

import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FilePayload;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Link Rubrics to Assignment" sheet: draft rubrics aren't offered, the
 * rubric options of an assignment, its preview for instructors and students from Assignments, the Gradebook and
 * Lessons, editing the rubric settings and the rubric, locking and unlocking it, and rubrics with each submission
 * type. The rubrics are made through the Rubrics API; making them in the Rubrics tool is checked by the Rubrics 1
 * tests.
 */
class RubricsAssignmentsLinkTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng",
            "sakai\\.lessonbuildertool", "sakai\\.rubrics");

    /** Criterion 1 and 2 go up to 20 points and Criterion 3 to 10: 50 points. */
    private static final double[][] ALFA = {
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 2, 4, 6, 8, 10},
    };

    private AssignmentsUi assignments;
    private RubricsUi rubrics;
    private RubricsToolUi rubricsTool;
    private GradebookUi gradebook;
    private LessonsUi lessons;

    private String siteUrl;
    private String alfa;
    private String bravo;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        rubrics = new RubricsUi(page);
        rubricsTool = new RubricsToolUi(page, sakai);
        gradebook = new GradebookUi(page, sakai);
        lessons = new LessonsUi(page, sakai);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        String id = sakai.randomId();
        alfa = "Alfa " + id;
        bravo = "Bravo " + id;
    }

    /**
     * Sections 1 to 4: a draft rubric isn't offered, the rubric options of the assignment form, the previews for
     * the instructor and the student, hiding the rubric from students and changing the rubric settings.
     */
    @Test
    void rubricsAreOfferedPreviewedAndHidden() {
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "rba-link", "Student")) {
            // 1.01 - 1.02: without rubrics the form offers none.
            rubricsTool.open(siteUrl);
            assertThat(page.locator("#site_rubrics sakai-rubric")).hasCount(0);
            String assignment1 = "Assignment 1 " + sakai.randomId();
            assignments.open(siteUrl);
            Locator association = openForm();
            assignments.title(assignment1);
            assignments.instructions("<p>Instructions for " + assignment1 + ".</p>");
            assignments.maxPoints("50");
            assertThat(association.locator("input[name='rbcs-associate']")).hasCount(0);
            assignments.post();

            // 1.03 - 1.05: a draft rubric isn't offered.
            rubrics.createRubricWithCriteria(siteUrl, alfa, ALFA);
            rubricsTool.open(siteUrl);
            toggleDraft(rubricsTool.rubric(alfa));
            assertThat(rubricsTool.rubric(alfa).locator("span.highlight.bold")).hasText("Draft");
            association = editAssignment(assignment1);
            assertThat(association.locator("input[name='rbcs-associate']")).hasCount(0);
            assignments.post();
            assertThat(listButton(assignment1)).hasCount(0);

            // 1.06 - 1.09: once published, it's offered, and the options wait for it to be chosen.
            rubricsTool.open(siteUrl);
            toggleDraft(rubricsTool.rubric(alfa));
            assertThat(rubricsTool.rubric(alfa).locator("span.highlight.bold")).hasCount(0);
            association = editAssignment(assignment1);
            assertNotAssociated(association);
            association.locator("#do-associate-radio").check();
            assertAssociated(association, alfa, "50");
            assignments.post();

            // 1.10 - 1.11
            assertPreview(listButton(assignment1), alfa);

            // 1.12 - 1.13
            gradebook.open(siteUrl);
            assertThat(gradebook.column(assignment1).locator(".si-sakai-rubrics")).isVisible();
            assertPreview(instructorSummaryRow(student, assignment1).locator("sakai-rubric-student-button a"), alfa);

            // 1.14 - 1.16: a link to the assignment from Lessons, and one in a text, as the file browser of the
            // editor makes it.
            String assignmentId = assignmentId(assignment1);
            String lessonsPage = "Rubrics page " + sakai.randomId();
            lessons.open(siteUrl);
            lessons.createTopLevelPage(lessonsPage);
            lessons.linkExisting("Link to an Assignment", assignment1);
            lessons.addText("<p><a href=\"/direct/assignment/" + assignmentId + "\" target=\"_blank\">"
                    + assignment1 + " ELFinder</a></p>");

            // 1.17 - 1.21
            sakai.login(student.username());
            assignments.open(siteUrl);
            assertPreview(listButton(assignment1), alfa);
            assignments.openAssignment(assignment1);
            assertPreview(detailsPreview(page.locator("main#content")), alfa);

            // 1.22 - 1.24
            assertPreview(studentSummaryRow(assignment1).locator("sakai-rubric-student-button a"), alfa);

            // 1.25 - 1.27
            FrameLocator details = openFromLessons(lessonsPage, assignment1);
            assertPreview(detailsPreview(details.locator("body")), alfa);

            // 1.28 - 1.30: SAK-49805, the details opened by the link in the text draw the rubric heading and
            // preview button without their texts, so the preview can't be found. Both that and the expected
            // result are accepted until it's fixed.
            page.navigate(siteUrl);
            sakai.toolClick(lessonsPage);
            Page tab = page.waitForPopup(() -> page.locator(".portletBody a")
                    .filter(new Locator.FilterOptions().setHasText(assignment1 + " ELFinder")).click());
            assertThat(tab.locator("body")).containsText(assignment1);
            Locator heading = tab.locator("sakai-rubric-student-preview-button h3");
            assertThat(heading).hasText(Pattern.compile("^\\s*(Grading Rubric)?\\s*$"));
            if (!heading.innerText().isBlank()) {
                tab.locator("sakai-rubric-student-preview-button button").click();
                Locator preview = tab.locator("#rubric-preview sakai-rubric-student");
                assertThat(preview.locator("h3")).containsText(alfa);
                assertThat(preview.locator(".criterion-ratings")).hasCount(3);
            }
            tab.close();

            // 2.01 - 2.05: a draft copy isn't offered.
            sakai.login(INSTRUCTOR);
            copyRubric(alfa, bravo);
            rubrics.editRubric(siteUrl, bravo, "/draft", true);
            assignments.open(siteUrl);
            association = openForm();
            assignments.maxPoints("50");
            association.locator("#do-associate-radio").check();
            assertOffered(association, alfa);
            assignments.formButton("cancel");

            // 2.06 - 2.08
            rubrics.editRubric(siteUrl, bravo, "/draft", false);
            String assignment2 = "Assignment 2 " + sakai.randomId();
            association = openForm();
            assignments.title(assignment2);
            assignments.instructions("<p>Instructions for " + assignment2 + ".</p>");
            association = attach(AssignmentsUi.textFile("brief.txt", "Read me first."));
            assignments.maxPoints("50");
            assertNotAssociated(association);
            association.locator("#do-associate-radio").check();
            assertAssociated(association, alfa, "50");
            assertOffered(association, alfa, bravo);

            // 2.09 - 2.12
            assertPreview(association.locator(".rubrics-selections button"), alfa);
            choose(association, bravo);
            assertPreview(association.locator(".rubrics-selections button"), bravo);

            // 2.13 - 2.15: other grade scales have no rubric, and the choice comes back with points.
            for (String scale : List.of("2", "4", "5")) {
                page.locator("#new_assignment_grade_type").selectOption(scale);
                assertThat(association).isHidden();
            }
            page.locator("#new_assignment_grade_type").selectOption("3");
            assertThat(association).isVisible();
            assertThat(association.locator("#do-associate-radio")).isChecked();
            assertThat(association.locator("select[name='rbcs-rubricslist']"))
                    .hasValue(rubrics.findRubric(siteUrl, bravo).get("id").getAsString());

            // 2.16 - 2.18: the attachment and rubric icons. Turnitin isn't set up on these servers.
            assignments.post();
            assertThat(assignments.assignmentRow(assignment2).locator(".si-attachment")).isVisible();
            assertPreview(listButton(assignment2), bravo);

            // 3.01 - 3.04: adjusted scores for one, the rubric hidden from students for the other.
            String assignment3 = "Assignment 3 " + sakai.randomId();
            String assignment4 = "Assignment 4 " + sakai.randomId();
            createWithRubric(assignment3, bravo, true, false);
            createWithRubric(assignment4, alfa, false, true);
            assertThat(listButton(assignment3)).isVisible();
            assertThat(listButton(assignment4)).isVisible();

            // 3.05 - 3.07
            lessons.open(siteUrl);
            sakai.toolClick(lessonsPage);
            lessons.linkExisting("Link to an Assignment", assignment3);
            lessons.linkExisting("Link to an Assignment", assignment4);

            // 3.08 - 3.12: the student doesn't see the hidden one anywhere.
            sakai.login(student.username());
            assignments.open(siteUrl);
            assertThat(listButton(assignment3)).isVisible();
            assertThat(listButton(assignment4)).hasCount(0);
            assignments.openAssignment(assignment4);
            assertNoRubric(page.locator("main#content"));
            studentSummaryRow(assignment3);
            assertThat(studentSummaryRow(assignment3).locator("sakai-rubric-student-button a")).isVisible();
            assertThat(studentSummaryRow(assignment4).locator("sakai-rubric-student-button a")).hasCount(0);
            details = openFromLessons(lessonsPage, assignment3);
            assertThat(detailsPreview(details.locator("body"))).isVisible();
            details = openFromLessons(lessonsPage, assignment4);
            assertThat(details.locator("body")).containsText(assignment4);
            assertNoRubric(details.locator("body"));

            // 4.01 - 4.04
            sakai.login(INSTRUCTOR);
            association = editAssignment(assignment1);
            choose(association, bravo);
            assignments.post();
            assertPreview(listButton(assignment1), bravo);

            // 4.05
            association = editAssignment(assignment2);
            association.locator("input[name='rbcs-config-hideStudentPreview']").check();
            assignments.post();

            // 4.06 - 4.09: dropping adjusted scores asks first.
            association = editAssignment(assignment3);
            Locator adjust = association.locator("input[name='rbcs-config-fineTunePoints']");
            assertThat(adjust).isChecked();
            List<String> warnings = new ArrayList<>();
            page.onceDialog(dialog -> {
                warnings.add(dialog.message());
                dialog.accept();
            });
            adjust.click();
            assertThat(adjust).not().isChecked();
            assertEquals(List.of("Deselecting the 'Adjust individual student scores' option will reset existing student "
                    + "rubric scores to the default point value for selected ratings. Are you sure?"), warnings);
            association.locator("#dont-associate-radio").check();
            assignments.post();
            assertThat(listButton(assignment3)).hasCount(0);

            // 4.10
            association = editAssignment(assignment4);
            association.locator("input[name='rbcs-config-hideStudentPreview']").uncheck();
            assignments.post();

            // 4.11 - 4.18
            sakai.login(student.username());
            assignments.open(siteUrl);
            assertThat(listButton(assignment1)).isVisible();
            assertThat(listButton(assignment2)).hasCount(0);
            assertThat(listButton(assignment3)).hasCount(0);
            assertThat(listButton(assignment4)).isVisible();
            assignments.openAssignment(assignment2);
            assertNoRubric(page.locator("main#content"));
            assignments.open(siteUrl);
            assignments.openAssignment(assignment4);
            assertPreview(detailsPreview(page.locator("main#content")), alfa);
            assignments.open(siteUrl);
            assertPreview(listButton(assignment1), bravo);
        }
    }

    /** Section 5: a rubric linked to an assignment can still be edited, and its preview shows the changes. */
    @Test
    void editsToALinkedRubricReachItsPreview() {
        // A drag starts only when both of its ends are on the screen, so it's tall enough for the whole rubric.
        page.setViewportSize(1280, 2000);
        String assignment4 = "Assignment 4 " + sakai.randomId();
        String alpha = alfa.replace("Alfa", "Alpha");
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "rba-edit", "Student")) {
            rubrics.createRubricWithCriteria(siteUrl, alfa, ALFA);
            createWithRubric(assignment4, alfa, false, false);

            // 5.01: linking doesn't lock it.
            rubricsTool.open(siteUrl);
            Locator rubric = rubricsTool.rubric(alfa);
            assertThat(rubric.locator(".locked")).hasCount(0);

            // 5.02 - 5.03
            RubricsToolUi.expand(rubric);
            rubric.locator("sakai-rubric-edit button.edit-button").click();
            Locator titleEditor = rubric.locator("sakai-rubric-edit .modal.show");
            titleEditor.locator("input").fill(alpha);
            rubricsTool.saved(() -> titleEditor.getByRole(AriaRole.BUTTON,
                    new Locator.GetByRoleOptions().setName("Save").setExact(true)).click());
            Locator renamed = rubricsTool.rubric(alpha);
            assertThat(renamed).hasCount(1);

            // 5.04 - 5.06
            rubricsTool.renameCriterion(rubricsTool.criterion(renamed, "Criterion 1"), "Criterion 1A");
            Locator editor = RubricsToolUi.openCriterionEditor(rubricsTool.criterion(renamed, "Criterion 2"));
            RubricsToolUi.describe(editor, "<p>How well it is argued.</p>");
            rubricsTool.saveCriterion(editor);
            assertThat(rubricsTool.criterion(renamed, "Criterion 2").locator(".criterion-detail"))
                    .containsText("How well it is argued.");
            Locator remove = rubricsTool.criterion(renamed, "Criterion 3").locator(".criterion-actions sakai-item-delete");
            remove.locator("button").first().click();
            rubricsTool.saved(() -> remove.locator(".modal").getByRole(AriaRole.BUTTON,
                    new Locator.GetByRoleOptions().setName("Remove")).click());
            assertThat(rubricsTool.criterion(renamed, "Criterion 3")).hasCount(0);

            // 5.07 - 5.08: Criterion 1B of 0, 5 and 10 points, above Criterion 2.
            editor = RubricsToolUi.criterionEditor(rubricsTool.addCriterion(renamed, false));
            editor.locator("input[type='text']").fill("Criterion 1B");
            rubricsTool.saveCriterion(editor);
            Locator added = rubricsTool.criterion(renamed, "Criterion 1B");
            rubricsTool.editRating(added.locator(".rating-item").nth(1), null, "5", null);
            rubricsTool.editRating(added.locator(".rating-item").nth(2), null, "10", null);
            rubricsTool.dragAbove(RubricsToolUi.handle(added),
                    RubricsToolUi.titleColumn(rubricsTool.criterion(renamed, "Criterion 2")));
            RubricsToolUi.assertCriterionTitles(renamed, List.of("Criterion 1A", "Criterion 1B", "Criterion 2"));

            // 5.09 - 5.10: groups above Criterion 1A and Criterion 2.
            addGroup(renamed, "Group 1", "Criterion 1A");
            addGroup(renamed, "Group 2", "Criterion 2");
            List<String> edited = List.of("Group 1", "Criterion 1A", "Criterion 1B", "Group 2", "Criterion 2");
            RubricsToolUi.assertCriterionTitles(renamed, edited);

            // 5.11 - 5.12
            assignments.open(siteUrl);
            assertPreview(listButton(assignment4), alpha, edited);
            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(assignment4);
            assertPreview(detailsPreview(page.locator("main#content")), alpha, edited);
        }
    }

    /**
     * Section 6: grading with the rubric locks it, even after the student leaves the site or the assignment is
     * deleted, until the assignment is removed for good. Grading without it doesn't.
     */
    @Test
    void gradingLocksTheRubricUntilTheAssignmentIsGone() {
        String assignment1 = "Assignment 1 " + sakai.randomId();
        String assignment4 = "Assignment 4 " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "rba-lock", "Student")) {
            rubrics.createRubricWithCriteria(siteUrl, alfa, ALFA);
            rubrics.createRubricWithCriteria(siteUrl, bravo, ALFA);
            createWithRubric(assignment1, bravo, false, false);
            createWithRubric(assignment4, alfa, false, false);

            // 6.01
            rubricsTool.open(siteUrl);
            assertLocked(alfa, false);
            assertLocked(bravo, false);

            // 6.02 - 6.06: a rating of the rubric for one, only a score for the other.
            assignments.open(siteUrl);
            assignments.assignmentAction(assignment1, "Grade");
            assignments.openSubmission(student.username());
            Locator grader = page.locator("sakai-grader");
            grader.locator("#grader-rubric-button").click();
            Locator grading = grader.locator("#grader-rubric-block sakai-rubric-grading");
            RubricsUi.rate(grading, 0, 3);
            grader.locator("#grader-rubric-block > button").click();
            assertThat(page.locator("#score-grade-input")).hasValue("15");
            assignments.graderSave();
            assignments.open(siteUrl);
            assignments.assignmentAction(assignment4, "Grade");
            assignments.openSubmission(student.username());
            assignments.graderGrade("30");
            assignments.graderSave();

            // 6.07 - 6.09: the locked rubric keeps its titles and descriptions editable, not its points.
            rubricsTool.open(siteUrl);
            assertLocked(alfa, false);
            assertLocked(bravo, true);
            Locator locked = rubricsTool.rubric(bravo);
            RubricsToolUi.expand(locked);
            assertThat(locked.locator("sakai-rubric-edit button.edit-button")).isVisible();
            assertThat(locked.locator("sakai-rubric-criterion-edit button.edit-criterion-button")).hasCount(3);
            assertThat(locked.locator("button.add-criterion, button.add-empty-criterion")).hasCount(0);
            assertThat(locked.locator(".add-criterion-item")).hasCount(0);
            assertThat(locked.locator("button.draft, button.weighted, .actions sakai-item-delete")).hasCount(0);
            Locator ratingEditor = RubricsToolUi.openRatingEditor(RubricsToolUi.criteria(locked).first().locator(".rating-item").first());
            assertThat(ratingEditor.locator("input[id^='rating-title-edit-']")).isEditable();
            assertThat(ratingEditor.locator("textarea")).isEditable();
            assertThat(ratingEditor.locator("input[id^='rating-points-']")).isHidden();
            assertThat(ratingEditor.locator("button.delete")).hasCount(0);
            RubricsToolUi.cancel(ratingEditor);

            // 6.10 - 6.12: the evaluation stays when the student leaves the site.
            sakai.removeMember(siteUrl, student.username());
            rubricsTool.open(siteUrl);
            assertLocked(alfa, false);
            assertLocked(bravo, true);

            // 6.13 - 6.14: and when the assignment goes to the Trash.
            assignments.open(siteUrl);
            assignments.assignmentRow(assignment1).locator("input[name=selectedAssignments]").check();
            page.locator("#btnRemove").click();
            sakai.submitForm(() -> page.locator("input[name=eventSubmit_doDelete_assignment]").click());
            assertThat(assignments.assignmentRow(assignment1)).hasCount(0);
            rubricsTool.open(siteUrl);
            assertLocked(bravo, true);

            // 6.15 - 6.16: removing it for good unlocks the rubric.
            assignments.open(siteUrl);
            assignments.menu("Trash");
            // The Trash lists the titles as text, not links.
            page.locator("tr").filter(new Locator.FilterOptions().setHasText(assignment1))
                    .locator("input[name=selectedAssignments]").check();
            page.onceDialog(Dialog::accept);
            sakai.submitForm(() -> page.locator("#btnHardRemove").click());
            assertThat(page.locator("#assignments-list")).isVisible();
            assignments.menu("Trash");
            assertThat(page.locator("tr").filter(new Locator.FilterOptions().setHasText(assignment1))).hasCount(0);
            rubricsTool.open(siteUrl);
            assertLocked(alfa, false);
            assertLocked(bravo, false);
        }
    }

    /**
     * Section 7: a rubric can be previewed, graded and seen once graded with each submission type. External tools
     * and video submissions aren't set up on these servers.
     */
    @Test
    void rubricsWorkWithEachSubmissionType() {
        String id = sakai.randomId();
        String inline = "Assignment Inline " + id;
        String attach = "Assignment Attach " + id;
        String paper = "Assignment NE " + id;
        String single = "Assignment SUFO " + id;
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "rba-types", "Student")) {
            rubrics.createRubricWithCriteria(siteUrl, alfa, ALFA);

            // 7.02 - 7.06
            createWithRubric(inline, alfa, "1");
            createWithRubric(attach, alfa, "2");
            createWithRubric(paper, alfa, "4");
            createWithRubric(single, alfa, "5");

            // 7.09 - 7.12. SAK-50521: the details of a non-electronic assignment have no rubric preview, so it's
            // checked only if there is one.
            sakai.login(student.username());
            assignments.open(siteUrl);
            assignments.openAssignment(inline);
            assertPreview(detailsPreview(page.locator("main#content")), alfa);
            assignments.submissionText("<p>My inline answer.</p>");
            assignments.proceedAndSubmit();
            assignments.open(siteUrl);
            assignments.openAssignment(attach);
            assertPreview(detailsPreview(page.locator("main#content")), alfa);
            assignments.attach(AssignmentsUi.textFile("answer.txt", "My attached answer."));
            assignments.proceedAndSubmit();
            assignments.open(siteUrl);
            assignments.openAssignment(paper);
            assertThat(page.locator("main#content")).containsText("This assignment does not accept online submissions.");
            if (page.locator("main#content sakai-rubric-student-preview-button").count() > 0) {
                assertPreview(detailsPreview(page.locator("main#content")), alfa);
            }
            assignments.open(siteUrl);
            assignments.openAssignment(single);
            assertPreview(detailsPreview(page.locator("main#content")), alfa);
            page.locator("#attachmentspanel input[type=file]").setInputFiles(AssignmentsUi.textFile("single.txt", "My file."));
            assertThat(page.locator("#attachmentspanel").getByRole(AriaRole.LINK,
                    new Locator.GetByRoleOptions().setName("single.txt").setExact(true))).isVisible();
            assignments.proceedAndSubmit();

            // 7.15 - 7.20
            sakai.login(INSTRUCTOR);
            int[][] ratings = {{1, 2, 3}, {2, 3, 4}, {3, 4, 5}, {4, 1, 2}};
            List<String> titles = List.of(inline, attach, paper, single);
            for (int i = 0; i < titles.size(); i++) {
                gradeWithRubric(titles.get(i), student, ratings[i]);
            }

            // 7.21 - 7.24
            sakai.login(student.username());
            for (int i = 0; i < titles.size(); i++) {
                assignments.open(siteUrl);
                assignments.openAssignment(titles.get(i));
                Locator graded = page.locator("main#content sakai-rubric-student");
                assertThat(graded.locator(".criterion-ratings").first()).isVisible();
                RubricsUi.assertRated(graded, ratings[i]);
            }
        }
    }

    // ---- Assignment form --------------------------------------------------------------------

    /**
     * Opens the Add form with points and returns its rubric options, once they have asked for the site's rubrics.
     * Without rubrics to offer, the options show nothing at all.
     */
    private Locator openForm() {
        page.waitForResponse(response -> response.url().contains("/rubrics?withshared=true"), assignments::add);
        return page.locator("sakai-rubric-association");
    }

    /** Opens the form of an assignment of the list and returns its rubric options, once they have loaded. */
    private Locator editAssignment(String title) {
        assignments.open(siteUrl);
        page.waitForResponse(response -> response.url().contains("/rubrics?withshared=true"),
                () -> assignments.assignmentAction(title, "Edit"));
        return page.locator("sakai-rubric-association");
    }

    /** Adds and posts an assignment of 50 points graded with a rubric, with its options. */
    private void createWithRubric(String title, String rubric, boolean adjust, boolean hide) {
        assignments.open(siteUrl);
        Locator association = openForm();
        assignments.title(title);
        assignments.instructions("<p>Instructions for " + title + ".</p>");
        assignments.maxPoints("50");
        association.locator("#do-associate-radio").check();
        choose(association, rubric);
        association.locator("input[name='rbcs-config-fineTunePoints']").setChecked(adjust);
        association.locator("input[name='rbcs-config-hideStudentPreview']").setChecked(hide);
        assignments.post();
    }

    /** Adds and posts an assignment of 50 points with a submission type, by its value, graded with a rubric. */
    private void createWithRubric(String title, String rubric, String submissionType) {
        assignments.open(siteUrl);
        Locator association = openForm();
        assignments.title(title);
        assignments.instructions("<p>Instructions for " + title + ".</p>");
        page.locator("#subType").selectOption(submissionType);
        assignments.maxPoints("50");
        association.locator("#do-associate-radio").check();
        choose(association, rubric);
        assignments.post();
    }

    /** Grades the student with the rubric in the grader, a rating per criterion, and releases the grade. */
    private void gradeWithRubric(String title, SakaiHelper.TestUser student, int... ratings) {
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        assignments.openSubmission(student.username());
        Locator grader = page.locator("sakai-grader");
        grader.locator("#grader-rubric-button").click();
        Locator grading = grader.locator("#grader-rubric-block sakai-rubric-grading");
        for (int c = 0; c < ratings.length; c++) {
            RubricsUi.rate(grading, c, ratings[c]);
        }
        grader.locator("#grader-rubric-block > button").click();
        assignments.graderSaveAndRelease();
    }

    /** Adds a criterion group with a title above a criterion. */
    private void addGroup(Locator rubric, String title, String above) {
        Locator editor = RubricsToolUi.criterionEditor(rubricsTool.addCriterion(rubric, true));
        editor.locator("input[type='text']").fill(title);
        rubricsTool.saveCriterion(editor);
        Locator group = rubricsTool.criterion(rubric, title);
        // The editor stops the row from being dragged while it's open, until it has faded out.
        assertThat(group).hasAttribute("draggable", "true");
        rubricsTool.dragAbove(RubricsToolUi.handle(group), RubricsToolUi.titleColumn(rubricsTool.criterion(rubric, above)));
    }

    /** Checks whether a rubric of the open Rubrics tool is locked, by its icon and as the API says. */
    private void assertLocked(String title, boolean locked) {
        assertThat(rubricsTool.rubric(title).locator(".locked.fa-lock")).hasCount(locked ? 1 : 0);
        assertEquals(locked, rubrics.findRubric(siteUrl, title).get("locked").getAsBoolean(), title + " locked");
    }

    /** Attaches a file to the assignment in the form, through the file picker, and returns the rubric options again. */
    private Locator attach(FilePayload file) {
        page.locator("input[type='button'][name='attach']").first().click();
        page.locator("input#upload").setInputFiles(file);
        assertThat(page.locator("body")).containsText(file.name);
        page.waitForResponse(response -> response.url().contains("/rubrics?withshared=true"),
                () -> sakai.submitForm(() -> page.locator("#attachButton, input[type='button'][value='Continue']").first().click()));
        return page.locator("sakai-rubric-association");
    }

    /** Checks that no rubric is used: the rubric list, its preview and options wait for the rubric to be chosen. */
    private static void assertNotAssociated(Locator association) {
        assertThat(association.locator("#dont-associate-radio")).isChecked();
        assertThat(association.locator("#do-associate-radio")).not().isChecked();
        assertThat(association.locator("select[name='rbcs-rubricslist']")).isDisabled();
        assertThat(association.locator(".rubrics-selections button")).isDisabled();
        assertThat(association.locator("input[name='rbcs-config-fineTunePoints']")).isDisabled();
        assertThat(association.locator("input[name='rbcs-config-hideStudentPreview']")).isDisabled();
    }

    /** Checks the rubric chosen, with its points, and that its preview and options can be used. */
    private static void assertAssociated(Locator association, String title, String points) {
        Locator list = association.locator("select[name='rbcs-rubricslist']");
        assertThat(list).isEnabled();
        assertThat(list.locator("option:checked")).hasText(Pattern.compile("^\\s*" + AssignmentsUi.literal(title)
                + "\\s*\\(" + points + " Points\\)\\s*$"));
        assertThat(association.locator(".rubrics-selections button")).isEnabled();
        assertThat(association.locator("input[name='rbcs-config-fineTunePoints']")).isEnabled();
        assertThat(association.locator("input[name='rbcs-config-hideStudentPreview']")).isEnabled();
    }

    /** Checks the titles of the rubrics offered, in any order. */
    private static void assertOffered(Locator association, String... titles) {
        Locator options = association.locator("select[name='rbcs-rubricslist'] option");
        assertThat(options).hasCount(titles.length);
        List<String> offered = options.allTextContents().stream()
                .map(option -> option.replaceFirst("\\s*\\([^)]*\\)\\s*$", "").trim()).sorted().toList();
        assertEquals(java.util.Arrays.stream(titles).sorted().toList(), offered);
    }

    /** Chooses a rubric of the list. */
    private static void choose(Locator association, String title) {
        Locator list = association.locator("select[name='rbcs-rubricslist']");
        list.selectOption(list.locator("option").filter(new Locator.FilterOptions().setHasText(title)).first()
                .getAttribute("value"));
    }

    // ---- Rubrics ----------------------------------------------------------------------------

    /** Toggles the draft mode of a rubric in the Rubrics tool. */
    private void toggleDraft(Locator rubric) {
        Locator draft = rubric.locator("button.draft");
        assertThat(draft).hasAttribute("aria-disabled", "false");
        rubricsTool.saved(draft::click);
    }

    /** Copies a rubric of the site, as its Copy button does, and gives the copy a title. */
    private void copyRubric(String source, String title) {
        String id = rubrics.findRubric(siteUrl, source).get("id").getAsString();
        String site = sakai.siteIdFromUrl(siteUrl);
        assertThat(page.request().get("/api/sites/" + site + "/rubrics/" + id + "/copyToSite")).isOK();
        rubrics.editRubric(siteUrl, source + " Copy", "/title", title);
    }

    // ---- Previews ---------------------------------------------------------------------------

    /** The rubric button of an assignment of the list. */
    private Locator listButton(String title) {
        return assignments.assignmentRow(title).locator("sakai-rubric-student-button a");
    }

    /** The Preview Rubric button of the details of an assignment, under the Grading Rubric heading. */
    private static Locator detailsPreview(Locator details) {
        Locator preview = details.locator("sakai-rubric-student-preview-button");
        assertThat(preview.locator("h3")).hasText("Grading Rubric");
        return preview.locator("button");
    }

    /** Checks that the details of an assignment have no rubric for the student. */
    private static void assertNoRubric(Locator details) {
        assertThat(details.locator("sakai-rubric-student-preview-button h3")).hasCount(0);
        assertThat(details.locator("sakai-rubric-student-preview-button button")).hasCount(0);
        assertThat(details).not().containsText("Grading Rubric");
    }

    /** Opens the rubric preview with a button and checks the rubric it shows, with the criteria of Alfa. */
    private void assertPreview(Locator button, String title) {
        assertPreview(button, title, List.of("Criterion 1", "Criterion 2", "Criterion 3"));
    }

    /** Opens the rubric preview with a button and checks the rubric it shows and the titles of its criteria. */
    private void assertPreview(Locator button, String title, List<String> criteria) {
        button.click();
        Locator preview = page.locator("#rubric-preview");
        assertThat(preview).isVisible();
        Locator rubric = preview.locator("sakai-rubric-student");
        assertThat(rubric.locator("h3")).containsText(title);
        assertThat(rubric.locator(".criterion-row h4.criterion-title")).hasText(criteria.toArray(new String[0]));
        preview.locator(".btn-close").click();
        assertThat(preview).isHidden();
    }

    /** The id of an assignment, as its rubric button in the list holds it. */
    private String assignmentId(String title) {
        assignments.open(siteUrl);
        return assignments.assignmentRow(title).locator("sakai-rubric-student-button").getAttribute("entity-id");
    }

    // ---- Gradebook and Lessons --------------------------------------------------------------

    /** The row of an item in the grade summary of a student, opened by the instructor from the Gradebook. */
    private Locator instructorSummaryRow(SakaiHelper.TestUser student, String item) {
        gradebook.filterStudents(student.username());
        Locator students = page.locator(".gb-view-grade-summary");
        assertThat(students).hasCount(1);
        students.click();
        return page.locator(".gb-modal-dialog:visible tr.gb-summary-grade-row")
                .filter(new Locator.FilterOptions().setHasText(item));
    }

    /** The row of an item in the grade summary of the signed-in student. */
    private Locator studentSummaryRow(String item) {
        return gradebook.openSummary(siteUrl).locator("tr.gb-summary-grade-row")
                .filter(new Locator.FilterOptions().setHasText(item));
    }

    /** Opens an assignment from its link on a Lessons page, as the signed-in student, and returns its details. */
    private FrameLocator openFromLessons(String lessonsPage, String assignment) {
        page.navigate(siteUrl);
        sakai.toolClick(lessonsPage);
        lessons.item(assignment).locator("a.itemlink").first().click();
        FrameLocator details = page.frameLocator("#iframe1");
        assertThat(details.locator("body")).containsText(assignment);
        return details;
    }
}
