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
import com.microsoft.playwright.assertions.LocatorAssertions;
import java.net.URI;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Rubrics - Samigo regression script, "Basic Functionality" sheet: which questions can be graded with a
 * rubric, the rubric preview for students taking the test from Tests & Quizzes and from Lessons, and the
 * ungraded rubric in the feedback.
 */
class SamigoRubricsBasicTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final List<String> TOOLS = List.of("sakai\\.rubrics", SamigoUi.TOOL_ID, "sakai\\.lessonbuildertool");

    private static final List<String> RUBRIC_TYPES = List.of("Short Answer/Essay", "File Upload", "Student Audio Response");
    private static final List<String> OTHER_TYPES = List.of("Calculated Question", "Extended Matching Items", "Fill in the Blank",
        "Hot Spot", "Matching", "Multiple Choice", "Numeric Response", "Survey", "Survey - Matrix of Choices", "True False");
    /** The question type hidden by default, shown only when samigo.question.show.extendedmatchingitems is true. */
    private static final String HIDDEN_BY_DEFAULT_TYPE = "Extended Matching Items";
    /** The option value of that type, TypeIfc.EXTENDED_MATCHING_ITEMS, which does not change with its label. */
    private static final String HIDDEN_BY_DEFAULT_VALUE = "14";

    /** Every feedback component, by its checkbox id on the settings of a draft. */
    private static final List<String> DRAFT_COMPONENTS = List.of("1", "3", "9", "2", "4", "6", "7", "5", "8");
    /** "Feedback or comments for individual questions", by its checkbox id on the settings of a published test. */
    private static final String QUESTION_LEVEL = "12";
    /** Lessons opens a linked test in a frame several seconds after showing the item page. */
    private static final double TOOL_LOAD_TIMEOUT = 30_000;

    private static String siteUrl;

    private SamigoUi samigo;
    private RubricsUi rubrics;
    private LessonsUi lessons;

    @BeforeEach
    void openCourse() {
        samigo = new SamigoUi(page, sakai);
        rubrics = new RubricsUi(page);
        lessons = new LessonsUi(page, sakai);
        sakai.login(INSTRUCTOR);
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse(INSTRUCTOR, TOOLS);
        }
    }

    @Test
    void onlyEssayFileUploadAndAudioQuestionsCanUseARubric() {
        samigo.open(siteUrl);
        samigo.createAssessment("Rubric question types " + sakai.randomId());
        for (String type : RUBRIC_TYPES) {
            samigo.startQuestion(1, type);
            assertThat(page.locator("sakai-rubric-association input[name='rbcs-associate']")).not().hasCount(0);
            samigo.clickSubmit("Cancel");
            assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
        }
        Locator hiddenByDefault = page.locator("[id='assessmentForm:parts:0:changeQType'] option[value='" + HIDDEN_BY_DEFAULT_VALUE + "']");
        for (String type : OTHER_TYPES) {
            // Only the type hidden by default may be missing, told by its value so a renamed label still fails
            // in startQuestion, as any other missing type does.
            if (type.equals(HIDDEN_BY_DEFAULT_TYPE) && hiddenByDefault.count() == 0) {
                continue;
            }
            samigo.startQuestion(1, type);
            assertThat(page.locator("sakai-rubric-association")).hasCount(0);
            samigo.clickSubmit("Cancel");
            assertThat(page.locator("[id='assessmentForm:parts']")).isVisible();
        }
    }

    @Test
    void studentsPreviewTheRubricAndSeeItUngradedInTheFeedback() {
        String id = sakai.randomId();
        String rubric = "Basic rubric " + id;
        String title = "Basic rubric test " + id;
        rubrics.createRubric(siteUrl, rubric);
        samigo.open(siteUrl);
        samigo.createAssessment(title);
        addRubricQuestion("Short Answer/Essay", "Essay " + id, rubric, true);
        addRubricQuestion("File Upload", "Upload " + id, rubric, true);
        addRubricQuestion("Student Audio Response", "Audio " + id, rubric, false);
        assertThat(rubricIcons()).hasCount(3);

        // Turning the rubric off and on again for a question hides and shows its icon.
        editQuestion(0);
        page.locator("sakai-rubric-association #dont-associate-radio").check();
        samigo.saveQuestion();
        assertThat(rubricIcon(0)).hasCount(0);
        assertThat(rubricIcons()).hasCount(2);
        editQuestion(0);
        rubrics.useRubric(rubric);
        samigo.saveQuestion();
        assertThat(rubricIcon(0)).hasCount(1);
        assertThat(rubricIcons()).hasCount(3);

        samigo.openSettings();
        samigo.singlePage();
        samigo.settingsRadio("feedbackDelivery", "4");
        samigo.settingsRadio("feedbackComponentOption", "2");
        for (String box : DRAFT_COMPONENTS) {
            page.locator("[id='assessmentSettingsAction:feedbackCheckbox" + box + "']").check();
        }
        samigo.saveSettingsAndPublish();
        String testPath = publishedPath();
        samigo.confirmPublish(title);

        // The test is linked twice from Lessons: from Add Content, and from a link in a text item.
        String lessonsPage = "Rubric test page " + id;
        lessons.open(siteUrl);
        lessons.createTopLevelPage(lessonsPage);
        lessons.linkExisting("Link to a Test or Quiz", title);
        lessons.addText("<p><a href=\"" + testPath + "\">Take " + title + "</a></p>");

        try (TestUser first = samigo.newMember(siteUrl, "rubrics-basic", "Student");
             TestUser second = samigo.newMember(siteUrl, "rubrics-basic", "Student");
             TestUser third = samigo.newMember(siteUrl, "rubrics-basic", "Student")) {
            sakai.login(first.username());
            samigo.open(siteUrl);
            samigo.begin(title);
            takeWithPreviews(page, page.locator("body"), id);

            sakai.login(second.username());
            Locator frame = openFromLessons(lessonsPage, title);
            beginIn(frame);
            takeWithPreviews(page, frame, id);

            sakai.login(third.username());
            page.navigate(siteUrl);
            sakai.toolClick(lessonsPage);
            // Lessons opens links of a text item in a new tab.
            Page tab = page.waitForPopup(() -> page.locator("a")
                .filter(new Locator.FilterOptions().setHasText("Take " + title)).click());
            beginIn(tab.locator("body"));
            takeWithPreviews(tab, tab.locator("body"), id);
            tab.close();

            sakai.login(first.username());
            assertUngradedRubrics(feedbackFromLessons(lessonsPage, title), 3);
            sakai.login(second.username());
            assertUngradedRubrics(feedbackFromTestsAndQuizzes(), 3);

            sakai.login(INSTRUCTOR);
            samigo.open(siteUrl);
            samigo.openPublishedSettings(title);
            page.locator("[id='assessmentSettingsAction:feedbackCheckbox" + QUESTION_LEVEL + "']").uncheck();
            samigo.savePublishedSettings();

            sakai.login(first.username());
            assertUngradedRubrics(feedbackFromLessons(lessonsPage, title), 0);
            sakai.login(second.username());
            assertUngradedRubrics(feedbackFromTestsAndQuizzes(), 0);
        }
    }

    // ---- Instructor ----------------------------------------------------------------------------

    private void addRubricQuestion(String type, String text, String rubric, boolean adjustScores) {
        samigo.startQuestion(1, type);
        samigo.points(Integer.toString(RubricsUi.MAX_POINTS));
        samigo.questionText(text);
        rubrics.useRubric(rubric);
        page.locator("input[name='rbcs-config-fineTunePoints']").setChecked(adjustScores);
        samigo.saveQuestion();
    }

    private void editQuestion(int index) {
        page.locator("[id='assessmentForm:parts:0:parts:" + index + ":modify']").click();
        assertThat(page.locator("sakai-rubric-association input[name='rbcs-associate']").first()).isVisible();
    }

    private Locator rubricIcons() {
        return page.locator("[id='assessmentForm:parts'] span[id$=':rubrics-question-icon']");
    }

    private Locator rubricIcon(int index) {
        return page.locator("[id='assessmentForm:parts:0:parts:" + index + ":rubrics-question-icon']");
    }

    /** The path of the link to the test shown on the Publish Assessment page. */
    private String publishedPath() {
        Locator publishPage = page.locator("#publishAssessmentForm");
        assertThat(publishPage).containsText("available on");
        Matcher link = Pattern.compile("https?://\\S+/samigo-app/servlet/Login\\?id=[\\w-]+").matcher(publishPage.innerText());
        assertTrue(link.find(), "The publish page shows the link to the test");
        URI uri = URI.create(link.group());
        return uri.getRawPath() + "?" + uri.getRawQuery();
    }

    // ---- Student -------------------------------------------------------------------------------

    /** Opens the test from its Lessons item and returns the frame Lessons shows it in. */
    private Locator openFromLessons(String lessonsPage, String title) {
        page.navigate(siteUrl);
        sakai.toolClick(lessonsPage);
        lessons.item(title).locator("a.itemlink").first().click();
        Locator frame = page.frameLocator("#iframe1").locator("body");
        assertThat(frame.locator("#takeAssessmentForm"))
            .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(TOOL_LOAD_TIMEOUT));
        return frame;
    }

    private static void beginIn(Locator root) {
        Locator begin = root.locator("input[type='submit'][value='Begin Assessment']");
        assertThat(begin).isVisible();
        begin.click();
        assertThat(root.locator("#takeAssessmentForm .samigo-question-callout").first()).isVisible();
    }

    /**
     * Checks that each question with a rubric offers its preview, opens one, answers the essay and submits.
     * The preview opens in {@code top}, the page around the frame of the test when it is taken from Lessons.
     */
    private static void takeWithPreviews(Page top, Locator root, String id) {
        Locator previews = root.locator("sakai-rubric-student-preview-button button");
        assertThat(previews).hasCount(3);
        for (int i = 0; i < 3; i++) {
            previews.nth(i).click();
            Locator preview = top.locator("#rubric-preview");
            assertThat(preview.locator("sakai-rubric-student .criterion-title").first()).isVisible();
            assertThat(RubricsUi.selected(preview)).hasCount(0);
            preview.locator(".btn-close").click();
            assertThat(preview).isHidden();
        }
        root.locator(".samigo-question-callout").filter(new Locator.FilterOptions().setHasText("Essay " + id))
            .locator("textarea").first().fill("Essay answer " + id);
        root.locator("[id$=':submitForGrade'], [id='takeAssessmentForm:submitForm']").first().click();
        root.locator("input[type='submit'][value='Submit for Grading']").first().click();
        assertThat(root).containsText("Confirmation Number");
    }

    /**
     * Opens the feedback from the Review Submission(s) link Lessons adds to the test once it is submitted,
     * which shows the student's submissions of the test.
     */
    private Locator feedbackFromLessons(String lessonsPage, String title) {
        page.navigate(siteUrl);
        sakai.toolClick(lessonsPage);
        lessons.item(title).locator("a.itemlink").filter(new Locator.FilterOptions().setHasText("Review Submission(s)")).click();
        Locator frame = page.frameLocator("#iframe1").locator("body");
        Locator review = frame.locator("[id='selectIndexForm:reviewTable'] a[title='Review Assessment']");
        assertThat(review).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(TOOL_LOAD_TIMEOUT));
        review.click();
        return frame;
    }

    private Locator feedbackFromTestsAndQuizzes() {
        samigo.open(siteUrl);
        page.locator("[id='selectIndexForm:reviewTable'] a[title='Review Assessment']").first().click();
        return page.locator("body");
    }

    /** Checks how many questions of the feedback show their rubric, with no rating chosen. */
    private static void assertUngradedRubrics(Locator feedback, int count) {
        assertThat(feedback.locator(".samigo-question-callout").first()).isVisible();
        if (count > 0) {
            // The rubric is drawn once it and the student's evaluation are fetched.
            assertThat(feedback.locator("sakai-rubric-student:has(.criterion-title)")).hasCount(count);
        } else {
            assertThat(feedback.locator("sakai-rubric-student")).hasCount(0);
        }
        assertThat(RubricsUi.selected(feedback)).hasCount(0);
    }
}
