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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** "Add non-official participants" tab of the Site Info (Add Participants) regression script. */
class SiteInfoAddNonOfficialParticipantsTest extends SakaiUiTestBase {

    private AddParticipantsUi ui;

    @BeforeEach
    void setUpUi() {
        ui = new AddParticipantsUi(page, sakai);
    }

    @Test
    void addGuestsByEmail() {
        String siteUrl = ui.createCourse();
        String student = AddParticipantsUi.guestEmail();
        String assistant = AddParticipantsUi.guestEmail();

        // 1.01 - 1.02 Two new guests; inactive when the server offers the status choice.
        ui.open(siteUrl);
        assertThat(ui.official()).isVisible();
        assertThat(ui.nonOfficial()).isVisible();
        boolean inactive = ui.offersStatus();
        if (inactive) {
            assertThat(page.locator("#status-active")).isChecked();
            ui.choose("status-inactive");
        }
        ui.nonOfficial().fill(student + "\n" + assistant);
        ui.continueStep();

        // 1.03 - 1.04 One role each; the confirmation lists the email addresses as usernames.
        ui.expectStep("Choose a Role for Participants");
        ui.individualRole(student, "Student");
        ui.individualRole(assistant, "Teaching Assistant");
        ui.continueStep();
        ui.expectStep("Finish");
        assertThat(page.locator("#send-email")).isVisible();
        assertThat(page.locator("#dont-send-email")).isVisible();
        String status = inactive ? "Inactive" : "Active";
        ui.expectConfirmed(student, "Student", status);
        ui.expectConfirmed(assistant, "Teaching Assistant", status);

        // 1.05 Both are added with their roles (the email the script checks is outside the browser).
        ui.finish(false);
        ui.expectMember(student, "Student");
        ui.expectMember(assistant, "Teaching Assistant");
        if (inactive) {
            ui.expectStatus(student, false);
            ui.expectStatus(assistant, false);
        }

        // 1.06 An active guest added with Send Now.
        String active = AddParticipantsUi.guestEmail();
        ui.clickNav("Add Participants");
        assertThat(ui.nonOfficial()).isVisible();
        if (ui.offersStatus()) {
            ui.choose("status-active");
        }
        ui.nonOfficial().fill(active);
        ui.continueStep();
        ui.sameRole("Student");
        ui.continueStep();
        ui.expectConfirmed(active, "Student", "Active");
        ui.finish(true);
        ui.expectMember(active, "Student");
        if (inactive) {
            ui.expectStatus(active, true);
        }
    }

    @Test
    void invalidEmailsAreRejected() {
        String siteUrl = ui.createCourse();
        String valid = AddParticipantsUi.guestEmail();

        // 2.01 - 2.02 The invalid address is reported and removed; the valid one stays.
        ui.open(siteUrl);
        ui.nonOfficial().fill("user@something\n" + valid);
        ui.continueStep();
        ui.expectError("'user@something' is not a valid email address.");
        ui.expectError("The Email id must be made up of alpha numeric characters");
        // The helper puts each remaining entry back on its own line.
        assertThat(ui.nonOfficial()).hasValue(AddParticipantsUi.exactly(valid));

        // 2.03 Other malformed addresses.
        ui.nonOfficial().fill("nouserdomain\nhas space@example.com\na@@b.com\nbad(paren)@example.com");
        ui.continueStep();
        ui.expectError("'nouserdomain' is not");
        ui.expectError("'has space@example.com' is not");
        ui.expectError("'a@@b.com' is not");
        ui.expectError("'bad(paren)@example.com' is not");
        assertThat(ui.nonOfficial()).hasValue("");
    }

    @Test
    void existingUserIsAddedByEmail() {
        String siteUrl = ui.createCourse();
        try (SakaiHelper.TestUser user = sakai.createUser("e2e-existing")) {
            String email = user.username() + "@example.com";

            // 3.01 - 3.04 The address of a user who is not a member goes to the roles step.
            ui.open(siteUrl);
            ui.nonOfficial().fill(email);
            ui.continueStep();
            ui.expectStep("Choose a Role for Participants");
            ui.sameRole("Student");
            ui.continueStep();
            ui.expectStep("Finish");
            assertThat(page.locator("#dont-send-email")).isChecked();

            // 3.05 The existing account is added; no guest account is created for its address.
            ui.finish(false);
            ui.expectMember(user.username(), "Student");
            assertThat(ui.member(email)).hasCount(0);
        }
    }

    @Test
    void currentMemberIsNotAddedAgain() {
        String siteUrl = ui.createCourse();
        try (SakaiHelper.TestUser user = sakai.createUser("e2e-member")) {
            String email = user.username() + "@example.com";
            sakai.addMember(siteUrl, user.username(), "Student");

            // 4.01 - 4.03 The member's address is reported and removed from the list.
            ui.open(siteUrl);
            ui.nonOfficial().fill(email);
            ui.continueStep();
            assertThat(ui.warning()).containsText(
                "The following participants are already members of this site and cannot be re-added: '" + email + "'");
            assertThat(ui.nonOfficial()).hasValue("");
            // The script still expects "You may continue adding...", which is no longer shown.
            ui.expectError("Enter at least one username or guest email address.");

            // 4.04 Cancel returns to Site Info.
            ui.cancel();
        }
    }
}
