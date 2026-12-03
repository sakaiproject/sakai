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

class ExternalToolsDeploymentTest extends SakaiUiTestBase {

    @Test
    void toolWithoutDeploymentsLinksToDeployPage() {
        String title = "E2E deployment " + sakai.randomId();
        sakai.login("admin");
        openExternalTools();

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Install LTI Tool")).click();
        page.locator("#title").fill(title);
        sakai.submitForm(() -> page.locator("form[name='customizeForm'] input[type='submit'].active").click());

        try {
            openExternalTools();
            Locator deploymentLink = toolRow(title).locator("td[headers='tool_deployment'] a");
            assertThat(deploymentLink).hasText("0");

            deploymentLink.click();
            assertThat(page.locator(".lti_tool_site_deploy")).isVisible();
        } finally {
            openExternalTools();
            toolRow(title).locator("td[headers='action'] a[href*='ToolDelete']").click();
            sakai.submitForm(() -> page.locator("form[name='customizeForm'] input[type='submit'].active").click());
        }
    }

    private void openExternalTools() {
        sakai.gotoPath("/portal/site/!admin");
        sakai.toolClick("External Tools");
        assertThat(page.locator("#tools_system")).isVisible();
    }

    private Locator toolRow(String title) {
        page.locator("#tools_system thead input[data-column='0']").fill(title);
        return page.locator("#tools_system tbody tr").filter(new Locator.FilterOptions().setHasText(title));
    }
}
