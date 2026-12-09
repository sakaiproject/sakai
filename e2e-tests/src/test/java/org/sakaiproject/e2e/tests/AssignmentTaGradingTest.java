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

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.RequestOptions;
import com.microsoft.playwright.options.SelectOption;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** Assignments regression script: "TA Grading". */
class AssignmentTaGradingTest extends SakaiUiTestBase {

    private AssignmentsUi assignments;

    /**
     * TA Grading 1: a teaching assistant sees and grades only the assignments and
     * the students of their own section, also in the Gradebook.
     */
    @Test
    void teachingAssistantGradesOnlyTheirSection() {
        assignments = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng"));
        String siteId = sakai.siteIdFromUrl(siteUrl);
        String id = sakai.randomId();
        String allSections = "All Sections " + id;
        String section1 = "Section 1 " + id;
        String section2 = "Section 2 " + id;
        String section3 = "Section 3 " + id;
        try (SakaiHelper.TestUser assistant = assignments.newMember(siteUrl, "asn-ta", "Teaching Assistant", "Assistant");
             SakaiHelper.TestUser first = assignments.newMember(siteUrl, "asn-ta-s1", "Student", "Sectionone");
             SakaiHelper.TestUser second = assignments.newMember(siteUrl, "asn-ta-s2", "Student", "Sectiontwo");
             SakaiHelper.TestUser third = assignments.newMember(siteUrl, "asn-ta-s3", "Student", "Sectionthree")) {
            sakai.login("instructor1");
            createGroup(siteId, "Section 1", List.of(assistant, first));
            createGroup(siteId, "Section 2", List.of(second));
            createGroup(siteId, "Section 3", List.of(third));

            // Teaching assistants grade the assignments of their sections through the permissions
            // that sections (site groups) give them, without the site wide grading permission.
            createForGroups(siteUrl, allSections, List.of("Section 1", "Section 2", "Section 3"));
            createForGroups(siteUrl, section1, List.of("Section 1"));
            createForGroups(siteUrl, section2, List.of("Section 2"));
            createForGroups(siteUrl, section3, List.of("Section 3"));

            sakai.login(assistant.username());
            assignments.open(siteUrl);
            for (String title : List.of(allSections, section1)) {
                assertThat(assignments.assignmentRow(title)).hasCount(1);
                assertThat(assignments.assignmentRow(title).locator(".itemAction a")
                    .filter(new Locator.FilterOptions().setHasText(java.util.regex.Pattern.compile("^\\s*Grade\\b")))).hasCount(1);
            }
            assertThat(assignments.assignmentRow(section2)).hasCount(0);
            assertThat(assignments.assignmentRow(section3)).hasCount(0);
            assignments.assignmentAction(allSections, "Grade");
            assertThat(assignments.submissionRow(first.username())).hasCount(1);
            assertThat(assignments.submissionRow(second.username())).hasCount(0);
            assertThat(assignments.submissionRow(third.username())).hasCount(0);

            submit(first, siteUrl, List.of(allSections, section1));
            submit(second, siteUrl, List.of(allSections, section2));
            submit(third, siteUrl, List.of(allSections, section3));

            sakai.login(assistant.username());
            assignments.open(siteUrl);
            assignments.assignmentAction(allSections, "Grade");
            assertThat(page.locator("td[headers='studentname']")).hasCount(1);
            assignments.openSubmission(first.username());
            assertThat(assignments.graderStudents()).hasCount(1);
            assignments.graderGrade("8");
            assignments.graderSaveAndRelease();
            assignments.open(siteUrl);
            assignments.assignmentAction(section1, "Grade");
            assignments.openSubmission(first.username());
            assignments.graderGrade("9");
            assignments.graderSaveAndRelease();

            assignments.openTool(siteUrl, "Gradebook");
            Locator grid = page.locator(".tabulator-tableholder");
            assertThat(grid).containsText("Sectionone");
            assertThat(grid).not().containsText("Sectiontwo");
            assertThat(grid).not().containsText("Sectionthree");
            Locator row = page.locator(".tabulator-row").filter(new Locator.FilterOptions().setHasText("Sectionone"));
            assertThat(gradebookCell(row, allSections)).containsText("8");
            assertThat(gradebookCell(row, section1)).containsText("9");
        }
    }

    /** The cell of a Gradebook row in the column of an item, found by the item's id in its header. */
    private Locator gradebookCell(Locator row, String title) {
        Locator header = page.locator(".tabulator-col[data-assignment-id]")
            .filter(new Locator.FilterOptions().setHasText(title));
        assertThat(header).hasCount(1);
        return row.locator("[data-assignment-id='" + header.getAttribute("data-assignment-id") + "']");
    }

    private void createGroup(String siteId, String title, List<SakaiHelper.TestUser> members) {
        List<String> ids = members.stream().map(member -> sakai.getUserId(member.username())).toList();
        APIResponse response = page.request().put("/direct/site/" + siteId + "/group", RequestOptions.create()
            .setQueryParam("groupTitle", title).setQueryParam("userIds", String.join(",", ids)));
        assertTrue(response.ok(), response.text());
    }

    /** Creates an assignment for each individual member of the given groups, sent to the Gradebook. */
    private void createForGroups(String siteUrl, String title, List<String> groups) {
        assignments.open(siteUrl);
        assignments.add();
        assignments.title(title);
        assignments.instructions("<p>For " + String.join(", ", groups) + ".</p>");
        assignments.maxPoints("10");
        page.locator("#groups").check();
        page.locator("#selectedGroups").selectOption(groups.stream().map(group -> new SelectOption().setLabel(group))
            .toArray(SelectOption[]::new), new Locator.SelectOptionOptions().setForce(true));
        assignments.post();
    }

    private void submit(SakaiHelper.TestUser student, String siteUrl, List<String> titles) {
        sakai.login(student.username());
        for (String title : titles) {
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assignments.submissionText("<p>Answer to " + title + ".</p>");
            assignments.proceedAndSubmit();
        }
    }
}
