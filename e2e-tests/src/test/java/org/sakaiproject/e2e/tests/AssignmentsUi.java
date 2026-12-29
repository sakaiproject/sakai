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

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.SelectOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.sakaiproject.e2e.support.SakaiHelper;

/** Shared steps for creating, submitting and grading assignments in the Assignments tool. */
final class AssignmentsUi {

    static final String TOOL_ID = "sakai\\.assignment\\.grades";
    /** Values of the submission type options of the assignment form. */
    static final String INLINE_ONLY = "1";
    static final String ATTACHMENTS_ONLY = "2";
    static final String NON_ELECTRONIC = "4";

    private static final double OPEN_TIMEOUT = 15_000;
    static final DateTimeFormatter DATE_TIME_LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private final Page page;
    private final SakaiHelper sakai;
    private final Map<String, String> assignmentResetUrls = new HashMap<>();

    AssignmentsUi(Page page, SakaiHelper sakai) {
        this.page = page;
        this.sakai = sakai;
        // New accounts get the welcome tutorial at an unpredictable moment, on top of the tool,
        // so close it whenever it shows up instead of only right after logging in.
        // Closing one step opens the next, so mark the tutorial as seen and drop its tips.
        page.addLocatorHandler(page.locator(".sakai-tutorial"), overlay -> page.evaluate("() => {"
            + " try { localStorage.setItem('tutorialFlagSet', 'true'); sessionStorage.setItem('tutorialFlagSet', 'true'); } catch (e) { }"
            + " document.querySelectorAll('.sakai-tutorial, .qtip-overlay').forEach(e => e.remove());"
            + "}"));
    }

    /**
     * An account outside the course roster is never rewritten by the provider refresh, which
     * briefly removes promoted members and can leave them with a cached permission denial.
     * The account is removed again if it cannot join the site.
     */
    SakaiHelper.TestUser newMember(String siteUrl, String prefix, String role) {
        return newMember(siteUrl, prefix, role, "E2E");
    }

    /** As {@link #newMember(String, String, String)}, with a first name that tells the account apart in name lists. */
    SakaiHelper.TestUser newMember(String siteUrl, String prefix, String role, String firstName) {
        return newMember(siteUrl, prefix, role, firstName, "Test");
    }

    /** As {@link #newMember(String, String, String, String)}, with a last name too. */
    SakaiHelper.TestUser newMember(String siteUrl, String prefix, String role, String firstName, String lastName) {
        SakaiHelper.TestUser user = sakai.createUser(prefix, firstName, lastName);
        try {
            sakai.addMember(siteUrl, user.username(), role);
        } catch (RuntimeException e) {
            try {
                user.close();
            } catch (RuntimeException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw e;
        }
        return user;
    }

    /** Opens a tool of the site by the name shown in the site menu. */
    void openTool(String siteUrl, String toolName) {
        page.navigate(siteUrl);
        assertThat(page.locator("li.site-list-item.is-current-site").first())
            .isAttached(new LocatorAssertions.IsAttachedOptions().setTimeout(OPEN_TIMEOUT));
        sakai.toolClick(toolName);
    }

    /** Opens the Assignments tool on its landing page, the assignment list. */
    void open(String siteUrl) {
        page.navigate(assignmentResetUrls.computeIfAbsent(siteUrl, this::assignmentResetUrl));
        assertThat(heading().filter(new Locator.FilterOptions().setHasText("Assignments")))
            .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(OPEN_TIMEOUT));
    }

    /** Only the placement URL is shared across logins. Reset the tool on every visit. */
    private String assignmentResetUrl(String siteUrl) {
        page.navigate(siteUrl);
        Locator tool = page.locator("li.site-list-item.is-current-site a:has(.si-sakai-assignment-grades)").first();
        assertThat(tool).isAttached(new LocatorAssertions.IsAttachedOptions().setTimeout(OPEN_TIMEOUT));
        return tool.getAttribute("href").replace("/tool/", "/tool-reset/");
    }

    /** The links in the tool menu (Add, Assignments by Student, Options...). */
    Locator toolMenu() {
        return page.locator("main#content .navIntraTool a");
    }

