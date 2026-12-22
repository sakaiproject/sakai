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

import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Mouse;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.SelectOption;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.sakaiproject.e2e.support.SakaiHelper;

/** Shared steps for authoring and taking Tests & Quizzes assessments. */
final class SamigoUi {

    static final String TOOL_ID = "sakai\\.samigo";

    private static final double OPEN_TIMEOUT = 15_000;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("MM/dd/yyyy h:mm a", Locale.US);

    private final Page page;
    private final SakaiHelper sakai;

    SamigoUi(Page page, SakaiHelper sakai) {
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

    /** Only the site and tool links are shared across sessions. */
    record Course(String siteUrl, String toolUrl) {}

    Course createCourse(String owner) {
        String siteUrl = sakai.createEmptyCourse(owner, "sakai.samigo");
        sakai.login(owner, siteUrl);
        return new Course(siteUrl, toolUrlFromSidebar());
    }

    /** Opens the tool on its landing page, which is the assessment list for staff and the student index otherwise. */
    void open(String siteUrl) {
        openTool(toolUrl(siteUrl));
    }

    String toolUrl(String siteUrl) {
        page.navigate(siteUrl);
        return toolUrlFromSidebar();
    }

    String toolUrlFromSidebar() {
        assertThat(page.locator("li.site-list-item.is-current-site").first())
            .isAttached(new LocatorAssertions.IsAttachedOptions().setTimeout(OPEN_TIMEOUT));
        // Found by its icon, since its title follows the site language ("Exámenes" in Spanish).
        Locator tool = page.locator("li.site-list-item.is-current-site a:has(.si-sakai-samigo)").first();
        assertThat(tool).hasAttribute("href", Pattern.compile("\\S"));
        return tool.getAttribute("href");
    }

    void openTool(String url) {
        page.navigate(url);
        assertThat(page.locator("#authorIndexForm, #selectIndexForm").first())
            .isAttached(new LocatorAssertions.IsAttachedOptions().setTimeout(OPEN_TIMEOUT));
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
        SakaiHelper.TestUser user = sakai.createUser(prefix, firstName);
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

    // ---- Assessment list -------------------------------------------------------------------

    /** Creates an assessment with the assessment builder and leaves the browser on its Questions page. */
    void createAssessment(String title) {
        page.locator("#authorIndexForm a").filter(new Locator.FilterOptions()
            .setHasText(Pattern.compile("^\\s*Add\\s*$"))).first().click();
        page.locator("[id='authorIndexForm:title']").fill(title);
        // Without SamLite the assessment builder is the only creation mode.
        Locator builder = page.locator("[id='authorIndexForm:creationMode:0']");
        if (builder.isVisible()) {
            builder.check();
        }
        page.locator("[id='authorIndexForm:createnew']").click();
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    /** The first matching row in the list of drafts and published assessments. */
    Locator assessmentRow(String title) {
        return assessmentRows(title).first();
    }

    Locator publishedAssessmentRow(String title) {
        return assessmentRows(title)
            .filter(new Locator.FilterOptions().setHas(page.locator("span[class^='status_published_']")));
    }

    private Locator assessmentRows(String title) {
        return page.locator("[id='authorIndexForm:coreAssessments'] tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(title));
    }

    /** Selects an option of the Actions menu of an assessment. */
    void assessmentAction(String title, String action) {
        // The menu only opens once the scripts of the page are loaded.
        page.waitForLoadState();
        Locator row = assessmentRow(title);
        row.locator("button.dropdown-toggle").click();
        row.locator("ul li a").filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*" + action + "\\s*$"))).click();
    }

    /** Opens the Questions page of a draft from the assessment list. */
    void editDraft(String title) {
        assessmentAction(title, "Edit");
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    /** Imports a QTI package from the Add page; the assessment lands in the list as a draft. */
    void importAssessment(Path file) {
        importAssessment(input -> input.setInputFiles(file));
    }

    void importAssessment(FilePayload file) {
        importAssessment(input -> input.setInputFiles(file));
    }

    private void importAssessment(Consumer<Locator> upload) {
        page.locator("a").filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*Add\\s*$"))).first().click();
        page.locator("a, input[type='submit'], button").filter(new Locator.FilterOptions().setHasText("Import")).first().click();
        upload.accept(page.locator("#importAssessmentForm input[type='file']"));
        page.locator("#importAssessmentForm input[type='submit'][value='Import']").click();
        assertThat(page.locator("[id='authorIndexForm:coreAssessments']")).isVisible();
    }

    /** Publishes a draft from its Actions menu, keeping the settings it already has. */
    void publishDraft(String title) {
        assessmentAction(title, "Publish");
        page.locator("[id='publishAssessmentForm:publish']").click();
        assertThat(page.locator("[id='authorIndexForm:coreAssessments']")).isVisible();
    }

    // ---- Questions page --------------------------------------------------------------------

    Locator questions() {
        return page.locator("[id='assessmentForm:parts'] .samigo-question-callout");
    }

    /** Text of the assessment summary, e.g. "3 Existing Questions - 30 total points". */
    Locator questionSummary() {
        return page.locator("#assessmentForm").getByText(Pattern.compile("Existing Questions? - "));
    }

    void addPart(String title) {
        page.locator("[id='assessmentForm:addPart']").click();
        page.locator("[id='modifyPartForm:title']").fill(title);
        clickSubmit("Save");
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    /** Selects a question type in part {@code number}, which opens the question form. */
    void startQuestion(int partNumber, String typeLabel) {
        Locator select = page.locator("[id='assessmentForm:parts:" + (partNumber - 1) + ":changeQType']");
        page.waitForNavigation(() -> select.selectOption(new SelectOption().setLabel(typeLabel)));
        assertThat(page.locator("#itemForm")).isVisible();
    }

    void points(String points) {
        page.locator("[id='itemForm:answerptr']").fill(points);
    }

    void questionText(String text) {
        page.locator("[id='itemForm:questionItemText_textinput']").fill(text);
    }

    void correctFeedback(String text) {
        page.locator("[id='itemForm:questionFeedbackCorrect_textinput']").fill(text);
    }

    void incorrectFeedback(String text) {
        page.locator("[id='itemForm:questionFeedbackIncorrect_textinput']").fill(text);
    }

    void generalFeedback(String text) {
        page.locator("[id='itemForm:questionFeedbackGeneral_textinput']").fill(text);
    }

    /** Saves the question form and waits for the Questions page. */
    void saveQuestion() {
        clickSubmit("Save");
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    /**
     * Multiple choice: {@code answerType} is the label of the answer type radio and
     * {@code correct} holds the indexes of the correct choices.
     */
    void multipleChoice(String answerType, String text, List<String> choices, List<Integer> correct) {
        page.getByLabel(answerType, new Page.GetByLabelOptions().setExact(true)).check();
        questionText(text);
        for (int index = 0; index < choices.size(); index++) {
            page.locator("textarea[id^='itemForm:mcchoices:" + index + ":'][id$='_textinput']").first().fill(choices.get(index));
        }
        for (int index : correct) {
            String choice = "[id^='itemForm:mcchoices:" + index + ":']";
            page.locator("input[type='radio']" + choice + ", input[type='checkbox']" + choice).first().check();
        }
    }

    /** Matching: each pair is saved with the Save Pairing button before the next one is entered. */
    void matchingPairs(List<String[]> pairs) {
        Locator editors = page.locator("#itemForm textarea.simple_text_area:not([id*='questionItemText']):not([id*='questionFeedback'])");
        for (String[] pair : pairs) {
            editors.nth(0).fill(pair[0]);
            editors.nth(1).fill(pair[1]);
            clickSubmit("Save Pairing");
            assertThat(page.locator("[id='itemForm:pairs']")).containsText(pair[0]);
        }
    }

    /** Calculated question: extracts the variables of {@code text}, gives each the range 1-9 and sets the formula. */
    void calculated(String text, String formula) {
        questionText(text);
        page.locator("[id='itemForm:extractButton']").click();
        Locator ranges = page.locator("[id='itemForm:pairs'] input[type='text']");
        assertThat(ranges.first()).isVisible();
        int count = ranges.count();
        for (int index = 0; index < count; index++) {
            ranges.nth(index).fill(Integer.toString(index % 2 == 0 ? 1 : 9));
        }
        page.locator("[id='itemForm:formulas'] textarea").first().fill(formula);
    }

    /** Hot spot: uploads a generated image and draws one area over its top left quarter. */
    void hotSpot(String text, String areaDescription) {
        questionText(text);
        page.locator("#itemForm input[type='file']").setInputFiles(
            new FilePayload("hotspot.png", "image/png", squareImage()));
        page.locator("[id='itemForm:upl']").click();
        Locator image = page.locator("#imageContainer #img");
        assertThat(image).isVisible();
        page.waitForFunction("() => { const i = document.querySelector('#imageContainer #img'); return i && i.complete && i.naturalWidth > 0; }");
        // Mouse events only reach what is inside the viewport.
        image.scrollIntoViewIfNeeded();
        BoundingBox box = image.boundingBox();
        page.mouse().move(box.x + 10, box.y + 10);
        page.mouse().down();
        page.mouse().move(box.x + box.width / 2, box.y + box.height / 2, new Mouse.MoveOptions().setSteps(5));
        page.mouse().up();
        page.locator("input[name^='value_']:visible").first().fill(areaDescription);
    }

    private static byte[] squareImage() {
        BufferedImage image = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 200, 200);
            graphics.setColor(Color.BLUE);
            graphics.fillRect(0, 0, 100, 100);
        } finally {
            graphics.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** On the Copy to Pool page, ticks {@code pool} and copies the questions into it. */
    void copyToPool(String pool) {
        Locator name = page.locator("[id='copyPool:TreeTable'] span[id$=':poolnametext']")
            .getByText(pool, new Locator.GetByTextOptions().setExact(true));
        String row = name.getAttribute("id").replace(":poolnametext", "");
        page.locator("[id='" + row + ":checkboxes:0']").check();
        page.locator("[id='copyPool:copyitemsubmit']").click();
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    // ---- Question pools --------------------------------------------------------------------

    /** Opens the question pool list from the tool landing page. */
    void openPoolsFromLandingPage() {
        page.locator("[id='authorIndexForm:questionPoolsLink']").click();
        assertThat(page.locator("[id='questionpool:add']")).isVisible();
    }

    /** The id prefix of the row of {@code pool} in a pool table, e.g. "questionpool:TreeTable:3". */
    String poolRow(String table, String pool) {
        return page.locator("[id='" + table + "'] [id$=':poolnametext'], [id='" + table + "'] a[id$=':editlink']")
            .getByText(pool, new Locator.GetByTextOptions().setExact(true)).first()
            .evaluate("e => e.closest('[id$=\\':editlink\\'],[id$=\\':poolnametext\\']').id").toString()
            .replaceFirst(":(editlink|poolnametext)$", "");
    }

    void addPool(String name) {
        page.locator("[id='questionpool:add']").click();
        page.locator("[id='questionpool:namefield']").fill(name);
        page.locator("[id='questionpool:submit']").click();
        assertThat(page.locator("[id='questionpool:TreeTable']")).containsText(name);
    }

    /** Imports a QTI package as a new pool from the pool list. */
    void importPool(java.nio.file.Path file) {
        sakai.waitForPortalFocus();
        sakai.submitForm(() -> page.locator("[id='questionpool:import']").click());
        uploadPool(file);
    }

    void uploadPool(java.nio.file.Path file) {
        page.locator("#importPoolForm input[type='file']").setInputFiles(file);
        page.locator("[id='importPoolForm:questionPoolLink']").click();
        assertThat(page.locator("[id='questionpool:TreeTable']")).isVisible();
    }

    /** Opens a top level pool from the pool list. */
    void openPool(String pool) {
        page.locator("[id='" + poolRow("questionpool:TreeTable", pool) + ":editlink']").click();
        assertThat(page.locator("[id='editform:namefield']")).hasValue(pool);
    }

    /** Questions of the open pool, with the table set to show all of them instead of the first 20. */
    Locator poolQuestions() {
        // The page size menu appears once the table script has run.
        Locator length = page.locator(".dt-length select, .dataTables_length select").first();
        assertThat(length).isVisible();
        length.selectOption("-1");
        return page.locator("[id='editform:questionpool-questions'] > tbody > tr");
    }

    /** Ticks the questions of the open pool whose text contains each of {@code texts}. */
    void selectPoolQuestions(String... texts) {
        Locator questions = poolQuestions();
        for (String text : texts) {
            questions.filter(new Locator.FilterOptions().setHasText(text))
                .locator("input[id$=':removeCheckbox:0']").check();
        }
    }

    /** On a Copy or Move page, ticks the destination pool. */
    void choosePool(String formId, String pool) {
        String row = poolRow(formId + ":TreeTable", pool);
        Locator choice = page.locator("[id^='" + row + ":'][type='checkbox'], [id^='" + row + ":'][type='radio']").first();
        // Subpools stay hidden until their parent pool is expanded.
        Locator parents = page.locator("[id^='" + formId + ":TreeTable:'][id$=':parenttogglelink']");
        for (int i = 0; i < parents.count() && !choice.isVisible(); i++) {
            parents.nth(i).click();
        }
        choice.check();
    }

    /** Returns to the pool list from any pool page. */
    void backToPools() {
        page.locator("a[title*='Go to Question Pool Page']").first().click();
        assertThat(page.locator("[id='questionpool:add']")).isVisible();
    }

    // ---- Settings --------------------------------------------------------------------------

    /** Opens Settings from the Questions page with every section expanded. */
    void openSettings() {
        page.locator("[id='assessmentForm:editAssessmentSettings_editAssessment']").click();
        expandSettings();
        assertThat(page.locator("[id='assessmentSettingsAction:assessment_title']")).isVisible();
    }

    /** Unfolds every section of a draft or published Settings page, once the accordion is ready to be unfolded. */
    void expandSettings() {
        assertThat(page.locator("#jqueryui-accordion.ui-accordion")).isAttached();
        page.locator("#expandLink").click();
    }

    /** Saves Settings without publishing and returns to the Questions page. */
    void saveSettings() {
        page.locator("input[type='submit'][value='Save']").first().click();
        assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
    }

    /** Opens the Settings of a published assessment from the assessment list, with every section expanded. */
    void openPublishedSettings(String title) {
        assessmentAction(title, "Settings");
        expandSettings();
        assertThat(page.locator("input[name='assessmentSettingsAction:feedbackDelivery']").first()).isVisible();
    }

    /** Saves the Settings of a published assessment and returns to the assessment list. */
    void savePublishedSettings() {
        page.locator("input[type='submit'][value='Save']").first().click();
        assertThat(page.locator("[id='authorIndexForm:coreAssessments']")).isVisible();
    }

    void saveSettingsAndPublish() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save Settings and Publish").setExact(true)).click();
    }

    /** Confirms the Publish Assessment page and waits for the assessment list. */
    void confirmPublish(String title) {
        page.locator("[id='publishAssessmentForm:publish']").click();
        assertThat(page.locator("[id='authorIndexForm:coreAssessments']")).containsText(title);
    }

    /** Sets a date field of the Settings page: startDate, endDate, retractDate, feedbackDate or feedbackEndDate. */
    void settingsDate(String field, LocalDateTime value) {
        sakai.selectDate("#assessmentSettingsAction\\:" + field, value.format(DATE_TIME).toLowerCase(Locale.US));
    }

    /** Selects a radio of the Settings page by its field name and value. */
    void settingsRadio(String field, String value) {
        page.locator("input[name='assessmentSettingsAction:" + field + "'][value='" + value + "']").check();
    }

    /** Sets whether students have to agree to the honor pledge, whatever the default is. */
    void honorPledge(boolean required) {
        page.locator("[id='assessmentSettingsAction:honor_pledge']").setChecked(required);
    }

    /** Shows the whole assessment on one page, so every question can be answered without moving on. */
    void singlePage() {
        settingsRadio("assessmentFormat", "3");
    }

    // ---- Taking an assessment ----------------------------------------------------------------

    /** The links of the assessments the student can take. */
    Locator takeLink(String title) {
        return page.locator("[id='selectIndexForm:selectTable'] a[id$=':takeAssessment']")
            .filter(new Locator.FilterOptions().setHasText(title));
    }

    /** Begins or continues an assessment from the student's list, agreeing to the honor pledge if it is asked for. */
    void begin(String title) {
        takeLink(title).click();
        beginOpenAssessment();
    }

    /** As {@link #begin(String)}, from the Begin Assessment page. */
    void beginOpenAssessment() {
        Locator begin = page.locator("input[type='submit'][value='Begin Assessment'], input[type='submit'][value='Continue Assessment']").first();
        assertThat(begin).isVisible();
        Locator pledge = page.locator("[id='takeAssessmentForm:honor_pledge']");
        if (pledge.count() > 0 && !pledge.isChecked()) {
            // Wait for the page to initialize the pledge before checking it.
            assertThat(begin).isDisabled();
            pledge.check();
        }
        begin.click();
        assertThat(page.locator("#takeAssessmentForm .samigo-question-callout").first()).isVisible();
    }

    /** The question being taken whose text contains {@code text}. */
    Locator question(String text) {
        return page.locator(".samigo-question-callout").filter(new Locator.FilterOptions().setHasText(text));
    }

    /** Submits the open assessment and confirms the warning. */
    void submitForGrading() {
        page.locator("[id$=':submitForGrade'], [id='takeAssessmentForm:submitForm']").first().click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions()
            .setName("Assessment Submission Warning").setExact(true))).isVisible();
        page.locator("input[type='submit'][value='Submit for Grading']").first().click();
        assertThat(page.locator("body")).containsText("Confirmation Number");
    }

    // ---- Print -----------------------------------------------------------------------------

    void openPrint() {
        page.locator("#assessmentForm a").filter(new Locator.FilterOptions()
            .setHasText(Pattern.compile("^\\s*Print\\s*$"))).first().click();
        assertThat(page.locator("#print-pdf-preview")).isVisible();
    }

    /** The pages of the PDF preview, as drawn by the PDF viewer. */
    Locator printedText() {
        FrameLocator viewer = page.frameLocator("#print-pdf-preview");
        return viewer.locator("#viewer");
    }

    // ---- Shared helpers --------------------------------------------------------------------

    void clickSubmit(String label) {
        Locator submit = page.locator("input[type='submit'][value='" + label + "']:visible, button:has-text('" + label + "'):visible").first();
        assertThat(submit).isVisible();
        submit.click();
    }
}
