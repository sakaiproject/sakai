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

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.sakaiproject.e2e.support.SakaiHelper;

/**
 * Steps of peer review shared by the Assignments tests. Students review each other only once the
 * assignment closes and the instructor grades only once the review period ends, at least ten
 * minutes later, so each test waits for a quarter of an hour.
 */
final class PeerReviewUi {

    /** Long enough to post the assignments and submit them all before they close. */
    static final int MINUTES_TO_SUBMIT = 6;
    /** The shortest review period Sakai accepts after the close date. */
    static final int REVIEW_MINUTES = 10;

    /** A student who reviews with the same ratings every time, so each review has a known score. */
    record Reviewer(SakaiHelper.TestUser user, String name, int first, int second) {
        int score() {
            return new int[] {0, 1, 2}[first] + new int[] {0, 5, 10, 15, 20}[second];
        }
    }

    private final Page page;
    private final SakaiHelper sakai;
    private final AssignmentsUi assignments;
    private final RubricsUi rubrics;

    PeerReviewUi(Page page, SakaiHelper sakai, AssignmentsUi assignments, RubricsUi rubrics) {
        this.page = page;
        this.sakai = sakai;
        this.assignments = assignments;
        this.rubrics = rubrics;
    }

    /**
     * Posts an assignment graded with a rubric whose submissions are reviewed by peers from its close
     * date for the shortest review period, as a group assignment when groups are given.
     */
    void create(String title, String rubric, LocalDateTime close, int reviews, String... groups) {
        assignments.add();
        assignments.title(title);
        assignments.instructions("<p>Review the work of your peers with the rubric.</p>");
        assignments.date("duedate", close);
        assignments.date("closedate", close);
        assignments.maxPoints(String.valueOf(RubricsUi.MAX_POINTS));
        if (groups.length > 0) {
            page.locator("#groupAssignment").check();
            Locator choices = page.locator("#selectedGroups");
            List<String> ids = new ArrayList<>();
            for (String group : groups) {
                ids.add(choices.locator("option").filter(new Locator.FilterOptions().setHasText(group)).getAttribute("value"));
            }
            choices.selectOption(ids.toArray(new String[0]));
        }
        rubrics.useRubric(rubric);
        page.locator("#usePeerAssessment").check();
        sakai.selectDate("#new_assignment_peerperiod", close.plusMinutes(REVIEW_MINUTES).format(AssignmentsUi.DATE_TIME_LOCAL));
        assertThat(page.locator("#new_assignment_peer_assessment_anon_eval")).isChecked();
        assertThat(page.locator("#new_assignment_peer_assessment_student_view_review")).isChecked();
        page.locator("#new_assignment_peer_assessment_num_reviews").fill(String.valueOf(reviews));
        sakai.typeCkEditor("new_assignment_peer_assessment_instructions", "<p>Be fair.</p>");
        assignments.post();
        assertThat(assignments.assignmentRow(title)).isVisible();
    }

    void submit(String siteUrl, SakaiHelper.TestUser student, List<String> titles) {
        sakai.login(student.username());
        for (String title : titles) {
            assignments.open(siteUrl);
            assignments.openAssignment(title);
            assignments.submissionText("<p>Answer of " + student.username() + ".</p>");
            assignments.proceedAndSubmit();
        }
    }

    /**
     * Waits until an instant a few minutes away, calling the server every minute: after minutes
     * without a request, the next sign in can take longer than the test allows.
     */
    void waitUntil(Instant time) {
        Assumptions.assumeTrue(Duration.between(Instant.now(), time).compareTo(Duration.ofMinutes(REVIEW_MINUTES + 1)) <= 0,
            () -> time + " is too far away to wait for");
        for (long left = Duration.between(Instant.now(), time).toMillis(); left > 0;
             left = Duration.between(Instant.now(), time).toMillis()) {
            page.waitForTimeout(Math.min(left, 60_000));
            page.request().get("/direct/session/current.json").dispose();
        }
    }

