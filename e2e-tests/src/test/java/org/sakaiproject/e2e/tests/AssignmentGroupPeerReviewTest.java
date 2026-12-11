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
import static org.sakaiproject.e2e.tests.PeerReviewUi.column;
import static org.sakaiproject.e2e.tests.PeerReviewUi.points;
import static org.sakaiproject.e2e.tests.PeerReviewUi.reviewRubric;

import com.microsoft.playwright.Locator;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;
import org.sakaiproject.e2e.tests.PeerReviewUi.Reviewer;

/**
 * Assignments-Rubrics-Peer Review, Self-assess regression script: "Peer Review-Group". Each test
 * waits for a quarter of an hour, as {@link PeerReviewUi} explains.
 *
 * <p>Sakai assigns the reviewers with a job of the scheduler, so these tests only run against a server
 * whose scheduler is started, when the {@code sakai.test.peerReview} system property is {@code true}.
 */
@EnabledIfSystemProperty(named = "sakai.test.peerReview", matches = "true")
class AssignmentGroupPeerReviewTest extends SakaiUiTestBase {

    private AssignmentsUi assignments;
    private RubricsUi rubrics;
    private PeerReviewUi peer;
    private String siteUrl;
    private String rubric;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        rubrics = new RubricsUi(page);
        peer = new PeerReviewUi(page, sakai, assignments, rubrics);
        sakai.login("instructor1");
        siteUrl = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng"));
        rubric = "Group Peer Review Rubric " + sakai.randomId();
        assignments.open(siteUrl);
        rubrics.createRubric(siteUrl, rubric);
    }

    /**
     * Peer Review-Group 1.01-1.12 and the grading steps after them: one member submits for each group,
     * another member reviews another group with the rubric, and the instructor finds each review
     * under the name of the reviewing group before grading every member of the group at once.
     */
    @Test
    void groupsReviewEachOtherBeforeTheInstructorGrades() {
        gradeGroupPeerReview(false);
    }

    /**
     * Peer Review-Group, grading in the Gradebook: the instructor's rubric of a group peer review opens
     * from the grade summary of a member. Disabled while that summary shows no rubric icon.
     */
    @Test
    @Disabled("The Gradebook grade summary shows no rubric icon for a group peer review")
    void groupPeerReviewRubricOpensFromTheGradebook() {
        gradeGroupPeerReview(true);
    }

    private void gradeGroupPeerReview(boolean rubricInGradebook) {
        String id = sakai.randomId();
        String title = "Group Peer Review " + id;
        String groupA = "Peer Group A " + id;
        String groupB = "Peer Group B " + id;
        try (SakaiHelper.TestUser classicGrader = assignments.newMember(siteUrl, "asn-gpeer-grader", "Instructor", "Classic");
             SakaiHelper.TestUser ada = assignments.newMember(siteUrl, "asn-gpeer-a1", "Student", "Ada");
             SakaiHelper.TestUser abe = assignments.newMember(siteUrl, "asn-gpeer-a2", "Student", "Abe");
             SakaiHelper.TestUser bea = assignments.newMember(siteUrl, "asn-gpeer-b1", "Student", "Bea");
             SakaiHelper.TestUser bob = assignments.newMember(siteUrl, "asn-gpeer-b2", "Student", "Bob")) {
            sakai.addGroup(siteUrl, groupA, ada.username(), abe.username());
            sakai.addGroup(siteUrl, groupB, bea.username(), bob.username());
            Reviewer reviewerOfB = new Reviewer(abe, "Abe", 1, 1);
            Reviewer reviewerOfA = new Reviewer(bob, "Bob", 2, 4);

            sakai.login("instructor1");
            assignments.open(siteUrl);
            LocalDateTime close = assignments.now().plusMinutes(PeerReviewUi.MINUTES_TO_SUBMIT);
            Instant closeAt = assignments.instant(close);
            Instant endAt = assignments.instant(close.plusMinutes(PeerReviewUi.REVIEW_MINUTES));
            peer.create(title, rubric, close, 1, groupA, groupB);
            peer.submit(siteUrl, ada, List.of(title));
            peer.submit(siteUrl, bea, List.of(title));

            // Peer Review-Group 1.04: the other member sees the submission of the group.
            sakai.login(abe.username());
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assertThat(page.locator("main#content")).containsText("Answer of " + ada.username() + ".");
            AssignmentsUi.assertBefore(closeAt);

            peer.waitUntil(closeAt);
            peer.review(siteUrl, reviewerOfB, title, 1);
            peer.review(siteUrl, reviewerOfA, title, 1);
            // Peer Review-Group 1.06: the review of the group is done once, by whichever member does it.
            sakai.login(ada.username());
            assignments.open(siteUrl);
            assertThat(assignments.assignmentRow(title)).isVisible();
            assertThat(peer.reviewLinks(title)).hasCount(0);
            AssignmentsUi.assertBefore(endAt);
            // Signed in before the wait, as a sign in after minutes without one can be slow.
            sakai.login("instructor1");
            peer.waitUntil(endAt);

            // Peer Review-Group 1.07-1.10: each review under the name of the reviewing group.
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            assertThat(column(groupRow(groupA), "peerAssessment")).containsText(groupB);
            assertThat(column(groupRow(groupA), "peerAssessmentGrade")).containsText(points(reviewerOfA.score()));
            assertThat(column(groupRow(groupB), "peerAssessment")).containsText(groupA);
            assertThat(column(groupRow(groupB), "peerAssessmentGrade")).containsText(points(reviewerOfB.score()));
            rubrics.assertPreviewOf(reviewRubric(groupRow(groupA), groupB), reviewerOfA.first(), reviewerOfA.second());
            rubrics.assertPreviewOf(reviewRubric(groupRow(groupB), groupA), reviewerOfB.first(), reviewerOfB.second());
            column(groupRow(groupA), "peerAssessment").locator("a").filter(new Locator.FilterOptions().setHasText(groupB)).click();
            assertThat(page.locator("main#content")).containsText("Reviewer:");
            assertThat(page.locator("main#content")).containsText(groupB);
            RubricsUi.assertRated(page.locator("main#content sakai-rubric-grading, main#content sakai-rubric-student").first(),
                reviewerOfA.first(), reviewerOfA.second());
            sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
            assertThat(groupRow(groupA)).isVisible();

            // Peer Review-Group 1.11-1.12: the Sakai Grader shows the review beside the instructor's rubric.
            column(groupRow(groupA), "studentname").locator("a").first().click();
            Locator grader = page.locator("sakai-grader");
            peer.assertReview(grader.locator("#peer-reviews"), groupB, reviewerOfA);
            grader.locator("#grader-rubric-button").click();
            Locator grading = grader.locator("#grader-rubric-block sakai-rubric-grading");
            RubricsUi.rate(grading, 0, 2);
            RubricsUi.rate(grading, 1, 3);
            grader.locator("#grader-rubric-block > button").click();
            assertThat(page.locator("#score-grade-input")).hasValue("17");
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();
            assertThat(column(groupRow(groupA), "gradereleased").locator(".si-check")).hasCount(1);
            rubrics.assertPreview(column(groupRow(groupA), "grade"), 2, 3);

            // The classic grader shows the review in the rubric tab.
            // The grader choice is a preference of the user, so it is changed for an instructor of this test only.
            sakai.login(classicGrader.username());
            sakai.setAssignmentGrader(false);
            assignments.open(siteUrl);
            assignments.assignmentAction(title, "Grade");
            column(groupRow(groupB), "studentname").locator("a").first().click();
            page.locator("[data-bs-target='#submission-rubric']").click();
            Locator rubricTab = page.locator("#submission-rubric");
            peer.assertReview(rubricTab.locator("#peer-reviews"), groupA, reviewerOfB);
            Locator classicGrading = rubricTab.locator("sakai-rubric-grading");
            RubricsUi.rate(classicGrading, 0, 1);
            RubricsUi.rate(classicGrading, 1, 4);
            // The first grade field is the group's; the others override it for single members.
            assertThat(page.locator("input#grade").first()).hasValue("21");
            sakai.submitForm(() -> page.locator("#save-and-return").click());
            assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");
            sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
            assertThat(column(groupRow(groupB), "gradereleased").locator(".si-check")).hasCount(1);
            rubrics.assertPreview(column(groupRow(groupB), "grade"), 1, 4);

            // Every member of a group gets the grade of the group in the Gradebook.
            assignments.openTool(siteUrl, "Gradebook");
            for (SakaiHelper.TestUser member : List.of(ada, abe, bea, bob)) {
                int grade = List.of(ada, abe).contains(member) ? 17 : 21;
                Locator filter = page.locator("#studentFilterInput");
                filter.fill(member.username());
                filter.press("Enter");
                Locator students = page.locator(".gb-view-grade-summary");
                assertThat(students).hasCount(1);
                students.click();
                Locator summary = page.locator(".gb-modal-dialog:visible");
                Locator row = summary.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(title));
                assertThat(row).containsText(points(grade));
                if (rubricInGradebook) {
                    rubrics.assertPreview(row, grade == 17 ? new int[] {2, 3} : new int[] {1, 4});
                }
                summary.locator(".gb-summary-close").click();
                assertThat(summary).isHidden();
            }
        }
    }

    /** The row of a group in the submissions list of a group assignment. */
    private Locator groupRow(String group) {
        return assignments.submissionRow(group);
    }
}