    /** Follows a link of the tool menu by its exact text. */
    void menu(String name) {
        toolMenu().filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*" + literal(name) + "\\s*$")))
            .first().click();
        page.waitForLoadState();
    }

    /** Escapes a text for a regular expression; Playwright runs it as JavaScript, which has no Pattern.quote syntax. */
    static String literal(String text) {
        return text.replaceAll("[\\\\^$.|?*+()\\[\\]{}]", "\\\\$0");
    }

    /** The heading of the current page of the tool. */
    Locator heading() {
        return page.locator("main#content h1:not(.skip)");
    }

    /** The blue information banners of the tool, such as the message of an empty list. */
    Locator infoBanners() {
        return page.locator("main#content .sak-banner-info:visible");
    }

    /** The alert shown at the top of the assignment form when it is rejected. */
    Locator formAlert() {
        return page.locator("#generalAlert");
    }

    // ---- Assignment list -------------------------------------------------------------------

    /** The row of an assignment in the list, matched by its whole title. */
    Locator assignmentRow(String title) {
        return page.locator("#assignments-list tbody tr")
            .filter(new Locator.FilterOptions().setHas(titleLink(title)));
    }

    /** The title link; the action links of the same cell also hold the title, after the action. */
    private Locator titleLink(String title) {
        return page.locator("td[headers='title'] a")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*" + literal(title) + "\\s*$")));
    }

    /** A cell of a row of the assignment list, by the id of its column header (dueDate, status...). */
    Locator cell(String title, String column) {
        return assignmentRow(title).locator("td[headers='" + column + "']");
    }

    /** Opens an assignment from the list, as an instructor or as a student. */
    void openAssignment(String title) {
        titleLink(title).first().click();
        page.waitForLoadState();
    }

    /** Follows a link under the title of an assignment in the list (Edit, Duplicate, Grade...). */
    void assignmentAction(String title, String action) {
        // Each link also holds the title of the assignment as hidden text for screen readers.
        assignmentRow(title).locator(".itemAction a")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*" + literal(action) + "\\b")))
            .first().click();
        page.waitForLoadState();
    }

    // ---- Assignment form -------------------------------------------------------------------

    /** Opens an empty assignment form from the tool menu. */
    void add() {
        menu("Add");
        assertThat(page.locator("#new_assignment_title")).isVisible();
    }

    void title(String title) {
        page.locator("#new_assignment_title").fill(title);
    }

    void instructions(String html) {
        sakai.typeCkEditor("new_assignment_instructions", html);
    }

    /** The current time in the timezone of the signed-in user, which the date pickers use. */
    LocalDateTime now() {
        ZoneId zone = ZoneId.of((String) page.evaluate("() => portal.user.timezone"));
        return LocalDateTime.now(zone).withSecond(0).withNano(0);
    }

    /**
     * The instant of a time of the signed-in user's timezone, such as a due date they set.
     * The date picker only takes local times, so a test is skipped when its time is repeated
     * or missing because the clock changes.
     */
    java.time.Instant instant(LocalDateTime time) {
        ZoneId zone = ZoneId.of((String) page.evaluate("() => portal.user.timezone"));
        org.junit.jupiter.api.Assumptions.assumeTrue(zone.getRules().getValidOffsets(time).size() == 1,
            () -> time + " is not a single instant in " + zone + " because the clock changes");
        return time.atZone(zone).toInstant();
    }

    /** Fails when the steps that must happen before an instant, such as a due date, took too long. */
    static void assertBefore(java.time.Instant time) {
        org.junit.jupiter.api.Assertions.assertTrue(java.time.Instant.now().isBefore(time),
            "The steps before " + time + " took too long for the test to be meaningful");
    }

    /** Saves dates that put an existing assignment past its due date. */
    void postWithPastDueDate(LocalDateTime due, LocalDateTime close) {
        date("duedate", due);
        date("closedate", close);
        formButton("post");
        assertThat(formAlert()).containsText("Assignment due date set to be in the past");
        post();
    }

