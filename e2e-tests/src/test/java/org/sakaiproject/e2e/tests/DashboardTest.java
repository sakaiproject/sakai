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
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DashboardTest extends SakaiUiTestBase {

    private static String sakaiUrl;

    @Test
    @Order(1)
    void createsSiteWithDashboard() {
        sakai.login("instructor1");
        sakaiUrl = sakai.createCourse("instructor1", List.of("sakai\\.dashboard", "sakai\\.announcements", "sakai\\.schedule"));
    }

    @Test
    @Order(2)
    void canEditAndSaveDashboard() {
        sakai.login("instructor1");

        sakai.gotoPath(sakaiUrl);

        sakai.toolClick("Dashboard");

        com.microsoft.playwright.Locator editButton = page.locator("#course-dashboard-edit");
        assertThat(editButton).isVisible();
        editButton.click();

        page.locator("button[data-bs-target='#image-editor-modal']").click();
        Locator editor = page.locator("#image-editor-modal sakai-image-editor");
        Locator canvas = editor.locator(".cropper-canvas");
        assertThat(canvas).isVisible();
        editor.locator("sakai-button[title='Zoom image in']").click();
        double startY = canvas.boundingBox().y;
        editor.locator("sakai-button[title='Pan image up']").click();
        double upY = canvas.boundingBox().y;
        assertTrue(upY < startY, "Pan up should move the image up");
        editor.locator("sakai-button[title='Pan image down']").click();
        assertTrue(canvas.boundingBox().y > upY, "Pan down should move the image down");
        double startX = canvas.boundingBox().x;
        editor.locator("sakai-button[title='Pan image left']").click();
        double leftX = canvas.boundingBox().x;
        assertTrue(leftX < startX, "Pan left should move the image left");
        editor.locator("sakai-button[title='Pan image right']").click();
        assertTrue(canvas.boundingBox().x > leftX, "Pan right should move the image right");
        page.locator("#image-editor-modal .btn-close").click();

        com.microsoft.playwright.Locator saveButton = page.locator("#course-dashboard-save");
        if (saveButton.count() > 0) {
            saveButton.click();
        }

        assertThat(page.locator("main#content")).isVisible();
    }

    @Test
    @Order(3)
    void savesAndReloadsWidgetLayoutViaApi() {
        sakai.login("instructor1");

        String siteId = sakaiUrl.contains("/site/")
            ? sakaiUrl.replaceAll(".*/site/([^/]+).*", "$1")
            : null;
        org.junit.jupiter.api.Assertions.assertNotNull(siteId);

        com.microsoft.playwright.APIResponse getBefore = page.request().get("/api/sites/" + siteId + "/dashboard");
        org.junit.jupiter.api.Assertions.assertTrue(getBefore.ok());
        String body = getBefore.text();
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("\"widgetLayout\""));

        String putBody = "{\"widgetLayout\":[{\"id\":\"announcements\",\"w\":2,\"h\":1},{\"id\":\"calendar\",\"w\":1,\"h\":1}],"
            + "\"overview\":\"\",\"programme\":\"\",\"template\":2}";
        com.microsoft.playwright.APIResponse put = page.request().put("/api/sites/" + siteId + "/dashboard",
            com.microsoft.playwright.options.RequestOptions.create()
                .setHeader("Content-Type", "application/json")
                .setData(putBody));
        org.junit.jupiter.api.Assertions.assertTrue(put.ok());

        com.microsoft.playwright.APIResponse getAfter = page.request().get("/api/sites/" + siteId + "/dashboard");
        org.junit.jupiter.api.Assertions.assertTrue(getAfter.ok());
        String after = getAfter.text();
        org.junit.jupiter.api.Assertions.assertTrue(after.contains("\"w\":2") || after.contains("\"w\": 2"));
        org.junit.jupiter.api.Assertions.assertTrue(after.contains("announcements"));
    }

    @Test
    @Order(4)
    void filterPrefsRequireExplicitSave() {
        sakai.login("instructor1");
        page.navigate("/portal/");
        String userId = (String) page.evaluate("portal.user.id");
        org.junit.jupiter.api.Assertions.assertNotNull(userId);

        String[][] widgetPayloads = {
            { "courses", "{\"filter\":\"courses\",\"term\":\"none\",\"sort\":\"alerts_first\",\"density\":\"compact\",\"alertsFirst\":true}",
                "alerts_first", "compact" },
            { "grades", "{\"sort\":\"score_high_to_low\",\"siteId\":\"all\"}", "score_high_to_low", null },
            { "announcements", "{\"sort\":\"latest_first\",\"siteId\":\"all\"}", "latest_first", null },
            { "calendar", "{\"siteId\":\"site-one\"}", "site-one", null },
            { "tasks", "{\"filter\":\"overdue\",\"sort\":\"due_earliest_first\"}", "overdue", "due_earliest_first" },
            { "forums", "{\"sort\":\"messages_most_to_least\",\"siteId\":\"all\"}", "messages_most_to_least", null },
        };

        for (String[] entry : widgetPayloads) {
            String widgetId = entry[0];
            String payload = entry[1];
            String expected1 = entry[2];
            String expected2 = entry[3];

            com.microsoft.playwright.APIResponse clear = page.request().put(
                "/api/users/" + userId + "/dashboard/filters/" + widgetId,
                com.microsoft.playwright.options.RequestOptions.create()
                    .setHeader("Content-Type", "application/json")
                    .setData("{}"));
            org.junit.jupiter.api.Assertions.assertTrue(clear.ok(), widgetId + " clear");

            com.microsoft.playwright.APIResponse save = page.request().put(
                "/api/users/" + userId + "/dashboard/filters/" + widgetId,
                com.microsoft.playwright.options.RequestOptions.create()
                    .setHeader("Content-Type", "application/json")
                    .setData(payload));
            org.junit.jupiter.api.Assertions.assertTrue(save.ok(), widgetId + " save");

            com.microsoft.playwright.APIResponse dashboard = page.request().get("/api/users/" + userId + "/dashboard");
            org.junit.jupiter.api.Assertions.assertTrue(dashboard.ok(), widgetId + " get");
            String text = dashboard.text();
            org.junit.jupiter.api.Assertions.assertTrue(text.contains(expected1), widgetId + ": " + text);
            if (expected2 != null) {
                org.junit.jupiter.api.Assertions.assertTrue(text.contains(expected2), widgetId + ": " + text);
            }

            com.microsoft.playwright.APIResponse reset = page.request().put(
                "/api/users/" + userId + "/dashboard/filters/" + widgetId,
                com.microsoft.playwright.options.RequestOptions.create()
                    .setHeader("Content-Type", "application/json")
                    .setData("{}"));
            org.junit.jupiter.api.Assertions.assertTrue(reset.ok(), widgetId + " reset");
        }
    }

    @Test
    @Order(5)
    void missingToolsAreAbsentFromDashboardAndPicker() {
        sakai.login("instructor1");
        String siteUrl = sakai.createFreshCourse("instructor1", List.of("sakai\\.dashboard"));
        sakai.gotoPath(siteUrl);
        sakai.toolClick("Dashboard");
        assertThat(page.locator("#course-dashboard-edit")).isVisible();
        assertThat(page.locator("sakai-grades-widget, sakai-forums-widget, sakai-announcements-widget, sakai-calendar-widget"))
            .hasCount(0);
        assertThat(page.locator("sakai-sitestats-widget#sitestats-grades, sakai-sitestats-widget#sitestats-submissions, "
            + "sakai-sitestats-widget#sitestats-communication, sakai-sitestats-widget#sitestats-lessons")).hasCount(0);

        page.locator("#course-dashboard-edit").click();
        assertThat(page.locator("#course-dashboard-save")).isVisible();
        assertThat(page.locator("#available-widgets .available-widget").filter(
            new com.microsoft.playwright.Locator.FilterOptions().setHasText(
                Pattern.compile("Grades|Forums|Announcements|Calendar|Submissions|Communication|Lessons"))))
            .hasCount(0);
    }

    @Test
    @Order(6)
    void freshGradebookDashboardLoadsWithoutGradingErrors() {
        sakai.login("instructor1");
        String siteUrl = sakai.createFreshCourse("instructor1", List.of("sakai\\.dashboard", "sakai\\.gradebookng"));
        String siteId = siteUrl.replaceAll(".*/site/([^/]+).*", "$1");
        com.microsoft.playwright.Response metrics = page.waitForResponse(
            response -> response.url().endsWith("/sitestats/widgets/grades/metrics"), () -> {
                com.microsoft.playwright.Response highlights = page.waitForResponse(
                    response -> response.url().endsWith("/sitestats/widgets/grades/highlights"), () -> {
                        com.microsoft.playwright.Response grades = page.waitForResponse(
                            response -> response.url().endsWith("/sites/" + siteId + "/grades"),
                            () -> sakai.gotoPath(siteUrl + "/dashboard"));
                        org.junit.jupiter.api.Assertions.assertTrue(grades.ok(), grades.text());
                        org.junit.jupiter.api.Assertions.assertTrue(grades.text().contains("\"grades\":[]"), grades.text());
                    });
                org.junit.jupiter.api.Assertions.assertTrue(highlights.ok(), highlights.text());
            });
        org.junit.jupiter.api.Assertions.assertTrue(metrics.ok(), metrics.text());
        assertThat(page.locator("sakai-grades-widget")).isVisible();
        assertThat(page.locator("sakai-sitestats-widget#sitestats-grades")).isVisible();
    }

    @Test
    @Order(7)
    void resetsCourseImageOnSave() {
        sakai.login("instructor1");
        String siteUrl = sakai.createFreshCourse("instructor1", List.of("sakai\\.dashboard"));
        String siteId = siteUrl.replaceAll(".*/site/([^/]+).*", "$1");
        String defaultImage = "/webcomponents/images/central_park_lamp.jpg";
        APIResponse image = page.request().get(defaultImage);
        org.junit.jupiter.api.Assertions.assertTrue(image.ok());
        APIResponse upload = page.request().post("/api/sites/" + siteId + "/image",
            RequestOptions.create().setMultipart(FormData.create()
                .set("siteImage", new FilePayload("course.jpg", "image/jpeg", image.body()))));
        org.junit.jupiter.api.Assertions.assertTrue(upload.ok() && !upload.text().isBlank());

        sakai.gotoPath(siteUrl);
        sakai.toolClick("Dashboard");
        Locator header = page.locator(".course-dashboard-header-image");
        assertThat(header).hasAttribute("src", upload.text());
        page.locator("#course-dashboard-edit").click();
        Locator editor = page.locator("#image-editor-modal");
        // Bootstrap ignores hide() during the opening transition.
        editor.evaluate("""
            modal => modal.addEventListener("shown.bs.modal", () => modal.setAttribute("data-e2e-shown", "true"),
                { once: true })
            """);
        page.locator("button[data-bs-target='#image-editor-modal']").click();
        assertThat(editor).hasAttribute("data-e2e-shown", "true");
        editor.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Reset to default image")).click();
        assertThat(editor).isHidden();
        assertThat(header).hasAttribute("src", defaultImage);
        Response saved = page.waitForResponse(response -> response.request().method().equals("PUT")
            && response.url().endsWith("/sites/" + siteId + "/dashboard"),
            () -> page.locator("#course-dashboard-save").click());
        org.junit.jupiter.api.Assertions.assertTrue(saved.ok());
        page.reload();
        assertThat(header).hasAttribute("src", defaultImage);
    }

    @Test
    void quizGradeLinksOpenTestsAndQuizzesForStudentsAndScoresForInstructors() {
        sakai.login("instructor1");
        String course = sakai.createFreshCourse("instructor1",
            List.of("sakai\\.dashboard", "sakai\\.gradebookng", SamigoUi.TOOL_ID));
        sakai.addMemberToSite(course, "student0011", "Student");
        SamigoUi samigo = new SamigoUi(page, sakai);
        String title = "Dashboard quiz " + sakai.randomId();
        samigo.open(course);
        samigo.createAssessment(title);
        samigo.startQuestion(1, "True False");
        samigo.points("1");
        samigo.questionText("This quiz appears in the Grades widget.");
        page.locator("[id='itemForm:TF:0']").check();
        samigo.saveQuestion();
        samigo.openSettings();
        samigo.settingsRadio("toDefaultGradebook", "1");
        samigo.saveSettingsAndPublish();
        samigo.confirmPublish(title);

        Locator grades = page.locator("sakai-grades-widget");
        Locator viewGrade = grades.locator("#grades .next a");
        sakai.gotoPath(course + "/dashboard");
        assertThat(grades.getByText(title)).isVisible();
        viewGrade.click();
        assertThat(page.locator("#editTotalResults")).isVisible();

        sakai.login("student0011");
        sakai.gotoPath(course + "/dashboard");
        assertThat(grades.getByText(title)).isVisible();
        viewGrade.click();
        assertThat(samigo.takeLink(title)).isVisible();
    }
}
