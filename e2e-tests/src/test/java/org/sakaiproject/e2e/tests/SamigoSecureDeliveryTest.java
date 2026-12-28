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
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;

/**
 * An assessment that requires Safe Exam Browser keeps the title the instructor typed. The instructor and student
 * lists show a lock next to it instead. The option only shows when a secure delivery module is available on the
 * server (samigo.secureDeliveryPlugins, seb.enabled).
 */
class SamigoSecureDeliveryTest extends SamigoDatesTestBase {

    /** Set this property to true on servers with Safe Exam Browser, so a missing option fails instead of skipping. */
    private static final String SECURE_DELIVERY_EXPECTED = "sakai.test.samigoSecureDelivery";
    private static final String LOCK_TEXT = "Requires Safe Exam Browser";
    private static final String OLD_DECORATION = "(Safe Exam Browser)";

    @Test
    void safeExamBrowserShowsALockInsteadOfChangingTheTitle() {
        String draft = quiz("Quiz SEB Draft");
        samigo.openSettings();
        Locator seb = page.locator("input[name='assessmentSettingsAction:secureDeliveryModule']"
                + ":not([value='SECURE_DELIVERY_NONE_ID'])");
        if (Boolean.getBoolean(SECURE_DELIVERY_EXPECTED)) {
            assertThat(seb).not().hasCount(0);
        }
        assumeTrue(seb.count() > 0, "No secure delivery module is available on this server");
        seb.first().check();
        samigo.saveSettings();

        String published = quiz("Quiz SEB Published");
        samigo.openSettings();
        seb.first().check();
        publish(published);

        String plain = quiz("Quiz Plain");
        samigo.openSettings();
        publish(plain);

        openInstructorTool();
        assertLock(samigo.assessmentRow(draft), draft);
        assertLock(samigo.publishedAssessmentRow(published), published);
        assertThat(samigo.publishedAssessmentRow(plain).locator(".fa-lock")).hasCount(0);

        try (TestUser student = newStudent()) {
            studentList(student);
            assertLock(takeRow(published), published);
            assertThat(takeRow(plain).locator(".fa-lock")).hasCount(0);
        }
    }

    private void assertLock(Locator row, String title) {
        assertThat(row).containsText(title);
        assertThat(row).not().containsText(OLD_DECORATION);
        Locator lock = row.locator(".fa-lock");
        assertThat(lock).hasAttribute("aria-hidden", "true");
        assertThat(lock).hasAttribute("title", LOCK_TEXT);
        assertThat(row.locator(".visually-hidden")).hasText(LOCK_TEXT);
    }
}
