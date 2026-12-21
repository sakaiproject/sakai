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
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FilePayload;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import org.sakaiproject.e2e.support.SakaiHelper;

/** Steps of the Rubrics - Samigo tests: tests whose questions are graded with a rubric, and grading them. */
final class SamigoRubricsUi {

    /** Every feedback component, by its checkbox id on the settings of a draft. */
    private static final List<String> DRAFT_COMPONENTS = List.of("1", "3", "9", "2", "4", "6", "7", "5", "8");

    /** How a criterion comment is formatted: typed as is, or in bold with the editor button or in italics with Ctrl+I. */
    enum Format { PLAIN, BOLD_BUTTON, ITALIC_KEYS }

    private final Page page;
    private final SakaiHelper sakai;
    private final SamigoUi samigo;
    private final RubricsUi rubrics;

    SamigoRubricsUi(Page page, SakaiHelper sakai) {
        this.page = page;
        this.sakai = sakai;
        this.samigo = new SamigoUi(page, sakai);
        this.rubrics = new RubricsUi(page);
    }

    SamigoUi samigo() {
        return samigo;
    }

    RubricsUi rubrics() {
        return rubrics;
    }

    // ---- Authoring -------------------------------------------------------------------------

    /** Adds an essay question to part 1, graded with a rubric, optionally letting graders adjust each criterion. */
    void addEssay(String text, String points, String rubric, boolean adjustScores) {
        addRubricQuestion("Short Answer/Essay", text, points, rubric, adjustScores, false);
    }

    /**
     * Adds a question of a type that can use a rubric to part 1, graded with a rubric, with its options:
     * letting graders adjust each criterion, and hiding the rubric preview from students.
     */
    void addRubricQuestion(String type, String text, String points, String rubric, boolean adjustScores, boolean hidePreview) {
        samigo.startQuestion(1, type);
        samigo.points(points);
        samigo.questionText(text);
        rubrics.useRubric(rubric);
        page.locator("input[name='rbcs-config-fineTunePoints']").setChecked(adjustScores);
        page.locator("input[name='rbcs-config-hideStudentPreview']").setChecked(hidePreview);
        samigo.saveQuestion();
    }

    /** In an open question form, checks the rubric it is graded with and the rubric options. */
    void assertRubricOptions(String rubric, boolean adjustScores, boolean hidePreview) {
        assertThat(page.locator("sakai-rubric-association #do-associate-radio")).isChecked();
        Locator list = page.locator("select[name='rbcs-rubricslist']");
        // Each option is the rubric title followed by its points, e.g. "Rubric A (22 Points)".
        assertThat(list.locator("option:checked")).containsText(rubric + " (");
        assertChecked(page.locator("input[name='rbcs-config-fineTunePoints']"), adjustScores);
        assertChecked(page.locator("input[name='rbcs-config-hideStudentPreview']"), hidePreview);
    }

    private static void assertChecked(Locator box, boolean checked) {
        if (checked) {
            assertThat(box).isChecked();
        } else {
            assertThat(box).not().isChecked();
        }
    }

    /** Publishes the open draft on one page, with every feedback component shown once the student submits. */
    void publishWithFeedback(String title) {
        samigo.openSettings();
        samigo.singlePage();
        samigo.settingsRadio("feedbackDelivery", "4");
        samigo.settingsRadio("feedbackComponentOption", "2");
        for (String box : DRAFT_COMPONENTS) {
            page.locator("[id='assessmentSettingsAction:feedbackCheckbox" + box + "']").check();
        }
        samigo.saveSettingsAndPublish();
        samigo.confirmPublish(title);
    }

    // ---- Student -----------------------------------------------------------------------------

    /** Takes the test as the signed-in student, writing an answer to each essay, and submits it. */
    void submit(String siteUrl, String title) {
        samigo.open(siteUrl);
        samigo.begin(title);
        Locator answers = page.locator("#takeAssessmentForm .samigo-question-callout textarea");
        for (int i = 0; i < answers.count(); i++) {
            answers.nth(i).fill("Answer " + (i + 1));
        }
        samigo.submitForGrading();
    }

    /** Opens the feedback of the signed-in student's submission and waits for the rubric of each question. */
    Locator openFeedback(String siteUrl, int questions) {
        samigo.open(siteUrl);
        // The statistics link of the row also opens the review, with the histogram.
        page.locator("[id='selectIndexForm:reviewTable'] a[onclick*='reviewAssessment']:not([id$=':histogram'])").first().click();
        Locator feedback = page.locator(".portletBody");
        // Each rubric is drawn once it and the student's evaluation are fetched.
        assertThat(feedback.locator("sakai-rubric-student:has(.criterion-title)")).hasCount(questions);
        return feedback;
    }

