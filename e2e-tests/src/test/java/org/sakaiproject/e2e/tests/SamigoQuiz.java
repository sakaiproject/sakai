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

import com.microsoft.playwright.options.FilePayload;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

/** Small QTI drafts for tests of delivery and grading. The first answer is always correct. */
final class SamigoQuiz {

    private static final Path PARTS_QUIZ = Path.of("src", "test", "resources", "fixtures", "samigo-parts-quiz.zip");

    private SamigoQuiz() {
    }

    static FilePayload statements(String title, int count) {
        return quiz(title, count, "True False", "TF02", "Statement %d is true.", "True", "False", 10);
    }

    static FilePayload cancellation(String title) {
        return quiz(title, 3, "Multiple Choice", "MCSC", "Question %d: choose Correct.", "Correct", "Incorrect", 1);
    }

    private static FilePayload quiz(String title, int count, String type, String response, String prompt,
            String correct, String incorrect, int points) {
        // Samigo's QTI 1.2 importer uses displayfeedback to identify the correct response.
        StringBuilder xml = new StringBuilder(header(title));
        for (int n = 1; n <= count; n++) {
            xml.append("""
                <item ident="%1$d" title="%2$s">
                  <itemmetadata><qtimetadata>
                    <qtimetadatafield><fieldlabel>qmd_itemtype</fieldlabel><fieldentry>%2$s</fieldentry></qtimetadatafield>
                    <qtimetadatafield><fieldlabel>RANDOMIZE</fieldlabel><fieldentry>false</fieldentry></qtimetadatafield>
                  </qtimetadata></itemmetadata>
                  <presentation><flow>
                    <material><mattext>%3$s</mattext></material>
                    <response_lid ident="%4$s" rcardinality="Single"><render_choice shuffle="No">
                      <response_label ident="A"><material><mattext>%5$s</mattext></material></response_label>
                      <response_label ident="B"><material><mattext>%6$s</mattext></material></response_label>
                    </render_choice></response_lid>
                  </flow></presentation>
                  <resprocessing>
                    <outcomes><decvar defaultval="0" maxvalue="%7$d" minvalue="0" varname="SCORE"/></outcomes>
                    <respcondition continue="No" title="Correct">
                      <conditionvar><varequal case="Yes" respident="%4$s">A</varequal></conditionvar>
                      <setvar action="Add" varname="SCORE">%7$d</setvar>
                      <displayfeedback feedbacktype="Response" linkrefid="Correct"/>
                    </respcondition>
                    <respcondition continue="No" title="InCorrect">
                      <conditionvar><varequal case="Yes" respident="%4$s">B</varequal></conditionvar>
                      <setvar action="Add" varname="SCORE">0</setvar>
                      <displayfeedback feedbacktype="Response" linkrefid="InCorrect"/>
                    </respcondition>
                  </resprocessing>
                </item>
                """.formatted(n, type, prompt.formatted(n), response, correct, incorrect, points));
        }
        return assessment(xml.append("</section>").toString());
    }

    static FilePayload feedback(String title) {
        try {
            String section = Files.readString(PARTS_QUIZ.resolveSibling("samigo-feedback.xml"));
            String header = header(title);
            return assessment(header.substring(0, header.indexOf("<section ")) + section);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static FilePayload assessment(String content) {
        String xml = content + "</assessment></questestinterop>";
        return new FilePayload("quiz.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
    }

    /** Keep the exported assessment settings, including the option to enable automatic submission. */
    private static String header(String title) {
        try (ZipFile zip = new ZipFile(PARTS_QUIZ.toFile());
                InputStream entry = zip.getInputStream(zip.getEntry("exportAssessment.xml"))) {
            String xml = new String(entry.readAllBytes(), StandardCharsets.UTF_8);
            String escapedTitle = title.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;");
            return xml.substring(0, xml.indexOf("<item "))
                .replace("title=\"Parts Quiz\"", "title=\"" + escapedTitle + "\"")
                .replaceFirst("<qtimetadata>", "<qtimetadata><qtimetadatafield>"
                    + "<fieldlabel>automaticSubmission_isInstructorEditable</fieldlabel>"
                    + "<fieldentry>true</fieldentry></qtimetadatafield>");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
