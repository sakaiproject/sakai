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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.RequestOptions;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

class LessonsTest extends SakaiUiTestBase {

    /** Anonymous visitors cannot use a Lessons page to probe link MIME types. */
    @Test
    void anonymousVisitorsCannotProbeLinkTypes() {
        APIResponse response = page.request().get("/lessonbuilder-tool/ajax",
            RequestOptions.create().setQueryParam("op", "getmimetype")
                .setQueryParam("url", "http://127.0.0.1:1/image.png"));
        try {
            assertEquals(401, response.status());
        } finally {
            response.dispose();
        }
    }

    /** Students cannot probe MIME types on Lessons pages they cannot edit. */
    @Test
    void studentsCannotProbeLinkTypesOnCourseLessonPages() {
        sakai.login("instructor1");
        String siteUrl = sakai.createCourse("instructor1", List.of("sakai\\.lessonbuildertool"));

        sakai.login("student0011");
        page.navigate(siteUrl);
        sakai.toolClick("Lessons");
        String pageId = page.locator("#lessonsCurrentPageId").inputValue();
        String csrfToken = page.locator("#add-multimedia-dialog input[name='csrf9']").inputValue();

        APIResponse response = page.request().get("/lessonbuilder-tool/ajax",
            RequestOptions.create().setQueryParam("op", "getmimetype")
                .setQueryParam("pageId", pageId).setHeader("X-CSRF-Token", csrfToken)
                .setQueryParam("url", "http://127.0.0.1:1/image.png"));
        try {
            assertEquals(403, response.status());
        } finally {
            response.dispose();
        }
    }

    @Test
    void editorGetsImageFallbackWithoutServerRequest() throws IOException {
        sakai.login("instructor1");
        page.navigate(sakai.createCourse("instructor1", List.of("sakai\\.lessonbuildertool")));
        sakai.toolClick("Lessons");

        String pageId = page.locator("#lessonsCurrentPageId").inputValue();
        Locator addDialog = page.locator("#add-multimedia-dialog");
        String csrfToken = addDialog.locator("input[name='csrf9']").inputValue();

        AtomicInteger requests = new AtomicInteger();
        HttpServer imageServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] png = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgKF/1HwADvQIhA4EOVwAAAABJRU5ErkJggg==");
        imageServer.createContext("/image.png", exchange -> {
            requests.incrementAndGet();
            exchange.getResponseHeaders().set("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, png.length);
            try (OutputStream response = exchange.getResponseBody()) {
                response.write(png);
            }
        });
        imageServer.start();
        try {
            String imageUrl = "http://127.0.0.1:" + imageServer.getAddress().getPort()
                + "/image.png?regression=SAK-52825";
            APIResponse mime = page.request().get("/lessonbuilder-tool/ajax",
                RequestOptions.create().setQueryParam("op", "getmimetype").setQueryParam("url", imageUrl)
                    .setQueryParam("pageId", pageId).setHeader("X-CSRF-Token", csrfToken));
            try {
                assertEquals(200, mime.status());
                assertTrue(mime.text().trim().startsWith("image/"));
                assertEquals(0, requests.get(), "Sakai must not fetch the loopback image");
            } finally {
                mime.dispose();
            }
        } finally {
            imageServer.stop(0);
        }
    }
}