    /** The rubric of a question, counted from 0, in the student's feedback. */
    Locator feedbackRubric(int question) {
        return page.locator(".portletBody sakai-rubric-student").nth(question);
    }

    /** Checks the comment the student sees for a criterion, counted from 0, with its formatting. */
    static void assertFeedbackComment(Locator rubric, int criterion, String text, Format format) {
        Locator body = rubric.locator("sakai-rubric-student-comment").nth(criterion).locator(".rubric-comment-body");
        Locator formatted = switch (format) {
            case PLAIN -> body;
            case BOLD_BUTTON -> body.locator("strong");
            case ITALIC_KEYS -> body.locator("em");
        };
        assertThat(formatted.first()).containsText(text);
        if (format == Format.PLAIN) {
            assertThat(body.locator("strong, em, b, i")).hasCount(0);
        }
    }

    /** Checks only the text of the comment the student sees for a criterion, counted from 0, whatever its formatting. */
    static void assertFeedbackCommentText(Locator rubric, int criterion, String text) {
        assertThat(rubric.locator("sakai-rubric-student-comment").nth(criterion).locator(".rubric-comment-body"))
            .containsText(text);
    }

    /** Checks the points the student sees for each criterion, in order. */
    static void assertFeedbackPoints(Locator rubric, String... points) {
        Locator shown = rubric.locator(".points-display");
        assertThat(shown).hasCount(points.length);
        for (int i = 0; i < points.length; i++) {
            // hasText ignores the white space around the number.
            assertThat(shown.nth(i)).hasText(points[i]);
        }
    }

    // ---- Grading -----------------------------------------------------------------------------

    /** Opens a student's submission from the scores of a published test. */
    void openSubmission(String siteUrl, String title, SakaiHelper.TestUser student) {
        openSubmissionWithoutRubric(siteUrl, title, student);
        assertThat(page.locator("sakai-rubric-grading").first()).isAttached();
    }

    /** Opens a student's submission from the scores of a published test whose questions use no rubric. */
    void openSubmissionWithoutRubric(String siteUrl, String title, SakaiHelper.TestUser student) {
        samigo.open(siteUrl);
        samigo.publishedAssessmentRow(title).locator("a[id$=':authorIndexToScore1']").first().click();
        // The link with the student's name; the other link of the row that names the student deletes the attempt.
        studentRow(student).locator("a[onclick*='studentid']:not(.sam-scoretable-deleteattempt)").click();
        assertThat(page.locator("input[type='submit'][id$=':save']")).isVisible();
    }

    private Locator studentRow(SakaiHelper.TestUser student) {
        return page.locator("tr").filter(new Locator.FilterOptions().setHasText(student.username()));
    }

    /** Opens the Grading Rubric tab of a question, counted from 0, and returns its rubric. */
    Locator gradingRubric(int question) {
        page.locator("a.nav-link[href^='#rubric']").nth(question).click();
        Locator rubric = page.locator("sakai-rubric-grading").nth(question);
        assertThat(rubric.locator(".criterion-ratings").first()).isVisible();
        return rubric;
    }

    /** Overrides the points of a criterion, counted from 0, in a rubric that lets graders adjust them. */
    static void adjust(Locator rubric, int criterion, String points) {
        Locator field = rubric.locator("input.fine-tune-points").nth(criterion);
        field.fill(points);
        assertThat(field).hasValue(points);
    }

    /** Adjusts the points of a criterion, counted from 0, checking the value the field then shows against a pattern. */
    static void adjust(Locator rubric, int criterion, String points, Pattern shown) {
        Locator field = rubric.locator("input.fine-tune-points").nth(criterion);
        field.fill(points);
        assertThat(field).hasValue(shown);
    }

    /** Adjusts the points of a criterion, counted from 0, and waits for the rubric to save them. */
    void adjustAndSave(Locator rubric, int criterion, String points) {
        page.waitForResponse(response -> savesAdjustedPoints(response, points), () -> adjust(rubric, criterion, points));
    }

    /**
     * Adjusts the points of a criterion as typed, checking the value the field then shows against a pattern, and
     * waits for the rubric to save them as it read them (e.g. 12.3 for 12,3).
     */
    void adjustAndSave(Locator rubric, int criterion, String points, Pattern shown, String saved) {
        page.waitForResponse(response -> savesAdjustedPoints(response, saved), () -> adjust(rubric, criterion, points, shown));
    }

    /** Whether a response is the save of an evaluation with a criterion adjusted to the given points. */
    private static boolean savesAdjustedPoints(Response response, String points) {
        return isEvaluationSave(response) && response.request().postData().contains("\"points\":" + points + ",")
            && response.request().postData().contains("\"pointsAdjusted\":true");
    }