    /** Submits every review the reviewer was given for an assignment, all with the reviewer's ratings. */
    void review(String siteUrl, Reviewer reviewer, String title, int reviews) {
        sakai.login(reviewer.user().username());
        Locator links = reviewLinks(siteUrl, title, reviews);
        for (int left = reviews; left > 0; left--) {
            links.first().click();
            Locator form = page.locator("main#content sakai-rubric-grading");
            RubricsUi.rate(form, 0, reviewer.first());
            RubricsUi.rate(form, 1, reviewer.second());
            assertThat(page.locator("input#grade")).hasValue(String.valueOf(reviewer.score()));
            sakai.typeCkEditor("grade_submission_feedback_comment", "<p>Review by " + reviewer.name() + ".</p>");
            sakai.submitForm(() -> page.locator("#post").click());
            // A submitted review is no longer a link in the list.
            assignments.open(siteUrl);
            assertThat(links).hasCount(left - 1);
        }
    }

    /**
     * The links to the reviews of an assignment still to be done, waiting for the reviewers that
     * Sakai chooses in the background as the assignment closes.
     */
    Locator reviewLinks(String siteUrl, String title, int reviews) {
        assignments.open(siteUrl);
        Locator links = reviewLinks(title);
        for (int tries = 0; tries < 24 && links.count() < reviews; tries++) {
            page.waitForTimeout(5_000);
            assignments.open(siteUrl);
        }
        assertThat(links).hasCount(reviews);
        return links;
    }

    /** The links to the reviews of an assignment still to be done, in the assignment list shown. */
    Locator reviewLinks(String title) {
        Matcher reference = Pattern.compile("/assignment/a/[^/]+/([^&]+)")
            .matcher(assignments.assignmentRow(title).locator("a[name='asnActionLink']").first().getAttribute("href"));
        Assertions.assertTrue(reference.find(), "No reference for " + title);
        return page.locator("a[href*='doEdit_review'][href*='" + reference.group(1) + "']");
    }

    /**
     * Opens the review with a heading, the reviewer or their group, in an accordion of peer reviews
     * and checks its rubric, score and comment.
     */
    void assertReview(Locator peerReviews, String heading, Reviewer reviewer) {
        Locator item = peerReviews.locator(".accordion-item").filter(new Locator.FilterOptions()
            .setHas(page.locator(".accordion-button").filter(new Locator.FilterOptions().setHasText(heading))));
        item.locator(".accordion-button").click();
        Locator body = item.locator(".accordion-collapse");
        assertThat(body).isVisible();
        RubricsUi.assertRated(body.locator("sakai-rubric-student"), reviewer.first(), reviewer.second());
        assertThat(body).containsText(points(reviewer.score()));
        assertThat(body).containsText("Review by " + reviewer.name() + ".");
    }

    /**
     * A cell of a submission row by its column. The cells of the peer review columns, which follow
     * the status, do not name their column heading.
     */
    static Locator column(Locator row, String heading) {
        return switch (heading) {
            case "peerAssessment" -> row.locator("td[headers='status'] + td");
            case "peerAssessmentGrade" -> row.locator("td[headers='status'] + td + td");
            default -> row.locator("td[headers='" + heading + "']");
        };
    }

    /**
     * The rubric button beside a reviewer in the "Reviewed By" column of a submission row, holding the
     * review as that reviewer submitted it.
     */
    static Locator reviewRubric(Locator row, String reviewer) {
        return column(row, "peerAssessment").locator("a").filter(new Locator.FilterOptions().setHasText(reviewer))
            .locator("xpath=following-sibling::sakai-rubric-student-button[1]");
    }

    /** A score as the submissions list (16.50, 22.00) or the graders (16.5, 22) show it. */
    static Pattern points(double score) {
        String[] parts = String.format(Locale.ROOT, "%.2f", score).split("\\.");
        String decimals = parts[1].replaceAll("0+$", "");
        // Playwright runs the pattern as a JavaScript one, which has no quoting with \Q and \E.
        return Pattern.compile("\\b" + parts[0] + (decimals.isEmpty() ? "(\\.0+)?" : "\\." + decimals + "0*") + "(?![.\\d])");
    }
}
