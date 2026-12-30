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
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** "Add mixed participants" tab of the Site Info (Add Participants) regression script. */
class SiteInfoAddMixedParticipantsTest extends SakaiUiTestBase {

    private AddParticipantsUi ui;

    @BeforeEach
    void setUpUi() {
        ui = new AddParticipantsUi(page, sakai);
    }

    private static String email(TestUser user) {
        return user.username() + "@example.com";
    }

    @Test
    void addsOfficialAndNonOfficialParticipantsTogether() {
        String siteUrl = ui.createCourse();
        try (TestUser byId = sakai.createUser("e2e-mixed-id"); TestUser byEmail = sakai.createUser("e2e-mixed-email")) {
            String guest = AddParticipantsUi.guestEmail();

            // 1.01 - 2.04 An existing user by ID and another by email, plus a new guest.
            ui.open(siteUrl);
            ui.official().fill(byId.username() + "\n" + email(byEmail));
            ui.nonOfficial().fill(guest);
            ui.continueStep();
            ui.expectStep("Choose a Role for Participants");
            assertThat(page.locator("#same-role-participants li")).hasCount(3);

            // 2.05 - 2.06 All as students, without email.
            ui.sameRole("Student");
            ui.continueStep();
            ui.expectConfirmed(byId.username(), "Student", "Active");
            ui.expectConfirmed(byEmail.username(), "Student", "Active");
            ui.expectConfirmed(guest, "Student", "Active");
            assertThat(page.locator("#dont-send-email")).isChecked();
            ui.finish(false);
            ui.expectMember(byId.username(), "Student");
            ui.expectMember(byEmail.username(), "Student");
            ui.expectMember(guest, "Student");
        }
    }

    @Test
    void invalidEntriesAreRemovedFromBothLists() {
        String siteUrl = ui.createCourse();
        try (TestUser user = sakai.createUser("e2e-mixed-valid")) {
            String unknownId = "e2e-nouser-" + sakai.randomId();
            String unknownEmail = "e2e-nobody-" + sakai.randomId() + "@example.com";
            String guest = AddParticipantsUi.guestEmail();

            // 2.01 - 2.04 Unknown users and a malformed address are reported and removed.
            ui.open(siteUrl);
            ui.official().fill(user.username() + "\n" + unknownId + "\n" + unknownEmail);
            ui.nonOfficial().fill(guest + "\nbademail@nowhere");
            ui.continueStep();
            ui.expectError("'" + unknownId + "' is not a valid username.");
            ui.expectError("'" + unknownEmail + "' is not a valid username.");
            ui.expectError("'bademail@nowhere' is not a valid email address.");
            assertThat(ui.official()).hasValue(AddParticipantsUi.exactly(user.username()));
            assertThat(ui.nonOfficial()).hasValue(AddParticipantsUi.exactly(guest));

            // 2.05 - 2.07 The remaining entries go through.
            ui.continueStep();
            ui.expectStep("Choose a Role for Participants");
            ui.sameRole("Student");
            ui.continueStep();
            ui.expectConfirmed(user.username(), "Student", "Active");
            ui.expectConfirmed(guest, "Student", "Active");
            ui.finish(false);
            ui.expectMember(user.username(), "Student");
            ui.expectMember(guest, "Student");
        }
    }

    @Test
    void currentMembersAreSkipped() {
        String siteUrl = ui.createCourse();
        try (TestUser officialMember = sakai.createUser("e2e-mixed-member");
                TestUser emailMember = sakai.createUser("e2e-mixed-member-email");
                TestUser newcomer = sakai.createUser("e2e-mixed-new")) {
            sakai.addMember(siteUrl, officialMember.username(), "Student");
            sakai.addMember(siteUrl, emailMember.username(), "Student");

            // 3.01 - 3.04 Both members are reported; only the newcomer reaches the roles step.
            ui.open(siteUrl);
            ui.official().fill(officialMember.username() + "\n" + newcomer.username());
            ui.nonOfficial().fill(email(emailMember));
            ui.continueStep();
            assertThat(ui.warning()).containsText(
                "The following participants are already members of this site and cannot be re-added:");
            assertThat(ui.warning()).containsText(officialMember.username());
            assertThat(ui.warning()).containsText(email(emailMember));
            // The script expects a second Continue on the first step; the wizard now moves on directly.
            ui.expectStep("Choose a Role for Participants");
            assertThat(page.locator("[data-role-panel='differentRole'] tbody tr")).hasCount(1);

            // 3.05 - 3.06 Only the newcomer is added; the members are not duplicated.
            ui.sameRole("Student");
            ui.continueStep();
            assertThat(page.locator("#participant-helper table tbody tr")).hasCount(1);
            ui.expectConfirmed(newcomer.username(), "Student", "Active");
            ui.finish(false);
            ui.expectMember(newcomer.username(), "Student");
            ui.expectMember(officialMember.username(), "Student");
            ui.expectMember(emailMember.username(), "Student");
        }
    }
}