    private static boolean isEvaluationSave(Response response) {
        return response.url().contains("/rubric-evaluations") && !"GET".equals(response.request().method())
            && response.request().postData() != null;
    }

    /** The total of a rubric being filled in. */
    static Locator total(Locator rubric) {
        return rubric.locator("#sakai-rubrics-total-points");
    }

    /**
     * Writes the comment of a criterion, counted from 0, formatting it as asked. Each paragraph after the
     * first is typed after pressing Enter.
     */
    void comment(Locator rubric, int criterion, Format format, String... paragraphs) {
        Locator comment = rubric.locator("sakai-rubric-grading-comment").nth(criterion);
        comment.locator("button[data-bs-toggle='dropdown']").click();
        Locator body = comment.frameLocator("iframe").locator("body");
        assertThat(body).isVisible();
        // Empty the editor rather than selecting and deleting its text: CKEditor can keep the formatting of
        // the deleted text at the caret, and the Bold button or Ctrl+I would then turn that formatting off.
        body.evaluate("body => body.innerHTML = '<p><br></p>'");
        body.click();
        switch (format) {
            case BOLD_BUTTON -> comment.locator(".cke_button__bold").click();
            case ITALIC_KEYS -> page.keyboard().press("Control+I");
            default -> { }
        }
        for (int i = 0; i < paragraphs.length; i++) {
            if (i > 0) {
                page.keyboard().press("Enter");
            }
            page.keyboard().insertText(paragraphs[i]);
        }
        switch (format) {
            case BOLD_BUTTON -> assertThat(body.locator("strong").first()).containsText(paragraphs[0].strip());
            case ITALIC_KEYS -> assertThat(body.locator("em").first()).containsText(paragraphs[0].strip());
            default -> assertThat(body.locator("strong, em, b, i")).hasCount(0);
        }
        // The editor saves the comment as a draft when it loses the focus, a moment after Done. Wait for it,
        // or it can land after Update publishes the evaluation and turn it back into a draft (SAK-53294).
        // Earlier saves of the same evaluation, such as adjusted points, must not be taken for it.
        String last = paragraphs[paragraphs.length - 1].strip();
        page.waitForResponse(response -> isEvaluationSave(response) && response.request().postData().contains(last),
            () -> comment.locator(".buttons button").click());
        assertThat(comment.locator("i.bi-chat-fill")).isVisible();
    }

    /**
     * Pastes formatted text into the comment of a criterion, counted from 0, as a paste from the clipboard does,
     * and returns the comment that is saved.
     */
    String pasteComment(Locator rubric, int criterion, String html) {
        Locator comment = rubric.locator("sakai-rubric-grading-comment").nth(criterion);
        comment.locator("button[data-bs-toggle='dropdown']").click();
        Locator body = comment.frameLocator("iframe").locator("body");
        assertThat(body).isVisible();
        body.click();
        body.evaluate("(body, html) => {"
            + " const data = new DataTransfer();"
            + " data.setData('text/html', html);"
            + " data.setData('text/plain', body.ownerDocument.createRange().createContextualFragment(html).textContent);"
            + " body.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));"
            + "}", html);
        // The first run of text of the pasted HTML tells its save apart from earlier saves of the evaluation.
        String text = html.replaceAll("<[^>]+>", "\n").strip().split("\n")[0];
        Response saved = page.waitForResponse(response -> isEvaluationSave(response)
                && response.request().postData().contains(text),
            () -> comment.locator(".buttons button").click());
        assertThat(comment.locator("i.bi-chat-fill")).isVisible();
        return saved.request().postData();
    }

    /** The comment box of a question, counted from 0; the first box of the page is the comment on the whole test. */
    Locator questionComment(int question) {
        return page.locator("textarea.awesomplete").nth(question + 1);
    }

    /** Attaches a text file to a question, counted from 0, through the file picker, which reloads the page. */
    void attach(int question, String name) {
        // Once a question has files, its button becomes Add/Remove Attachments.
        page.locator("input[id$=':addAttachments'], input[id$=':addRemoveAttachments']").nth(question).click();
        page.locator("input#upload").setInputFiles(new FilePayload(name, "text/plain",
            ("Notes in " + name).getBytes(StandardCharsets.UTF_8)));
        assertThat(page.locator("body")).containsText(name);
        page.locator("#attachButton").click();
        assertThat(page.locator("sakai-rubric-grading").first()).isAttached();
        assertThat(page.locator(".portletBody a").filter(new Locator.FilterOptions().setHasText(name))).isVisible();
    }

    /** Saves the grading of the submission. */
    void update() {
        sakai.submitForm(() -> page.locator("input[type='submit'][id$=':save']").click());
        assertThat(page.locator("sakai-rubric-grading").first()).isAttached();
    }

    // ---- Grading by question ------------------------------------------------------------

