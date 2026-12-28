/**
 * Copyright (c) 2026 The Apereo Foundation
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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import com.microsoft.playwright.options.SelectOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

/**
 * Roster regression script, "Name that Face" sheet: the game without pictures, guessing right, wrong and without an
 * answer, rerolling, marking a student as known, resetting the game, and learning the names of one group. Ada and Bob
 * upload a picture, Cy doesn't. The game needs uploaded profile pictures (profile2.picture.type=upload by default)
 * and cardgame.showOfficialPhoto=false (true by default, false in the Playwright CI).
 */
class RosterNameThatFaceTest extends SakaiUiTestBase {

    private static final String INSTRUCTOR = "instructor1";
    /** A 64 by 64 red square. */
    private static final String PNG = "iVBORw0KGgoAAAANSUhEUgAAAEAAAABACAIAAAAlC+aJAAAAeUlEQVR4nO3PQQkAMAzAwCqpfymTNRF7HINABFzm7H7dcEEDWtCAFjSgBQ1oQQNa0IAWNKAFDWhBA1rQgBY0oAUNaEEDWtCAFjSgBQ1oQQNa0IAWNKAFDWhBA1rQgBY0oAUNaEEDWtCAFjSgBQ1oQQNa0IAWNKAFj13Kp0DxHeM4GQAAAABJRU5ErkJggg==";
    private static final Pattern PICTURED_USER = Pattern.compile("/api/users/([^/]+)/");

    private final List<TestUser> users = new ArrayList<>();
    private String siteUrl;
    private TestUser ada;
    private TestUser bob;
    private TestUser cy;
    /** Display names by user id. */
    private Map<String, String> names;

    private Locator game;
    private Locator input;

    @BeforeEach
    void createSite() {
        ada = user("face-ada", "Ada");
        bob = user("face-bob", "Bob");
        cy = user("face-cy", "Cy");
        names = Map.of(sakai.getUserId(ada.username()), "Ada Test", sakai.getUserId(bob.username()), "Bob Test");
        sakai.login(INSTRUCTOR);
        siteUrl = sakai.createEmptyCourse(INSTRUCTOR, "sakai.site.roster2");
        for (TestUser user : users) {
            sakai.addMember(siteUrl, user.username(), "Student");
        }
        game = page.locator("#card-game");
        input = game.locator("sakai-user-picker").getByRole(AriaRole.COMBOBOX);
    }

    @AfterEach
    void deleteUsers() {
        for (TestUser user : users) {
            user.close();
        }
    }

