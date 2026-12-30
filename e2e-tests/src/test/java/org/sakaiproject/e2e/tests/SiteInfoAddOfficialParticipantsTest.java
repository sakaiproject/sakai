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

/** "Add Official Participants" tab of the Site Info (Add Participants) regression script. */
class SiteInfoAddOfficialParticipantsTest extends SakaiUiTestBase {

    private AddParticipantsUi ui;

    @BeforeEach
    void setUpUi() {
        ui = new AddParticipantsUi(page, sakai);
    }

    private static String email(TestUser user) {
        return user.username() + "@example.com";
    }

    @Test
    void backKeepsTheChoicesAndCancelAddsNobody() {
        String siteUrl = ui.createCourse();
        try (TestUser user = sakai.createUser("e2e-official-back")) {
            // 1.01 - 1.02 Both text areas; the status, when offered, starts as Active.
            ui.open(siteUrl);
            assertThat(ui.official()).isVisible();
            assertThat(ui.nonOfficial()).isVisible();
            boolean offersStatus = ui.offersStatus();
            if (offersStatus) {
                assertThat(page.locator("#status-active")).isChecked();
            }

            // 1.03 - 1.04 One user by ID, as a student.
            ui.official().fill(user.username());
            ui.continueStep();
            ui.expectStep("Choose a Role for Participants");
            // The participant list beside the roles is only shown for two or more participants.
            assertThat(page.locator("[data-role-panel='differentRole'] tbody tr")).hasCount(1);
            ui.sameRole("Student");
            ui.continueStep();
            ui.expectStep("Finish");
            ui.expectConfirmed(user.username(), "Student", "Active");

            // 1.05 Back twice: the role and then the user and status are still there.
            ui.submit("Back");
            ui.expectStep("Choose a Role for Participants");
            assertThat(page.locator("#same-role")).isChecked();
            assertThat(page.locator("input[name='sameRoleChoice'][value='Student']")).isChecked();
            ui.submit("Back");
            ui.expectStep("Add Participants");
            assertThat(ui.official()).hasValue(AddParticipantsUi.exactly(user.username()));
            if (offersStatus) {
                assertThat(page.locator("#status-active")).isChecked();
            }

            // 1.06 Cancel returns to Site Info and the user is not added.
            ui.cancel();
            ui.openManageParticipants();
            assertThat(ui.member(user.username())).hasCount(0);
        }
    }

    @Test
    void addsUsersByIdWithSendNow() {
        String siteUrl = ui.createCourse();
        try (TestUser first = sakai.createUser("e2e-official-id"); TestUser second = sakai.createUser("e2e-official-id")) {
            // 2.01 - 2.03 Two users by ID, one per line, with the default status.
            ui.open(siteUrl);
            ui.official().fill(first.username() + "\n" + second.username());
            ui.continueStep();
            ui.expectStep("Choose a Role for Participants");
            assertThat(page.locator("#same-role-participants li")).hasCount(2);

            // 2.04 All as students.
            ui.sameRole("Student");
            ui.continueStep();
            ui.expectConfirmed(first.username(), "Student", "Active");
            ui.expectConfirmed(second.username(), "Student", "Active");

            // 2.05 - 2.06 Send Now and Finish (the email the script checks is outside the browser).
            ui.finish(true);
            ui.expectMember(first.username(), "Student");
            ui.expectMember(second.username(), "Student");
        }
    }

    @Test
    void addsUsersByEmailWithIndividualRoles() {
        String siteUrl = ui.createCourse();
        try (TestUser student = sakai.createUser("e2e-official-mail"); TestUser assistant = sakai.createUser("e2e-official-mail")) {
            // 3.01 - 3.03 Two users by email address; the roles step lists their usernames.
            ui.open(siteUrl);
            ui.official().fill(email(student) + "\n" + email(assistant));
            ui.continueStep();
            ui.expectStep("Choose a Role for Participants");

            // 3.04 Assigning roles individually shows a drop-down beside each user.
            ui.choose("different-role");
            assertThat(page.locator("[data-role-panel='differentRole'] select")).hasCount(2);
            assertThat(page.locator("[data-role-panel='differentRole'] select").first()).isVisible();

            // 3.05 Two different roles.
            ui.individualRole(student.username(), "Student");
            ui.individualRole(assistant.username(), "Teaching Assistant");
            ui.continueStep();
            ui.expectStep("Finish");
            ui.expectConfirmed(student.username(), "Student", "Active");
            ui.expectConfirmed(assistant.username(), "Teaching Assistant", "Active");

            // 3.06 Send Now; both are listed with their roles.
            ui.finish(true);
            ui.expectMember(student.username(), "Student");
            ui.expectMember(assistant.username(), "Teaching Assistant");
        }
    }

    @Test
    void unknownUsersAreRemovedFromTheList() {
        String siteUrl = ui.createCourse();
        try (TestUser user = sakai.createUser("e2e-official-valid")) {
            String unknownId = "e2e-nouser-" + sakai.randomId();
            String unknownEmail = AddParticipantsUi.guestEmail();

            // 4.01 - 4.02 An unknown ID is reported and removed.
            ui.open(siteUrl);
            ui.official().fill(unknownId);
            ui.continueStep();
            ui.expectError("'" + unknownId + "' is not a valid username.");
            assertThat(ui.official()).hasValue(AddParticipantsUi.exactly(""));

            // 4.03 With a valid ID, only the unknown one is removed.
            ui.official().fill(unknownId + "\n" + user.username());
            ui.continueStep();
            ui.expectError("'" + unknownId + "' is not a valid username.");
            assertThat(ui.official()).hasValue(AddParticipantsUi.exactly(user.username()));

            // 4.04 An email address of nobody on the server is reported as an invalid username too.
            ui.official().fill(user.username() + "\n" + unknownEmail);
            ui.continueStep();
            ui.expectError("'" + unknownEmail + "' is not a valid username.");
            assertThat(ui.official()).hasValue(AddParticipantsUi.exactly(user.username()));

            // 4.05 - 4.06 The valid user goes through; the wizard has no preselected role, so pick Student.
            ui.continueStep();
            ui.expectStep("Choose a Role for Participants");
            ui.sameRole("Student");
            ui.continueStep();
            ui.expectConfirmed(user.username(), "Student", "Active");
            ui.finish(false);
            ui.expectMember(user.username(), "Student");
        }
    }

    @Test
    void currentMemberIsSkippedAndCancelAddsNobody() {
        String siteUrl = ui.createCourse();
        try (TestUser member = sakai.createUser("e2e-official-member"); TestUser newcomer = sakai.createUser("e2e-official-new")) {
            sakai.addMember(siteUrl, member.username(), "Student");

            // 5.01 - 5.02 The member is reported; only the newcomer reaches the roles step.
            ui.open(siteUrl);
            ui.official().fill(member.username() + "\n" + newcomer.username());
            ui.continueStep();
            assertThat(ui.warning()).containsText(
                "The following participants are already members of this site and cannot be re-added:");
            assertThat(ui.warning()).containsText(member.username());
            // The script expects a second banner and the newcomer kept in the box; the wizard now moves on directly.
            ui.expectStep("Choose a Role for Participants");
            // The participant list beside the roles is only shown for two or more participants.
            assertThat(page.locator("[data-role-panel='differentRole'] tbody tr")).hasCount(1);

            // 5.03 Cancel returns to Site Info and the newcomer is not added.
            ui.cancel();
            ui.openManageParticipants();
            assertThat(ui.member(newcomer.username())).hasCount(0);
            ui.expectMember(member.username(), "Student");
        }
    }
}
