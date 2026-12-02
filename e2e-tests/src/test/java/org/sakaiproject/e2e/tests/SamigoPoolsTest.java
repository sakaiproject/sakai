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

import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.SelectOption;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Regression checks for question pools. Pools belong to their owner, not to the site, so each
 * test works with disposable instructors that only see their own pools.
 */
class SamigoPoolsTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final Path PARTS_QUIZ = Path.of("src", "test", "resources", "fixtures", "samigo-parts-quiz.zip");
    /** The pool created by importing {@link #PARTS_QUIZ}. */
    private static final String IMPORTED_POOL = "Parts Quiz";
    private static final int IMPORTED_QUESTIONS = 54;

    private static String siteUrl;

    private SamigoUi samigo;

    @BeforeEach
    void openCourse() {
        samigo = new SamigoUi(page, sakai);
        sakai.login(INSTRUCTOR);
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse(INSTRUCTOR, List.of(SamigoUi.TOOL_ID));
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

    private void importParts(TestUser owner) {
        sakai.login(owner.username());
        samigo.openPools(siteUrl);
        samigo.importPool(PARTS_QUIZ);
    }

    private Locator poolList() {
        return page.locator("[id='questionpool:TreeTable']");
    }

    @Test
    void importedPoolKeepsItsQuestionsAndCanBeRenamed() {
        try (TestUser owner = newInstructor()) {
            importParts(owner);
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
            importParts(owner);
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
            assertThat(page.locator("#editform")).containsText(IMPORTED_QUESTIONS + " Questions");

            page.locator("#editform a").filter(new Locator.FilterOptions().setHasText("Subpool1")).first().click();
            assertThat(page.locator("[id='editform:namefield']")).hasValue("Subpool1");
            assertThat(samigo.poolQuestions()).hasCount(3);
        }
    }

    @Test
    void movedPoolBecomesASubpoolAndMovedQuestionsLeaveTheirPool() {
        try (TestUser owner = newInstructor()) {
            importParts(owner);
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
            assertThat(page.locator("#editform")).containsText((IMPORTED_QUESTIONS - 2) + " Questions");

            samigo.backToPools();
            samigo.openPool("Pool3");
            assertThat(samigo.poolQuestions()).hasCount(2);
        }
    }

    @Test
    void removedQuestionsAndDeletedPoolsAreGone() {
        try (TestUser owner = newInstructor()) {
            importParts(owner);
            samigo.openPool(IMPORTED_POOL);
            samigo.selectPoolQuestions("MC1:", "MC2:");
            page.locator("[id='editform:removeSubmit']").click();
            Locator confirmation = page.locator("#removePoolForm");
            assertThat(confirmation).containsText("Are you sure you want to remove the following question(s)?");
            assertThat(confirmation).containsText("MC1: Single Correct");
            page.locator("[id='removePoolForm:Submit']").click();
            assertThat(page.locator("#editform")).containsText((IMPORTED_QUESTIONS - 2) + " Questions");

            samigo.backToPools();
            assertThat(poolList()).containsText(Integer.toString(IMPORTED_QUESTIONS - 2));
            page.locator("[id='" + samigo.poolRow("questionpool:TreeTable", IMPORTED_POOL) + ":removeCheckbox:0']").check();
            page.locator("[id='questionpool:Submit']").click();
            assertThat(page.locator("#removePoolForm")).containsText("ALL associated subpools and questions");
            page.locator("[id='removePoolForm:Submit']").click();
            assertThat(page.locator("[id='questionpool:add']")).isVisible();
            assertThat(page.locator("#questionpool")).not().containsText(IMPORTED_POOL);
        }
    }

    @Test
    void sharedPoolIsEditedByTheSecondInstructor() {
        try (TestUser owner = newInstructor(); TestUser colleague = newColleague()) {
            importParts(owner);
            page.locator("[id='" + samigo.poolRow("questionpool:TreeTable", IMPORTED_POOL) + ":sharelink']").click();
            Locator without = page.locator("[id='questionpoolshare:withoutAccessTable'] > tbody > tr")
                .filter(new Locator.FilterOptions().setHasText("Colleague Test"));
            // Choosing the access type submits the form, so it goes before ticking the user.
            page.waitForNavigation(() -> without.locator("select").selectOption(new SelectOption().setLabel("Read and write")));
            without.locator("input[type='checkbox']").check();
            page.locator("[id='questionpoolshare:Submit']").click();
            assertThat(page.locator("[id='questionpool:add']")).isVisible();

            sakai.login(colleague.username());
            samigo.openPools(siteUrl);
            samigo.openPool(IMPORTED_POOL);
            page.locator("[id='editform:questionpool-questions:0:modify']").click();
            page.locator("[id='itemForm:questionItemText_textinput']").fill("MC1: Single Correct, edited by a colleague");
            samigo.clickSubmit("Save");
            assertThat(page.locator("[id='editform:questionpool-questions']")).containsText("edited by a colleague");

            sakai.login(owner.username());
            samigo.openPools(siteUrl);
            samigo.openPool(IMPORTED_POOL);
            assertThat(page.locator("[id='editform:questionpool-questions']")).containsText("edited by a colleague");
        }
    }

    @Test
    void previewShowsTheFeedbackAndExportsThePool() {
        try (TestUser owner = newInstructor()) {
            importParts(owner);
            samigo.openPool(IMPORTED_POOL);
            page.locator("[id='editform:previewlink']").click();
            Locator preview = page.locator(".portletBody");
            assertThat(preview).containsText("MC1: Single Correct");
            assertThat(preview).containsText("Selection-level feedback for correct answer");
            assertThat(preview).containsText("This is correct answer feedback");

            Download excel = page.waitForDownload(() -> page.locator("[id='previewPool:exportlink']").click());
            assertTrue(excel.suggestedFilename().matches("(?i).*\\.xlsx?"), excel.suggestedFilename());

            page.locator("[id='previewPool_cancel:cancel']").click();
            assertThat(page.locator("[id='editform:namefield']")).hasValue(IMPORTED_POOL);
        }
    }

    @Test
    void questionsAddedByHandAreCountedAndCancelledOnesAreNot() {
        try (TestUser owner = newInstructor()) {
            sakai.login(owner.username());
            samigo.openPools(siteUrl);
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
            sakai.login(owner.username());
            samigo.openPools(siteUrl);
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

            sakai.login(colleague.username());
            samigo.openPools(siteUrl);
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