    /** Sections 1 and 2: the game without pictures, then with Ada's and Bob's. */
    @Test
    void instructorPlaysWithTheStudentsWhoHavePictures() {
        // 1. no student has a picture yet
        openGame();
        assertThat(game.locator(".sak-banner-info")).hasText(
            "There are no students with images on this site, no names to learn.");

        uploadPictures();
        openGame();

        // 2. a picture, the question, the name box and the buttons
        assertThat(game.getByRole(AriaRole.HEADING, new Locator.GetByRoleOptions().setName("What is the name of this student?")))
            .isVisible();
        assertThat(game.locator("[data-check]")).hasText("Check");
        assertThat(game.locator("[data-reroll]")).hasText("Reroll student");
        assertThat(game.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset the game"))).isVisible();
        assertThat(game.locator("[data-mute]")).hasAttribute("title", Pattern.compile("(Enable|Disable) sound effects"));
        assertThat(progress()).hasText("You have learned 0 of 2 student names (from entire site)");

        // only the students with a picture are offered
        input.click();
        assertThat(options()).hasText(new String[] {"Ada Test", "Bob Test"});
        page.keyboard().press("Escape");

        // the right name
        String first = currentStudent();
        guess(names.get(first));
        checkGuess();
        Locator banner = game.locator("#feedback-banner");
        assertThat(banner).hasClass(Pattern.compile("sak-banner-success"));
        assertThat(banner).containsText("Correct! That was " + names.get(first) + "!");
        assertThat(banner).containsText("1 of 1 attempts were correct for this student.");
        if (!learned(first)) {
            assertThat(banner.locator("[data-mark-learned]"))
                .hasText("I know this student, don\u2019t show them to me in this round.");
        }

        // the other student, and the wrong name
        game.locator("[data-continue]").click();
        String second = currentStudent();
        assertNotEquals(first, second, "Continue shows another student");
        guess(names.get(first));
        game.locator("[data-check]").click();
        assertThat(banner).hasClass(Pattern.compile("sak-banner-error"));
        assertThat(banner).containsText("Oops, that was wrong! That student's name was " + names.get(second) + ".");
        assertThat(banner).containsText("0 of 1 attempts were correct for this student.");

        // no name at all
        game.locator("[data-continue]").click();
        assertEquals(first, currentStudent(), "Continue goes back to the first student");
        game.locator("[data-check]").click();
        assertThat(banner).hasClass(Pattern.compile("sak-banner-info"));
        assertThat(banner).containsText("The name of this student is " + names.get(first) + ".");

        // reroll
        game.locator("[data-continue]").click();
        String before = currentStudent();
        game.locator("[data-reroll]").click();
        assertNotEquals(before, currentStudent(), "Reroll shows another student");

        // a known student leaves the round and counts as learned
        String known = currentStudent();
        guess(names.get(known));
        checkGuess();
        assertThat(banner).hasClass(Pattern.compile("sak-banner-success"));
        if (learned(known)) {
            // a low cardgame.minAttempts already counts the student as learned, so the link is not offered
            assertThat(banner.locator("[data-mark-learned]")).hasCount(0);
            game.locator("[data-continue]").click();
        } else {
            banner.locator("[data-mark-learned]").click();
        }
        assertThat(progress()).hasText("You have learned 1 of 2 student names (from entire site)");
        assertNotEquals(known, currentStudent(), "A known student is not shown again in this round");

        // reset the game
        game.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset the game")).click();
        Locator confirm = page.locator("#confirm-reset-modal");
        assertThat(confirm).isVisible();
        assertThat(confirm).containsText("Are you sure you want to reset the game?");
        assertThat(confirm).containsText("By resetting the game, all of your learning progress for the students' names"
            + " on this site will be reset. This might also affect the progress on other sites that share the same students.");
        confirm.locator("[data-reset]").click();
        assertThat(progress()).hasText("You have learned 0 of 2 student names (from entire site)");
    }

    /** Section 3: with groups the game asks whose names to learn, and plays with the chosen group. */
    @Test
    void instructorLearnsTheNamesOfOneGroup() {
        uploadPictures();
        String id = sakai.randomId();
        String group1 = "Group 1 " + id;
        sakai.addGroup(siteUrl, group1, ada.username(), cy.username());
        sakai.addGroup(siteUrl, "Group 2 " + id, bob.username());
        openGame();

        assertThat(game).containsText("What names do you want to learn?");
        assertThat(game.getByLabel("From all site participants")).isVisible();
        Locator groupScope = game.getByLabel("From group members");
        Locator groups = game.getByLabel("Group to learn:");
        // the groups come in no particular order
        assertThat(groups.locator("option")).hasCount(2);
        assertThat(groups.locator("option", new Locator.LocatorOptions().setHasText(group1))).hasCount(1);
        assertThat(groups.locator("option", new Locator.LocatorOptions().setHasText("Group 2 " + id))).hasCount(1);
        assertThat(groups).isDisabled();
        groupScope.check();
        assertThat(groups).isEnabled();
        groups.selectOption(new SelectOption().setLabel(group1));
        game.locator("[data-select-scope]").click();

        // only Ada has a picture in Group 1
        assertThat(progress()).hasText("You have learned 0 of 1 student names (from group " + group1 + ")");
        String adaId = sakai.getUserId(ada.username());
        assertEquals(adaId, currentStudent());
        guess(names.get(adaId));
        game.locator("[data-check]").click();
        assertThat(game.locator("#feedback-banner")).containsText("Correct! That was Ada Test!");
    }

    private TestUser user(String prefix, String firstName) {
        TestUser user = sakai.createUser(prefix, firstName);
        users.add(user);
        return user;
    }

    private void uploadPictures() {
        for (TestUser user : List.of(ada, bob)) {
            sakai.login(user.username());
            String id = sakai.getUserId(user.username());
            APIResponse response = page.request().post("/api/users/" + id + "/profile/image",
                RequestOptions.create().setForm(FormData.create().set("base64", PNG)));
            assertEquals("SUCCESS", JsonParser.parseString(response.text()).getAsJsonObject().get("status").getAsString(),
                response.text());
            response.dispose();
            APIResponse details = page.request().get("/api/users/" + id + "/profile/image/details");
            boolean uploaded = !JsonParser.parseString(details.text()).getAsJsonObject().get("isDefault").getAsBoolean();
            details.dispose();
            assumeTrue(uploaded, "Uploaded profile pictures are not used (profile2.picture.type)");
        }
        // the game shows official photos unless cardgame.showOfficialPhoto=false, as in the Playwright CI
        sakai.login(INSTRUCTOR);
        String api = "/api/sites/" + sakai.siteIdFromUrl(siteUrl) + "/card-game/";
        APIResponse config = page.request().get(api + "config");
        assertTrue(config.ok(), "Game configuration: HTTP " + config.status());
        boolean officialPhotos = JsonParser.parseString(config.text()).getAsJsonObject().get("showOfficialPhoto")
            .getAsBoolean();
        config.dispose();
        assumeFalse(officialPhotos, "The game uses official photos, not the uploaded pictures (cardgame.showOfficialPhoto)");
        APIResponse players = page.request().get(api + "users");
        String body = players.text();
        assertTrue(players.ok(), "Game students: HTTP " + players.status());
        players.dispose();
        assertTrue(names.keySet().stream().allMatch(body::contains), "Both students are in the game: " + body);
    }

    /** Checks the chosen name and waits until the game has saved the result. */
    private void checkGuess() {
        Response saved = page.waitForResponse(
            response -> response.url().contains("/card-game/users/") && response.url().contains("/checkResult"),
            () -> game.locator("[data-check]").click());
        assertTrue(saved.ok(), "Saving the guess: HTTP " + saved.status());
    }

    /**
     * Whether the game already counts a student as learned, with the same rule as the game: marked as learned, or
     * at least cardgame.minAttempts attempts (5 by default) with a hit ratio of cardgame.minHitRatio (0.5 by default).
     */
    private boolean learned(String userId) {
        String site = "/api/sites/" + sakai.siteIdFromUrl(siteUrl) + "/card-game/";
        APIResponse configResponse = page.request().get(site + "config");
        APIResponse usersResponse = page.request().get(site + "users");
        try {
            JsonObject config = JsonParser.parseString(configResponse.text()).getAsJsonObject();
            for (JsonElement element : JsonParser.parseString(usersResponse.text()).getAsJsonArray()) {
                JsonObject user = element.getAsJsonObject();
                if (userId.equals(user.get("id").getAsString())) {
                    int hits = user.get("hits").getAsInt();
                    int attempts = hits + user.get("misses").getAsInt();
                    return user.get("markedAsLearned").getAsBoolean()
                        || attempts >= config.get("minAttempts").getAsInt()
                        && (double) hits / attempts >= config.get("minHitRatio").getAsDouble();
                }
            }
            throw new AssertionError(userId + " is not in the game: " + usersResponse.text());
        } finally {
            configResponse.dispose();
            usersResponse.dispose();
        }
    }

    private void openGame() {
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Roster");
        page.locator("#navbar_card_game_link a").click();
        assertThat(game).not().isEmpty();
    }

    private Locator progress() {
        return game.locator("div.text-center").filter(new Locator.FilterOptions().setHasText("You have learned"));
    }

    private Locator options() {
        return game.locator("sakai-user-picker").getByRole(AriaRole.OPTION);
    }

    /** The id of the student in the picture. */
    private String currentStudent() {
        Locator picture = game.locator("img.img-thumbnail");
        assertThat(picture).isVisible();
        Matcher matcher = PICTURED_USER.matcher(Objects.requireNonNull(picture.getAttribute("src")));
        assertTrue(matcher.find(), "Picture of a user");
        return matcher.group(1);
    }

    private void guess(String name) {
        input.fill(name.substring(0, 3));
        options().filter(new Locator.FilterOptions().setHasText(name)).click();
    }
}
