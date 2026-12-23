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

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.RequestOptions;

/** Steps with rubrics shared by the Assignments tests: the rubric, its use in an assignment and filling it in. */
final class RubricsUi {

    /**
     * The points of the rubric {@link #createRubric} makes: Sakai's default rubric, with a first criterion
     * of 0, 1 or 2 points and a second one of 0, 5, 10, 15 or 20 points.
     */
    static final int MAX_POINTS = 22;

    /** What a student has to fill in of a self-report rubric before submitting. */
    enum SelfReport {
        ALL_CRITERIA("0"), ONE_CRITERION("1"), NOTHING("2");

        private final String value;

        SelfReport(String value) {
            this.value = value;
        }
    }

    private final Page page;

    RubricsUi(Page page) {
        this.page = page;
    }

    /** Creates Sakai's default rubric with a title, as the signed-in instructor of the site. */
    void createRubric(String siteUrl, String title) {
        String rubrics = "/api/sites/" + siteUrl.replaceAll(".*/site/([^/?#]+).*", "$1") + "/rubrics";
        JsonObject rubric = json(api("POST", rubrics + "/default", null, null));
        String path = rubrics + "/" + rubric.get("id").getAsString();
        JsonObject op = new JsonObject();
        op.addProperty("op", "replace");
        op.addProperty("path", "/title");
        op.addProperty("value", title);
        JsonArray patch = new JsonArray();
        patch.add(op);
        // Changes are guarded by the rubric's version, sent as If-Match like the Rubrics tool does.
        api("PATCH", path, patch.toString(), rubric.get("version").getAsString());
    }

    /**
     * Creates Sakai's default rubric with a title and other points for its ratings: one array per criterion,
     * with the points of each of its ratings in order (3 for the first criterion, 5 for the second).
     */
    void createRubric(String siteUrl, String title, double[]... points) {
        String rubrics = "/api/sites/" + siteUrl.replaceAll(".*/site/([^/?#]+).*", "$1") + "/rubrics";
        JsonObject rubric = json(api("POST", rubrics + "/default", null, null));
        JsonArray patch = new JsonArray();
        patch.add(replace("/title", title));
        for (int c = 0; c < points.length; c++) {
            for (int r = 0; r < points[c].length; r++) {
                patch.add(replace("/criteria/" + c + "/ratings/" + r + "/points", points[c][r]));
            }
        }
        api("PATCH", rubrics + "/" + rubric.get("id").getAsString(), patch.toString(), rubric.get("version").getAsString());
    }

    /**
     * Creates a weighted rubric with a title, as the signed-in instructor of the site: Sakai's default rubric
     * with as many criteria as weights, each new criterion a copy of Sakai's default one. Returns the rubric
     * as the API gives it, with its criteria and their ratings.
     */
    JsonObject createWeightedRubric(String siteUrl, String title, int... weights) {
        String rubrics = "/api/sites/" + siteUrl.replaceAll(".*/site/([^/?#]+).*", "$1") + "/rubrics";
        JsonObject rubric = json(api("POST", rubrics + "/default", null, null));
        String path = rubrics + "/" + rubric.get("id").getAsString();
        for (int i = rubric.getAsJsonArray("criteria").size(); i < weights.length; i++) {
            api("POST", path + "/criteria/default", null, rubric.get("version").getAsString());
            rubric = json(api("GET", path, null, null));
        }
        JsonArray patch = new JsonArray();
        patch.add(replace("/title", title));
        patch.add(replace("/weighted", true));
        for (int i = 0; i < weights.length; i++) {
            patch.add(replace("/criteria/" + i + "/weight", weights[i]));
        }
        return json(api("PATCH", path, patch.toString(), rubric.get("version").getAsString()));
    }

