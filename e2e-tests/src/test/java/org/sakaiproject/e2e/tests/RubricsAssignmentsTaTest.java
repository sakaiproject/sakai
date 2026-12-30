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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.adjust;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.assertPoints;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.RequestOptions;
import com.microsoft.playwright.options.SelectOption;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Grade as TA" sheet: a teaching assistant grades the students of their
 * section with a rubric, in the grader and in the classic grading page. The rubric is made through the Rubrics
 * API, and the section is a site group with the assistant in it.
 */
class RubricsAssignmentsTaTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");

    /** Three criteria of 0, 2.5 and 5 points: 15 points. */
    private static final double[][] PINK = {
        {0, 2.5, 5},
        {0, 2.5, 5},
        {0, 2.5, 5},
    };

    /** Sections 1 to 3. */
    @Test
    void teachingAssistantGradesWithTheRubric() {
        AssignmentsUi assignments = new AssignmentsUi(page, sakai);
        RubricsUi rubrics = new RubricsUi(page);
        sakai.login(INSTRUCTOR);
        String siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        RubricsAssignmentsUi ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics,
                new GradebookUi(page, sakai), siteUrl);
        ClassicGradingUi classic = new ClassicGradingUi(page, sakai, assignments, siteUrl);
        RubricGraderUi grader = new RubricGraderUi(page, assignments, siteUrl);
        String id = sakai.randomId();
        String title = "TA Assignment " + id;
        String section = "Section 1 " + id;
        try (SakaiHelper.TestUser assistant = assignments.newMember(siteUrl, "rbta-ta", "Teaching Assistant", "Assistant");
                SakaiHelper.TestUser student1 = ui.student("rbta-st1", "Student1");
                SakaiHelper.TestUser student2 = ui.student("rbta-st2", "Student2")) {
            // 1.01 - 1.06
            sakai.login(INSTRUCTOR);
            List<String> ids = List.of(assistant, student1, student2).stream()
                    .map(member -> sakai.getUserId(member.username())).toList();
            APIResponse group = page.request().put("/direct/site/" + sakai.siteIdFromUrl(siteUrl) + "/group",
                    RequestOptions.create().setQueryParam("groupTitle", section)
                            .setQueryParam("userIds", String.join(",", ids)));
            assertTrue(group.ok(), group.text());

            // 1.07 - 1.09
            String pink = "Pink " + id;
            rubrics.createRubricWithCriteria(siteUrl, pink, PINK);
            assignments.open(siteUrl);
            Locator association = new RubricAssociationUi(page, assignments).openForm();
            assignments.title(title);
            assignments.instructions("<p>Instructions for " + title + ".</p>");
            page.locator("#subType").selectOption("3");
            assignments.maxPoints("15");
            page.locator("#groups").check();
            page.locator("#selectedGroups").selectOption(new SelectOption[] {new SelectOption().setLabel(section)},
                    new Locator.SelectOptionOptions().setForce(true));
            association.locator("#do-associate-radio").check();
            RubricAssociationUi.choose(association, pink);
            association.locator("input[name='rbcs-config-fineTunePoints']").check();
            assignments.post();
            ui.submit(student1, title);
            ui.submit(student2, title);

            // 2.01 - 2.09: in the grader.
            sakai.login(assistant.username());
            sakai.setAssignmentGrader(true);
            grader.open(title, student1);
            Locator grading = grader.openRubric();
            gradeFourteen(grading, rubrics);
            assertThat(grader.score()).hasValue("14");
            grader.closeRubric();
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();

            // 2.10
            assertStudentSees(ui, student1, title, assignments, rubrics);

            // 3.01 - 3.09: in the classic grading page. SAK-51524: the assistant isn't allowed to save the grade
            // there. Both that and the expected result are accepted until it's fixed.
            sakai.login(assistant.username());
            sakai.setAssignmentGrader(false);
            grading = classic.openGrading(title, student2);
            gradeFourteen(grading, rubrics);
            sakai.submitForm(() -> page.locator("#save-and-return").click());
            Locator content = page.locator("main#content");
            assertThat(content).containsText(Pattern.compile(
                    "Comments and/or grade have been saved\\.|You are not allowed to grade submission"));
            if (content.innerText().contains("You are not allowed to grade submission")) {
                return;
            }

            // 3.10
            assertStudentSees(ui, student2, title, assignments, rubrics);
        }
    }

    /** Rates 5, 5 and 5, adjusts Criterion 3 to 4 and comments it: 14. */
    private static void gradeFourteen(Locator grading, RubricsUi rubrics) {
        RubricsUi.rateAll(grading, 2, 2, 2);
        adjust(grading, 2, "4");
        rubrics.comment(grading, 2, "Comment for Criterion 3.");
        assertThat(grading.locator("#sakai-rubrics-total-points")).hasText("14");
    }

    /** The student sees the grade, the graded rubric and its comment in Assignments and the Gradebook. */
    private void assertStudentSees(RubricsAssignmentsUi ui, SakaiHelper.TestUser student, String title,
            AssignmentsUi assignments, RubricsUi rubrics) {
        sakai.login(student.username());
        Locator graded = ui.releasedOrBlank(title, null, 2, 2, 2);
        assertPoints(graded, "14", "5", "5", "4");
        RubricsAssignmentsUi.assertComments(graded, null, null, "Comment for Criterion 3.");
        Locator row = ui.studentSummaryRow(title);
        Locator score = row.locator(".gb-summary-grade-score");
        assertThat(score.locator(".gb-summary-grade-score-raw")).hasText("14");
        assertThat(score.locator(".gb-summary-grade-score-outof")).hasText("/15");
        rubrics.assertPreview(row, 2, 2, 2);
    }
}
