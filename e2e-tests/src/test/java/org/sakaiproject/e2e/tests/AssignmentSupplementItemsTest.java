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
import com.microsoft.playwright.options.SelectOption;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/** Assignments regression script: "Supplement Items" (private notes and all purpose items). */
class AssignmentSupplementItemsTest extends SakaiUiTestBase {

    private static String siteUrl;

    private AssignmentsUi assignments;

    @BeforeEach
    void openCourse() {
        assignments = new AssignmentsUi(page, sakai);
        sakai.login("instructor1");
        if (siteUrl == null) {
            siteUrl = sakai.createFreshCourse("instructor1", List.of(AssignmentsUi.TOOL_ID));
        }
    }

    /** Supplement Items 1.01-1.11: a note kept private is saved, edited, deleted and added again. */
    @Test
    void privateNoteKeptToMyselfIsOnlyShownToItsAuthor() {
        String title = "Private Note " + sakai.randomId();
        try (SakaiHelper.TestUser colleague = assignments.newMember(siteUrl, "asn-note-inst", "Instructor", "Colleague")) {
            assignments.open(siteUrl);
            startAssignment(title);
            page.locator("#note_add").click();
            page.locator("#note_text").fill("Cancelled note.");
            page.locator("#note_to").selectOption(new SelectOption().setLabel("Keep private to myself"));
            page.locator("#note_cancel").click();
            assertThat(page.locator("#note_add")).isVisible();
            assertThat(page.locator("#note_edit")).isHidden();

            addNote("First note.", "Keep private to myself");
            assertThat(page.locator("#note_add")).isHidden();
            assertThat(page.locator("#note_edit")).isVisible();
            assertThat(page.locator("#note_delete")).isVisible();
            page.locator("#note_edit").click();
            assertThat(page.locator("#note_text")).hasValue("First note.");
            page.locator("#note_save").click();
            page.locator("#note_delete").click();
            assertThat(page.locator("#note_add")).isVisible();
            assertThat(page.locator("#note_edit")).isHidden();

            addNote("Note added again.", "Keep private to myself");
            assignments.post();

            view(title);
            assertNote("Note added again.");

            sakai.login(colleague.username());
            assignments.open(siteUrl);
            view(title);
            assertThat(page.locator("#toggleNotes")).hasCount(0);
            assertThat(page.locator("main#content")).not().containsText("Note added again.");
        }
    }

    /** Supplement Items 1.12-1.23: notes shared for reading, and for reading and editing. */
    @Test
    void sharedPrivateNotesAreReadAndEditedByOtherInstructors() {
        String readable = "Readable Note " + sakai.randomId();
        String editable = "Editable Note " + sakai.randomId();
        try (SakaiHelper.TestUser colleague = assignments.newMember(siteUrl, "asn-note-share", "Instructor", "Colleague");
             SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-note-stud", "Student")) {
            assignments.open(siteUrl);
            startAssignment(readable);
            addNote("Others may read this.", "Allow other instructors to read");
            assignments.post();
            startAssignment(editable);
            addNote("Others may edit this.", "Allow other instructors to read and edit");
            assignments.post();
            view(readable);
            assertNote("Others may read this.");

            sakai.login(colleague.username());
            assignments.open(siteUrl);
            view(readable);
            assertNote("Others may read this.");
            assignments.open(siteUrl);
            view(editable);
            assertNote("Others may edit this.");
            assignments.open(siteUrl);
            assignments.assignmentAction(editable, "Edit");
            page.locator("#note_edit").click();
            page.locator("#note_text").fill("Edited by a colleague.");
            page.locator("#note_save").click();
            assignments.post();
            view(editable);
            assertNote("Edited by a colleague.");

            sakai.login("instructor1");
            assignments.open(siteUrl);
            view(editable);
            assertNote("Edited by a colleague.");

            sakai.login(student.username());
            assignments.open(siteUrl);
            view(readable);
            assertThat(page.locator("#toggleNotes")).hasCount(0);
        }
    }

    /** Supplement Items 2.01-2.06 and 2.15-2.19: an item shown to chosen users, and a hidden one. */
    @Test
    void allPurposeItemIsShownOnlyToTheChosenUsers() {
        String shown = "All Purpose " + sakai.randomId();
        String hidden = "Hidden Item " + sakai.randomId();
        try (SakaiHelper.TestUser colleague = assignments.newMember(siteUrl, "asn-ap-inst", "Instructor", "Colleague");
             SakaiHelper.TestUser assistant = assignments.newMember(siteUrl, "asn-ap-ta", "Teaching Assistant", "Assistant");
             SakaiHelper.TestUser chosen = assignments.newMember(siteUrl, "asn-ap-chosen", "Student", "Chosen");
             SakaiHelper.TestUser other = assignments.newMember(siteUrl, "asn-ap-other", "Student", "Other")) {
            assignments.open(siteUrl);
            startAssignment(shown);
            addAllPurpose(shown, false, null, List.of("instructor1", colleague.username(), assistant.username(), chosen.username()));
            assignments.post();
            startAssignment(hidden);
            addAllPurpose(hidden, true, null, List.of("instructor1", chosen.username()));
            assignments.post();

            view(shown);
            assertAllPurpose(shown);
            assignments.open(siteUrl);
            view(hidden);
            assertThat(page.locator("#toggleAllPurpose")).hasCount(0);

            for (SakaiHelper.TestUser user : List.of(colleague, assistant, chosen)) {
                sakai.login(user.username());
                assignments.open(siteUrl);
                view(shown);
                assertAllPurpose(shown);
            }
            sakai.login(chosen.username());
            assignments.open(siteUrl);
            view(hidden);
            assertThat(page.locator("#toggleAllPurpose")).hasCount(0);

            sakai.login(other.username());
            assignments.open(siteUrl);
            view(shown);
            assertThat(page.locator("#toggleAllPurpose")).hasCount(0);
        }
    }

