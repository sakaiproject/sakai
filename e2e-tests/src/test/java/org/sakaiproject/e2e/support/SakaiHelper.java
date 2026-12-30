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
package org.sakaiproject.e2e.support;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.APIRequestContext;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.RequestOptions;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.microsoft.playwright.options.WaitUntilState;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SakaiHelper {

    /**
     * The longest wait for a page to reach a state before an action or a check, in milliseconds. It is well above the
     * usual timeouts so that a slow server or CI runner is waited for, while a page that never gets there still fails.
     */
    public static final double SLOW_STATE_TIMEOUT_MS = 60_000;

    /** The longest wait for the roster students of a new course, two refreshes of the authz group queue. */
    private static final double PROVIDED_STUDENTS_TIMEOUT_MS = 150_000;

    /** How long each attempt of {@link #retryUntil} waits for its check, in milliseconds. */
    public static final double RETRY_CHECK_TIMEOUT_MS = 3_000;

    private static final Pattern MM_DD_YYYY_12H = Pattern.compile(
        "^(\\d{1,2})/(\\d{1,2})/(\\d{4})\\s+(\\d{1,2}):(\\d{2})\\s*(am|pm)$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Map<String, String> COURSE_URL_CACHE = new HashMap<>();
    private static final Map<String, String> SITE_TEMPLATE_URL_CACHE = new HashMap<>();

    private final Page page;
    private final String baseUrl;
    private final APIRequestContext fixtureRequest;
    private String fixtureSessionId;

    public SakaiHelper(Page page, String baseUrl, APIRequestContext fixtureRequest) {
        this.page = page;
        this.baseUrl = baseUrl;
        this.fixtureRequest = fixtureRequest;
    }

    static void clearSiteCache() {
        COURSE_URL_CACHE.clear();
    }

    public String randomId() {
        return Long.toString(System.currentTimeMillis());
    }

    public String siteIdFromUrl(String siteUrl) {
        if (siteUrl == null) {
            return "";
        }
        String marker = "/portal/site/";
        int start = siteUrl.indexOf(marker);
        if (start < 0) {
            return "";
        }
        return siteUrl.substring(start + marker.length()).replaceFirst("[/?#].*$", "");
    }

    public String resolveUsername(String username) {
        return resolveUser(username);
    }

    public void gotoPath(String pathOrUrl) {
        String url = absoluteUrl(pathOrUrl);
        withTransientRetry(() -> page.navigate(url, new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED)));
    }

    public void login(String username) {
        login(username, "/portal/");
    }

    /** Start the authenticated session on a specific portal page, including its tutorial handling. */
    public void login(String username, String portalUrl) {
        String resolvedUsername = resolveUser(username);

        // Cancel the previous page before replacing its authenticated session.
        page.navigate("about:blank");
        page.context().clearCookies();
        APIResponse response = page.request().post(baseUrl + "/portal/xlogin", RequestOptions.create()
            .setTimeout(15_000).setForm(FormData.create()
                .set("eid", resolvedUsername).set("pw", passwordFor(resolvedUsername))));
        try {
            if (!response.ok()) {
                throw new IllegalStateException("Unable to log in as " + resolvedUsername + ": HTTP " + response.status());
            }
        } finally {
            response.dispose();
        }
        gotoPath(portalUrl);
        assertThat(page.locator("#sakai-account-panel")).hasCount(1);

        dismissTutorial();
        setTutorialFlags();
        assertThat(page.locator("body")).isVisible();
    }

    /** Saves the signed-in user's timezone through Preferences and reloads their session. */
    public void setUserTimeZone(String username, String timezone) {
        gotoPath("/portal/site/~" + resolveUser(username));
        toolClick("Preferences");
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Time Zone").setExact(true)).click();
        page.locator("[id='timezone_form'] select").selectOption(timezone);
        page.locator("[id='timezone_form:submit']").click();
        assertThat(page.getByText("Your preferences have been updated successfully.",
            new Page.GetByTextOptions().setExact(true))).isVisible();
        login(username);
    }

    public void waitForPortalFocus() {
        // The portal moves focus here in a timer after window.load.
        page.waitForLoadState(LoadState.LOAD);
        assertThat(page.locator(".Mrphs-portalWrapper")).isFocused();
    }

    public void toolClick(String label) {
        // The sidebar can be used without waiting for the current tool's resources to finish loading.
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);
        Locator collapsedSidebar = page.locator("#sidebar-collapse-button[data-portal-sidebar-collapsed='true']");
        if (collapsedSidebar.isVisible()) {
            page.waitForResponse(response -> "PUT".equals(response.request().method())
                    && response.url().contains("sidebarCollapsed=false") && response.ok(),
                collapsedSidebar::click);
            assertThat(page.locator("#sidebar-collapse-button"))
                .hasAttribute("data-portal-sidebar-collapsed", "false");
        }

        Locator expandButtons = page.locator("li.site-list-item.is-current-site button[data-bs-toggle='collapse'][aria-expanded='false']");
        if (expandButtons.count() > 0 && expandButtons.first().isVisible()) {
            expandButtons.first().click();
        }

        if (clickToolByText(label)) {
            return;
        }

        Locator allSitesButton = page.locator("button.responsive-allsites-button").first();
        if (allSitesButton.count() > 0 && allSitesButton.isVisible()) {
            allSitesButton.click(new Locator.ClickOptions().setForce(true));
        }

        if (!clickToolByText(label)) {
            throw new IllegalStateException("Unable to click tool navigation item: " + label);
        }
    }

    /** Waits for a full form POST and the resulting document, including same-URL validation errors. */
    public void submitForm(Runnable action) {
        page.waitForRequestFinished(new Page.WaitForRequestFinishedOptions().setPredicate(request ->
            request.isNavigationRequest() && request.frame().equals(page.mainFrame())
                && "POST".equals(request.method())), action);
        page.waitForLoadState();
    }

    public void selectDate(String selector, String value) {
        Locator host = page.locator(selector).first();
        assertThat(host).isVisible();
        host.click(new Locator.ClickOptions().setForce(true));

        Locator input = resolveDateInput(host);
        String type = input.getAttribute("type");
        if ("datetime-local".equals(type)) {
            input.fill(toDateTimeLocal(value));
        } else {
            input.fill(value);
        }

        input.dispatchEvent("input");
        input.dispatchEvent("change");
        input.dispatchEvent("blur");
    }

    private Locator resolveDateInput(Locator host) {
        String tagName = (String) host.evaluate("el => el.tagName.toLowerCase()");
        if ("sakai-date-picker".equals(tagName)) {
            Locator shadowInput = host.locator("input[type=\"datetime-local\"]").first();
            assertThat(shadowInput).isVisible();
            return shadowInput;
        }
        return host;
    }

    public String createCourse(String username, List<String> toolIds) {
        return createSite(username, toolIds, "course");
    }

    /** Create an isolated course while reusing the empty course template. */
    public String createFreshCourse(String username, List<String> toolIds) {
        COURSE_URL_CACHE.remove(siteCacheKey(resolveUser(username), toolIds, "course"));
        return createCourse(username, toolIds);
    }

    public String createEmptyCourse(String instructor, String... toolIds) {
        String siteId = UUID.randomUUID().toString();
        String sessionId = fixtureSession();
        callSakaiScript("addNewSite", sessionId, Map.of("siteid", siteId,
            "title", "Playwright Java Testing " + siteId, "type", "course", "published", "true"));
        for (int position = 0; position < toolIds.length; position++) {
            callSakaiScript("addToolAndPageToSite", sessionId,
                Map.of("siteid", siteId, "toolid", toolIds[position], "position", Integer.toString(position)));
        }
        String siteUrl = "/portal/site/" + siteId;
        addMemberToSite(siteUrl, instructor, "Instructor");
        return siteUrl;
    }

    public void addMemberToSite(String siteUrl, String username, String role) {
        callSakaiScript("addMemberToSiteWithRole", fixtureSession(), Map.of(
            "siteid", siteIdFromUrl(siteUrl), "eid", resolveUser(username), "roleid", role));
    }

    public void setSiteProperty(String siteUrl, String property, String value) {
        callSakaiScript("setSiteProperty", fixtureSession(), Map.of(
            "siteid", siteIdFromUrl(siteUrl), "propname", property, "propvalue", value));
    }

    public String createProject(String username, List<String> toolIds) {
        return createSite(username, toolIds, "project");
    }

    private String createSite(String username, List<String> toolIds, String siteType) {
        String resolvedUsername = resolveUser(username);
        String courseCacheKey = siteCacheKey(resolvedUsername, toolIds, siteType);
        String cachedCourseUrl = COURSE_URL_CACHE.get(courseCacheKey);
        if (cachedCourseUrl != null && !cachedCourseUrl.isBlank()) {
            return cachedCourseUrl;
        }

        // Build an empty template through the wizard once per user/site type in each fork.
        // Copying it through SakaiScript preserves the provided roster, roles and site properties.
        String templateKey = resolvedUsername + "|" + siteType;
        String templateUrl = SITE_TEMPLATE_URL_CACHE.computeIfAbsent(templateKey,
            key -> createSiteThroughUi(resolvedUsername, List.of(), siteType));
        fixtureSession();
        String siteId = UUID.randomUUID().toString();
        callSakaiScript("copySite", fixtureSessionId, Map.of(
            "siteidtocopy", siteIdFromUrl(templateUrl), "newsiteid", siteId,
            "title", "Playwright Java Testing " + siteId, "type", siteType, "published", "true"));
        callSakaiScript("addMemberToSiteWithRole", fixtureSessionId, Map.of(
            "siteid", siteId, "eid", resolvedUsername,
            "roleid", "course".equals(siteType) ? "Instructor" : "maintain"));
        int position = 2; // Home and Site Info come from the template.
        for (String toolId : normalizedToolIds(toolIds)) {
            if (!"sakai.siteinfo".equals(toolId) && !"sakai.iframe.site".equals(toolId)) {
                callSakaiScript("addToolAndPageToSite", fixtureSessionId, Map.of(
                    "siteid", siteId, "toolid", toolId, "position", Integer.toString(position++)));
            }
        }
        APIResponse pin = page.request().post("/portal/favorites/update", RequestOptions.create()
            .setForm(FormData.create().set("siteId", siteId).set("pinned", "true")));
        if (!pin.ok()) {
            throw new IllegalStateException("Unable to pin site fixture: HTTP " + pin.status());
        }
        if ("course".equals(siteType)) {
            waitForProvidedStudents(siteId);
        }
        String siteUrl = "/portal/site/" + siteId;
        COURSE_URL_CACHE.put(courseCacheKey, siteUrl);
        return siteUrl;
    }

    /** A disposable account keeps account-wide preferences out of parallel tests. */
    public final class TestUser implements AutoCloseable {
        private final String username;

        private TestUser(String username) {
            this.username = username;
        }

        public String username() {
            return username;
        }

        @Override
        public void close() {
            String result = sakaiScript("removeUser", Map.of("eid", username));
            if (!"success".equals(result)) {
                throw new IllegalStateException("Unable to delete test account: " + result);
            }
        }
    }

    public TestUser createUser(String prefix) {
        return createUser(prefix, "E2E");
    }

    public TestUser createUser(String prefix, String firstName) {
        return createUser(prefix, firstName, "Test");
    }

    public TestUser createUser(String prefix, String firstName, String lastName) {
        String username = prefix + "-" + UUID.randomUUID();
        String result = sakaiScript("addNewUser", Map.of("eid", username, "firstname", firstName, "lastname", lastName,
            "email", username + "@example.com", "type", "registered", "password", passwordFor(username)));
        if (!"success".equals(result)) {
            throw new IllegalStateException("Unable to create test account: " + result);
        }
        return new TestUser(username);
    }

    public void addMember(String siteUrl, String username, String role) {
        callSakaiScript("addMemberToSiteWithRole", fixtureSession(), Map.of(
            "siteid", siteIdFromUrl(siteUrl), "eid", username, "roleid", role));
    }

    public void removeMember(String siteUrl, String username) {
        callSakaiScript("removeMemberFromSite", fixtureSession(), Map.of(
            "siteid", siteIdFromUrl(siteUrl), "eid", username));
    }

    /** Fixture configuration for a disposable grader account, not a shared demo user. */
    public void setAssignmentGrader(boolean enabled) {
        String userId = (String) page.evaluate("portal.user.id");
        APIResponse current = page.request().get("/direct/userPrefs/key/" + userId + "/viewpreferences.json");
        JsonObject preferences;
        try {
            if (!current.ok()) {
                throw new IllegalStateException("Unable to read grader preferences: HTTP " + current.status());
            }
            JsonObject data = JsonParser.parseString(current.text()).getAsJsonObject().getAsJsonObject("data");
            preferences = data.has("assignments") && !data.get("assignments").isJsonNull()
                ? JsonParser.parseString(URLDecoder.decode(data.get("assignments").getAsString(), StandardCharsets.UTF_8)).getAsJsonObject()
                : new JsonObject();
        } finally {
            current.dispose();
        }
        preferences.addProperty("usegrader", enabled);
        APIResponse saved = page.request().put("/direct/userPrefs/updateKey/" + userId + "/viewpreferences",
            RequestOptions.create().setQueryParam("assignments", preferences.toString()));
        try {
            if (!saved.ok()) {
                throw new IllegalStateException("Unable to save grader preferences: HTTP " + saved.status());
            }
        } finally {
            saved.dispose();
        }
    }

    /** Creates a published assignment fixture through the existing web service. */
    public String createAssignment(String siteUrl, String title) {
        long now = Instant.now().toEpochMilli();
        RequestOptions options = RequestOptions.create().setTimeout(15_000)
            .setQueryParam("sessionId", fixtureSession())
            .setQueryParam("context", siteIdFromUrl(siteUrl))
            .setQueryParam("title", title)
            .setQueryParam("openTime", Long.toString(now - 60_000))
            .setQueryParam("dueTime", Long.toString(now + 86_400_000))
            .setQueryParam("closeTime", Long.toString(now + 172_800_000))
            .setQueryParam("maxPoints", "1").setQueryParam("gradeType", "3")
            .setQueryParam("subType", "1").setQueryParam("instructions", "Reorder fixture");
        APIResponse response = fixtureRequest.get("/sakai-ws/rest/assignments/createAssignment", options);
        try {
            String id = response.text().trim();
            if (!response.ok() || !id.matches("[0-9a-fA-F-]{36}")) {
                throw new IllegalStateException("Unable to create assignment fixture: HTTP " + response.status() + " " + id);
            }
            return id;
        } finally {
            response.dispose();
        }
    }

    /** Creates a text file in a new Resources folder and returns its resource ID. */
    public String createNestedTextResource(String siteUrl, String folder, String filename, String text) {
        String siteId = siteIdFromUrl(siteUrl);
        String sessionId = fixtureSession();
        String collectionId = "/group/" + siteId + "/" + folder + "/";
        APIResponse createdFolder = fixtureRequest.get("/sakai-ws/rest/contenthosting/createTopFolder",
            RequestOptions.create().setTimeout(15_000).setQueryParam("sessionId", sessionId)
                .setQueryParam("context", siteId).setQueryParam("name", folder));
        try {
            if (!createdFolder.ok() || !collectionId.equals(createdFolder.text().trim())) {
                throw new IllegalStateException("Unable to create fixture folder " + collectionId
                    + ": HTTP " + createdFolder.status());
            }
        } finally {
            createdFolder.dispose();
        }

        String resourceId = collectionId + filename;
        APIResponse createdFile = fixtureRequest.get("/sakai-ws/rest/contenthosting/createContentItem",
            RequestOptions.create().setTimeout(15_000).setQueryParam("sessionid", sessionId)
                .setQueryParam("collectionId", collectionId).setQueryParam("name", filename)
                .setQueryParam("contentMime", text).setQueryParam("description", "")
                .setQueryParam("type", "text/plain").setQueryParam("binary", "false"));
        try {
            if (!createdFile.ok() || !"success".equals(createdFile.text().trim())) {
                throw new IllegalStateException("Unable to create fixture file " + resourceId
                    + ": HTTP " + createdFile.status());
            }
            return resourceId;
        } finally {
            createdFile.dispose();
        }
    }

    /**
     * Adds a group with the given members to a site from createCourse or createProject.
     *
     * @return the group id
     */
    public String addGroup(String siteUrl, String title, String... usernames) {
        String siteId = siteIdFromUrl(siteUrl);
        String groupId = sakaiScript("addGroupToSite", Map.of("siteid", siteId, "grouptitle", title, "groupdesc", title));
        if (groupId.isEmpty()) {
            throw new IllegalStateException("Site fixture addGroupToSite failed for " + siteId);
        }
        for (String username : usernames) {
            String userId = getUserId(username);
            if (!"true".equals(sakaiScript("addMemberToGroup", Map.of("siteid", siteId, "groupid", groupId, "userid", userId)))) {
                throw new IllegalStateException("Site fixture addMemberToGroup failed for " + username);
            }
        }
        return groupId;
    }

    /** Adds a site member to an existing group or section of a site. */
    public void addMemberToGroup(String siteUrl, String groupId, String username) {
        String result = sakaiScript("addMemberToGroup", Map.of("siteid", siteIdFromUrl(siteUrl), "groupid", groupId,
            "userid", getUserId(username)));
        if (!"true".equals(result)) {
            throw new IllegalStateException("Site fixture addMemberToGroup failed for " + username);
        }
    }

    public String getUserId(String username) {
        String userId = sakaiScript("getUserId", Map.of("eid", resolveUser(username)));
        if (userId.isEmpty()) {
            throw new IllegalStateException("Unable to find fixture user: " + username);
        }
        return userId;
    }

    private String fixtureSession() {
        if (fixtureSessionId == null) {
            APIResponse login = fixtureRequest.post("/direct/session/new", RequestOptions.create()
                .setForm(FormData.create().set("_username", "admin").set("_password", passwordFor("admin"))));
            if (!login.ok()) {
                throw new IllegalStateException("Unable to authenticate site fixture requests: HTTP " + login.status());
            }
            fixtureSessionId = login.text().trim();
        }
        return fixtureSessionId;
    }

    /**
     * Waits until the students of a copied course's roster are members. Sakai does not add them at once: the site goes
     * into a queue of authz groups that is refreshed every authzgroup.refresh.interval seconds (60 by default), and a
     * slow refresh is postponed. Tests that open the course before that see no students.
     */
    private void waitForProvidedStudents(String siteId) {
        long deadline = System.nanoTime() + (long) (PROVIDED_STUDENTS_TIMEOUT_MS * 1_000_000);
        while (true) {
            String students = sakaiScript("getUsersInAuthzGroupWithRole", Map.of(
                "authzgroupid", "/site/" + siteId, "authzgrouproles", "Student"));
            if (students.contains("<user>")) {
                return;
            }
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("The roster students never joined course " + siteId);
            }
            page.waitForTimeout(2_000);
        }
    }

    private String sakaiScript(String action, Map<String, String> parameters) {
        RequestOptions options = RequestOptions.create().setQueryParam("sessionid", fixtureSession());
        parameters.forEach(options::setQueryParam);
        APIResponse response = fixtureRequest.get("/sakai-ws/rest/sakai/" + action, options);
        if (!response.ok()) {
            throw new IllegalStateException("Site fixture " + action + " failed: HTTP " + response.status());
        }
        return response.text().trim();
    }

    private void callSakaiScript(String action, String sessionId, Map<String, String> parameters) {
        RequestOptions options = RequestOptions.create().setQueryParam("sessionid", sessionId);
        parameters.forEach(options::setQueryParam);
        APIResponse response = fixtureRequest.get("/sakai-ws/rest/sakai/" + action, options);
        if (!response.ok() || !"success".equals(response.text().trim())) {
            throw new IllegalStateException("Site fixture " + action + " failed: " + response.text());
        }
    }

    public String createSiteThroughUi(String username, List<String> toolIds, String siteType) {
        String resolvedUsername = resolveUser(username);
        gotoPath("/portal/site/~" + resolvedUsername);
        dismissTutorial();

        toolClick("Worksite Setup");
        dismissTutorial();

        Locator addCourseForm = page.locator("form[name=\"addCourseForm\"]");
        if (!waitForVisible(addCourseForm, 2000)) {
            boolean opened = clickVisible(page.getByRole(AriaRole.LINK,
                new Page.GetByRoleOptions().setName(Pattern.compile("^Create New Site$", Pattern.CASE_INSENSITIVE))).first())
                || clickVisible(page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName(Pattern.compile("^Create New Site$", Pattern.CASE_INSENSITIVE))).first())
                || clickVisible(page.locator(".navIntraTool a:has-text(\"Create New Site\"), .navIntraTool button:has-text(\"Create New Site\"), a:has-text(\"Create New Site\"), button:has-text(\"Create New Site\")").first());
            if (opened) {
                page.waitForLoadState(LoadState.DOMCONTENTLOADED);
            }
        }

        if (!waitForVisible(addCourseForm, 2000)) {
            Locator siteTypeRadio = page.locator("input#" + cssEscape(siteType)).first();
            assertThat(siteTypeRadio).isVisible();
            siteTypeRadio.click(new Locator.ClickOptions().setForce(true));

            if ("course".equals(siteType)) {
                Locator termSelect = page.locator("select#selectTerm").first();
                if (termSelect.count() > 0 && termSelect.isVisible()) {
                    List<ElementHandle> options = termSelect.locator("option").elementHandles();
                    if (options.size() > 1) {
                        String value = options.get(1).getAttribute("value");
                        if (value != null && !value.isBlank()) {
                            termSelect.selectOption(value);
                        }
                    }
                }
            }

            Locator submitBuildOwn = page.locator("input#submitBuildOwn").first();
            submitBuildOwn.click(new Locator.ClickOptions().setForce(true));
            page.waitForLoadState(LoadState.DOMCONTENTLOADED);
        }

        if ("project".equals(siteType)) {
            Locator siteTitle = page.locator("#title").first();
            assertThat(siteTitle).isVisible();
            siteTitle.fill("Playwright Java Testing " + randomId());
            clickContinue();
        } else {
            assertThat(addCourseForm).isVisible();
            page.waitForLoadState(LoadState.DOMCONTENTLOADED);

            String addCourseText = text(addCourseForm);
            if (addCourseText.contains("select anyway")) {
                Locator selectAnyway = page.getByRole(AriaRole.LINK,
                    new Page.GetByRoleOptions().setName(Pattern.compile("select anyway", Pattern.CASE_INSENSITIVE))).first();
                if (selectAnyway.count() > 0 && selectAnyway.isVisible()) {
                    selectAnyway.click();
                }
            }

            Locator roster = addCourseForm.locator("input[name=providerCourseAdd]:enabled").first();
            roster.check();
            assertThat(roster).isChecked();

            clickContinue();
            Locator description = page.locator("#short_description");
            assertThat(description).isVisible();
            description.fill("Playwright Java Testing " + randomId());
            clickContinue();
        }

        Locator manageTools = page.getByRole(AriaRole.HEADING,
            new Page.GetByRoleOptions().setName(Pattern.compile("Manage Tools", Pattern.CASE_INSENSITIVE))).first();
        if (manageTools.count() > 0) {
            assertThat(manageTools).isVisible();
        }

        Map<String, String> toolLabelFallbacks = toolLabelFallbacks();
        List<String> requestedToolIds = normalizedToolIds(toolIds);

        uncheckUnrequestedToolCheckboxes(requestedToolIds);

        for (String toolId : requestedToolIds) {
            Locator checkbox = page.locator("input#" + cssEscape(toolId)).first();
            boolean selected = false;
            if (checkbox.count() > 0 && checkbox.isVisible()) {
                checkbox.check(new Locator.CheckOptions().setForce(true));
                selected = true;
            }

            if (!selected) {
                String label = toolLabelFallbacks.get(toolId);
                if (label != null) {
                    Locator fallbackCheckbox = page.getByRole(AriaRole.CHECKBOX,
                        new Page.GetByRoleOptions().setName(Pattern.compile("^" + Pattern.quote(label) + "$", Pattern.CASE_INSENSITIVE))).first();
                    if (fallbackCheckbox.count() > 0 && fallbackCheckbox.isVisible()) {
                        fallbackCheckbox.check(new Locator.CheckOptions().setForce(true));
                        selected = true;
                    }
                }
            }

            if (!selected && !"sakai.meetings".equals(toolId)) {
                throw new IllegalStateException("Unable to find requested Manage Tools checkbox for " + toolId);
            }
        }

        uncheckUnrequestedToolCheckboxes(requestedToolIds);

        if (requestedToolIds.stream().anyMatch("sakai.lessonbuildertool"::equals)) {
            Locator lessonContinue = page.locator("#btnContinue").first();
            if (lessonContinue.count() > 0 && lessonContinue.isVisible()) {
                lessonContinue.click(new Locator.ClickOptions().setForce(true));
            }
        }

        clickContinue();

        Locator manualPublishing = page.locator("#manualPublishing").first();
        if (manualPublishing.count() > 0 && manualPublishing.isVisible()) {
            manualPublishing.click(new Locator.ClickOptions().setForce(true));
        }

        Locator publish = page.locator("#publish").first();
        if (publish.count() > 0 && publish.isVisible()) {
            publish.click(new Locator.ClickOptions().setForce(true));
        }

        clickContinue();

        Locator createSiteButton = page.locator(
            "input#addSite, button#addSite, input[type=\"submit\"][value*=\"Create Site\"], input[type=\"submit\"][value*=\"Add Site\"], button:has-text(\"Create Site\"), button:has-text(\"Add Site\")"
        ).first();
        if (createSiteButton.count() > 0 && createSiteButton.isVisible()) {
            createSiteButton.click(new Locator.ClickOptions().setForce(true));
        }

        page.waitForLoadState(LoadState.DOMCONTENTLOADED);

        String href = null;
        Locator flash = page.locator("#flashNotif").first();
        if (flash.count() > 0 && flash.isVisible()) {
            assertThat(flash).containsText("created");
            Locator flashLink = flash.locator("a").first();
            if (flashLink.count() > 0) {
                href = flashLink.getAttribute("href");
            }
        }

        if (href == null || href.isBlank()) {
            Matcher matcher = Pattern.compile("/portal/site/([^/?#]+)").matcher(page.url());
            if (matcher.find() && !matcher.group(1).startsWith("~")) {
                href = "/portal/site/" + matcher.group(1);
            }
        }

        if (href == null || href.isBlank()) {
            throw new IllegalStateException("Unable to determine newly created site URL");
        }

        return href;
    }

    public void createRubric(String instructor, String sakaiUrl) {
        login(instructor);
        gotoPath(sakaiUrl);
        toolClick("Rubrics");
        page.locator(".add-rubric").first().click(new Locator.ClickOptions().setForce(true));
    }

    public void typeCkEditor(String editorId, String html) {
        typeCkEditor(page.mainFrame(), editorId, html);
    }

    public void typeCkEditor(Frame frame, String editorId, String html) {
        if (editorId == null || editorId.isBlank()) {
            throw new IllegalArgumentException("editorId is required");
        }
        String desiredHtml = html == null ? "" : html;
        // An existing instance or document is not necessarily ready for setData().
        frame.waitForFunction("id => window.CKEDITOR?.instances[id]?.status === 'ready'",
            editorId, new Frame.WaitForFunctionOptions().setTimeout(15_000));
        frame.evaluate("""
            ([id, html]) => {
                const editor = window.CKEDITOR.instances[id];
                editor.setData(html, { callback: () => editor.updateElement() });
            }
            """, Arrays.asList(editorId, desiredHtml));
        // Check the named form field as well as the editor. Never fall back to a
        // hidden textarea which the editor can overwrite during submission.
        frame.waitForFunction("""
            ([id, expected]) => {
                const editor = window.CKEDITOR.instances[id];
                const input = document.getElementById(id);
                const data = editor.getData();
                const text = html => new DOMParser().parseFromString(html, 'text/html')
                    .body.textContent.replace(/\\s+/g, ' ').trim();
                return editor.status === 'ready' && input?.value === data
                    && (!expected.trim() || data.trim()) && text(data) === text(expected);
            }
            """, Arrays.asList(editorId, desiredHtml), new Frame.WaitForFunctionOptions().setTimeout(15_000));
    }

    public boolean typeCkEditorIfPresent(String editorId, String html) {
        if (editorId == null || editorId.isBlank()) {
            return false;
        }

        try {
            page.waitForFunction(
                "(id) => Boolean(window.CKEDITOR && window.CKEDITOR.instances && window.CKEDITOR.instances[id])",
                editorId,
                new Page.WaitForFunctionOptions().setTimeout(8_000)
            );
        } catch (RuntimeException ignored) {
            return false;
        }

        typeCkEditor(editorId, html);
        return true;
    }

    public boolean typeFirstCkEditorIfPresent(String html) {
        String editorId = findFirstCkEditorId();
        if (editorId == null || editorId.isBlank()) {
            return false;
        }

        typeCkEditor(editorId, html);
        return true;
    }

    public String findFirstCkEditorId() {
        try {
            page.waitForFunction(
                "() => Boolean(window.CKEDITOR && window.CKEDITOR.instances && Object.keys(window.CKEDITOR.instances).length)",
                null,
                new Page.WaitForFunctionOptions().setTimeout(8_000)
            );
            Object value = page.evaluate("() => Object.keys((window.CKEDITOR && window.CKEDITOR.instances) || {})[0] || null");
            if (value instanceof String) {
                return (String) value;
            }
            return null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public void dismissTutorial() {
        for (int attempt = 0; attempt < 3; attempt++) {
            Locator alertClose = page.locator("[role=\"alert\"] button").first();
            if (alertClose.count() > 0 && alertClose.isVisible()) {
                alertClose.click(new Locator.ClickOptions().setForce(true));
                page.waitForTimeout(100);
                continue;
            }

            Locator tutorialClose = page.locator(
                ".sakai-tutorial .qtip-close, .sakai-tutorial .qtip-titlebar .qtip-close, .sakai-tutorial button:has-text(\"×\"), .sakai-tutorial button:has-text(\"Skip\")"
            ).first();
            if (tutorialClose.count() > 0 && tutorialClose.isVisible()) {
                tutorialClose.click(new Locator.ClickOptions().setForce(true));
                page.waitForTimeout(100);
                continue;
            }
            break;
        }
    }

    private void clickContinue() {
        dismissTutorial();
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Continue").setExact(true)).click();
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);
    }

    private boolean clickToolByText(String label) {
        Locator tool = page.locator("li.site-list-item.is-current-site .site-list-item-collapse.collapse.show a.btn-nav")
            .filter(new Locator.FilterOptions().setHasText(label)).first();
        if (!waitForVisible(tool, 5000)) {
            return false;
        }
        tool.click();
        page.waitForLoadState(LoadState.DOMCONTENTLOADED);
        return true;
    }

    private boolean clickVisible(Locator locator) {
        if (locator.count() > 0 && locator.isVisible()) {
            locator.click(new Locator.ClickOptions().setForce(true));
            return true;
        }
        return false;
    }

    private boolean waitForVisible(Locator locator, double timeoutMs) {
        try {
            locator.waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE)
                .setTimeout(timeoutMs));
            return true;
        } catch (PlaywrightException e) {
            return false;
        }
    }

    private String text(Locator locator) {
        String value = locator.textContent();
        return value == null ? "" : value;
    }

    private void setTutorialFlags() {
        // The portal clears session storage on user changes. Keep its user ID so the next page retains the flag.
        page.evaluate("() => {"
            + "try {"
            + "localStorage.clear();"
            + "sessionStorage.setItem('tutorialFlagSet','true');"
            + "localStorage.setItem('tutorialFlagSet','true');"
            + "} catch (e) { }"
            + "}");
    }

    /**
     * Repeats an action until a check passes, for actions the page can lose while it is still settling (a click or a
     * key press before the page has finished updating). The check should wait at most
     * {@link #RETRY_CHECK_TIMEOUT_MS}; the attempts stop after {@link #SLOW_STATE_TIMEOUT_MS}, and the last failure is
     * thrown.
     */
    public void retryUntil(Runnable action, Runnable check) {
        long deadline = System.nanoTime() + (long) (SLOW_STATE_TIMEOUT_MS * 1_000_000);
        while (true) {
            action.run();
            try {
                check.run();
                return;
            } catch (AssertionError | PlaywrightException e) {
                if (System.nanoTime() > deadline) {
                    throw e;
                }
            }
        }
    }

    private void withTransientRetry(Runnable runnable) {
        PlaywrightException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                runnable.run();
                return;
            } catch (PlaywrightException ex) {
                last = ex;
                if (!isTransientNetworkError(ex) || attempt == 3) {
                    throw ex;
                }
                page.waitForTimeout(250L * attempt);
            }
        }

        if (last != null) {
            throw last;
        }
    }

    private boolean isTransientNetworkError(RuntimeException error) {
        String message = error.getMessage();
        if (message == null) {
            return false;
        }

        return message.matches("(?is).*(ECONNRESET|ECONNREFUSED|EHOSTUNREACH|ENETUNREACH|ETIMEDOUT|ERR_CONNECTION_RESET|ERR_CONNECTION_CLOSED|ERR_CONNECTION_TIMED_OUT|ERR_NETWORK_CHANGED|ERR_NAME_NOT_RESOLVED|ERR_INTERNET_DISCONNECTED|net::ERR_|NS_ERROR_NET|Navigation timeout).*" );
    }

    private String absoluteUrl(String urlOrPath) {
        if (urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://")) {
            return urlOrPath;
        }

        if (urlOrPath.startsWith("/")) {
            return baseUrl + urlOrPath;
        }

        return baseUrl + "/" + urlOrPath;
    }

    public String passwordFor(String username) {
        String configuredPassword = System.getProperty("PLAYWRIGHT_PASSWORD");
        if (configuredPassword == null || configuredPassword.isBlank()) {
            configuredPassword = System.getenv("PLAYWRIGHT_PASSWORD");
        }

        if (configuredPassword != null && !configuredPassword.isBlank()) {
            return configuredPassword;
        }

        return "admin".equals(username) ? "admin" : "sakai";
    }

    private String resolveUser(String username) {
        return SakaiEnvironment.resolveUser(username);
    }

    private String siteCacheKey(String username, List<String> toolIds, String siteType) {
        List<String> normalizedToolIds = normalizedToolIds(toolIds);
        Collections.sort(normalizedToolIds);
        String toolKey = String.join(",", normalizedToolIds);
        return username + "|" + toolKey + "|" + siteType;
    }

    private List<String> normalizedToolIds(List<String> toolIds) {
        List<String> normalizedToolIds = new ArrayList<>();
        if (toolIds != null) {
            for (String toolId : toolIds) {
                normalizedToolIds.add(normalizeToolId(toolId));
            }
        }
        return normalizedToolIds;
    }

    private void uncheckUnrequestedToolCheckboxes(List<String> requestedToolIds) {
        Locator checkboxes = page.locator("input[type=\"checkbox\"][name=\"selectedTools\"]");
        int count = checkboxes.count();

        for (int index = 0; index < count; index++) {
            Locator checkbox = checkboxes.nth(index);
            String toolId = checkbox.getAttribute("value");
            if (toolId == null || requestedToolIds.contains(toolId) || !checkbox.isChecked() || checkbox.isDisabled()) {
                continue;
            }

            checkbox.uncheck(new Locator.UncheckOptions().setForce(true));
        }
    }

    private String toDateTimeLocal(String value) {
        try {
            LocalDateTime dateTime = LocalDateTime.parse(value);
            return dateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        } catch (DateTimeParseException ignored) {
            // Continue into MM/DD/YYYY parser.
        }

        Matcher match = MM_DD_YYYY_12H.matcher(value.trim());
        if (!match.matches()) {
            return value;
        }

        int month = Integer.parseInt(match.group(1));
        int day = Integer.parseInt(match.group(2));
        int year = Integer.parseInt(match.group(3));
        int hour = Integer.parseInt(match.group(4));
        int minute = Integer.parseInt(match.group(5));
        String ampm = match.group(6).toLowerCase();

        if ("pm".equals(ampm) && hour < 12) {
            hour += 12;
        }
        if ("am".equals(ampm) && hour == 12) {
            hour = 0;
        }

        LocalDateTime parsed = LocalDateTime.of(year, month, day, hour, minute);
        return parsed.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
    }

    private String normalizeToolId(String toolId) {
        return toolId.replace("\\.", ".");
    }

    private String cssEscape(String idValue) {
        return idValue
            .replace("\\", "\\\\")
            .replace(".", "\\.")
            .replace(":", "\\:");
    }

    private Map<String, String> toolLabelFallbacks() {
        Map<String, String> map = new HashMap<>();
        map.put("sakai.announcements", "Announcements");
        map.put("sakai.assignment.grades", "Assignments");
        map.put("sakai.schedule", "Calendar");
        map.put("sakai.commons", "Commons");
        map.put("sakai.feedback", "Contact Us");
        map.put("sakai.conversations", "Conversations");
        map.put("sakai.dashboard", "Dashboard");
        map.put("sakai.forums", "Discussions");
        map.put("sakai.mailtool", "Email");
        map.put("sakai.gradebookng", "Gradebook");
        map.put("sakai.lessonbuildertool", "Lessons");
        map.put("sakai.poll", "Polls");
        map.put("sakai.rubrics", "Rubrics");
        map.put("sakai.scorm.tool", "SCORM Player");
        map.put("sakai.signup", "Sign-up");
        map.put("sakai.sitestats", "Statistics");
        map.put("sakai.samigo", "Tests & Quizzes");
        map.put("sakai.meetings", "Meetings");
        return map;
    }
}
