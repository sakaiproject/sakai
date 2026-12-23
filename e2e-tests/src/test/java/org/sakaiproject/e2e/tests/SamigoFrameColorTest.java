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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.microsoft.playwright.Locator;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;

/**
 * The color an instructor chooses for an assessment frames it while the students take it, instead of filling its
 * background, so the text stays readable in light and dark themes. The option only shows when the server enables
 * it (samigo.settings.backgroundcolor.enabled).
 */
class SamigoFrameColorTest extends SamigoDatesTestBase {

    /** Set this property to true on servers that enable the option, so a missing control fails instead of skipping. */
    private static final String FRAME_COLOR_EXPECTED = "sakai.test.samigoFrameColor";
    private static final Pattern CUSTOM_COLOR = Pattern.compile("\\bsamigo-custom-bg\\b");

    @Test
    void instructorColorFramesTheAssessment() {
        String framed = quiz("Quiz Framed");
        samigo.openSettings();
        Locator frameColor = page.locator("input[name='assessmentSettingsAction:background_color']");
        if (Boolean.getBoolean(FRAME_COLOR_EXPECTED)) {
            assertThat(frameColor).hasCount(1);
        }
        assumeTrue(frameColor.count() > 0, "The assessment color is disabled on this server "
                + "(samigo.settings.backgroundcolor.enabled=false)");
        assertThat(page.locator("label[for='" + frameColor.getAttribute("id") + "']"))
                .hasText("Frame Color (enter Hex value)");
        frameColor.check();
        page.locator("[id='assessmentSettingsAction:pickColor']").fill("#ff0000");
        publish(framed);

        String plain = quiz("Quiz Plain");
        samigo.openSettings();
        publish(plain);

        try (TestUser student = newStudent()) {
            studentList(student);
            samigo.begin(framed);
            Locator wrapper = page.locator("#delivAssessmentWrapper");
            assertThat(wrapper).hasClass(CUSTOM_COLOR);
            assertThat(wrapper).hasCSS("border-top-color", "rgb(255, 0, 0)");
            assertThat(wrapper).hasCSS("border-top-width", "20px");
            assertThat(wrapper).hasCSS("background-color", "rgba(0, 0, 0, 0)");

            studentList(student);
            samigo.begin(plain);
            assertThat(wrapper).isVisible();
            assertThat(wrapper).not().hasClass(CUSTOM_COLOR);
        }
    }
}
