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
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.LoadState;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics + Assignments regression script, "Duplicate and Import" sheet: duplicating an assignment keeps its rubric
 * settings, and importing the assignments and rubrics of a site, replacing or merging, published or not, keeps them
 * too. The rubrics are made through the Rubrics API.
 */
class RubricsAssignmentsImportTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of(AssignmentsUi.TOOL_ID, "sakai\\.gradebookng", "sakai\\.rubrics");
    private static final long IMPORT_TIMEOUT = 120_000;

    /** Site 1, set up once for the class, and the expected settings of its assignments. */
    private static String sourceUrl;
    private static List<Expected> sourceAssignments;

    private AssignmentsUi assignments;
    private RubricAssociationUi form;
    private RubricsUi rubrics;
    private GradebookUi gradebook;

    /** The rubric settings an assignment should have; the rubric list shows the rubric's own points. */
    private record Expected(String title, String points, String rubric, String rubricPoints, boolean adjust,
            boolean hide) {
    }

    @BeforeEach
    void setUp() {
        assignments = new AssignmentsUi(page, sakai);
        form = new RubricAssociationUi(page, assignments);
        rubrics = new RubricsUi(page);
        gradebook = new GradebookUi(page, sakai);
        sakai.login(INSTRUCTOR);
    }

    /** Sections 1 and 2: duplicates of an assignment keep its rubric settings until they're changed. */
    @Test
    void duplicatesKeepTheRubricSettings() {
        List<Expected> expected = ensureSource();
        assignments.open(sourceUrl);
        for (Expected assignment : expected) {
            assertThat(row(assignment.title(), false)).hasCount(1);
            assertThat(row(assignment.title(), false).locator("sakai-rubric-student-button a")).isVisible();
        }
    }

    /** Section 3: replacing the data of a site imports the assignments as drafts, with their rubrics. */
    @Test
    void replacingImportsDraftsWithTheirRubrics() {
        importInto(false, false);
    }

    /** Section 4: replacing and publishing imports the assignments posted, with their rubrics. */
    @Test
    void replacingAndPublishingImportsPostedAssignmentsWithTheirRubrics() {
        importInto(false, true);
    }

    /** Section 5: merging keeps the assignments of the site and adds the others as drafts, with their rubrics. */
    @Test
    void mergingImportsDraftsWithTheirRubrics() {
        importInto(true, false);
    }

    /** Section 6: merging and publishing adds the assignments posted, with their rubrics. */
    @Test
    void mergingAndPublishingImportsPostedAssignmentsWithTheirRubrics() {
        importInto(true, true);
    }

    /** Whether every posted assignment of the list shows its rubric icon, which the list draws after it loads. */
    private boolean rubricIconsShown(List<Expected> expected) {
        try {
            for (Expected assignment : expected) {
                row(assignment.title(), false).locator("sakai-rubric-student-button a")
                        .waitFor(new Locator.WaitForOptions().setTimeout(5_000));
            }
            return true;
        } catch (TimeoutError notYet) {
            return false;
        }
    }

    /**
     * Steps x.01 - x.10: a site with an assignment of its own, "Clobber", imports the Assignments and Rubrics of
     * Site 1. Replacing removes Clobber and merging keeps it; publishing posts the imported assignments.
     */
    private void importInto(boolean merge, boolean publish) {
        List<Expected> expected = ensureSource();
        String siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        String clobber = "Clobber " + sakai.randomId();
        assignments.open(siteUrl);
        assignments.createAssignment(clobber);

        page.navigate(siteUrl);
        sakai.toolClick("Site Info");
        page.locator(".navIntraTool a, .navIntraTool button")
                .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^Import from Site$", Pattern.CASE_INSENSITIVE)))
                .first().click();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions()
                .setName("I would like to " + (merge ? "merge my data" : "replace my data"))).click();
        String sourceId = sakai.siteIdFromUrl(sourceUrl);
        page.locator("input[name='importSites'][value='" + sourceId + "']").check();
        continueOrFinish();
        page.locator("[id='toolSite-" + AssignmentsUi.TOOL_ID.replace("\\", "") + "-" + sourceId + "']").check();
        page.locator("[id='toolSite-sakai.rubrics-" + sourceId + "']").check();
        if (publish) {
            page.locator("input[name='sakai.assignment.grades$" + sourceId + "-import-option-publish']").check();
        }
        // Finish asks to confirm the merge or the replacement.
        page.onceDialog(dialog -> dialog.accept());
        continueOrFinish();

        // The import runs in the background: wait for the last assignment of Site 1 and, when they are posted, for
        // the rubric icon of each one, which only shows once its rubric association has been imported too.
        String last = expected.get(expected.size() - 1).title();
        page.waitForCondition(() -> {
            assignments.open(siteUrl);
            return row(last, !publish).count() == 1 && (!publish || rubricIconsShown(expected));
        }, new Page.WaitForConditionOptions().setTimeout(IMPORT_TIMEOUT));

        // x.08 - x.09: Clobber and the imported assignments, drafts or posted, with the rubric icon when posted.
        assertThat(row(clobber, false)).hasCount(merge ? 1 : 0);
        for (Expected assignment : expected) {
            assertThat(row(assignment.title(), !publish)).hasCount(1);
            if (publish) {
                assertThat(row(assignment.title(), false).locator("sakai-rubric-student-button a")).isVisible();
            }
        }

        // 4.08 / 6.08: the Gradebook items of the posted ones, with the rubric icon.
        if (publish) {
            gradebook.open(siteUrl);
            for (Expected assignment : expected) {
                assertThat(gradebook.column(assignment.title()).locator(".si-sakai-rubrics")).isVisible();
            }
        }

        // x.09 / x.10: the rubric settings, with the rubrics imported into this site.
        for (Expected assignment : expected) {
            assertSettings(edit(siteUrl, assignment.title(), !publish), assignment);
            assignments.formButton("cancel");
        }
    }

    /**
     * Site 1 with its three rubrics and three assignments (section 1), and the duplicates of section 2, whose
     * settings are checked as they're made. It's made once for the class.
     */
    private List<Expected> ensureSource() {
        if (sourceAssignments != null) {
            return sourceAssignments;
        }
        String id = sakai.randomId();
        String siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        String abc = "ABC " + id;
        String def = "DEF " + id;
        String ghi = "GHI " + id;
        // 1.02 - 1.04: ABC and DEF of 30 and 40 points, GHI weighted.
        rubrics.createRubricWithCriteria(siteUrl, abc, new double[] {0, 5, 10}, new double[] {0, 5, 10},
                new double[] {0, 2, 4, 6, 8, 10});
        rubrics.createRubricWithCriteria(siteUrl, def, new double[] {0, 5, 10, 15}, new double[] {0, 5, 10, 15},
                new double[] {0, 5}, new double[] {0, 5});
        double[] twenty = {0, 5, 10, 15, 20};
        rubrics.createWeightedRubric(siteUrl, ghi, new double[] {50, 25, 15, 10}, twenty, twenty, twenty, twenty);

        // 1.05 - 1.07
        Expected a = new Expected("Assignment A " + id, "30", abc, "30", true, false);
        Expected b = new Expected("Assignment B " + id, "40", def, "40", true, false);
        Expected c = new Expected("Assignment C " + id, "40", ghi, "20", true, false);
        for (Expected assignment : List.of(a, b, c)) {
            form.create(siteUrl, assignment.title(), assignment.points(), assignment.rubric(), assignment.adjust(),
                    assignment.hide());
        }

        // 2.01 - 2.03: the script names the copy of B "Assignment C" again; here it's "Assignment B2".
        Expected b2 = new Expected("Assignment B2 " + id, "40", def, "40", true, false);
        duplicate(siteUrl, b, b2);
        // 2.04 - 2.06
        Expected d = new Expected("Assignment D " + id, "30", abc, "30", true, true);
        duplicate(siteUrl, a, d);
        // 2.07 - 2.09
        Expected e = new Expected("Assignment E " + id, "30", abc, "30", false, true);
        duplicate(siteUrl, d, e);

        sourceUrl = siteUrl;
        sourceAssignments = List.of(a, b, c, b2, d, e);
        return sourceAssignments;
    }

    /** Duplicates an assignment, checks that the draft copy has its settings, and posts it with others. */
    private void duplicate(String siteUrl, Expected original, Expected copy) {
        assignments.open(siteUrl);
        assignments.assignmentAction(original.title(), "Duplicate");
        String copyTitle = original.title() + " - Copy";
        assignments.open(siteUrl);
        assertThat(row(copyTitle, true)).hasCount(1);
        Locator association = edit(siteUrl, copyTitle, true);
        assertSettings(association, new Expected(copyTitle, original.points(), original.rubric(),
                original.rubricPoints(), original.adjust(), original.hide()));
        assignments.title(copy.title());
        Locator adjust = association.locator("input[name='rbcs-config-fineTunePoints']");
        if (!copy.adjust() && adjust.isChecked()) {
            // Dropping adjusted scores asks first.
            page.onceDialog(dialog -> dialog.accept());
        }
        adjust.setChecked(copy.adjust());
        association.locator("input[name='rbcs-config-hideStudentPreview']").setChecked(copy.hide());
        assignments.post();
        assertThat(row(copy.title(), false)).hasCount(1);
    }

    /** The row of an assignment of the list, a draft or not, by its whole title. */
    private Locator row(String title, boolean draft) {
        String prefix = draft ? "Draft -\\s*" : "";
        return page.locator("#assignments-list tbody tr").filter(new Locator.FilterOptions().setHas(
                page.locator("td[headers='title'] a").filter(new Locator.FilterOptions().setHasText(
                        Pattern.compile("^\\s*" + prefix + AssignmentsUi.literal(title) + "\\s*$")))));
    }

    /** Opens the form of an assignment, a draft or not, and returns its rubric options once they have loaded. */
    private Locator edit(String siteUrl, String title, boolean draft) {
        assignments.open(siteUrl);
        return form.loaded(() -> {
            row(title, draft).locator(".itemAction a")
                    .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*Edit\\b"))).first().click();
            page.waitForLoadState();
        });
    }

    private static void assertSettings(Locator association, Expected expected) {
        RubricAssociationUi.assertSettings(association, expected.rubric(), expected.rubricPoints(), expected.adjust(),
                expected.hide());
    }

    private void continueOrFinish() {
        Locator button = page.locator("input[type='submit'][value='Continue'], input[type='submit'][value='Finish'], "
                + "#siteimport-finish-button").first();
        assertThat(button).isVisible();
        button.click();
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);
    }
}
