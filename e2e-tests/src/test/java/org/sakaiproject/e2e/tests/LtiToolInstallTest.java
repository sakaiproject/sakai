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
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

class LtiToolInstallTest extends SakaiUiTestBase {

    @Test
    void adminInstallsToolWithoutSiteIdField() {
        String title = "LTI install " + sakai.randomId();

        sakai.login("admin");
        sakai.gotoPath("/portal/site/!admin");
        sakai.toolClick("External Tools");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Install LTI")).first().click();

        Locator titleInput = page.locator("form[name=customizeForm] input#title");
        titleInput.waitFor();
        assertThat(page.locator("[name=siteId]")).hasCount(0);

        titleInput.fill(title);
        page.locator("form[name=customizeForm] input[type=submit].active").click();

        // The draft is system-wide, so the admin can choose to deploy it to selected sites instead
        Locator stealth = page.locator("#visible_stealth-input");
        stealth.waitFor();
        assertThat(page.locator("form[name=customizeForm] input#title")).hasValue(title);
        assertThat(page.locator("#visible_visible-input")).isChecked();
        stealth.check();
        assertThat(page.locator("#lti-deployment-button")).isVisible();
    }
}