    /**
     * Creates a rubric with a title and these criteria, as the signed-in instructor of the site: one array of
     * points per criterion, with as many ratings as points. The criteria are titled "Criterion 1", "Criterion
     * 2"... Returns the rubric as the API gives it.
     */
    JsonObject createRubricWithCriteria(String siteUrl, String title, double[]... points) {
        String rubrics = rubricsPath(siteUrl);
        JsonObject rubric = json(api("POST", rubrics + "/default", null, null));
        String path = rubrics + "/" + rubric.get("id").getAsString();
        while (rubric.getAsJsonArray("criteria").size() < points.length) {
            api("POST", path + "/criteria/default", null, rubric.get("version").getAsString());
            rubric = json(api("GET", path, null, null));
        }
        for (int c = 0; c < points.length; c++) {
            JsonObject criterion = rubric.getAsJsonArray("criteria").get(c).getAsJsonObject();
            String criterionPath = path + "/criteria/" + criterion.get("id").getAsString() + "/ratings";
            int ratings = criterion.getAsJsonArray("ratings").size();
            for (; ratings < points[c].length; ratings++) {
                JsonObject rating = new JsonObject();
                rating.addProperty("title", "New Rating");
                rating.addProperty("description", "");
                rating.addProperty("points", points[c][ratings]);
                api("POST", criterionPath + "?position=" + ratings, rating.toString(), rubric.get("version").getAsString());
                rubric = json(api("GET", path, null, null));
            }
            for (; ratings > points[c].length; ratings--) {
                // A rating is removed by its own version, not the rubric's.
                JsonObject rating = rubric.getAsJsonArray("criteria").get(c).getAsJsonObject().getAsJsonArray("ratings")
                    .get(ratings - 1).getAsJsonObject();
                api("DELETE", criterionPath + "/" + rating.get("id").getAsString(), null, rating.get("version").getAsString());
                rubric = json(api("GET", path, null, null));
            }
        }
        JsonArray patch = new JsonArray();
        patch.add(replace("/title", title));
        for (int c = 0; c < points.length; c++) {
            patch.add(replace("/criteria/" + c + "/title", "Criterion " + (c + 1)));
            for (int r = 0; r < points[c].length; r++) {
                patch.add(replace("/criteria/" + c + "/ratings/" + r + "/points", points[c][r]));
            }
        }
        return json(api("PATCH", path, patch.toString(), rubric.get("version").getAsString()));
    }

    /** Like {@link #createRubricWithCriteria}, then weighted, with a weight in percent for each criterion. */
    JsonObject createWeightedRubric(String siteUrl, String title, double[] weights, double[]... points) {
        JsonObject rubric = createRubricWithCriteria(siteUrl, title, points);
        JsonArray patch = new JsonArray();
        patch.add(replace("/weighted", true));
        for (int c = 0; c < weights.length; c++) {
            patch.add(replace("/criteria/" + c + "/weight", weights[c]));
        }
        return json(api("PATCH", rubricsPath(siteUrl) + "/" + rubric.get("id").getAsString(), patch.toString(),
            rubric.get("version").getAsString()));
    }

    private static JsonObject replace(String path, Object value) {
        JsonObject op = new JsonObject();
        op.addProperty("op", "replace");
        op.addProperty("path", path);
        if (value instanceof Boolean flag) {
            op.addProperty("value", flag);
        } else if (value instanceof Number number) {
            op.addProperty("value", number);
        } else {
            op.addProperty("value", value.toString());
        }
        return op;
    }

    /** A rubric of the site, by title, as the API gives it: with its criteria, ratings and lock. */
    JsonObject findRubric(String siteUrl, String title) {
        JsonArray rubrics = JsonParser.parseString(api("GET", rubricsPath(siteUrl), null, null).text()).getAsJsonArray();
        for (int i = 0; i < rubrics.size(); i++) {
            JsonObject rubric = rubrics.get(i).getAsJsonObject();
            if (title.equals(rubric.get("title").getAsString())) {
                return rubric;
            }
        }
        throw new AssertionError("No rubric titled " + title);
    }

    /** Edits a rubric of the site through the API: replaces its value at a JSON path, e.g. "/title". */
    void editRubric(String siteUrl, String title, String path, Object value) {
        JsonObject rubric = findRubric(siteUrl, title);
        JsonArray patch = new JsonArray();
        patch.add(replace(path, value));
        api("PATCH", rubricsPath(siteUrl) + "/" + rubric.get("id").getAsString(), patch.toString(),
            rubric.get("version").getAsString());
    }

    /**
     * Asks to delete a rubric of the site, like its Delete button, and says whether it was deleted: false when
     * Sakai refuses it (HTTP 403, a rubric somebody was graded with). Any other failure fails the test.
     */
    boolean deleteRubric(String siteUrl, String title) {
        JsonObject rubric = findRubric(siteUrl, title);
        String path = rubricsPath(siteUrl) + "/" + rubric.get("id").getAsString();
        APIResponse response = page.request().fetch(path,
            RequestOptions.create().setMethod("DELETE").setHeader("If-Match", "\"" + rubric.get("version").getAsString() + "\""));
        if (response.status() == 403) {
            return false;
        }
        assertTrue(response.ok(), "DELETE " + path + " failed: HTTP " + response.status() + " " + response.text());
        return true;
    }

    private static String rubricsPath(String siteUrl) {
        return "/api/sites/" + siteUrl.replaceAll(".*/site/([^/?#]+).*", "$1") + "/rubrics";
    }

