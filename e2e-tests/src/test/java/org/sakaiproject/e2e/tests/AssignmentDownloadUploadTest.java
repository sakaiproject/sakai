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

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** Assignments regression script: Download All and Upload All ("Instructor Grading" section 1). */
class AssignmentDownloadUploadTest extends SakaiUiTestBase {

    private static String siteUrl;

    @TempDir
    Path folder;

    private AssignmentsUi assignments;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng"));
        }
    }

    /**
     * Instructor Grading 1.01-1.17: grades and comments edited in the downloaded archive come
     * back with Upload All, first without releasing them and then releasing the grades.
     */
    @Test
    void gradesAndCommentsComeBackThroughUploadAll() {
        String title = "HW1 " + sakai.randomId();
        try (SakaiHelper.TestUser writer = assignments.newMember(siteUrl, "asn-zip-text", "Student", "Writer");
             SakaiHelper.TestUser uploader = assignments.newMember(siteUrl, "asn-zip-file", "Student", "Uploader");
             SakaiHelper.TestUser commented = assignments.newMember(siteUrl, "asn-zip-comment", "Student", "Commented");
             BrowserContext studentContext = newBrowserContext()) {
            assignments.open(siteUrl);
            assignments.createAssignment(title);
            Page studentPage = studentContext.newPage();
            SakaiHelper studentSakai = new SakaiHelper(studentPage, SakaiEnvironment.baseUrl(), studentContext.request());
            AssignmentsUi studentAssignments = new AssignmentsUi(studentPage, studentSakai);
            submit(studentSakai, studentAssignments, uploader, title, null, "uploaded-answer.pdf");
            submit(studentSakai, studentAssignments, commented, title, "<p>Commented answer.</p>", null);
            // Keep the writer signed in for both release checks.
            submit(studentSakai, studentAssignments, writer, title, "<p>Writer answer.</p>", null);

            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            AssignmentsArchive archive = AssignmentsArchive.read(assignments.downloadAll(folder.resolve("all.zip")));
            assertTrue(archive.find("grades.csv").isPresent(), "The archive has the grade file");
            assertTrue(archive.text(archive.find(writer.username() + ")_submissionText.html").orElseThrow())
                .contains("Writer answer."));
            assertTrue(archive.has(archive.folder(uploader.username()) + "Submission attachment(s)/uploaded-answer.pdf"));

            archive.grade(writer.username(), "8");
            archive.grade(uploader.username(), "6");
            archive.comment(commented.username(), "Please cite your sources.");
            archive.write(folder.resolve("first.zip"));
            assignments.uploadAll(folder.resolve("first.zip"), false);
            assertThat(gradeCell(writer)).containsText("8");
            assertThat(gradeCell(uploader)).containsText("6");
            assertThat(assignments.submissionRow(commented.username()).locator("td[headers='status']")).containsText("Commented");
            for (SakaiHelper.TestUser student : List.of(writer, uploader, commented)) {
                assertThat(released(student)).hasCount(0);
            }

            studentAssignments.open(siteUrl);
            assertThat(studentAssignments.cell(title, "grade")).not().containsText("8");

            archive.grade(writer.username(), "9");
            archive.write(folder.resolve("second.zip"));
            assignments.uploadAll(folder.resolve("second.zip"), true);
            assertThat(gradeCell(writer)).containsText("9");
            assertThat(released(writer)).hasCount(1);
            assertThat(released(uploader)).hasCount(1);
            // Only graded submissions are released: a comment without a grade stays unreleased.
            assertThat(released(commented)).hasCount(0);
            assertThat(assignments.submissionRow(commented.username()).locator("td[headers='status']")).containsText("Commented");

            studentPage.reload();
            assertThat(studentAssignments.cell(title, "grade")).containsText("9");
            studentAssignments.openTool(siteUrl, "Gradebook");
            assertThat(studentPage.locator("main#content tr").filter(new Locator.FilterOptions().setHasText(title)))
                .containsText(Pattern.compile("(^|\\s)9(\\s|/|$)"));

            studentSakai.login(commented.username());
            studentAssignments.open(siteUrl);
            assertThat(studentAssignments.cell(title, "status")).not().containsText("Returned");
            studentAssignments.openAssignment(title);
            assertThat(studentPage.locator("main#content")).containsText("Commented answer.");
            assertThat(studentPage.locator("main#content")).not().containsText("Please cite your sources.");
        }
    }

    /** Instructor Grading 1.18-1.19: downloading only the submission text gives one text file per student. */
    @Test
    void submissionTextOnlyDownloadHoldsOneTextFilePerStudent() {
        String title = "HW1 Text " + sakai.randomId();
        try (SakaiHelper.TestUser writer = assignments.newMember(siteUrl, "asn-zip-only", "Student", "Only");
             BrowserContext studentContext = newBrowserContext()) {
            assignments.open(siteUrl);
            assignments.createAssignment(title);
            Page studentPage = studentContext.newPage();
            SakaiHelper studentSakai = new SakaiHelper(studentPage, SakaiEnvironment.baseUrl(), studentContext.request());
            AssignmentsUi studentAssignments = new AssignmentsUi(studentPage, studentSakai);
            submit(studentSakai, studentAssignments, writer, title, "<p>Only the text.</p>", "ignored.pdf");

            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            AssignmentsArchive archive = AssignmentsArchive.read(
                assignments.downloadAll(folder.resolve("text.zip"), "studentSubmissionText"));
            String text = archive.find(writer.username() + ")_submissionText.html").orElseThrow();
            assertTrue(archive.text(text).contains("Only the text."));
            assertFalse(archive.find("grades.csv").isPresent(), "No grade file was asked for");
            assertFalse(archive.find("ignored.pdf").isPresent(), "No attachments were asked for");
        }
    }

    private Locator gradeCell(SakaiHelper.TestUser student) {
        return assignments.submissionRow(student.username()).locator("td[headers='grade']");
    }

    private Locator released(SakaiHelper.TestUser student) {
        return assignments.submissionRow(student.username()).locator("td[headers='gradereleased'] .si-check");
    }

    private void submit(SakaiHelper studentSakai, AssignmentsUi studentAssignments, SakaiHelper.TestUser student,
            String title, String html, String pdf) {
        studentSakai.login(student.username());
        studentAssignments.open(siteUrl);
        studentAssignments.openAssignment(title);
        if (html != null) {
            studentAssignments.submissionText(html);
        }
        if (pdf != null) {
            studentAssignments.attach(AssignmentsUi.pdf(pdf));
        }
        studentAssignments.proceedAndSubmit();
    }
}
