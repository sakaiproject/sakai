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

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.Cookie;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.sakaiproject.e2e.support.SakaiUiTestBase;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LoginTest extends SakaiUiTestBase {

    private static final String USERNAME = "instructor1";

    private String effectiveUsername() {
        return sakai.resolveUsername(USERNAME);
    }

    @Test
    @Order(1)
    void isForcedToAuthWhenNoSession() {
        page.navigate("/portal/site/!admin");
        assertThat(page.locator("h2")).containsText("Log in");
    }

    @Test
    @Order(2)
    void displaysErrorsOnLogin() {
        page.navigate("/portal/");
        page.locator("input[name=\"eid\"]").fill("badusername");
        page.locator("input[name=\"pw\"]").fill(sakai.passwordFor("badusername"));
        page.locator("input[name=\"pw\"]").press("Enter");

        assertThat(page.locator("div.alert")).containsText("Invalid login. Try again or reset your password");
        assertThat(page).hasURL(Pattern.compile("/portal/xlogin"));
    }

    @Test
    @Order(3)
    void redirectsToPortalOnSuccess() {
        String username = effectiveUsername();
        page.navigate("/portal/");
        page.locator("input[name=\"eid\"]").fill(username);
        page.locator("input[name=\"pw\"]").fill(sakai.passwordFor(username));
        page.locator("input[name=\"pw\"]").press("Enter");

        assertThat(page).hasURL(Pattern.compile("/portal"));
        List<Cookie> cookies = page.context().cookies();
        boolean hasSakaiCookie = cookies.stream().anyMatch(cookie -> "SAKAIID".equals(cookie.name));
        assertTrue(hasSakaiCookie);
    }

    @Test
    @Order(4)
    void canBypassUiAndStillLoginByRequest() {
        String username = effectiveUsername();
        APIResponse response = page.request().post("/portal/xlogin",
            RequestOptions.create().setForm(FormData.create()
                .set("eid", username)
                .set("pw", sakai.passwordFor(username))));

        int status = response.status();
        assertTrue(status == 200 || status == 302 || status == 303);
        List<Cookie> cookies = page.context().cookies();
        boolean hasSakaiCookie = cookies.stream().anyMatch(cookie -> "SAKAIID".equals(cookie.name));
        assertTrue(hasSakaiCookie);
        sakai.gotoPath("/portal/site/~" + username);
        assertThat(page.locator("#sakai-account-panel")).hasCount(1);
    }

    @Test
    @Order(5)
    void reusableLoginHelperCanAccessProtectedPages() {
        String username = effectiveUsername();
        sakai.login(username);

        page.navigate("/portal/");
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.LINK,
            new Page.GetByRoleOptions().setName(Pattern.compile("^Home$", Pattern.CASE_INSENSITIVE))).first()).isVisible();

        page.navigate("/portal/site/~" + username);
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.LINK,
            new Page.GetByRoleOptions().setName("Worksite Setup").setExact(true)).first()).isVisible();
        page.getByRole(com.microsoft.playwright.options.AriaRole.LINK,
            new Page.GetByRoleOptions().setName(Pattern.compile("^Preferences$", Pattern.CASE_INSENSITIVE))).first().click();
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.HEADING,
            new Page.GetByRoleOptions().setName("Notifications").setExact(true))).isVisible();
        page.getByRole(com.microsoft.playwright.options.AriaRole.LINK,
            new Page.GetByRoleOptions().setName("Time Zone").setExact(true)).click();
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.HEADING,
            new Page.GetByRoleOptions().setName("Time Zone").setExact(true))).isVisible();
    }

    @Test
    @Order(6)
    void toolNavigationExpandsASavedCollapsedSidebar() {
        try (TestUser user = sakai.createUser("sidebar-navigation")) {
            sakai.login(user.username());
            page.navigate("/portal/site/~" + user.username());
            if ("false".equals(page.locator("#sidebar-collapse-button")
                    .getAttribute("data-portal-sidebar-collapsed"))) {
                page.waitForResponse(response -> response.request().method().equals("PUT")
                        && response.url().contains("sidebarCollapsed=true") && response.ok(),
                    () -> page.locator("#sidebar-collapse-button").click());
            }
            page.reload();
            assertThat(page.locator("#sidebar-collapse-button"))
                .hasAttribute("data-portal-sidebar-collapsed", "true");

            sakai.toolClick("Preferences");

            assertThat(page.locator("#sidebar-collapse-button"))
                .hasAttribute("data-portal-sidebar-collapsed", "false");
            assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("Notifications").setExact(true))).isVisible();
        }
    }
}
