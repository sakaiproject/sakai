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
import java.util.UUID;
import java.util.regex.Pattern;
import org.sakaiproject.e2e.support.SakaiHelper;

/** Shared steps for the Site Info Add Participants wizard and the Manage Participants list. */
final class AddParticipantsUi {

    private final Page page;
    private final SakaiHelper sakai;

    AddParticipantsUi(Page page, SakaiHelper sakai) {
        this.page = page;
        this.sakai = sakai;
    }

    /** A course with only Site Info, so each test starts from a site with the instructor as its only member. */
    String createCourse() {
        return sakai.createEmptyCourse("instructor1", "sakai.siteinfo");
    }

    void openSiteInfo(String siteUrl) {
        sakai.login("instructor1", siteUrl);
        sakai.toolClick("Site Info");
        assertThat(navLink("Add Participants")).isVisible();
    }

    /** Opens the first step of the wizard from Site Info. */
    void open(String siteUrl) {
        openSiteInfo(siteUrl);
        clickNav("Add Participants");
        assertThat(official()).isVisible();
    }

    /** The Site Info menu links navigate by script, so callers wait for the page they expect. */
    void clickNav(String label) {
        navLink(label).click();
    }

    private Locator navLink(String label) {
        return page.locator(".navIntraTool a").filter(new Locator.FilterOptions().setHasText(exactly(label))).first();
    }

    /** A new guest address; several made in the same millisecond must still differ. */
    static String guestEmail() {
        return "e2e-guest-" + UUID.randomUUID().toString().substring(0, 13) + "@example.com";
    }

    /** Playwright runs these patterns as JavaScript regular expressions, which have no \\Q...\\E quoting. */
    static Pattern exactly(String text) {
        return Pattern.compile("^\\s*" + text.replaceAll("[\\\\^$.|?*+()\\[\\]{}]", "\\\\$0") + "\\s*$");
    }

    Locator official() {
        return page.locator("#officialAccountParticipant");
    }

    Locator nonOfficial() {
        return page.locator("#nonOfficialAccountParticipant");
    }

    /** The Active/Inactive choice is only offered with activeInactiveUser=true. */
    boolean offersStatus() {
        return page.locator("#status-active").count() > 0;
    }

    void submit(String button) {
        sakai.submitForm(() -> page.locator("#participant-helper form button")
            .filter(new Locator.FilterOptions().setHasText(exactly(button))).click());
    }

    void continueStep() {
        submit("Continue");
    }

    /** The wizard marks its current step in the progress breadcrumb. */
    void expectStep(String name) {
        assertThat(page.locator("nav[aria-label='Add participants progress'] .breadcrumb-item.active")).hasText(name);
    }

    Locator warning() {
        return page.locator("#participant-helper .sak-banner-warn");
    }

    Locator error() {
        return page.locator("#participant-helper .sak-banner-error");
    }

    /** Each validation problem is its own banner. */
    void expectError(String text) {
        assertThat(error().filter(new Locator.FilterOptions().setHasText(text))).hasCount(1);
    }

    /** The skin draws its own radio buttons over the inputs, so the visible label is what gets clicked. */
    void choose(String radioId) {
        page.locator("label[for='" + radioId + "']").click();
        assertThat(page.locator("#" + radioId)).isChecked();
    }

    void sameRole(String role) {
        choose("same-role");
        Locator option = page.locator("input[name='sameRoleChoice'][value='" + role + "']");
        choose(option.getAttribute("id"));
    }

    /** Picks a role in the per-participant table, found by the participant's username. */
    void individualRole(String username, String role) {
        choose("different-role");
        page.locator("[data-role-panel='differentRole'] tr")
            .filter(new Locator.FilterOptions().setHas(page.getByText(username, new Page.GetByTextOptions().setExact(true))))
            .locator("select").selectOption(role);
    }

    /** A row of the confirmation table: username, role and status. */
    Locator confirmRow(String username) {
        return page.locator("#participant-helper table tbody tr").filter(new Locator.FilterOptions()
            .setHas(page.getByRole(AriaRole.CELL, new Page.GetByRoleOptions().setName(username).setExact(true))));
    }

    void expectConfirmed(String username, String role, String status) {
        Locator cells = confirmRow(username).locator("td");
        assertThat(cells).hasText(new String[] {username, role, status});
    }

    /** Leaves the wizard without adding anyone. */
    void cancel() {
        submit("Cancel");
        expectSiteInfoHome();
    }

    /** The main Site Info page: the menu is back and neither the wizard nor the participant list is shown. */
    void expectSiteInfoHome() {
        assertThat(navLink("Add Participants")).isVisible();
        assertThat(page.locator("#participant-helper")).hasCount(0);
        assertThat(page.locator("#siteMembers")).hasCount(0);
    }

    void openManageParticipants() {
        clickNav("Manage Participants");
        assertThat(page.locator("#siteMembers")).isVisible();
    }

    /** Finishes the wizard and waits for Manage Participants. */
    void finish(boolean sendEmail) {
        choose(sendEmail ? "send-email" : "dont-send-email");
        submit("Finish");
        assertThat(page.locator("#siteMembers")).isVisible();
    }

    /** A Manage Participants row, found by the participant's displayed ID. */
    Locator member(String displayId) {
        return page.locator("#siteMembers > tbody > tr").filter(new Locator.FilterOptions()
            .setHas(page.locator("td[headers='id']").filter(new Locator.FilterOptions().setHasText(exactly(displayId)))));
    }

    void expectMember(String displayId, String role) {
        Locator row = member(displayId);
        assertThat(row).hasCount(1);
        assertThat(row.locator("select[id^='role']")).hasValue(role);
    }

    /** With activeInactiveUser=true each row has a status drop-down; inactive rows are also greyed out. */
    void expectStatus(String displayId, boolean active) {
        assertThat(member(displayId).locator("select[id^='activeGrant']")).hasValue(Boolean.toString(active));
    }
}