    /** Sets a date picker of the form: opendate, duedate, closedate... */
    void date(String picker, LocalDateTime value) {
        sakai.selectDate("#" + picker, value.format(DATE_TIME_LOCAL));
    }

    void gradeScale(String label) {
        page.locator("#new_assignment_grade_type").selectOption(new SelectOption().setLabel(label));
    }

    void maxPoints(String points) {
        page.locator("#new_assignment_grade_points").fill(points);
    }

    void submissionType(String label) {
        page.locator("#subType").selectOption(new SelectOption().setLabel(label));
    }

    void assignToSite() {
        page.locator("#site").check();
    }

    /** Sets a checkbox of the form, by its id, to the given state. */
    void option(String id, boolean checked) {
        page.locator("#" + id).setChecked(checked);
    }

    /** Clicks a button at the bottom of the form (Post, Save Draft, Preview, Cancel) and waits for the next page. */
    void formButton(String name) {
        sakai.submitForm(() -> page.locator("input[type='button'][name='" + name + "']:visible").first().click());
    }

    /** Posts the form and waits for the assignment list. */
    void post() {
        formButton("post");
        assertThat(page.locator("#assignments-list")).isVisible();
    }

    /**
     * Creates and posts a graded assignment worth 10 points through the form, open from now
     * and due in a week, and leaves the browser on the assignment list.
     */
    void createAssignment(String title) {
        add();
        title(title);
        instructions("<p>Instructions for " + title + ".</p>");
        maxPoints("10");
        assignToSite();
        post();
        assertThat(assignmentRow(title)).hasCount(1);
    }

    /** Creates and posts an assignment worth 10 points with the given submission type, outside the Gradebook. */
    void createAssignment(String title, String submissionType) {
        add();
        title(title);
        instructions("<p>Instructions for " + title + ".</p>");
        submissionType(submissionType);
        maxPoints("10");
        option("new_assignment_send_to_gradebook", false);
        assignToSite();
        post();
        assertThat(assignmentRow(title)).hasCount(1);
    }

    // ---- Student submission ----------------------------------------------------------------

    static final String SUBMISSION_TEXT = "Assignment.view_submission_text";

    /** Replaces the inline text of the submission. */
    void submissionText(String html) {
        sakai.typeCkEditor(SUBMISSION_TEXT, html);
    }

    /** The inline text of the submission as the editor holds it. */
    String submissionText() {
        page.waitForFunction("id => window.CKEDITOR?.instances[id]?.status === 'ready'", SUBMISSION_TEXT);
        return (String) page.evaluate("id => window.CKEDITOR.instances[id].getData()", SUBMISSION_TEXT);
    }

    /** A small PDF file with the given name. */
    static FilePayload pdf(String name) {
        String body = "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n"
            + "2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n"
            + "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>>endobj\n"
            + "trailer<</Root 1 0 R>>\n%%EOF\n";
        return new FilePayload(name, "application/pdf", body.getBytes(StandardCharsets.US_ASCII));
    }

    static FilePayload textFile(String name, String text) {
        return new FilePayload(name, "text/plain", text.getBytes(StandardCharsets.UTF_8));
    }

    /** Uploads a file to the submission; the page reloads with the file in the attachment list. */
    void attach(FilePayload file) {
        page.locator("#clonableUpload").setInputFiles(file);
        assertThat(page.locator("#attachmentspanel a").filter(new Locator.FilterOptions().setHasText(file.name)).first())
            .isVisible();
    }

    /** Clicks a button of the page by its text and waits for the next page. */
    void button(String text) {
        sakai.submitForm(() -> page.locator("main#content").locator("input[type='button'], input[type='submit']")
            .filter(new Locator.FilterOptions().setVisible(true))
            .and(page.locator("[value='" + text + "']")).first().click());
    }

    /** Clicks Proceed and then Submit on the confirmation page. */
    void proceedAndSubmit() {
        button("Proceed");
        assertThat(page.locator("main#content")).containsText(SUBMIT_CONFIRM_ALERT);
        button("Submit");
        assertThat(page.locator("main#content")).containsText("You have successfully submitted your work.");
    }

