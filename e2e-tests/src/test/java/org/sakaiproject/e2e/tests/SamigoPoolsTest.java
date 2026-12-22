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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.SelectOption;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Regression checks for question pools. Pools belong to their owner, not to the site, so each
 * test works with disposable instructors that only see their own pools.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SamigoPoolsTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final Path PARTS_QUIZ = Path.of("src", "test", "resources", "fixtures", "samigo-parts-quiz.zip");
    // The smaller fixture keeps MC1–MC5 and two true/false questions from the full export.
    private static final Path SMALL_POOL = PARTS_QUIZ.resolveSibling("samigo-small-pool.zip");
    /** The pool name in both imports. */
    private static final String IMPORTED_POOL = "Parts Quiz";
    private static final int IMPORTED_QUESTIONS = 54;
    private static final int SMALL_POOL_QUESTIONS = 7;

    private String siteUrl;
    private String toolUrl;

    private SamigoUi samigo;

    @BeforeEach
    void openCourse() {
        samigo = new SamigoUi(page, sakai);
        if (toolUrl == null) {
            sakai.login(INSTRUCTOR);
            String courseUrl = sakai.createEmptyCourse(INSTRUCTOR, "sakai.samigo");
            toolUrl = samigo.toolUrl(courseUrl);
            siteUrl = courseUrl;
        }
    }

    private TestUser newInstructor() {
        return samigo.newMember(siteUrl, "samigo-pools", "Instructor");
    }

    /** A second instructor, called "Colleague Test" in the name lists. */
    private TestUser newColleague() {
        return samigo.newMember(siteUrl, "samigo-pools", "Instructor", "Colleague");
    }

    /** Saves the pool details, which keeps the pool page open. */
    private void updatePool() {
        page.locator("[id='editform:Update']").click();
        assertThat(page.locator("[id='editform:namefield']")).isVisible();
    }

    /** Ticks a pool on the Transfer Ownership page, where its name is the label of its checkbox. */
    private void chooseTransferPool(String pool) {
        page.locator("[id='transferPool:TreeTable']").getByLabel(pool, new Locator.GetByLabelOptions().setExact(true)).check();
    }

    private void loginAtPoolList(TestUser instructor) {
        // Enter through Samigo so it initializes the question editor for this instructor.
        sakai.login(instructor.username(), toolUrl);
        samigo.openPoolsFromLandingPage();
    }

    private void importPool(TestUser owner, Path fixture) {
        String importUrl = toolUrl.replace("/tool-reset/", "/tool/") + "/jsf/qti/importPool";
        sakai.login(owner.username(), importUrl);
        samigo.uploadPool(fixture);
    }

    /** Clicks the header of a column of the question table of the open pool. */
    private void sortBy(String header) {
        Locator column = page.locator("[id='editform:questionpool-questions'] > thead th.dt-orderable-asc")
            .filter(new Locator.FilterOptions().setHasText(header)).first();
        assertThat(column).isVisible();
        String direction = "ascending".equals(column.getAttribute("aria-sort")) ? "descending" : "ascending";
        column.click();
        assertThat(column).hasAttribute("aria-sort", direction);
    }

    /** The first line of each cell of a column of the question table, in the order shown. */
    private List<String> column(String header) {
        Locator rows = samigo.poolQuestions();
        assertThat(rows).hasCount(SMALL_POOL_QUESTIONS);
        int index = ((Number) page.locator("[id='editform:questionpool-questions'] > thead th")
            .evaluateAll("(cells, header) => cells.findIndex(cell => cell.textContent.trim() === header)", header)).intValue();
        assertTrue(index >= 0, header);
        return rows.locator(":scope > td:nth-child(" + (index + 1) + ")").allInnerTexts().stream()
            .map(text -> text.strip().split("\\R", 2)[0].strip()).toList();
    }

    /** Whether the question table is sorted by that column in ascending order, as its header says. */
    private boolean sortedAscending(String header) {
        String sort = page.locator("[id='editform:questionpool-questions'] > thead th")
            .filter(new Locator.FilterOptions().setHasText(header)).first().getAttribute("aria-sort");
        assertTrue("ascending".equals(sort) || "descending".equals(sort), header + " is sorted: " + sort);
        return "ascending".equals(sort);
    }

    /** Checks the order of the values, leaving out the texts without a number when the order needs one. */
    private static void assertSorted(String header, List<String> values, Comparator<String> order) {
        List<String> checked = "Question Text".equals(header)
            ? values.stream().filter(value -> !Double.isNaN(firstNumber(value))).toList()
            : values;
        List<String> sorted = new ArrayList<>(checked);
        sorted.sort(order);
        assertEquals(sorted, checked, header);
    }

    /** The first number of a text, or NaN when it has none. */
    private static double firstNumber(String text) {
        Matcher number = Pattern.compile("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)").matcher(text.replace(',', '.'));
        return number.find() ? Double.parseDouble(number.group()) : Double.NaN;
    }

    private Locator poolList() {
        return page.locator("[id='questionpool:TreeTable']");
    }

    @Test
    void importedPoolKeepsItsQuestionsAndCanBeRenamed() {
        try (TestUser owner = newInstructor()) {
            // Cover the full import path here. Other tests open the upload form directly.
            loginAtPoolList(owner);
            samigo.importPool(PARTS_QUIZ);
            Locator row = poolList().locator("tr").filter(new Locator.FilterOptions().setHasText(IMPORTED_POOL)).first();
            assertThat(row).containsText("E2E Test");
            assertThat(row).containsText(Integer.toString(IMPORTED_QUESTIONS));

            samigo.openPool(IMPORTED_POOL);
            assertThat(page.locator("#editform")).containsText(IMPORTED_QUESTIONS + " Questions");
            assertThat(samigo.poolQuestions().first()).containsText("10.0");
            page.locator("[id='editform:namefield']").fill("Pool1");
            updatePool();
            samigo.backToPools();
            assertThat(poolList()).containsText("Pool1");
            assertThat(poolList()).not().containsText(IMPORTED_POOL);
        }
    }

    @Test
    void copiedPoolGetsSubpoolsWithCopiedQuestions() {
        try (TestUser owner = newInstructor()) {
            importPool(owner, SMALL_POOL);
            page.locator("[id='" + samigo.poolRow("questionpool:TreeTable", IMPORTED_POOL) + ":copylink']").click();
            page.locator("[id='copyPool:radiobtn:0'], input[type='checkbox'][id^='copyPool:']").first().check();
            page.locator("[id='copyPool:copypoolsubmit']").click();
            String copy = "Copy of " + IMPORTED_POOL;
            assertThat(poolList()).containsText(copy);

            samigo.openPool(copy);
            page.locator("[id='editform:namefield']").fill("Pool2");
            updatePool();
            samigo.backToPools();
            samigo.openPool("Pool2");
            for (String subpool : List.of("Subpool1", "Subpool2", "Subpool3")) {
                page.locator("[id='editform:addlink']").click();
                page.locator("[id='questionpool:namefield']").fill(subpool);
                page.locator("[id='questionpool:submit']").click();
                assertThat(page.locator("#editform")).containsText(subpool);
            }
            assertThat(page.locator("#editform")).containsText("3 Subpools");

            samigo.selectPoolQuestions("MC1:", "MC2:", "MC3:");
            page.locator("[id='editform:copySubmit']").click();
            samigo.choosePool("copyPool", "Subpool1");
            page.locator("[id='copyPool:copyitemsubmit']").click();
            assertThat(page.locator("#editform")).containsText(SMALL_POOL_QUESTIONS + " Questions");

            page.locator("#editform a").filter(new Locator.FilterOptions().setHasText("Subpool1")).first().click();
            assertThat(page.locator("[id='editform:namefield']")).hasValue("Subpool1");
            assertThat(samigo.poolQuestions()).hasCount(3);
        }
    }

    @Test
    void movedPoolBecomesASubpoolAndMovedQuestionsLeaveTheirPool() {
        try (TestUser owner = newInstructor()) {
            importPool(owner, SMALL_POOL);
            samigo.addPool("Pool3");
            page.locator("[id='" + samigo.poolRow("questionpool:TreeTable", IMPORTED_POOL) + ":movelink']").click();
            samigo.choosePool("movePool", "Pool3");
            page.locator("[id='movePool:poolSubmit']").click();

            samigo.openPool("Pool3");
            assertThat(page.locator("#editform")).containsText("1 Subpool");
            page.locator("#editform a").filter(new Locator.FilterOptions().setHasText(IMPORTED_POOL)).first().click();
            samigo.selectPoolQuestions("MC1:", "MC2:");
            page.locator("[id='editform:moveSubmit']").click();
            samigo.choosePool("movePool", "Pool3");
            page.locator("[id='movePool:itemSubmit']").click();
            assertThat(page.locator("#editform")).containsText((SMALL_POOL_QUESTIONS - 2) + " Questions");

            samigo.backToPools();
            samigo.openPool("Pool3");
            assertThat(samigo.poolQuestions()).hasCount(2);
        }
    }

    @Test
    void removedQuestionsAndDeletedPoolsAreGone() {
        try (TestUser owner = newInstructor()) {
            importPool(owner, SMALL_POOL);
            samigo.openPool(IMPORTED_POOL);
            samigo.selectPoolQuestions("MC1:", "MC2:");
            page.locator("[id='editform:removeSubmit']").click();
            Locator confirmation = page.locator("#removePoolForm");
            assertThat(confirmation).containsText("Are you sure you want to remove the following question(s)?");
            assertThat(confirmation).containsText("MC1: Single Correct");
            page.locator("[id='removePoolForm:Submit']").click();
            assertThat(page.locator("#editform")).containsText((SMALL_POOL_QUESTIONS - 2) + " Questions");

            samigo.backToPools();
            String row = samigo.poolRow("questionpool:TreeTable", IMPORTED_POOL);
            assertThat(page.locator("[id='" + row + ":fourthcolumn']")).hasText(Integer.toString(SMALL_POOL_QUESTIONS - 2));
            page.locator("[id='" + row + ":removeCheckbox:0']").check();
            page.locator("[id='questionpool:Submit']").click();
            assertThat(page.locator("#removePoolForm")).containsText("ALL associated subpools and questions");
            page.locator("[id='removePoolForm:Submit']").click();
            assertThat(page.locator("[id='questionpool:add']")).isVisible();
            assertThat(page.locator("#questionpool")).not().containsText(IMPORTED_POOL);
        }
    }

    @Test
    void copiedPoolKeepsItsSubpoolsAndDeletingItRemovesThem() {
        try (TestUser owner = newInstructor()) {
            importPool(owner, SMALL_POOL);
            samigo.openPool(IMPORTED_POOL);
            page.locator("[id='editform:addlink']").click();
            page.locator("[id='questionpool:namefield']").fill("Subpool1");
            page.locator("[id='questionpool:submit']").click();
            assertThat(page.locator("#editform")).containsText("1 Subpool");
            samigo.selectPoolQuestions("MC1:", "MC2:", "MC3:");
            page.locator("[id='editform:copySubmit']").click();
            samigo.choosePool("copyPool", "Subpool1");
            page.locator("[id='copyPool:copyitemsubmit']").click();
            assertThat(page.locator("#editform")).containsText(SMALL_POOL_QUESTIONS + " Questions");
            samigo.backToPools();

            page.locator("[id='" + samigo.poolRow("questionpool:TreeTable", IMPORTED_POOL) + ":copylink']").click();
            page.locator("[id='copyPool:radiobtn:0'], input[type='checkbox'][id^='copyPool:']").first().check();
            page.locator("[id='copyPool:copypoolsubmit']").click();
            String copy = "Copy of " + IMPORTED_POOL;
            samigo.openPool(copy);
            assertThat(page.locator("#editform")).containsText(SMALL_POOL_QUESTIONS + " Questions");
            assertThat(page.locator("#editform")).containsText("1 Subpool");
            page.locator("#editform a").filter(new Locator.FilterOptions().setHasText("Subpool1")).first().click();
            assertThat(page.locator("[id='editform:namefield']")).hasValue("Subpool1");
            assertThat(samigo.poolQuestions()).hasCount(3);
            samigo.backToPools();

            page.locator("[id='" + samigo.poolRow("questionpool:TreeTable", copy) + ":removeCheckbox:0']").check();
            page.locator("[id='questionpool:Submit']").click();
            assertThat(page.locator("#removePoolForm")).containsText("ALL associated subpools and questions");
            page.locator("[id='removePoolForm:Submit']").click();
            assertThat(page.locator("[id='questionpool:add']")).isVisible();
            assertThat(page.locator("#questionpool")).not().containsText(copy);

            // The original pool keeps its own subpool.
            samigo.openPool(IMPORTED_POOL);
            assertThat(page.locator("#editform")).containsText("1 Subpool");
        }
    }

    @Test
    void sharedPoolIsEditedByTheSecondInstructor() {
        try (TestUser owner = newInstructor(); TestUser colleague = newColleague()) {
            importPool(owner, SMALL_POOL);
            page.locator("[id='" + samigo.poolRow("questionpool:TreeTable", IMPORTED_POOL) + ":sharelink']").click();
            Locator without = page.locator("[id='questionpoolshare:withoutAccessTable'] > tbody > tr")
                .filter(new Locator.FilterOptions().setHasText("Colleague Test"));
            // Choosing the access type submits the form, so it goes before ticking the user.
            page.waitForNavigation(() -> without.locator("select").selectOption(new SelectOption().setLabel("Read and write")));
            without.locator("input[type='checkbox']").check();
            page.locator("[id='questionpoolshare:Submit']").click();
            assertThat(page.locator("[id='questionpool:add']")).isVisible();

            loginAtPoolList(colleague);
            samigo.openPool(IMPORTED_POOL);
            page.locator("[id='editform:questionpool-questions:0:modify']").click();
            page.locator("[id='itemForm:questionItemText_textinput']").fill("MC1: Single Correct, edited by a colleague");
            samigo.clickSubmit("Save");
            assertThat(page.locator("[id='editform:questionpool-questions']")).containsText("edited by a colleague");

            loginAtPoolList(owner);
            samigo.openPool(IMPORTED_POOL);
            assertThat(page.locator("[id='editform:questionpool-questions']")).containsText("edited by a colleague");
        }
    }

    @Test
    void questionsAreSortedByEachColumn() {
        try (TestUser owner = newInstructor()) {
            importPool(owner, SMALL_POOL);
            samigo.openPool(IMPORTED_POOL);
            Locator edited = samigo.poolQuestions().filter(new Locator.FilterOptions().setHasText("MC5:")).first();
            edited.locator("a[id$=':modify']").click();
            page.locator("[id='itemForm:questionItemText_textinput']").fill("MC5: Extra Credit, edited last");
            // Every imported question is worth 10 points, so one gets other points for the sorting by points.
            samigo.points("3");
            samigo.clickSubmit("Save");
            assertThat(page.locator("[id='editform:questionpool-questions']")).containsText("edited last");

            // The question text is sorted by its first number, as the "any-number" ordering of the table does: the
            // number of the question, which the cell starts with. The table may already be sorted by a column, so the
            // direction of each click is read from the header.
            Map<String, Comparator<String>> orders = new LinkedHashMap<>();
            orders.put("Question Text", Comparator.comparingDouble(SamigoPoolsTest::firstNumber));
            orders.put("Question Type", String.CASE_INSENSITIVE_ORDER);
            orders.put("Points", Comparator.comparingDouble(Double::parseDouble));
            orders.forEach((header, order) -> {
                sortBy(header);
                List<String> first = column(header);
                assertSorted(header, first, sortedAscending(header) ? order : order.reversed());
                sortBy(header);
                List<String> second = column(header);
                assertSorted(header, second, sortedAscending(header) ? order : order.reversed());
                assertEquals(SMALL_POOL_QUESTIONS, first.size(), header);
                assertNotEquals(first, second, header);
                List<String> reversed = new ArrayList<>(second);
                Collections.reverse(reversed);
                assertEquals(first, reversed, header);
            });

            // The question edited last is the newest one.
            sortBy("Last Modified");
            sortBy("Last Modified");
            assertThat(samigo.poolQuestions().first()).containsText("edited last");
            sortBy("Last Modified");
            assertThat(samigo.poolQuestions().last()).containsText("edited last");
        }
    }

    @Test
    void previewShowsTheFeedbackAndExportsThePool() throws IOException {
        try (TestUser owner = newInstructor()) {
            importPool(owner, SMALL_POOL);
            samigo.openPool(IMPORTED_POOL);
            page.locator("[id='editform:addQlink']").click();
            page.locator("#selectQuestionType select").selectOption(new SelectOption().setLabel("Survey - Matrix of Choices"));
            samigo.clickSubmit("Save");
            samigo.questionText("Rate each topic.");
            page.locator("[id='itemForm:rowData']").fill("Algebra");
            page.locator("[id='itemForm:columnData']").fill("Easy\nHard");
            samigo.generalFeedback("Choose the rating that best fits.");
            samigo.clickSubmit("Save");

            page.locator("[id='editform:previewlink']").click();
            Locator preview = page.locator(".portletBody");
            assertThat(page.locator("#parts")).containsText("Choose the rating that best fits.");
            assertThat(preview).containsText("MC1: Single Correct");
            assertThat(preview).containsText("Selection-level feedback for correct answer");
            assertThat(preview).containsText("This is correct answer feedback");

            Download excel = page.waitForDownload(() -> page.locator("[id='previewPool:exportlink']").click());
            assertTrue(excel.suggestedFilename().matches("(?i).*\\.xlsx?"), excel.suggestedFilename());

            try (Workbook workbook = WorkbookFactory.create(excel.path().toFile())) {
                Sheet responses = workbook.getSheetAt(0);
                List<String> headers = StreamSupport.stream(responses.getRow(0).spliterator(), false)
                    .map(Cell::getStringCellValue).toList();
                int questionText = headers.indexOf("Question Text");
                int correctFeedback = headers.indexOf("Correct feedback");
                Row question = StreamSupport.stream(responses.spliterator(), false).skip(1)
                    .filter(row -> row.getCell(questionText).getStringCellValue().startsWith("MC1: Single Correct"))
                    .findFirst().orElseThrow();
                assertEquals("This is correct answer feedback", question.getCell(correctFeedback).getStringCellValue());
            }

            page.locator("[id='previewPool_cancel:cancel']").click();
            assertThat(page.locator("[id='editform:namefield']")).hasValue(IMPORTED_POOL);
        }
    }

    @Test
    void everyQuestionOfAPoolIsCopiedIntoAnAssessment() {
        try (TestUser owner = newInstructor()) {
            importPool(owner, PARTS_QUIZ);
            samigo.openTool(toolUrl);
            String title = "Pool Quiz " + sakai.randomId();
            samigo.createAssessment(title);
            Locator select = page.locator("[id='assessmentForm:parts:0:changeQType']");
            page.waitForNavigation(() -> select.selectOption(new SelectOption().setLabel("Copy from Question Pool")));
            page.locator("[id='" + samigo.poolRow("questionpool:TreeTable", IMPORTED_POOL) + ":editlink']").click();
            assertThat(samigo.poolQuestions()).hasCount(IMPORTED_QUESTIONS);
            page.locator("input[id$='importSelectAllCheck']").check();
            page.locator("[id='editform:import']").click();
            assertThat(samigo.questionSummary()).containsText(IMPORTED_QUESTIONS + " Existing Questions");
            assertThat(samigo.questions()).hasCount(IMPORTED_QUESTIONS);
        }
    }

    @Test
    void questionsAddedByHandAreCountedAndCancelledOnesAreNot() {
        try (TestUser owner = newInstructor()) {
            loginAtPoolList(owner);
            samigo.addPool("Manual Questions");
            samigo.openPool("Manual Questions");

            page.locator("[id='editform:addQlink']").click();
            page.locator("#selectQuestionType select").selectOption(new SelectOption().setLabel("True False"));
            samigo.clickSubmit("Save");
            samigo.points("5");
            samigo.questionText("The sky is blue.");
            page.locator("[id='itemForm:TF:0']").check();
            samigo.clickSubmit("Save");
            assertThat(page.locator("[id='editform:questionpool-questions']")).containsText("The sky is blue.");

            page.locator("[id='editform:addQlink']").click();
            page.locator("#selectQuestionType select").selectOption(new SelectOption().setLabel("Multiple Choice"));
            samigo.clickSubmit("Save");
            samigo.questionText("This question is cancelled.");
            samigo.clickSubmit("Cancel");
            assertThat(page.locator("[id='editform:namefield']")).hasValue("Manual Questions");

            page.locator("[id='editform:addQlink']").click();
            page.locator("[id='selectQuestionType:Cancel']").click();
            assertThat(page.locator("[id='editform:namefield']")).hasValue("Manual Questions");
            assertThat(samigo.poolQuestions()).hasCount(1);
            assertThat(page.locator("#editform")).not().containsText("This question is cancelled.");

            samigo.backToPools();
            assertThat(poolList().locator("tr").filter(new Locator.FilterOptions().setHasText("Manual Questions")).first())
                .containsText("1");
        }
    }

    @Test
    void transferredPoolMovesToTheNewOwnerUnlessCancelled() {
        try (TestUser owner = newInstructor(); TestUser colleague = newColleague()) {
            loginAtPoolList(owner);
            samigo.addPool("Manual Questions");
            page.locator("[id='questionpool:transfer']").click();
            chooseTransferPool("Manual Questions");
            page.locator("[id='transferPool:transferpoolSubmit']").click();
            assertThat(page.locator("body")).containsText("Enter the user ID for the new owner");
            page.locator("[id='transferPoolInputUser:owneruserId']").fill(colleague.username());
            page.locator("input[type='submit'][value='Continue']").first().click();
            assertThat(page.locator("body")).containsText("Ownership of the following pools will be transferred to");
            page.locator("input[type='submit'][value='Transfer Ownership']").first().click();
            assertThat(page.locator("[id='questionpool:add']")).isVisible();
            assertThat(page.locator("#questionpool")).not().containsText("Manual Questions");

            loginAtPoolList(colleague);
            Locator row = poolList().locator("tr").filter(new Locator.FilterOptions().setHasText("Manual Questions")).first();
            assertThat(row).containsText("Colleague Test");

            page.locator("[id='questionpool:transfer']").click();
            chooseTransferPool("Manual Questions");
            page.locator("[id='transferPool:transferpoolSubmit']").click();
            page.locator("[id='transferPoolInputUser:owneruserId']").fill(owner.username());
            page.locator("input[type='submit'][value='Continue']").first().click();
            page.locator("input[type='submit'][value='Cancel']").first().click();
            assertThat(poolList()).containsText("Manual Questions");
        }
    }
}
