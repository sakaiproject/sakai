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

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.assertions.LocatorAssertions;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Section 7 of the Gradebook regression script, tab "Grades Screen - Basic - Cat &amp; Weight": two instructors
 * grading the same student at once, scores out of range and the grade log.
 */
class GradebookGradeEntryTest extends SakaiUiTestBase {

    /** The grade table looks for other graders every 20 seconds, and the server keeps its answer for 10. */
    private static final LocatorAssertions.HasClassOptions CONCURRENCY_CHECK =
        new LocatorAssertions.HasClassOptions().setTimeout(60_000);
    private static final Pattern CONCURRENT_EDIT = Pattern.compile("\\bgb-concurrent-edit\\b");
    private static final Pattern EXCUSED = Pattern.compile("\\bgb-excused\\b");

    /** 7.01-7.12. */
    @Test
    void twoInstructorsGradingTheSameStudentSeeEachOthersChanges() {
        GradebookUi gradebook = new GradebookUi(page, sakai);
        AssignmentsUi members = new AssignmentsUi(page, sakai);
        String id = sakai.randomId();

        sakai.login("instructor1");
        String siteUrl = sakai.createFreshCourse("instructor1", List.of(GradebookUi.TOOL_ID));
        try (SakaiHelper.TestUser colleague = members.newMember(siteUrl, "gb-entry-instructor", "Instructor");
                SakaiHelper.TestUser student = members.newMember(siteUrl, "gb-entry-student", "Student");
                BrowserContext otherBrowser = newBrowserContext()) {
            // 7.01
            gradebook.open(siteUrl);
            String q1 = gradebook.addItem(GradebookUi.Item.of("Q1 " + id, "10"));
            String q2 = gradebook.addItem(GradebookUi.Item.of("Q2 " + id, "10"));
            String q3 = gradebook.addItem(GradebookUi.Item.of("Q3 " + id, "10"));
            gradebook.grade(student.username(), q2, "5");
            gradebook.grade(student.username(), q3, "8");
            assertThat(gradebook.courseGrade()).containsText("(65%)");

            // 7.02
            Page otherPage = otherBrowser.newPage();
            SakaiHelper other = new SakaiHelper(otherPage, SakaiEnvironment.baseUrl(), otherPage.request());
            GradebookUi otherGradebook = new GradebookUi(otherPage, other);
            other.login(colleague.username());
            otherGradebook.open(siteUrl);
            otherGradebook.grade(student.username(), q1, "7");
            assertThat(GradebookUi.value(otherGradebook.cell(q1))).hasText("7");

            // 7.03-7.04
            Locator cell = gradebook.cell(q1);
            assertThat(cell).hasClass(CONCURRENT_EDIT, CONCURRENCY_CHECK);
            Locator popup = page.locator(".gb-metadata:visible");
            // The concurrency check draws the cell again, which can drop a click made on it just before.
            for (int attempt = 0; attempt < 3 && !popup.isVisible(); attempt++) {
                cell.locator(".gb-notification").click();
                try {
                    popup.waitFor(new Locator.WaitForOptions().setTimeout(2_000));
                } catch (TimeoutError dropped) {
                    // The loop clicks again; the assertion below reports it if the popup never shows.
                }
            }
            assertThat(popup).containsText("A concurrent edit has been detected. Please refresh the tool to view the latest scores.");
            popup.locator(".gb-metadata-close").dispatchEvent("click");
            assertThat(popup).isHidden();

            // 7.05
            gradebook.open(siteUrl);
            gradebook.filterStudents(student.username());
            cell = gradebook.cell(q1);
            assertThat(GradebookUi.value(cell)).hasText("7");
            assertThat(cell).not().hasClass(CONCURRENT_EDIT);

            // 7.06
            gradebook.grade(student.username(), q1, "12");
            assertThat(cell).hasClass(Pattern.compile("\\bgb-extra-credit\\b"));
            assertThat(cell.locator(".gb-notification.gb-flag-extra-credit")).hasCount(1);

            // 7.07: the server turns down what is not a non-negative number, and the cell shows the error.
            for (String wrong : List.of("abc", "-3")) {
                gradebook.typeGrade(student.username(), q1, wrong);
                assertThat(cell).hasClass(Pattern.compile("\\bgb-save-error\\b"));
                assertThat(GradebookUi.value(cell)).hasText(wrong);
            }

            // 7.08
            gradebook.grade(student.username(), q1, "");
            assertThat(GradebookUi.value(cell)).hasText("");
            assertThat(gradebook.courseGrade()).containsText("(65%)");

            // 7.09: the entries of the same minute do not keep the order they were made in.
            gradebook.gearMenu(cell, "Grade Log");
            Locator log = page.locator(".grade-log-item");
            assertThat(log).hasCount(3);
            // The display name of instructor1 depends on the server, so only its username is checked.
            for (Pattern entry : List.of(
                    Pattern.compile(AssignmentsUi.literal("Score set to 7 by E2E Test (" + colleague.username() + ")")),
                    Pattern.compile("Score set to 12 by .+ \\(instructor1\\)"),
                    Pattern.compile("Score set to  by .+ \\(instructor1\\)"))) {
                assertThat(log.filter(new Locator.FilterOptions().setHasText(entry))).hasCount(1);
            }
            page.locator(".grade-log-item-wrap ~ div input[type=submit]").click();
            assertThat(log).hasCount(0);

            // 7.10
            otherGradebook.filterStudents(student.username());
            Locator otherCell = otherGradebook.cell(q2);
            otherGradebook.gearMenu(otherCell, "Excuse/Include Grade");
            assertThat(otherCell).hasClass(EXCUSED);
            assertThat(otherGradebook.courseGrade()).containsText("(80%)");

            // 7.11
            cell = gradebook.cell(q2);
            assertThat(cell).hasClass(CONCURRENT_EDIT, CONCURRENCY_CHECK);
            assertThat(cell).not().hasClass(EXCUSED);

            // 7.12
            gradebook.open(siteUrl);
            gradebook.filterStudents(student.username());
            cell = gradebook.cell(q2);
            assertThat(cell).hasClass(EXCUSED);
            assertThat(cell.locator(".gb-notification.gb-flag-excused")).hasCount(1);
            assertThat(GradebookUi.value(cell)).hasText("5");
            assertThat(gradebook.courseGrade()).containsText("(80%)");
        }
    }
}
