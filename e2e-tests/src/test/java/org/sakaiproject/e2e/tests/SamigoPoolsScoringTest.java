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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.SelectOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Auto scoring of every question type and scoring option, using the community "Parts Quiz":
 * 54 questions worth 10 points each, with points deducted, minimum points, partial credit,
 * all or nothing and extra credit. The student answers are chosen so that each option changes
 * the score, and the expected values follow the rules in GradingService.
 */
class SamigoPoolsScoringTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    private static final Path PARTS_QUIZ = Path.of("src", "test", "resources", "fixtures", "samigo-parts-quiz.zip");
    private static final String QUIZ = "Parts Quiz";
    /** 54 questions of 10 points, less the 14 extra credit ones. */
    private static final String MAX_SCORE = "400";

    /** Matching prompts and the choice each one belongs to. */
    private static final Map<String, String> MATCHES = Map.of(
        "Eins", "One", "Zwei", "Two", "Drei", "Three", "Vier", "Four",
        "Uno", "One", "Dos", "Two", "Tres", "Three", "Cuatro", "Four",
        "Odd one", "None of the Above");

    /** Expected auto score of each question, in delivery order, for the answers in {@link #answerEveryPart}. */
    private static final double[] EXPECTED = {
        // Part 1: multiple choice
        10, // MC1 right answer
        -2, // MC2 wrong answer, 2 points deducted
        0.5, // MC3 wrong answer with 5% partial credit
        2, // MC4 wrong answer, minimum 2
        10, // MC5 right answer, extra credit
        0, // MC6 wrong answer, nothing deducted
        -2, // MC7 wrong answer, 2 points deducted
        2, // MC8 wrong answer, minimum 2
        10, // MC9 one of the right answers, extra credit
        5, // MC10 correct minus incorrect: two right and one wrong
        0, // MC11 all or nothing: one of two right answers
        -2, // MC12 all or nothing with a wrong answer, 2 points deducted
        2, // MC13 correct minus incorrect below zero, minimum 2
        10, // MC14 both right answers, extra credit
        10, // MC15 all or nothing, both right answers, extra credit
        // Part 2: file upload and audio, left blank
        0, 0, 0, 0,
        // Part 3: fill in the blank
        10, // FITB1 red
        5, // FITB2 one of two blanks
        5, // FITB3 case sensitive: "red" for "Red"
        5, // FITB4 mutually exclusive: the same answer twice
        5, // FITB5 case sensitive and mutually exclusive: "heads" for "Heads"
        10, // FITB6 ignore spaces: "North Carolina"
        0, // FB7 case sensitive and ignore spaces: "north carolina"
        10, // FITB8 b<a
        10, // FITB9 b>a
        2, // FITB10 both blanks wrong, minimum 2
        10, // FITB11 both blanks right, extra credit
        // Part 4: numeric and calculated
        10, // NUM1 9
        2, // NUM2 wrong, minimum 2
        10, // NUM3 inside a positive range
        10, // NUM4 inside a negative range
        0, // NUM5 wrong, extra credit
        0, // CALC1 wrong, extra credit
        10, // CALC2 right
        // Part 5: matching
        10, // MAT1 every pair
        2, // MAT2 every pair wrong, minimum 2
        5, // MAT3 two of four pairs, extra credit
        10, // MAT4 every pair of eight
        0, // MAT5 blank: the minimum only applies to answered questions
        5, // MAT6 four of eight pairs, extra credit
        10, // MAT7 every pair and the "None of the Above" one
        8, // MAT8 four of five pairs, above the minimum
        2, // MAT9 only the "None of the Above" pair, extra credit
        // Part 6: true false and essay
        10, // TF1 true
        2, // TF2 false, minimum 2
        -2, // TF3 false, 2 points deducted
        10, // TF4 true, extra credit
        0, // SA1 answered, graded by hand
        2, // SA2 answered, minimum 2
        0, // SA3 blank
        0, // SA4 blank
    };

    private static String siteUrl;

    private SamigoUi samigo;

    @BeforeEach
    void publishPartsQuiz() {
        samigo = new SamigoUi(page, sakai);
        sakai.login(INSTRUCTOR);
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse(INSTRUCTOR, List.of(SamigoUi.TOOL_ID));
            samigo.open(siteUrl);
            samigo.importAssessment(PARTS_QUIZ);
            samigo.publishDraft(QUIZ);
        }
    }

    @Test
    void deliveryShowsThePointsDeductionsAndExtraCredit() {
        try (TestUser student = samigo.newMember(siteUrl, "samigo-score", "Student")) {
            sakai.login(student.username());
            begin();
            assertThat(page.locator("body")).containsText("Question 1 of 54");
            assertThat(page.locator("body")).containsText("10 Points. Points deducted for incorrect answer: 2.0");
            assertThat(page.locator("body")).containsText("10 Points(Extra Credit)");
        }
    }

    @Test
    void everyAnswerIsScoredByItsQuestionSettings() {
        try (TestUser student = samigo.newMember(siteUrl, "samigo-score", "Student")) {
            sakai.login(student.username());
            begin();
            answerEveryPart();

            sakai.login(INSTRUCTOR);
            samigo.open(siteUrl);
            page.locator("a[id$=':authorIndexToScore1']").first().click();
            assertThat(page.locator("body")).containsText("Max Score Possible: " + MAX_SCORE);
            Locator row = page.locator("tr").filter(new Locator.FilterOptions().setHasText(student.username())).first();
            double total = 0;
            for (double score : EXPECTED) {
                total += score;
            }
            assertThat(row).isVisible();
            double autoScore = scoreIn(row, "totalAutoScore");
            double finalScore = scoreIn(row, "finalScore");

            row.locator("a").filter(new Locator.FilterOptions().setHasText("Test, E2E")).first().click();
            Locator scores = page.locator("input[id$=':adjustedScore']");
            assertThat(scores).hasCount(EXPECTED.length);
            List<String> labels = page.locator(".samigo-question-callout").allInnerTexts();
            List<String> wrong = new ArrayList<>();
            List<String> actual = ((List<?>) scores.evaluateAll("inputs => inputs.map(i => i.value)"))
                .stream().map(String::valueOf).toList();
            for (int i = 0; i < EXPECTED.length; i++) {
                double score = Double.parseDouble(actual.get(i));
                if (Math.abs(score - EXPECTED[i]) > 0.001) {
                    String label = i < labels.size() ? labels.get(i).strip().split("\\s+-\\s+|\\n")[0] : "";
                    wrong.add("Q" + (i + 1) + " " + label + ": expected " + EXPECTED[i] + " but was " + score);
                }
            }
            assertTrue(wrong.isEmpty(), String.join("\n", wrong));
            assertEquals(EXPECTED.length, actual.size());
            assertEquals(total, autoScore, 0.001, "Score");
            assertEquals(total, finalScore, 0.001, "Final Score");
        }
    }

    /** The number in the Total Scores column whose header sorts by {@code sortBy}, e.g. "finalScore". */
    private double scoreIn(Locator row, String sortBy) {
        Locator headers = page.locator("[id='editTotalResults:totalScoreTable'] > thead > tr > th");
        int column = ((Number) headers.evaluateAll(
            "(cells, id) => cells.findIndex(cell => cell.querySelector(`a[id$=':${id}']`))", sortBy)).intValue();
        assertTrue(column >= 0, "Total Scores has a column sorted by " + sortBy);
        String text = row.locator(":scope > td:nth-child(" + (column + 1) + ")").innerText().strip();
        Matcher number = Pattern.compile("-?\\d+(\\.\\d+)?").matcher(text);
        assertTrue(number.find(), sortBy + " has no score: " + text);
        return Double.parseDouble(number.group());
    }

    // ---- Delivery ----------------------------------------------------------------------------

    private void begin() {
        samigo.open(siteUrl);
        page.locator("[id='selectIndexForm:selectTable'] a[id$=':takeAssessment']")
            .filter(new Locator.FilterOptions().setHasText(QUIZ)).click();
        Locator pledge = page.locator("[id='takeAssessmentForm:honor_pledge']");
        if (pledge.count() > 0) {
            pledge.check();
        }
        page.locator("input[type='submit'][value='Begin Assessment'], button:has-text('Begin Assessment')").first().click();
        assertThat(page.locator(".samigo-question-callout").first()).isVisible();
    }

    /** The question whose text contains {@code prefix}, such as "MC2:". */
    private Locator question(String prefix) {
        return page.locator(".samigo-question-callout")
            .filter(new Locator.FilterOptions().setHasText(prefix));
    }

    /** Ticks the choices of a multiple choice or true false question, A being 0. */
    private void choose(String prefix, int... choices) {
        Locator inputs = question(prefix).locator("input[type='radio'], input[type='checkbox']");
        for (int choice : choices) {
            inputs.nth(choice).check();
        }
    }

    private void blanks(String prefix, String... answers) {
        Locator inputs = question(prefix).locator("input[type='text']");
        for (int i = 0; i < answers.length; i++) {
            inputs.nth(i).fill(answers[i]);
        }
    }

    /** Pairs each prompt with a choice. The choices are shuffled, so their letters are looked up by text. */
    private void match(String prefix, Map<String, String> pairs) {
        Locator question = question(prefix);
        Map<String, String> letters = new HashMap<>();
        for (String choice : question.locator("ol li .mcAnswerText").allInnerTexts()) {
            String[] parts = choice.strip().split("\\.\\s+", 2);
            letters.put(parts[1].strip(), parts[0]);
        }
        pairs.forEach((prompt, choice) -> question.locator("tr")
            .filter(new Locator.FilterOptions().setHasText(Pattern.compile("\\d+\\. " + prompt + "\\s*$")))
            .locator("select").selectOption(new SelectOption().setLabel(letters.get(choice))));
    }

    private Map<String, String> pairs(String... promptsAndChoices) {
        Map<String, String> pairs = new HashMap<>();
        for (int i = 0; i < promptsAndChoices.length; i += 2) {
            pairs.put(promptsAndChoices[i], promptsAndChoices[i + 1]);
        }
        return pairs;
    }

    /** Answers the calculated question from the numbers it was given. */
    private void calculated(Locator question, boolean right) {
        Matcher numbers = Pattern.compile("Kevin has (\\d+) apples\\. He buys (\\d+) more\\. Now Kevin has \\d+\\. Jane eats (\\d+) apples")
            .matcher(question.innerText());
        assertTrue(numbers.find(), question.innerText());
        int left = Integer.parseInt(numbers.group(1)) + Integer.parseInt(numbers.group(2)) - Integer.parseInt(numbers.group(3));
        question.locator("input[type='text']").first().fill(Integer.toString(right ? left : left + 100));
    }

    private void essay(String prefix, String text) {
        // The rich text editor is only loaded on request, so the answer goes in the plain text area.
        question(prefix).locator("textarea.simple_text_area").fill(text);
    }

    private void nextPart() {
        page.locator("[id='takeAssessmentForm:next']").click();
        assertThat(page.locator(".samigo-question-callout").first()).isVisible();
    }

    private void answerEveryPart() {
        // A is the right answer of the single correct questions; A and B of the multiple correct ones.
        choose("MC1:", 0);
        choose("MC2:", 1);
        choose("MC3:", 1);
        choose("MC4:", 1);
        choose("MC5:", 0);
        choose("MC6:", 2);
        choose("MC7:", 2);
        choose("MC8:", 2);
        choose("MC9:", 1);
        choose("MC10:", 0, 1, 2);
        choose("MC11:", 0);
        choose("MC12:", 0, 2);
        choose("MC13:", 2);
        choose("MC14:", 0, 1);
        choose("MC15:", 0, 1);
        nextPart();

        nextPart();

        blanks("FITB1:", "red");
        blanks("FITB2:", "red", "green");
        blanks("FITB3:", "red", "Blue");
        blanks("FITB4:", "Heads", "Heads");
        blanks("FITB5:", "heads", "Tails");
        blanks("FITB6:", "North Carolina");
        blanks("FB7:", "north carolina");
        blanks("FITB8:", "b<a");
        blanks("FITB9:", "b>a");
        blanks("FITB10:", "green", "green");
        blanks("FITB11:", "red", "blue");
        nextPart();

        blanks("NUM1:", "9");
        blanks("NUM2:", "40");
        blanks("NUM3:", "1.9");
        blanks("NUM4:", "-1.9");
        blanks("NUM5:", "8");
        calculated(question("CALC1:"), false);
        calculated(question("Kevin has").filter(new Locator.FilterOptions().setHasNotText("CALC1:")), true);
        nextPart();

        match("MAT1:", pairs("Eins", "One", "Zwei", "Two", "Drei", "Three", "Vier", "Four"));
        match("MAT2:", pairs("Eins", "Two", "Zwei", "One", "Drei", "Four", "Vier", "Three"));
        match("MAT3:", pairs("Eins", "One", "Zwei", "Two", "Drei", "Four", "Vier", "Three"));
        match("MAT4:", MATCHES.entrySet().stream().filter(e -> !e.getKey().equals("Odd one"))
            .collect(HashMap::new, (m, e) -> m.put(e.getKey(), e.getValue()), Map::putAll));
        match("MAT6:", pairs("Eins", "One", "Zwei", "Two", "Drei", "Three", "Vier", "Four",
            "Uno", "Two", "Dos", "One", "Tres", "Four", "Cuatro", "Three"));
        match("MAT7:", pairs("Eins", "One", "Zwei", "Two", "Drei", "Three", "Vier", "Four", "Odd one", "None of the Above"));
        match("MAT8:", pairs("Eins", "One", "Zwei", "Two", "Drei", "Three", "Vier", "Four", "Odd one", "One"));
        match("MAT9:", pairs("Odd one", "None of the Above"));
        nextPart();

        choose("TF1:", 0);
        choose("TF2:", 1);
        choose("TF3:", 1);
        choose("TF4:", 0);
        essay("SA1:", "An answer for the instructor to grade.");
        essay("SA2:", "An answer below the minimum.");

        page.locator("[id$=':submitForGrade']").first().click();
        page.locator("[id$=':submitForGrade'], input[type='submit'][value='Submit for Grading']").first().click();
        assertThat(page.locator("body")).containsText("Confirmation Number");
    }
}