    static final String SUBMIT_CONFIRM_ALERT = "If you are ready to submit the completed assignment, click \"Submit\". "
        + "Otherwise, click \"Edit\" and you will then be able to make any changes or save it as a draft.";

    /** Follows the Back to list link of a confirmation page. */
    void backToList() {
        page.getByRole(com.microsoft.playwright.options.AriaRole.LINK, new Page.GetByRoleOptions().setName("Back to list"))
            .or(page.locator("input[type='button'][value='Back to list'], input[type='submit'][value='Back to list']"))
            .first().click();
        page.waitForLoadState();
        assertThat(page.locator("#assignments-list")).isVisible();
    }

    /** The actions of the History of a submission, oldest first: "saved draft", "submitted"... */
    List<String> history() {
        Locator cell = page.locator("main#content tr").filter(new Locator.FilterOptions()
            .setHas(page.locator("th").filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*History\\s*$")))))
            .locator("td").first();
        List<String> actions = new ArrayList<>();
        Matcher matcher = Pattern.compile("\\)\\s+(saved draft|submitted|returned|resubmitted)\\b").matcher(cell.innerText());
        while (matcher.find()) {
            actions.add(matcher.group(1));
        }
        return actions;
    }

    // ---- Grading ---------------------------------------------------------------------------

    /** The row of a student in the submission list of an assignment. */
    Locator submissionRow(String username) {
        return page.locator("main#content tr").filter(new Locator.FilterOptions()
            .setHas(page.locator("td[headers='studentname']").filter(new Locator.FilterOptions().setHasText(username))));
    }

    /** Opens the submission of a student from the submission list, in the grader. */
    void openSubmission(String username) {
        submissionRow(username).locator("td[headers='studentname'] a").first().click();
        assertThat(graderStudent()).containsText(username);
    }

    /** The name of the student the grader shows. */
    Locator graderStudent() {
        return page.locator("sakai-grader h2#grader-label");
    }

    /** Shows another student in the grader through its student selector. */
    void graderSelect(String username) {
        String value = page.locator("#grader-submitter-select option")
            .filter(new Locator.FilterOptions().setHasText(username)).getAttribute("value");
        page.locator("#grader-submitter-select").selectOption(value);
        assertThat(graderStudent()).containsText(username);
    }

    /** Moves the grader to the next student. */
    void graderNext() {
        String before = graderStudent().innerText();
        page.locator("#grader-navigator button[aria-label='View the next submission']").click();
        assertThat(graderStudent()).not().hasText(before);
    }

    /** The students the grader can move between. */
    Locator graderStudents() {
        return page.locator("#grader-submitter-select option");
    }

    /** Types a grade in the grader, which reads it on key presses. */
    void graderGrade(String grade) {
        Locator input = page.locator("#score-grade-input");
        input.fill("");
        input.pressSequentially(grade);
        assertThat(input).hasValue(grade);
    }

    /** Saves the grade and comments of the grader without releasing them. */
    void graderSave() {
        whileSavingGrade(() -> page.locator("#grader-save-button").click());
    }

    void graderSaveAndRelease() {
        whileSavingGrade(() -> page.locator("sakai-grader button[name='return']").click());
    }

    /** Writes the feedback comment of the grader and clicks Done, which saves it. */
    void graderFeedbackComment(String html) {
        page.locator("#grader-feedback-button").click();
        sakai.typeCkEditor("grader-feedback-comment", html);
        whileSavingGrade(() -> page.locator("#grader-feedback-comment-save").click());
    }

    void graderPrivateNotes(String html) {
        page.locator("#grader-private-notes-button").click();
        assertThat(page.locator("#private-notes-block")).containsText(
            "Add notes for yourself and other instructors. Students will NOT be able to see these.");
        sakai.typeCkEditor("grader-private-notes", html);
        // The feedback save banner can disappear above Done while the editor is open.
        Locator done = page.locator("#grader-private-notes-save");
        assertThat(done).isVisible();
        whileSavingGrade(() -> done.press("Enter"));
    }

    /**
     * Runs an action that saves in the grader and waits until the grader has read the answer,
     * when it no longer counts the saved changes as unsaved.
     */
    private void whileSavingGrade(Runnable action) {
        Response saved = page.waitForResponse(response -> response.url().contains("/direct/assignment/setGrade.json")
                || (!response.ok() && response.url().contains("/rubric-evaluations")
                        && !response.request().method().equals("GET")), action);
        assertTrue(saved.ok(), () -> saved.request().method() + " " + saved.url() + " returned " + saved.status());
        page.waitForFunction("() => { const grader = document.querySelector('sakai-grader');"
            + " return grader && !grader._saving && !grader.inert; }");
    }

    /** Sets "Navigate between students with submissions only" in the settings of the grader. */
    void graderSubmissionsOnly(boolean only) {
        page.locator("#grader-settings-link").click();
        Locator settings = page.locator("#grader-settings");
        assertThat(settings).isVisible();
        settings.getByLabel("Navigate between students with submissions only").setChecked(only);
        settings.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Done")).click();
        assertThat(settings).isHidden();
    }

    /** Leaves the grader for the submission list. */
    void graderReturnToList() {
        page.locator("#grader-navigator button").filter(new Locator.FilterOptions().setHasText("Return to List")).click();
        page.waitForLoadState();
        assertThat(page.locator("td[headers='studentname']").first()).isVisible();
    }

    /**
     * Uses "Assign this grade to participants without" on the submission list, for participants
     * without a grade (notGrade) or without a submission (notSubmit).
     */
    void defaultGrade(String without, String grade) {
        Locator form = page.locator("#defaultGradeForm");
        form.locator("input[name='" + without + "']").check();
        form.locator("#defaultGrade_2").fill(grade);
        sakai.submitForm(() -> form.locator("input[name='apply']").click());
    }

    /**
     * Downloads the archive of the submission list with the given options of Download All
     * (studentSubmissionText, studentSubmissionAttachment, gradeFile, feedbackTexts,
     * feedbackComments, feedbackAttachments), or with all of them when none is given.
     */
    java.nio.file.Path downloadAll(java.nio.file.Path target, String... choices) {
        page.getByRole(com.microsoft.playwright.options.AriaRole.LINK,
            new Page.GetByRoleOptions().setName("Download All").setExact(true)).click();
        Locator selectAll = page.locator("#selectall");
        assertThat(selectAll).isVisible();
        if (choices.length == 0) {
            selectAll.check();
        } else {
            selectAll.uncheck();
            page.locator("input[name='choices']").evaluateAll("boxes => boxes.forEach(b => b.checked = false)");
            for (String choice : choices) {
                page.locator("#" + choice).check();
            }
        }
        page.waitForDownload(() -> page.locator("#downloadButton").click()).saveAs(target);
        return target;
    }

    /** Uploads an archive with every option of Upload All, releasing what it holds or not. */
    void uploadAll(java.nio.file.Path archive, boolean release) {
        page.getByRole(com.microsoft.playwright.options.AriaRole.LINK,
            new Page.GetByRoleOptions().setName("Upload All").setExact(true)).click();
        page.locator("#file").setInputFiles(archive);
        page.locator("#selectall").check();
        page.locator(release ? "#release_true" : "#release_false").check();
        sakai.submitForm(() -> page.locator("#uploadButton").click());
        assertThat(page.locator("td[headers='studentname']").first()).isVisible();
    }

    /**
     * Adds feedback inside the submission text with "Add Feedback" and "Done", which saves it;
     * text between double curly braces shows to the student as a comment.
     */
    void graderInlineFeedback(String html) {
        Locator buttons = page.locator("sakai-grader button.inline-feedback-button");
        buttons.filter(new Locator.FilterOptions().setHasText("Add Feedback")).click();
        sakai.typeCkEditor("grader-inline-feedback-editor", html);
        whileSavingGrade(() -> buttons.filter(new Locator.FilterOptions().setHasText("Done")).click());
    }

    /** Clicks Release Grades on the submission list. */
    void releaseGrades() {
        page.waitForLoadState();
        sakai.submitForm(() -> page.locator("#releaseGrades").click());
    }
}