    /** Opens the Questions view of a published test's scores, on its first question. */
    void openQuestionScores(String siteUrl, String title) {
        samigo.open(siteUrl);
        samigo.publishedAssessmentRow(title).locator("a[id$=':authorIndexToScore1']").first().click();
        page.locator("[id$='questionScoresMenuLink'] a").click();
        assertThat(page.locator("[id='editTotalResults:save']")).isVisible();
    }

    /** Moves the Questions view to a question, counted from 1. */
    void showQuestion(int number) {
        page.locator("a[title='Go to Question Scores Page']")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*Q" + number + "\\s*$"))).click();
        assertThat(page.locator(".portletBody")).containsText("Question " + number);
        assertThat(page.locator("[id='editTotalResults:save']")).isVisible();
    }

    /** A student's row in the Questions view. */
    Locator questionRow(SakaiHelper.TestUser student) {
        return page.locator("[id='editTotalResults:questionScoreTable'] > tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(student.username()));
    }

    /** Opens the rubric dialog of a student's answer and returns its rubric. */
    Locator openRubricDialog(SakaiHelper.TestUser student) {
        questionRow(student).locator("a[onclick^='initRubricDialogWrapper']").click();
        Locator rubric = rubricDialog().locator("sakai-rubric-grading");
        assertThat(rubric.locator(".criterion-ratings").first()).isVisible();
        return rubric;
    }

    private Locator rubricDialog() {
        return page.locator(".ui-dialog").filter(new Locator.FilterOptions().setVisible(true));
    }

    /** Closes the rubric dialog with Done, which copies the rubric total to the student's score. */
    void closeRubricDialog(SakaiHelper.TestUser student, String score) {
        // A score is a number: only its decimal point needs escaping (\Q...\E does not work in the browser).
        closeRubricDialog(student, Pattern.compile("^" + score.replace(".", "\\.") + "$"));
    }

    /** Closes the rubric dialog with Done, checking the score it copies into the student's row against a pattern. */
    void closeRubricDialog(SakaiHelper.TestUser student, Pattern score) {
        // Done is the first button of the dialog, before Cancel.
        rubricDialog().locator(".ui-dialog-buttonpane button").first().click();
        assertThat(rubricDialog()).hasCount(0);
        assertThat(questionRow(student).locator("input[id$=':qscore']")).hasValue(score);
    }

    /** The comment box of a student's answer in the Questions view. */
    Locator answerComment(SakaiHelper.TestUser student) {
        return questionRow(student).locator("textarea[name^='editTotalResults:questionScoreTable']");
    }

    /** Attaches a text file to a student's answer in the Questions view, through the file picker. */
    void attachToAnswer(SakaiHelper.TestUser student, String name) {
        questionRow(student).locator("input[type='submit'][value$='Attachments']").click();
        page.locator("input#upload").setInputFiles(new FilePayload(name, "text/plain",
            ("Notes in " + name).getBytes(StandardCharsets.UTF_8)));
        assertThat(page.locator("body")).containsText(name);
        page.locator("#attachButton").click();
        assertThat(questionRow(student).locator("a").filter(new Locator.FilterOptions().setHasText(name))).isVisible();
    }

    /** Saves the scores, comments and rubrics of the question shown. */
    void saveQuestionScores() {
        sakai.submitForm(() -> page.locator("[id='editTotalResults:save']").click());
        assertThat(page.locator("[id='editTotalResults:save']")).isVisible();
    }

    /** Shows the Student Summary of a rubric being filled in and returns its table. */
    static Locator studentSummary(Locator rubric) {
        rubric.locator("select").selectOption("student-summary");
        // The summary element and its table share the id.
        Locator table = rubric.locator("table#student-summary");
        assertThat(table).isVisible();
        return table;
    }

    /** Shows the Criteria Summary of a rubric being filled in, with every criterion unfolded, and returns it. */
    static Locator criteriaSummary(Locator rubric) {
        rubric.locator("select").selectOption("criteria-summary");
        Locator summary = rubric.locator("sakai-rubric-summary[summary-type='criteria']");
        summary.getByRole(AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Expand All")).click();
        return summary;
    }

    /** Checks how many evaluations chose each rating of a criterion, in the order of its ratings. */
    static void assertRatingCounts(Locator criteriaSummary, long criterionId, String... counts) {
        Locator cells = criteriaSummary.locator("td.point-cell-" + criterionId);
        assertThat(cells).hasCount(counts.length);
        for (int i = 0; i < counts.length; i++) {
            assertThat(cells.nth(i)).hasText(counts[i]);
        }
    }

    /** A row of the Student Summary: a student, by display name, or "Average". */
    static Locator summaryRow(Locator table, String name) {
        return table.locator("tr").filter(new Locator.FilterOptions().setHasText(name));
    }
}
