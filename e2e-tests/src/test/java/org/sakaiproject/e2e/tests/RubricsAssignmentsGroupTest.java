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
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.adjust;
import static org.sakaiproject.e2e.tests.RubricsAssignmentsUi.assertPoints;

import com.microsoft.playwright.Locator;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Group Assignment Rubrics" sheet: a group assignment graded with a
 * rubric in the grader and in the classic grading page, with a grade override for one member, as every member sees
 * it in Assignments and the Gradebook. The grader is a preference of the user, so the grading is done by an
 * instructor made for the test. The rubric is made through the Rubrics API.
 */
class RubricsAssignmentsGroupTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");

    /** Five criteria of 0, 5, 10, 15 and 20 points: 100 points. */
    private static final double[][] RED = {
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
        {0, 5, 10, 15, 20},
    };

    /** A group with the student who submits for it and one who doesn't. */
    private record Team(String title, SakaiHelper.TestUser submitter, SakaiHelper.TestUser member) {
    }

    private AssignmentsUi assignments;
    private RubricsUi rubrics;
    private GradebookUi gradebook;
    private RubricsAssignmentsUi ui;
    private RubricGraderUi grader;
    private ClassicGradingUi classic;
    private String siteUrl;
    private String id;
    private final List<SakaiHelper.TestUser> users = new ArrayList<>();

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        rubrics = new RubricsUi(page);
        gradebook = new GradebookUi(page, sakai);
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        ui = new RubricsAssignmentsUi(page, sakai, assignments, rubrics, gradebook, siteUrl);
        grader = new RubricGraderUi(page, assignments, siteUrl);
        classic = new ClassicGradingUi(page, sakai, assignments, siteUrl);
        id = sakai.randomId();
    }

    @AfterEach
    void removeUsers() {
        RuntimeException failure = null;
        for (SakaiHelper.TestUser user : users) {
            try {
                user.close();
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    /** Sections 1 to 3. */
    @Test
    void everyMemberSeesTheGroupRubric() {
        // 1.01 - 1.02
        List<Team> teams = new ArrayList<>();
        for (int t = 1; t <= 4; t++) {
            SakaiHelper.TestUser submitter = member("rbgr-s" + t, "Submitter" + t);
            SakaiHelper.TestUser member = member("rbgr-m" + t, "Member" + t);
            String title = "Team-" + t + " " + id;
            sakai.addGroup(siteUrl, title, submitter.username(), member.username());
            teams.add(new Team(title, submitter, member));
        }
        SakaiHelper.TestUser instructor = assignments.newMember(siteUrl, "rbgr-grader", "Instructor");
        users.add(instructor);

        // 1.03 - 1.05
        String red = "Red " + id;
        rubrics.createRubricWithCriteria(siteUrl, red, RED);
        String title = "Team Assignment " + id;
        create(title, red, teams);
        for (Team team : teams) {
            sakai.login(team.submitter().username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assignments.submissionText("<p>Answer of " + team.title() + ".</p>");
            assignments.proceedAndSubmit();
        }

        // 2.01 - 2.08: in the grader.
        sakai.login(instructor.username());
        sakai.setAssignmentGrader(true);
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        groupRow(teams.get(0)).locator("td[headers='studentname'] a").first().click();
        assertThat(assignments.graderStudent()).containsText(teams.get(0).title());
        Locator grading = grader.openRubric();
        gradeSeventyTwo(grading);
        assertThat(grader.score()).hasValue("72");
        grader.closeRubric();
        assignments.graderSaveAndRelease();

        // 2.09 - 2.17: an override of 69 for the member of Team-2.
        assignments.graderNext();
        assertThat(assignments.graderStudent()).containsText(teams.get(1).title());
        grading = grader.openRubric();
        gradeSeventyTwo(grading);
        grader.closeRubric();
        page.locator("#grader-override-toggle").check();
        Locator override = page.locator("#grader-overrides-block .grader-override")
                .filter(new Locator.FilterOptions().setHasText(teams.get(1).member().username()))
                .locator("input.grader-grade-override");
        override.fill("69");
        assignments.graderSaveAndRelease();
        assignments.graderReturnToList();

        // 3.01 - 3.08: in the classic grading page.
        sakai.setAssignmentGrader(false);
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Grade");
        groupRow(teams.get(2)).locator("td[headers='studentname'] a").first().click();
        page.waitForLoadState();
        grading = classic.openRubricTab();
        gradeSeventyTwo(grading);
        // The first grade field is the group's; the others override it for single members.
        assertThat(page.locator("input#grade").first()).hasValue("72");
        classic.saveAndRelease();

        // 3.09 - 3.15
        sakai.submitForm(() -> page.locator("input[name='nextsubmission1']").click());
        assertThat(page.locator("main#content")).containsText(teams.get(3).title());
        grading = classic.openRubricTab();
        gradeSeventyTwo(grading);
        page.locator("#allowGradeOverrideToggle").check();
        page.locator("#gradeOverridePanel .row-override")
                .filter(new Locator.FilterOptions().setHasText("Member4"))
                .locator("input[type='text']").fill("69");
        classic.saveAndRelease();

        // 2.18 - 2.25 and 3.16 - 3.23
        for (Team team : teams) {
            boolean overridden = team == teams.get(1) || team == teams.get(3);
            assertMemberGrade(team.submitter(), title, "72");
            assertMemberGrade(team.member(), title, overridden ? "69" : "72");
        }
    }

    private SakaiHelper.TestUser member(String prefix, String lastName) {
        SakaiHelper.TestUser user = assignments.newMember(siteUrl, prefix, "Student", "E2E", lastName);
        users.add(user);
        return user;
    }

    /** Adds and posts a group assignment of 100 points for the teams, graded with a rubric that can be adjusted. */
    private void create(String title, String rubric, List<Team> teams) {
        assignments.open(siteUrl);
        Locator association = new RubricAssociationUi(page, assignments).openForm();
        assignments.title(title);
        assignments.instructions("<p>Instructions for " + title + ".</p>");
        page.locator("#subType").selectOption("3");
        assignments.maxPoints("100");
        page.locator("#groupAssignment").check();
        Locator choices = page.locator("#selectedGroups");
        List<String> ids = new ArrayList<>();
        for (Team team : teams) {
            ids.add(choices.locator("option").filter(new Locator.FilterOptions().setHasText(team.title()))
                    .getAttribute("value"));
        }
        choices.selectOption(ids.toArray(new String[0]));
        association.locator("#do-associate-radio").check();
        RubricAssociationUi.choose(association, rubric);
        association.locator("input[name='rbcs-config-fineTunePoints']").check();
        assignments.post();
    }

    /** Rates 20, 15, 15, 10 and 10 and adjusts Criterion 5 to 12: 72. */
    private static void gradeSeventyTwo(Locator grading) {
        RubricsUi.rateAll(grading, 4, 3, 3, 2, 2);
        adjust(grading, 4, "12");
        assertThat(grading.locator("#sakai-rubrics-total-points")).hasText("72");
    }

    /**
     * The member sees the grade in Assignments and the Gradebook, and the graded rubric of the group with its
     * adjusted points, with the assignment and in the Gradebook.
     */
    private void assertMemberGrade(SakaiHelper.TestUser member, String title, String grade) {
        sakai.login(member.username());
        assignments.open(siteUrl);
        assertThat(assignments.cell(title, "grade")).containsText(grade);
        assignments.openAssignment(title);
        Locator graded = page.locator("main#content sakai-rubric-student");
        assertThat(graded.locator(".criterion-ratings").first()).isVisible();
        RubricsUi.assertRated(graded, 4, 3, 3, 2, 2);
        assertPoints(graded, "72", "20", "15", "15", "10", "12");
        Locator row = ui.studentSummaryRow(title);
        Locator score = row.locator(".gb-summary-grade-score");
        assertThat(score.locator(".gb-summary-grade-score-raw")).hasText(grade);
        assertThat(score.locator(".gb-summary-grade-score-outof")).hasText("/100");
        rubrics.assertPreview(row, 4, 3, 3, 2, 2);
    }

    /** The row of a group in the submission list of a group assignment. */
    private Locator groupRow(Team team) {
        return page.locator("main#content tr").filter(new Locator.FilterOptions()
                .setHas(page.locator("td[headers='studentname']")
                        .filter(new Locator.FilterOptions().setHasText(team.title()))));
    }
}