    private APIResponse api(String method, String path, String body, String version) {
        RequestOptions options = RequestOptions.create().setMethod(method);
        if (version != null) {
            options.setHeader("If-Match", "\"" + version + "\"");
        }
        if (body != null) {
            options.setHeader("Content-Type", "PATCH".equals(method) ? "application/json-patch+json" : "application/json")
                .setData(body);
        }
        APIResponse response = page.request().fetch(path, options);
        assertTrue(response.ok(), method + " " + path + " failed: HTTP " + response.status() + " " + response.text());
        return response;
    }

    private static JsonObject json(APIResponse response) {
        return JsonParser.parseString(response.text()).getAsJsonObject();
    }

    /** In the assignment form, grades the assignment with a rubric of the site. */
    void useRubric(String title) {
        page.locator("input[name='rbcs-associate'][value='1']").first().check();
        Locator list = page.locator("select[name='rbcs-rubricslist']");
        list.selectOption(list.locator("option").filter(new Locator.FilterOptions()
            .setHasText(title)).first().getAttribute("value"));
    }

    /** In the assignment form, lets students self-report their work with the rubric. */
    void selfReport(SelfReport required) {
        page.locator("#rbcs-config-studentSelfReport").check();
        page.locator("input[name='rbcs-multiple-options-config-studentSelfReportMode'][value='" + required.value + "']").check();
    }

    /** Chooses a rating of a criterion, both counted from 0, in a rubric being filled in. */
    static void rate(Locator rubric, int criterion, int rating) {
        Locator item = rubric.locator(".criterion-ratings").nth(criterion).locator(".rating-item").nth(rating);
        item.click();
        assertThat(item).hasClass(java.util.regex.Pattern.compile("\\bselected\\b"));
    }

    /** Chooses a rating for each criterion, counted from 0, in a rubric being filled in. */
    static void rateAll(Locator rubric, int... ratings) {
        for (int criterion = 0; criterion < ratings.length; criterion++) {
            rate(rubric, criterion, ratings[criterion]);
        }
    }

    /** The ratings chosen in a rubric. */
    static Locator selected(Locator rubric) {
        return rubric.locator(".rating-item.selected");
    }

    /** Checks the rating chosen for each criterion of a rubric, in order and counted from 0. */
    static void assertRated(Locator rubric, int... ratings) {
        for (int criterion = 0; criterion < ratings.length; criterion++) {
            assertThat(rubric.locator(".criterion-ratings").nth(criterion).locator(".rating-item").nth(ratings[criterion]))
                .hasClass(java.util.regex.Pattern.compile("\\bselected\\b"));
        }
        assertThat(selected(rubric)).hasCount(ratings.length);
    }

    /** The self-report rubric of the student's submission form. */
    Locator selfReportForm() {
        Locator rubric = page.locator("main#content sakai-rubric-grading");
        assertThat(rubric.locator(".criterion-ratings").first()).isVisible();
        return rubric;
    }

    /** The Proceed button of the student's submission form, disabled until the self-report is complete enough. */
    Locator proceed() {
        return page.locator("#confirm");
    }

    /**
     * Opens the rubric preview of a row and checks the rating chosen for each criterion, or that none is
     * chosen when no rating is given.
     */
    void assertPreview(Locator row, int... ratings) {
        assertPreviewOf(row.locator("sakai-rubric-student-button").first(), ratings);
    }

    /** Like {@link #assertPreview}, for a given rubric button. */
    void assertPreviewOf(Locator button, int... ratings) {
        button.locator("a").first().click();
        Locator preview = page.locator("#rubric-preview");
        assertThat(preview).isVisible();
        Locator rubric = preview.locator("sakai-rubric-student");
        assertThat(rubric.locator(".criterion-ratings").first()).isVisible();
        assertRated(rubric, ratings);
        preview.locator(".btn-close").click();
        assertThat(preview).isHidden();
    }

    /** Writes the comment of a criterion, counted from 0, in a rubric being filled in. */
    void comment(Locator rubric, int criterion, String text) {
        Locator comment = rubric.locator("sakai-rubric-grading-comment").nth(criterion);
        comment.locator("button[data-bs-toggle='dropdown']").click();
        // A visible iframe can still be initializing. Wait for this criterion's editor before entering text.
        String editorId = comment.locator("textarea").getAttribute("id");
        page.waitForFunction("id => window.CKEDITOR?.instances[id]?.status === 'ready'", editorId);
        Locator body = comment.frameLocator("iframe").locator("body[contenteditable=true]");
        body.fill(text);
        assertThat(body).hasText(text);
        comment.locator(".buttons button").click();
        assertThat(comment.locator("i.bi-chat-fill")).isVisible();
    }
}