    /** Supplement Items 2.07-2.14: an item shown between its From and Until dates only. */
    @Test
    void allPurposeItemIsShownBetweenItsDates() {
        String title = "Dated Item " + sakai.randomId();
        try (SakaiHelper.TestUser student = assignments.newMember(siteUrl, "asn-ap-dated", "Student", "Dated")) {
            assignments.open(siteUrl);
            LocalDateTime now = assignments.now();
            startAssignment(title);
            assignments.date("opendate", now.minusDays(1));
            addAllPurpose(title, false, now.plusDays(1), List.of(student.username()));
            assignments.post();

            sakai.login(student.username());
            assignments.open(siteUrl);
            view(title);
            assertThat(page.locator("#toggleAllPurpose")).hasCount(0);

            setAllPurposeDates(title, now.minusDays(1), now.plusDays(1));
            sakai.login(student.username());
            assignments.open(siteUrl);
            view(title);
            assertAllPurpose(title);

            setAllPurposeDates(title, now.minusDays(1), now.minusHours(1));
            sakai.login(student.username());
            assignments.open(siteUrl);
            view(title);
            assertThat(page.locator("#toggleAllPurpose")).hasCount(0);
        }
    }

    private void setAllPurposeDates(String title, LocalDateTime from, LocalDateTime until) {
        sakai.login("instructor1");
        assignments.open(siteUrl);
        assignments.assignmentAction(title, "Edit");
        page.locator("#allPurpose_edit").click();
        sakai.selectDate("sakai-date-picker[hidden-prefix='all_purpose_release_']", from.format(AssignmentsUi.DATE_TIME_LOCAL));
        sakai.selectDate("sakai-date-picker[hidden-prefix='all_purpose_retract_']", until.format(AssignmentsUi.DATE_TIME_LOCAL));
        page.locator("#allPurpose_save").click();
        assignments.post();
    }

    /** Opens an assignment and, for instructors, expands the student view that holds the supplement items. */
    private void view(String title) {
        assignments.openAssignment(title);
        Locator studentView = page.locator("p.discTria a").filter(new Locator.FilterOptions()
            .setHasText("Student view of the assignment"));
        if (studentView.count() > 0 && studentView.locator("img[src*='expand']").count() > 0) {
            studentView.click();
            page.waitForLoadState();
            assertThat(studentView.locator("img[src*='collapse']")).hasCount(1);
        }
    }

    private void startAssignment(String title) {
        assignments.add();
        assignments.title(title);
        assignments.assignToSite();
        assignments.instructions("<p>With supplement items.</p>");
        assignments.maxPoints("10");
        assignments.option("new_assignment_send_to_gradebook", false);
    }

    private void addNote(String text, String share) {
        page.locator("#note_add").click();
        page.locator("#note_text").fill(text);
        page.locator("#note_to").selectOption(new SelectOption().setLabel(share));
        page.locator("#note_save").click();
        assertThat(page.locator("#note_edit")).isVisible();
    }

    private void assertNote(String text) {
        assertThat(page.locator("#toggleNotes")).isVisible();
        page.locator("#toggleNotes").click();
        assertThat(page.locator(".toggledContent.notes")).containsText(text);
    }

    /**
     * Adds an all purpose item titled as the assignment for the given users, chosen by their ids
     * because display names differ between servers.
     */
    private void addAllPurpose(String title, boolean hide, LocalDateTime from, List<String> usernames) {
        page.locator("#allPurpose_add").click();
        page.locator("#allPurpose_title").fill(title);
        page.locator("#allPurpose_text").fill("Information about " + title + ".");
        page.locator(hide ? "#allPurposeHide2" : "#allPurposeHide1").check();
        if (from != null) {
            page.locator("#allPurposeShowFrom").check();
            sakai.selectDate("sakai-date-picker[hidden-prefix='all_purpose_release_']", from.format(AssignmentsUi.DATE_TIME_LOCAL));
            page.locator("#allPurposeShowTo").check();
            sakai.selectDate("sakai-date-picker[hidden-prefix='all_purpose_retract_']",
                from.plusDays(1).format(AssignmentsUi.DATE_TIME_LOCAL));
        }
        Locator expanders = page.locator("#allPurposeGroupLists a.toggleRoleLink[id^='expand_']");
        for (int i = 0; i < expanders.count(); i++) {
            expanders.nth(i).click();
        }
        for (String username : usernames) {
            page.locator("#allPurposeGroupLists ul.userList input[value='" + sakai.getUserId(username) + "']").first().check();
        }
        page.locator("#allPurpose_save").click();
        assertThat(page.locator("#allPurpose_edit")).isVisible();
    }

    private void assertAllPurpose(String title) {
        assertThat(page.locator("#toggleAllPurpose")).isVisible();
        page.locator("#toggleAllPurpose").click();
        assertThat(page.locator(".toggledContent.allPurpose")).containsText("Information about " + title + ".");
    }
}
