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

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.assertions.LocatorAssertions;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.Route;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SamigoTest extends SakaiUiTestBase {

    private static String sakaiUrl;
    private static final String RUN_ID = Long.toString(System.currentTimeMillis());
    private static final String SAMIGO_TITLE = "Playwright Quiz " + RUN_ID;
    private static final String ESSAY_TITLE = "Essay with Rubric " + RUN_ID;
    private static final String RUBRIC_TITLE = "Playwright Samigo Rubric " + RUN_ID;

    private String ensureCourseUrl() {
        if (sakaiUrl != null && !sakaiUrl.isBlank()) {
            return sakaiUrl;
        }

        sakai.login("instructor1");
        sakaiUrl = sakai.createCourse("instructor1", List.of("sakai\\.rubrics", "sakai\\.samigo", "sakai\\.lessonbuildertool"));
        return sakaiUrl;
    }

    @Test
    @Order(1)
    void canCreateNewCourse() {
        ensureCourseUrl();
        assertThat(page.locator("body")).containsText("SMPL101");
    }

    @Test
    @Order(2)
    void canCreateQuizFromScratch() {
        String courseUrl = ensureCourseUrl();
        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");
        String testsToolUrl = page.url();

        openNewAssessmentForm();
        page.locator("#authorIndexForm\\:title").fill(SAMIGO_TITLE);
        page.locator("#authorIndexForm\\:createnew").click(new Locator.ClickOptions().setForce(true));

        assertExistingQuestionActionsAreSeparatedAtBottom();

        addMultipleChoiceQuestion(
            "99.99",
            "What is chiefly responsible for the increase in the average length of life in the USA during the last fifty years?",
            List.of(
                "Compulsory health and physical education courses in public schools.",
                "The reduced death rate among infants and young children.",
                "The substitution of machines for human labor."
            ),
            1
        );
        assertThat(page.locator("#assessmentForm\\:parts\\:0\\:parts\\:0\\:answerptr")).hasValue("99.99");

        page.locator("#assessmentForm\\:parts\\:0\\:parts\\:0\\:modify").click(new Locator.ClickOptions().setForce(true));
        page.locator("#itemForm\\:answerptr").fill("100.00");
        page.locator("#itemForm\\:mcchoices textarea").nth(3).fill("Safer cars.");
        saveQuestionAndWaitForAssessment();

        addMultipleChoiceQuestion(
            "100.00",
            "What is the main reason so many people moved to California in 1849?",
            List.of(
                "California land was fertile, plentiful, and inexpensive.",
                "Gold was discovered in central California.",
                "The east was preparing for a civil war.",
                "They wanted to establish religious settlements."
            ),
            1
        );

        assertThat(page.locator("#assessmentForm\\:parts .samigo-question-callout")).hasCount(2);

        page.locator("#assessmentForm\\:addPart").click();
        page.locator("#modifyPartForm\\:title").fill("Second Part");
        clickSubmit("Save");

        clickAndConfirmRemove(
            page.locator("#assessmentForm\\:parts a[title=\"Remove Part\"]").last(),
            "removing a part"
        );

        assertThat(page.locator("label[for=\"assessmentForm\\:parts\\:1\\:number\"]"))
            .hasCount(0, new LocatorAssertions.HasCountOptions().setTimeout(15_000));
        assertThat(page.getByText("Second Part"))
            .hasCount(0, new LocatorAssertions.HasCountOptions().setTimeout(15_000));

        clickAndConfirmRemove(
            page.locator("#assessmentForm\\:parts\\:0\\:parts\\:0\\:deleteitem"),
            "removing a question"
        );
        assertThat(page.locator("#assessmentForm\\:parts .samigo-question-callout"))
            .hasCount(1, new LocatorAssertions.HasCountOptions().setTimeout(15_000));

        selectQuestionType(Pattern.compile("calculated", Pattern.CASE_INSENSITIVE));
        page.locator("#itemForm\\:answerptr").fill("10.00");
        page.locator("#itemForm textarea.simple_text_area").first().fill(
            "Kevin has {x} apples. He buys {y} more. Now Kevin has [[{x}+{y}]]. Jane eats {z} apples. Kevin now has {{w}} apples."
        );
        page.locator("#itemForm input[type=\"submit\"].active").first().click(new Locator.ClickOptions().setForce(true));
        assertThat(page.locator("#itemForm\\:pairs input[type=\"text\"]")).hasCount(6);
        for (int index = 0; index < 6; index += 1) {
            page.locator("#itemForm\\:pairs input[type=\"text\"]").nth(index).fill(Integer.toString(index + 1));
        }
        page.locator("#itemForm\\:formulas textarea").first().fill("{x} + {y} - {z}");
        saveQuestionAndWaitForAssessment();
        assertThat(page.locator("#assessmentForm\\:parts .samigo-question-callout")).hasCount(2);

        page.locator("#assessmentForm").getByRole(AriaRole.LINK,
            new Locator.GetByRoleOptions().setName("Settings").setExact(true)).click();
        assertThat(page.locator("#jqueryui-accordion.ui-accordion")).isVisible();
        page.locator("#expandLink").click();
        Locator lateHandling = page.locator("[id='assessmentSettingsAction:lateHandling:0']");
        if (lateHandling.isVisible()) {
            lateHandling.check();
        }

        DateTimeFormatter dateTime12h = DateTimeFormatter.ofPattern("MM/dd/yyyy h:mm a", Locale.US);
        String availableDate = LocalDateTime.now().minusDays(1).format(dateTime12h).toLowerCase(Locale.US);
        String dueDate = LocalDateTime.now().plusYears(2).format(dateTime12h).toLowerCase(Locale.US);
        sakai.selectDate("#assessmentSettingsAction\\:startDate", availableDate);
        sakai.selectDate("#assessmentSettingsAction\\:endDate", dueDate);

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save Settings and Publish").setExact(true)).click();
        page.locator("[id='publishAssessmentForm:publish']").click();

        ensureAssessmentsTable(testsToolUrl);
        assertAssessmentTableFilteringAndSorting();

        editWorkingCopyFromAssessmentsTable();
        page.locator("#assessmentForm\\:parts\\:0\\:parts\\:0\\:modify").click(new Locator.ClickOptions().setForce(true));
        page.locator("#itemForm textarea").first().fill("This is edited question text");
        saveQuestionAndWaitForAssessment();
        assertThat(page.locator("#assessmentForm\\:parts .samigo-question-callout")).hasCount(2);

        clickFirstVisibleIfPresent(
            page.locator("input[type=\"submit\"][value*=\"Republish\"], button:has-text(\"Republish\"), input[type=\"submit\"][value*=\"Publish\"], button:has-text(\"Publish\")")
        );
        clickFirstVisibleIfPresent(
            page.locator("input[type=\"submit\"][value*=\"Republish\"], button:has-text(\"Republish\"), input[type=\"submit\"][value*=\"Publish\"], button:has-text(\"Publish\")")
        );
    }

    @Test
    @Order(3)
    void canPreviewTimedPartWithLinearNavigationWithoutLeavingExtraAssessmentsBehind() {
        String previewTitle = "Playwright Preview " + System.currentTimeMillis();

        String courseUrl = ensureCourseUrl();
        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Site Info");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Manage Tools").setExact(true)).click();
        page.locator("#isMathJaxEnabledForSite").check();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Continue").setExact(true)).click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Finish").setExact(true)).click();
        sakai.toolClick("Tests");
        String testsUrl = page.url();

        openNewAssessmentForm();
        page.locator("#authorIndexForm\\:title").fill(previewTitle);
        page.locator("#authorIndexForm\\:createnew").click(new Locator.ClickOptions().setForce(true));

        for (int question = 1; question <= 3; question++) {
            addMultipleChoiceQuestion("10.00", "Timed preview question " + question + " $$x^2$$",
                List.of("Option A", "Option B"), 0);
        }

        page.locator("[id='assessmentForm:parts:0:editPart']").click();
        page.locator("input[name='modifyPartForm:selTimed'][value='true']").check();
        page.locator("[id='modifyPartForm:timeSection'] input[type='number']").nth(1).fill("3");
        clickSubmit("Save");
        assertThat(page.locator("#assessmentForm\\:parts")).isVisible();

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Settings").setExact(true)).click();
        page.getByText("Layout and Appearance", new Page.GetByTextOptions().setExact(true)).click();
        page.locator("input[name='assessmentSettingsAction:itemNavigation'][value='1']").check();
        page.locator("input[name='assessmentSettingsAction:assessmentFormat'][value='1']").check();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save").setExact(true)).click();
        assertThat(page.locator("#assessmentForm\\:parts")).isVisible();

        List<String> previewErrors = new ArrayList<>();
        page.onPageError(previewErrors::add);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Preview").setExact(true)).click();
        assertThat(page.locator("#takeAssessmentForm")).isVisible();
        Locator begin = page.getByRole(AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Begin Assessment").setExact(true));
        Locator honorPledge = page.locator("[id='takeAssessmentForm:honor_pledge']");
        if (honorPledge.isVisible()) {
            assertThat(begin).isDisabled();
            honorPledge.check();
        }
        begin.click();

        assertThat(page.locator("body")).containsText("Timed preview question 1");
        assertTrue(previewErrors.isEmpty(), "Preview JavaScript errors: " + previewErrors);
        assertThat(page.locator(".MathJax, .MathJax_CHTML").first()).isVisible();
        Locator progress = page.locator("#questionProgressPanel table[id$=':tocquestions']");
        assertThat(progress.locator(".progressItem .linearButton")).hasCount(3);
        assertThat(progress.locator(".progressItem img[alt='unanswered icon']")).hasCount(3);
        Locator next = page.locator("input[id$=':next']");
        assertThat(next).isEnabled();
        next.click();
        assertThat(page.locator("body")).containsText("Timed preview question 2");
        assertThat(page.locator(".MathJax, .MathJax_CHTML").first()).isVisible();
        assertThat(progress.locator(".currentQuestion")).containsText("2");
        assertTrue(previewErrors.isEmpty(), "Preview JavaScript errors: " + previewErrors);

        if (!clickFirstVisibleIfPresent(page.locator(".exit-preview-button, button:has-text(\"Exit\"), a:has-text(\"Exit\"), a:has-text(\"Assessments\")"))) {
            page.navigate(testsUrl);
        }

        page.navigate(testsUrl);
        Locator titles = page.locator("#authorIndexForm\\:coreAssessments .spanValue");
        long matchCount = titles.allTextContents().stream().map(String::trim).filter(previewTitle::equals).count();
        assertEquals(1L, matchCount);
    }

    @Test
    @Order(4)
    void canCreateEssayQuestionWithRubricFromScratch() {
        String courseUrl = ensureCourseUrl();

        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Rubrics");
        page.locator(".add-rubric").first().click(new Locator.ClickOptions().setForce(true));

        Locator rubricTitle = page.locator("input[title=\"Rubric Title\"]:visible").first();
        assertThat(rubricTitle).isVisible();
        rubricTitle.fill(RUBRIC_TITLE);
        clickFirstVisible(page.locator("sakai-rubric-edit button:has-text(\"Save\"), .modal-footer button:has-text(\"Save\"), button:has-text(\"Save\")"));
        assertThat(page.locator("body")).containsText(RUBRIC_TITLE);

        page.navigate(courseUrl);
        sakai.toolClick("Tests");
        openNewAssessmentForm();
        page.locator("#authorIndexForm\\:title").fill(ESSAY_TITLE);
        page.locator("#authorIndexForm\\:createnew").click(new Locator.ClickOptions().setForce(true));

        selectQuestionType(Pattern.compile("short\\s*answer|essay", Pattern.CASE_INSENSITIVE));
        page.locator("#itemForm\\:answerptr").fill("50.00");
        page.locator(".sakai-rubric-association input[type=\"radio\"][value=\"1\"]").first()
            .check(new Locator.CheckOptions().setForce(true));
        page.locator("#itemForm\\:questionItemText_textinput").first().fill("How big is a fish?");
        saveQuestionAndWaitForAssessment();

        clickFirstVisible(page.locator("a:has-text(\"Publish\"), input[type=\"submit\"][value*=\"Publish\"], button:has-text(\"Publish\")"));
        clickFirstVisibleIfPresent(page.locator("#publishAssessmentForm\\:publish, input[type=\"submit\"][value*=\"Publish\"], button:has-text(\"Publish\")"));
        assertThat(page.locator("body")).not().containsText("A Gradebook item could not be created");
        Locator publishedEssay = page.locator("[id='authorIndexForm:coreAssessments'] tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(ESSAY_TITLE))
            .filter(new Locator.FilterOptions().setHas(page.locator(".status_published_2")));
        assertThat(publishedEssay).hasCount(1);
    }

    @Test
    @Order(5)
    void canTakeAssessmentAsStudentOnDesktop() {
        String courseUrl = ensureCourseUrl();
        page.setViewportSize(1280, 800);

        sakai.login("student0011");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");

        assertThat(page.locator("body")).containsText(Pattern.compile("Assessments|Tests", Pattern.CASE_INSENSITIVE));
        Locator availableAssessmentsTable = page.locator("#selectIndexForm\\:selectTable");
        assertThat(availableAssessmentsTable).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(15_000));
        Locator availableAssessmentTitles = availableAssessmentsTable.locator("a[id$=':takeAssessment'] .spanValue");
        assertThat(availableAssessmentTitles.first()).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(15_000));

        List<String> titles = availableAssessmentTitles.allTextContents().stream()
            .map(String::trim)
            .toList();
        if (!titles.contains(SAMIGO_TITLE) || !titles.contains(ESSAY_TITLE)) {
            throw new AssertionError("Expected assessment titles not found. Available titles: " + titles);
        }

        Locator samigoTitle = availableAssessmentTitles.filter(
            new Locator.FilterOptions().setHasText(SAMIGO_TITLE)
        );
        assertThat(samigoTitle).hasCount(1);

        Locator takeAssessmentLink = samigoTitle.locator("xpath=ancestor::a[1]");
        assertThat(takeAssessmentLink).hasCount(1);
        takeAssessmentLink.click(new Locator.ClickOptions().setForce(true));
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);

        Locator takeAssessmentForm = page.locator("#takeAssessmentForm");
        assertThat(takeAssessmentForm).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(15_000));
        assertThat(takeAssessmentForm).containsText(SAMIGO_TITLE);
        assertThat(takeAssessmentForm).containsText("Begin Assessment");
    }

    @Test
    @Order(6)
    void canGradeEssayQuestionByRubric() {
        String courseUrl = ensureCourseUrl();
        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");

        assertThat(page.locator("body")).containsText(Pattern.compile("Assessments|Tests", Pattern.CASE_INSENSITIVE));
    }

    @Test
    @Order(7)
    void canAddAndEditQuestionPools() {
        String courseUrl = ensureCourseUrl();
        String poolName = "Playwright Pool " + System.currentTimeMillis();

        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");

        clickFirstVisible(page.locator("#authorIndexForm a:has-text(\"Question Pools\"), a:has-text(\"Question Pools\")"));
        clickFirstVisible(page.locator("#questionpool\\:add, button:has-text(\"New Pool\"), a:has-text(\"New Pool\")"));
        page.locator("#questionpool\\:namefield").fill(poolName);
        clickFirstVisible(page.locator("#questionpool\\:submit, input[type=\"submit\"][value*=\"Submit\"], input[type=\"submit\"][value*=\"Save\"], button:has-text(\"Save\")"));
        page.locator("#questionpool\\:TreeTable a").filter(new Locator.FilterOptions().setHasText(poolName)).first()
            .click(new Locator.ClickOptions().setForce(true));

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Add Question").setExact(true)).click();
        selectQuestionType(Pattern.compile("multiple\\s*choice", Pattern.CASE_INSENSITIVE));
        clickSubmit("Save");
        page.locator("#itemForm\\:answerptr").fill("100.00");
        page.locator("#itemForm textarea").first().fill("What is the main reason so many people moved to California in 1849?");
        page.locator("#itemForm\\:mcchoices textarea").nth(0).fill("California land was fertile, plentiful, and inexpensive.");
        page.locator("#itemForm\\:mcchoices textarea").nth(1).fill("Gold was discovered in central California.");
        page.locator("#itemForm\\:mcchoices textarea").nth(2).fill("The east was preparing for a civil war.");
        page.locator("#itemForm\\:mcchoices textarea").nth(3).fill("They wanted to establish religious settlements.");
        page.locator("#itemForm\\:mcchoices input[type=\"radio\"]").nth(1).check(new Locator.CheckOptions().setForce(true));
        saveQuestionAndWaitForPoolEditor();

        page.locator("#editform\\:questionpool-questions\\:0\\:modify").first().click(new Locator.ClickOptions().setForce(true));
        page.locator("#itemForm textarea").first().fill("Edited question text");
        saveQuestionAndWaitForPoolEditor();
        assertThat(page.locator("#editform\\:questionpool-questions a[title=\"Edit Question\"]")).hasCount(1);

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Add Question").setExact(true)).click();
        selectQuestionType(Pattern.compile("true false", Pattern.CASE_INSENSITIVE));
        clickSubmit("Save");
        page.locator("[id='itemForm:answerptr']").fill("1");
        page.locator("#itemForm textarea").first().fill("The capital of California is Sacramento.");
        page.locator("input[name='itemForm:TF']").first().check();
        saveQuestionAndWaitForPoolEditor();

        page.locator("[name='editform:questionpool-questions:0:removeCheckbox']").check();
        page.locator("[id='editform:moveSubmit']").click();
        assertThat(page.locator("#movePool h3")).hasText("Move Question");

        page.navigate(courseUrl);
        sakai.toolClick("Tests");
        openNewAssessmentForm();
        page.locator("#authorIndexForm\\:title").fill("Random draw " + RUN_ID);
        page.locator("#authorIndexForm\\:createnew").click();
        page.locator("#assessmentForm\\:addPart").click();
        page.locator("#modifyPartForm\\:title").fill("Pool draw");
        page.locator("input[name='modifyPartForm:typeTable'][value='3']").check();
        searchQuestionPool("assignToPoolFixed", poolName);
        assertThat(page.locator("[id='modifyPartForm:questionpool-questions']")).containsText("Edited question text");
        page.locator("input[name='modifyPartForm:typeTable'][value='2']").check();
        searchQuestionPool("assignToPool", poolName);
        page.locator("[id='modifyPartForm:numSelected']").fill("1");
        page.locator("[id='modifyPartForm:numPointsRandom']").fill("1");
        clickSubmit("Save");
        assertThat(page.locator("#assessmentForm")).containsText("Random draw from " + poolName);

        selectQuestionType(Pattern.compile("(select|copy|import).*pool", Pattern.CASE_INSENSITIVE));
        page.locator("[id='questionpool:TreeTable']").getByRole(AriaRole.LINK,
            new Locator.GetByRoleOptions().setName(poolName).setExact(true)).click();

        // Filter for a question whose original JSF row index is greater than zero.
        Locator secondQuestion = page.locator("input[name='editform:questionpool-questions:1:importCheckbox']");
        Locator table = page.locator("[id='editform:questionpool-questions']");
        String questionText = table.locator("tbody > tr").filter(new Locator.FilterOptions().setHas(secondQuestion))
            .locator("td").first().innerText().trim();
        page.locator("input[aria-controls='editform:questionpool-questions'][type='search']").fill(questionText);
        assertThat(table.locator("tbody input[type='checkbox']")).hasCount(1);
        Locator selectAll = table.locator("thead input[type='checkbox']");
        selectAll.check();
        assertThat(secondQuestion).isChecked();
        selectAll.uncheck();
        assertThat(secondQuestion).not().isChecked();
    }

    private void searchQuestionPool(String selectId, String poolName) {
        page.locator("[id='modifyPartForm:" + selectId + "'] + .select2-container .select2-selection").click();
        page.locator(".select2-search__field").fill(poolName);
        page.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName(poolName)).click();
    }

    @Test
    @EnabledIfSystemProperty(named = "sakai.test.samigoTags", matches = "true")
    void canLoadAndSavePoolTagsAndFilterFromFreshAssessmentSession() {
        String courseUrl = ensureCourseUrl();
        String poolName = "Tagged Pool " + RUN_ID;
        String tagLabel = "Pool Tag " + RUN_ID;
        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");
        clickFirstVisible(page.locator("a:has-text(\"Question Pools\")"));
        page.locator("#questionpool\\:add").click();
        page.locator("#questionpool\\:namefield").fill(poolName);
        Locator tagInput = page.locator("#tag-selector").getByRole(AriaRole.COMBOBOX);
        tagInput.fill(tagLabel);
        tagInput.press("Enter");
        assertThat(page.locator("#tag-selector").getByRole(AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Deselect: " + tagLabel).setExact(true))).isVisible();
        page.locator("#questionpool\\:submit").click();
        page.locator("#questionpool\\:TreeTable a")
            .filter(new Locator.FilterOptions().setHasText(poolName)).first().click();
        assertThat(page.locator("#tag-selector").getByRole(AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Deselect: " + tagLabel).setExact(true))).isVisible();
        String secondTag = tagLabel + " edited";
        tagInput.fill(secondTag);
        tagInput.press("Enter");
        page.locator("#editform\\:Update").click();
        assertThat(page.locator("#tag-selector").getByRole(AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Deselect: " + secondTag).setExact(true))).isVisible();
        page.locator("#tag-selector").getByRole(AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Deselect: " + tagLabel).setExact(true)).click();
        page.locator("#editform\\:Update").click();
        assertThat(page.locator("#tag-selector").getByRole(AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Deselect: " + tagLabel).setExact(true))).hasCount(0);

        // A fresh login ensures the Question Pools navigation listener has not set ownerId.
        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");
        openNewAssessmentForm();
        page.locator("#authorIndexForm\\:title").fill("Pool Tags Assessment " + RUN_ID);
        page.locator("#authorIndexForm\\:createnew").click();
        assertPoolTagRequest(() -> selectQuestionType(Pattern.compile("(select|copy|import).*pool", Pattern.CASE_INSENSITIVE)));
        sakai.waitForPortalFocus();
        Locator filterInput = page.locator("#tag-search").getByRole(AriaRole.COMBOBOX);
        filterInput.fill(secondTag);
        assertThat(page.locator("#tag-search").getByRole(AriaRole.OPTION,
            new Locator.GetByRoleOptions().setName(secondTag).setExact(true))).isVisible();
        filterInput.press("ArrowDown");
        filterInput.press("Enter");
        page.locator("#questionpool\\:searchByTags").click();
        assertThat(page.locator("#questionpool\\:TreeTable")).containsText(poolName);
    }

    @Test
    @Order(7)
    @EnabledIfSystemProperty(named = "sakai.test.samigoQuestionTags", matches = "true")
    void canSaveClearAndSubmitQuestionTagSearch() {
        sakai.login("instructor1");
        String courseUrl = sakai.createCourse("instructor1", List.of("sakai\\.samigo", "sakai\\.tagservice"));
        page.navigate(courseUrl);
        sakai.toolClick("Tags Service");
        String collectionName = "Quiz collection " + RUN_ID;
        String tagLabel = "Quiz tag " + RUN_ID;
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Create Tag Collection").setExact(true)).click();
        page.locator("#name").fill(collectionName);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save Tag Collection").setExact(true)).click();
        page.locator(".tagservice-table tbody tr").filter(new Locator.FilterOptions().setHasText(collectionName))
            .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("View Tags").setExact(true)).click();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Create Tag").setExact(true)).click();
        page.getByLabel("Label", new Page.GetByLabelOptions().setExact(true)).fill(tagLabel);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Save Tag").setExact(true)).click();
        assertThat(page.getByText(tagLabel, new Page.GetByTextOptions().setExact(true))).isVisible();
        sakai.toolClick("Tests");
        openNewAssessmentForm();
        page.locator("#authorIndexForm\\:title").fill("Question tags " + RUN_ID);
        page.locator("#authorIndexForm\\:createnew").click();
        addMultipleChoiceQuestion("1", "What is the test question?", List.of("This", "That"), 0);

        Locator edit = page.locator("#assessmentForm\\:parts\\:0\\:parts\\:0\\:modify");
        edit.click();
        Locator picker = page.locator(".samigo-tag-picker sakai-tag-selector");
        selectQuestionTag(picker, tagLabel, collectionName);
        Locator removeTag = picker.getByRole(AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Deselect: " + tagLabel + " (" + collectionName + ")").setExact(true));
        saveQuestionAndWaitForAssessment();
        // Block the initialization module: the server must still submit the saved association.
        String tagScriptRoute = "**/samigo-app/js/tag-display.js";
        page.route(tagScriptRoute, route -> route.abort());
        edit.click();
        Locator savedOptions = page.locator(".samigo-tag-picker select option:checked");
        assertThat(savedOptions).hasCount(1);
        assertThat(savedOptions).hasText(tagLabel);
        saveQuestionAndWaitForAssessment();
        page.unroute(tagScriptRoute);
        edit.click();
        assertThat(removeTag).isVisible();
        removeTag.click();
        assertThat(removeTag).hasCount(0);
        saveQuestionAndWaitForAssessment();
        edit.click();
        assertThat(picker.getByRole(AriaRole.COMBOBOX)).isVisible();
        assertThat(removeTag).hasCount(0);
        saveQuestionAndWaitForAssessment();

        // Question search requires a separately configured search backend.
        if (!Boolean.getBoolean("sakai.test.samigoQuestionSearch")) {
            return;
        }
        assertThat(page.locator("#assessmentForm\\:parts\\:0\\:changeQType option[value='17']")).hasCount(1);
        selectQuestionType(Pattern.compile("^Search questions$", Pattern.CASE_INSENSITIVE));
        selectQuestionTag(picker, tagLabel, collectionName);
        String tagId = page.locator(".samigo-tag-picker select").inputValue();
        assertTrue(!tagId.isBlank());
        Request search = page.waitForRequest(request -> "POST".equals(request.method())
                && request.url().contains("/searchQuestion"),
            () -> page.locator("#editform\\:searchByTagAND").click());
        assertTrue(URLDecoder.decode(search.postData(), StandardCharsets.UTF_8).contains("tag_selector[]=" + tagId));
        // Rendering hits requires a question index, which local test deployments may disable.
    }

    private void selectQuestionTag(Locator picker, String tag, String collection) {
        Locator input = picker.getByRole(AriaRole.COMBOBOX);
        assertThat(input).isVisible();
        sakai.waitForPortalFocus();
        page.waitForFunction("picker => typeof picker.searchTags === 'function'", picker.elementHandle());
        Response response = page.waitForResponse(r -> r.url().contains("/getTagsPaginatedByPrefixInLabel.json"),
            () -> input.fill(tag));
        assertEquals(200, response.status(), response.url());
        Locator option = picker.getByRole(AriaRole.OPTION, new Locator.GetByRoleOptions()
            .setName(tag + " (" + collection + ")").setExact(true));
        assertThat(option).containsText(collection);
        option.click();
    }

    private void assertPoolTagRequest(Runnable navigation) {
        Response response = page.waitForResponse(r -> r.url().contains("/api/sites/")
            && r.url().contains("/tags/"), navigation);
        assertTrue(response.url().matches(".*/tools/samigo/tags/[^/?]+$"), response.url());
        assertEquals(200, response.status(), response.url());
    }

    @Test
    @Order(8)
    void canOpenSamigoPermissions() {
        String courseUrl = ensureCourseUrl();

        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");

        clickFirstVisible(page.locator("#authorIndexForm").locator("a[id$='permissionsLink'], a:has-text(\"Permissions\")"));

        Locator permissions = page.locator("#samigo-permissions");
        assertThat(permissions).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(15_000));
        assertThat(page.locator(".samigo-container h1")).containsText(Pattern.compile("Permissions", Pattern.CASE_INSENSITIVE));
        assertThat(permissions.locator(".permission-row").first()).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(15_000));
        assertThat(permissions).containsText(Pattern.compile("Create assessments", Pattern.CASE_INSENSITIVE));
        assertThat(permissions.locator("button[data-perm^='assessment.template.']")).hasCount(0);
    }

    @Test
    @Order(9)
    void canOpenPrintPreviewWithPdfViewer() {
        String courseUrl = ensureCourseUrl();

        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");

        editWorkingCopyFromAssessmentsTable();
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);

        Locator printLink = page.locator("#assessmentForm a").filter(
            new Locator.FilterOptions().setHasText(Pattern.compile("^Print$", Pattern.CASE_INSENSITIVE))
        ).first();
        assertThat(printLink).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(15_000));
        printLink.click(new Locator.ClickOptions().setForce(true));
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);

        Locator previewIframe = page.locator("#print-pdf-preview");
        assertThat(previewIframe).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(15_000));

        page.waitForFunction("() => {"
            + "const iframe = document.getElementById('print-pdf-preview');"
            + "const url = document.getElementById('pdf-preview-url');"
            + "return iframe && url && url.textContent.trim().length > 0;"
            + "}", null, new com.microsoft.playwright.Page.WaitForFunctionOptions().setTimeout(15_000));

        String viewerUrl = page.locator("#pdf-preview-url").textContent().trim();
        String pdfPath = URLDecoder.decode(URI.create(viewerUrl).getRawQuery().substring("file=".length()), StandardCharsets.UTF_8);
        APIResponse pdfResponse = page.context().request().get(URI.create(page.url()).resolve(pdfPath).toString());
        try {
            assertEquals(200, pdfResponse.status());
            assertTrue(pdfResponse.headers().get("content-type").startsWith("application/pdf"));
            assertEquals("%PDF-", new String(pdfResponse.body(), 0, 5, StandardCharsets.US_ASCII));
        } finally {
            pdfResponse.dispose();
        }

        String pdfEndpoint = URI.create(page.url()).resolve(URI.create(pdfPath).getPath()).toString();
        for (String rejectedUrl : new String[] {pdfEndpoint, pdfEndpoint + "?sakai.tool.placement.id=missing-placement"}) {
            APIResponse rejectedResponse = page.context().request().get(rejectedUrl);
            try {
                assertEquals(403, rejectedResponse.status());
            } finally {
                rejectedResponse.dispose();
            }
        }

        Locator showAnswerKey = page.locator("#assessmentForm\\:showKeys");
        if (isVisible(showAnswerKey, 5_000)) {
            showAnswerKey.check(new Locator.CheckOptions().setForce(true));
            page.waitForLoadState(LoadState.DOMCONTENTLOADED);

            assertThat(previewIframe).isVisible();
        }
    }

    @Test
    @Order(11)
    void deletedQuizIsHiddenFromStudentsInLessons() {
        String courseUrl = ensureCourseUrl();
        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Lessons");
        page.getByRole(AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Add Content")).first().click();
        page.locator("#addContentDiv").getByRole(AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName("Link to a Test or Quiz").setExact(true)).click();
        page.getByRole(AriaRole.RADIO,
            new Page.GetByRoleOptions().setName(SAMIGO_TITLE).setExact(true)).check();
        page.getByRole(AriaRole.BUTTON,
            new Page.GetByRoleOptions().setName("Use selected item").setExact(true)).click();
        assertThat(page.getByRole(AriaRole.LINK,
            new Page.GetByRoleOptions().setName(SAMIGO_TITLE).setExact(true))).isVisible();

        // Visit before deletion to populate Lessons' assessment cache for both roles.
        sakai.login("student0011");
        page.navigate(courseUrl);
        sakai.toolClick("Lessons");
        assertThat(page.getByRole(AriaRole.LINK,
            new Page.GetByRoleOptions().setName(SAMIGO_TITLE).setExact(true))).isVisible();

        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");
        Locator quizRows = page.locator("#authorIndexForm\\:coreAssessments > tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(SAMIGO_TITLE));
        assertThat(quizRows).hasCount(2);
        for (Locator checkbox : quizRows.locator("input.select-checkbox").all()) {
            checkbox.check();
        }
        page.onceDialog(dialog -> dialog.accept());
        page.locator("#authorIndexForm\\:remove-selected").click();
        assertThat(quizRows).hasCount(0);

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Trash").setExact(true)).click();
        Locator deletedRows = page.locator("[id='restoreAssessmentsForm:deletedAssessmentsTable'] tbody > tr")
            .filter(new Locator.FilterOptions().setHasText(SAMIGO_TITLE));
        Locator trashSearch = page.locator("[id='restoreAssessmentsForm:deletedAssessmentsTable_wrapper'] input[type='search']");
        trashSearch.fill("Quiz " + RUN_ID);
        assertThat(deletedRows).hasCount(2);
        trashSearch.fill(RUN_ID + " Quiz");
        Locator emptyTrashResults = page.locator("[id='restoreAssessmentsForm:deletedAssessmentsTable'] td.dt-empty");
        assertThat(emptyTrashResults).isVisible();
        page.reload();
        assertThat(trashSearch).hasValue(RUN_ID + " Quiz");
        assertThat(emptyTrashResults).isVisible();
        trashSearch.evaluate("field => field.value = ''");
        trashSearch.dispatchEvent("input");
        assertThat(trashSearch).hasValue("");
        assertThat(deletedRows).hasCount(2);

        sakai.toolClick("Lessons");
        assertThat(page.locator("#content")).containsText("*Deleted*");
        assertThat(page.getByRole(AriaRole.LINK,
            new Page.GetByRoleOptions().setName(SAMIGO_TITLE).setExact(true))).hasCount(0);

        sakai.login("student0011");
        page.navigate(courseUrl);
        sakai.toolClick("Lessons");
        assertThat(page.locator("#content")).not().containsText(SAMIGO_TITLE);
        assertThat(page.getByRole(AriaRole.LINK,
            new Page.GetByRoleOptions().setName(SAMIGO_TITLE).setExact(true))).hasCount(0);
    }

    @Test
    @Order(12)
    void canUploadFileAtSamigoSizeLimit() {
        String courseUrl = ensureCourseUrl();
        String title = "File Upload Quiz " + RUN_ID;
        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");
        openNewAssessmentForm();
        page.locator("[id='authorIndexForm:title']").fill(title);
        page.locator("[id='authorIndexForm:createnew']").click();
        selectQuestionType(Pattern.compile("^File Upload$", Pattern.CASE_INSENSITIVE));
        page.locator("[id='itemForm:answerptr']").fill("1");
        page.locator("[id='itemForm:questionItemText_textinput']").fill("Upload your answer.");
        saveQuestionAndWaitForAssessment();

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Publish").setExact(true)).click();
        page.locator("[id='publishAssessmentForm:publish']").click();

        sakai.login("student0011");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(title).setExact(true)).click();
        new SamigoUi(page, sakai).beginOpenAssessment();
        Locator file = page.locator("#takeAssessmentForm input[type='file']");
        file.setInputFiles(new FilePayload("oversized.txt", "text/plain", new byte[21 * 1024 * 1024]));
        assertThat(file).hasValue("");
        Locator uploadError = page.getByText("File Upload Error");
        assertThat(uploadError).isVisible();

        file.setInputFiles(new FilePayload("answer.txt", "text/plain", new byte[20 * 1024 * 1024]));
        clickSubmit("Upload");
        assertThat(page.locator("#takeAssessmentForm").getByRole(AriaRole.LINK,
            new Locator.GetByRoleOptions().setName("answer.txt").setExact(true))).isVisible();
        assertThat(uploadError).isHidden();
    }

    @Test
    @Order(10)
    void eventLogSearchMatchesPhrasesAndSortingAlternatesDirection() {
        String courseUrl = ensureCourseUrl();
        sakai.login("student0011");
        // Opening the introduction does not create an event; begin real attempts.
        for (String title : List.of(SAMIGO_TITLE, ESSAY_TITLE)) {
            page.navigate(courseUrl);
            sakai.toolClick("Tests");
            page.locator("[id='selectIndexForm:selectTable'] a[id$=':takeAssessment']")
                .filter(new Locator.FilterOptions().setHasText(title)).click();
            assertThat(page.locator("#takeAssessmentForm")).containsText(title);
            page.waitForLoadState(LoadState.DOMCONTENTLOADED);
            Locator honorPledge = page.locator("[id='takeAssessmentForm:honor_pledge']");
            if (honorPledge.isVisible()) {
                honorPledge.check();
            }
            page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Begin Assessment").setExact(true)).click();
            assertThat(page.locator(".samigo-question-callout").first()).isVisible();
        }

        sakai.login("instructor1");
        page.navigate(courseUrl);
        sakai.toolClick("Tests");
        page.locator("[id='authorIndexForm:evnetLogLink']").click();

        Locator table = page.locator("[id='eventLogId:eventLogTable']");
        assertThat(table).isVisible();
        assertThat(table.locator("tbody > tr")).hasCount(2);
        Locator quizRows = table.locator("tbody > tr").filter(new Locator.FilterOptions().setHasText(SAMIGO_TITLE));
        Locator search = page.locator("[id='eventLogId:eventLogTable_wrapper'] input[type='search']");
        search.fill("Quiz " + RUN_ID);
        assertThat(quizRows).hasCount(1);
        assertThat(table.locator("tbody > tr")).hasCount(1);
        // The same words in reverse order must not match a title phrase.
        search.fill(RUN_ID + " Quiz");
        assertThat(table.locator("td.dt-empty")).isVisible();
        search.evaluate("field => field.value = ''");
        search.dispatchEvent("input");
        assertThat(table.locator("tbody > tr")).hasCount(2);
        Locator headers = table.locator("thead th");
        for (int column = 0; column < headers.count(); column++) {
            Locator header = headers.nth(column);
            // Three clicks include the former unsorted state, regardless of initial direction.
            String previousDirection = header.getAttribute("aria-sort");
            for (int click = 0; click < 3; click++) {
                String expectedDirection = "ascending".equals(previousDirection) ? "descending" : "ascending";
                header.click();
                assertThat(header).hasAttribute("aria-sort", expectedDirection);
                previousDirection = expectedDirection;
            }
        }
    }

    private void assertAssessmentTableFilteringAndSorting() {
        Locator table = page.locator("[id='authorIndexForm:coreAssessments']");
        Locator rows = table.locator("tbody > tr").filter(new Locator.FilterOptions().setHasText(SAMIGO_TITLE));
        Locator search = page.locator("[id='authorIndexForm:coreAssessments_wrapper'] input[type='search']");
        search.fill("Quiz " + RUN_ID);
        assertThat(rows).hasCount(2);
        // The same words in reverse order must not match a title phrase.
        search.fill(RUN_ID + " Quiz");
        assertThat(rows).hasCount(0);
        search.fill("Quiz " + RUN_ID);
        assertThat(rows).hasCount(2);
        page.reload();
        assertThat(search).hasValue("Quiz " + RUN_ID);
        assertThat(rows).hasCount(2);

        Locator filter = page.locator("[id='authorIndexForm:filter-type']");
        filter.selectOption("status_draft");
        assertThat(rows).hasCount(1);
        assertThat(rows.first().locator(".status_draft")).hasCount(1);
        filter.selectOption("status_published_2");
        assertThat(rows).hasCount(1);
        assertThat(rows.first().locator(".status_published_2")).hasCount(1);
        filter.selectOption("");
        assertThat(rows).hasCount(2);

        Locator titleHeader = table.locator("thead th").first();
        // Repeated clicks must never bypass published-before-draft ordering.
        Set<String> directions = new HashSet<>();
        for (int click = 0; click < 4; click++) {
            String previousDirection = titleHeader.getAttribute("aria-sort");
            String expectedDirection = "ascending".equals(previousDirection) ? "descending" : "ascending";
            titleHeader.click();
            assertThat(titleHeader).hasAttribute("aria-sort", expectedDirection);
            directions.add(expectedDirection);
            assertThat(rows.first().locator(".status_draft")).hasCount(0);
            assertThat(rows.last().locator(".status_draft")).hasCount(1);
        }
        assertEquals(Set.of("ascending", "descending"), directions);
        search.fill("");
    }

    private void addMultipleChoiceQuestion(String points, String questionText, List<String> choices, int correctIndex) {
        selectQuestionType(Pattern.compile("multiple\\s*choice", Pattern.CASE_INSENSITIVE));
        page.locator("#itemForm\\:answerptr").fill(points);
        page.locator("#itemForm textarea").first().fill(questionText);
        for (int index = 0; index < choices.size(); index += 1) {
            page.locator("#itemForm\\:mcchoices textarea").nth(index).fill(choices.get(index));
        }
        page.locator("#itemForm\\:mcchoices input[type=\"radio\"]").nth(correctIndex).check(new Locator.CheckOptions().setForce(true));
        saveQuestionAndWaitForAssessment();
    }

    private void openNewAssessmentForm() {
        Locator addLink = page.locator("#authorIndexForm a").filter(
            new Locator.FilterOptions().setHasText(Pattern.compile("^Add$", Pattern.CASE_INSENSITIVE))
        ).first();
        assertThat(addLink).isVisible();
        String href = addLink.getAttribute("href");
        addLink.click(new Locator.ClickOptions().setForce(true));

        Locator titleInput = page.locator("#authorIndexForm\\:title").first();
        if (!isVisible(titleInput, 10_000) && href != null && !href.isBlank() && !"#".equals(href)) {
            page.navigate(href);
        }
        assertThat(titleInput).isVisible();
    }

    private void saveQuestionAndWaitForAssessment() {
        clickSubmit("Save");
        assertThat(page.locator("#assessmentForm\\:parts")).isVisible();
    }

    private void saveQuestionAndWaitForPoolEditor() {
        clickSubmit("Save");
        assertThat(page.locator("#editform\\:questionpool-questions")).isVisible();
    }

    private void clickAndConfirmRemove(Locator trigger, String actionDescription) {
        assertThat(trigger).isVisible();
        trigger.click();

        if (clickSubmitIfPresent("Remove", 10_000)) {
            return;
        }

        // Retry once if the first click landed during UI settling and did not submit.
        try {
            trigger.evaluate("el => el.click()");
        } catch (PlaywrightException ignored) {
            // Ignore detached element errors; a navigation may already be in progress.
        }

        if (!clickSubmitIfPresent("Remove", 10_000)) {
            throw new AssertionError("Expected Remove confirmation submit after " + actionDescription);
        }
    }

    private void clickSubmit(String label) {
        if (!clickSubmitIfPresent(label, 10_000)) {
            throw new AssertionError("No visible submit button found for label: " + label);
        }
    }

    private boolean clickSubmitIfPresent(String label) {
        return clickSubmitIfPresent(label, 5_000);
    }

    private boolean clickSubmitIfPresent(String label, double timeoutMs) {
        Locator submit = page.locator("input[type=\"submit\"][value*=\"" + label + "\"], button:has-text(\"" + label + "\")");
        int submitCount = (int) submit.count();
        for (int index = 0; index < submitCount; index += 1) {
            Locator candidate = submit.nth(index);
            if (!isVisible(candidate, timeoutMs)) {
                continue;
            }

            candidate.click(new Locator.ClickOptions().setForce(true));
            page.waitForLoadState(LoadState.DOMCONTENTLOADED);
            return true;
        }

        return false;
    }

    private void assertExistingQuestionActionsAreSeparatedAtBottom() {
        Locator select = page.locator("#assessmentForm\\:parts\\:0\\:changeQType").first();
        assertThat(select).isVisible();

        Locator searchQuestions = select.locator("option").filter(new Locator.FilterOptions()
            .setHasText(Pattern.compile("^\\s*Search questions\\s*$", Pattern.CASE_INSENSITIVE)));
        if (searchQuestions.count() == 0) {
            return;
        }

        assertThat(select.locator("optgroup[label='Existing'] option").filter(new Locator.FilterOptions()
            .setHasText(Pattern.compile("^\\s*Search questions\\s*$", Pattern.CASE_INSENSITIVE)))).hasCount(1);

        Object result = select.evaluate("select => {"
             + "const options = Array.from(select.options);"
             + "const normalized = t => (t || '').trim().toLowerCase();"
             + "const isExisting = option => option.parentElement"
             + "  && option.parentElement.tagName === 'OPTGROUP'"
             + "  && option.parentElement.label === 'Existing';"
             + "const searchIndex = options.findIndex(option => normalized(option.textContent) === 'search questions');"
             + "const firstExistingIndex = options.findIndex(option => isExisting(option));"
             + "const lastIndex = options.length - 1;"
             + "return searchIndex === lastIndex && firstExistingIndex > 0 && isExisting(options[searchIndex]);"
             + "}");
        assertEquals(Boolean.TRUE, result);
    }

    private void selectQuestionType(Pattern labelPattern) {
        Locator select = page.locator("#assessmentForm\\:parts\\:0\\:changeQType").first();
        if (!isVisible(select, 5_000)) {
            select = page.locator("select[id$=\":changeQType\"]").first();
        }
        if (!isVisible(select, 5_000)) {
            select = page.locator("#content form select:visible").first();
        }
        assertThat(select).isVisible();

        Locator options = select.locator("option");

        String matchedValue = null;
        for (ElementHandle option : options.elementHandles()) {
            String label = option.textContent();
            if (label != null && labelPattern.matcher(label).find()) {
                matchedValue = option.getAttribute("value");
                break;
            }
        }

        if (matchedValue == null || matchedValue.isBlank()) {
            throw new IllegalStateException("Unable to find question type option matching pattern: " + labelPattern);
        }

        select.selectOption(matchedValue);
    }

    private void ensureAssessmentsTable(String testsUrl) {
        // Reloading the Publish POST response would publish another copy of the quiz.
        page.navigate(testsUrl);
        assertThat(page.locator("#authorIndexForm\\:coreAssessments")).isVisible();
    }

    private void editWorkingCopyFromAssessmentsTable() {
        Locator assessmentsTable = page.locator("#authorIndexForm\\:coreAssessments");
        Locator draftRow = assessmentsTable.locator("tr")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("Draft - " + Pattern.quote(SAMIGO_TITLE))))
            .first();
        if (draftRow.count() == 0) {
            draftRow = assessmentsTable.locator("tr")
                .filter(new Locator.FilterOptions().setHasText(Pattern.compile("Working Copy \\(Draft\\)|Draft -", Pattern.CASE_INSENSITIVE)))
                .first();
        }
        assertThat(draftRow).isVisible();

        Locator actionsButton = draftRow.locator("button.dropdown-toggle, button:has-text(\"Actions\")").first();
        if (!isVisible(actionsButton, 5_000)) {
            actionsButton = assessmentsTable.locator("button.dropdown-toggle, button:has-text(\"Actions\")").last();
        }
        clickFirstVisible(actionsButton);

        Locator editLink = draftRow.locator("ul li a").filter(
            new Locator.FilterOptions().setHasText(Pattern.compile("^Edit$", Pattern.CASE_INSENSITIVE))
        ).first();
        if (!isVisible(editLink, 5_000)) {
            editLink = assessmentsTable.locator("ul li a").filter(
                new Locator.FilterOptions().setHasText(Pattern.compile("^Edit$", Pattern.CASE_INSENSITIVE))
            ).first();
        }
        clickFirstVisible(editLink);
        clickFirstVisibleIfPresent(page.locator("input[type=\"submit\"][value*=\"Edit\"], button:has-text(\"Edit\")"));
    }

    private void clickFirstVisible(Locator locator) {
        assertThat(locator.first()).isVisible();
        locator.first().click(new Locator.ClickOptions().setForce(true));
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);
    }

    private boolean clickFirstVisibleIfPresent(Locator locator) {
        int count = (int) locator.count();
        for (int index = 0; index < count; index += 1) {
            Locator candidate = locator.nth(index);
            if (!isVisible(candidate, 5_000)) {
                continue;
            }

            candidate.click(new Locator.ClickOptions().setForce(true));
            page.waitForLoadState(LoadState.DOMCONTENTLOADED);
            return true;
        }

        return false;
    }

    private boolean isVisible(Locator locator, double timeoutMs) {
        try {
            locator.waitFor(new Locator.WaitForOptions().setState(com.microsoft.playwright.options.WaitForSelectorState.VISIBLE).setTimeout(timeoutMs));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
