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
import static org.sakaiproject.e2e.tests.PeerReviewUi.column;
import static org.sakaiproject.e2e.tests.PeerReviewUi.points;
import static org.sakaiproject.e2e.tests.PeerReviewUi.reviewRubric;

import com.microsoft.playwright.Locator;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;
import org.sakaiproject.e2e.tests.PeerReviewUi.Reviewer;

/**
 * Assignments-Rubrics-Peer Review, Self-assess regression script: "Peer Review-Individual". Each test
 * waits for a quarter of an hour, as {@link PeerReviewUi} explains.
 *
 * <p>Sakai assigns the reviewers with a job of the scheduler, so these tests only run against a server
 * whose scheduler is started, when the {@code sakai.test.peerReview} system property is {@code true}.
 */
@EnabledIfSystemProperty(named = "sakai.test.peerReview", matches = "true")
class AssignmentPeerReviewTest extends SakaiUiTestBase {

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
        rubric = "Peer Review Rubric " + sakai.randomId();
        assignments.open(siteUrl);
        rubrics.createRubric(siteUrl, rubric);
    }

    /**
     * Peer Review-Individual 1.01-1.21 and 2.01-2.19: students review one or two peers with the rubric,
     * the instructor finds every review in the submissions list and both graders, and a submission
     * reviewed twice is graded with the average until the instructor grades it.
     */
    @Test
    void peersReviewWithTheRubricBeforeTheInstructorGrades() {
        String id = sakai.randomId();
        String once = "Peer Review 1 " + id;
        String twice = "Peer Review 2 " + id;
        try (SakaiHelper.TestUser classicGrader = assignments.newMember(siteUrl, "asn-peer-grader", "Instructor", "Classic");
             SakaiHelper.TestUser ann = assignments.newMember(siteUrl, "asn-peer-a", "Student", "Ann");
             SakaiHelper.TestUser ben = assignments.newMember(siteUrl, "asn-peer-b", "Student", "Ben");
             SakaiHelper.TestUser cid = assignments.newMember(siteUrl, "asn-peer-c", "Student", "Cid")) {
            List<Reviewer> reviewers = List.of(
                new Reviewer(ann, "Ann", 1, 1), new Reviewer(ben, "Ben", 1, 2), new Reviewer(cid, "Cid", 2, 4));
            LocalDateTime close = assignments.now().plusMinutes(PeerReviewUi.MINUTES_TO_SUBMIT);
            Instant closeAt = assignments.instant(close);
            Instant endAt = assignments.instant(close.plusMinutes(PeerReviewUi.REVIEW_MINUTES));
            peer.create(once, rubric, close, 1);
            peer.create(twice, rubric, close, 2);
            for (Reviewer reviewer : reviewers) {
                peer.submit(siteUrl, reviewer.user(), List.of(once, twice));
            }
            AssignmentsUi.assertBefore(closeAt);

            // Reviewers are chosen when the assignments close.
            peer.waitUntil(closeAt);
            for (Reviewer reviewer : reviewers) {
                peer.review(siteUrl, reviewer, once, 1);
                peer.review(siteUrl, reviewer, twice, 2);
            }
            AssignmentsUi.assertBefore(endAt);
            // Signed in before the wait, as a sign in after minutes without one can be slow.
            sakai.login("instructor1");
            peer.waitUntil(endAt);

            assignments.open(siteUrl);
            assignments.assignmentAction(once, "Grade");
            Map<Reviewer, Reviewer> reviewerOf = new LinkedHashMap<>();
            for (Reviewer student : reviewers) {
                Locator row = assignments.submissionRow(student.user().username());
                List<Reviewer> found = reviewersIn(row, reviewers);
                assertEquals(1, found.size(), "One review of " + student.name());
                Reviewer reviewer = found.get(0);
                assertThat(column(row, "peerAssessmentGrade")).containsText(points(reviewer.score()));
                assertThat(column(row, "grade")).containsText(points(reviewer.score()));
                // Peer Review-Individual 1.08: the review rubric opens beside the reviewer.
                rubrics.assertPreviewOf(reviewRubric(row, reviewer.name()), reviewer.first(), reviewer.second());
                reviewerOf.put(student, reviewer);
            }

            // Peer Review-Individual 1.09-1.10: the review as its reviewer submitted it.
            Reviewer student = reviewers.get(0);
            Reviewer reviewer = reviewerOf.get(student);
            column(assignments.submissionRow(student.user().username()), "peerAssessment").locator("a")
                .filter(new Locator.FilterOptions().setHasText(reviewer.name())).click();
            assertThat(page.locator("main#content")).containsText("Reviewer:");
            assertThat(page.locator("main#content")).containsText(reviewer.user().username());
            RubricsUi.assertRated(page.locator("main#content sakai-rubric-grading, main#content sakai-rubric-student").first(),
                reviewer.first(), reviewer.second());
            sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
            assertThat(assignments.submissionRow(student.user().username())).isVisible();

            // Peer Review-Individual 1.11-1.14: the Sakai Grader shows the review beside the instructor's rubric.
            assignments.openSubmission(student.user().username());
            Locator grader = page.locator("sakai-grader");
            peer.assertReview(grader.locator("#peer-reviews"), reviewer.name(), reviewer);
            grader.locator("#grader-rubric-button").click();
            Locator grading = grader.locator("#grader-rubric-block sakai-rubric-grading");
            RubricsUi.rate(grading, 0, 2);
            RubricsUi.rate(grading, 1, 3);
            grader.locator("#grader-rubric-block > button").click();
            assertThat(page.locator("#score-grade-input")).hasValue("17");
            assignments.graderSaveAndRelease();
            assignments.graderReturnToList();
            assertThat(released(student)).hasCount(1);
            rubrics.assertPreview(column(assignments.submissionRow(student.user().username()), "grade"), 2, 3);

            // Peer Review-Individual 2.07: two reviews each, and the grade is their average until the instructor grades.
            assignments.open(siteUrl);
            assignments.assignmentAction(twice, "Grade");
            for (Reviewer reviewed : reviewers) {
                Locator row = assignments.submissionRow(reviewed.user().username());
                List<Reviewer> others = reviewers.stream().filter(r -> r != reviewed).toList();
                assertEquals(others, reviewersIn(row, reviewers), "Reviewers of " + reviewed.name());
                for (Reviewer other : others) {
                    assertThat(column(row, "peerAssessmentGrade")).containsText(points(other.score()));
                    // Peer Review-Individual 2.08: each review rubric opens beside its reviewer.
                    rubrics.assertPreviewOf(reviewRubric(row, other.name()), other.first(), other.second());
                }
                double average = others.stream().mapToInt(Reviewer::score).average().orElseThrow();
                assertThat(column(row, "grade")).containsText(points(average));
            }

            // Peer Review-Individual 2.15-2.18: the classic grader shows each review in the rubric tab.
            Reviewer classicStudent = reviewers.get(1);
            // The grader choice is a preference of the user, so it is changed for an instructor of this test only.
            sakai.login(classicGrader.username());
            sakai.setAssignmentGrader(false);
            assignments.open(siteUrl);
            assignments.assignmentAction(twice, "Grade");
            assignments.submissionRow(classicStudent.user().username()).locator("td[headers='studentname'] a").first().click();
            page.locator("[data-bs-target='#submission-rubric']").click();
            Locator rubricTab = page.locator("#submission-rubric");
            for (Reviewer other : reviewers) {
                if (other != classicStudent) {
                    peer.assertReview(rubricTab.locator("#peer-reviews"), other.name(), other);
                }
            }
            Locator classicGrading = rubricTab.locator("sakai-rubric-grading:not([is-peer-or-self])");
            RubricsUi.rate(classicGrading, 0, 1);
            RubricsUi.rate(classicGrading, 1, 4);
            assertThat(page.locator("input#grade").first()).hasValue("21");
            sakai.submitForm(() -> page.locator("#save-and-return").click());
            assertThat(page.locator("main#content")).containsText("Comments and/or grade have been saved.");
            sakai.submitForm(() -> page.locator("input[name='cancelgradesubmission1']").click());
            assertThat(released(classicStudent)).hasCount(1);
            rubrics.assertPreview(column(assignments.submissionRow(classicStudent.user().username()), "grade"), 1, 4);

            // Peer Review-Individual 1.19-1.21: the instructor's rubric in the Gradebook and for the student.
            assignments.openTool(siteUrl, "Gradebook");
            Locator filter = page.locator("#studentFilterInput");
            filter.fill(student.user().username());
            filter.press("Enter");
            Locator students = page.locator(".gb-view-grade-summary");
            assertThat(students).hasCount(1);
            students.click();
            Locator summary = page.locator(".gb-modal-dialog:visible");
            rubrics.assertPreview(summary.locator("tr.gb-summary-grade-row").filter(new Locator.FilterOptions().setHasText(once)), 2, 3);

            sakai.login(student.user().username());
            assignments.open(siteUrl);
            rubrics.assertPreview(assignments.assignmentRow(once), 2, 3);
        }
    }

    /** The reviewers named in the "Reviewed By" column of a submission, in the order of the list given. */
    private List<Reviewer> reviewersIn(Locator row, List<Reviewer> reviewers) {
        String names = column(row, "peerAssessment").innerText();
        List<Reviewer> found = new ArrayList<>();
        for (Reviewer reviewer : reviewers) {
            if (names.contains(reviewer.name())) {
                found.add(reviewer);
            }
        }
        return found;
    }

    private Locator released(Reviewer student) {
        return column(assignments.submissionRow(student.user().username()), "gradereleased").locator(".si-check");
    }
}
