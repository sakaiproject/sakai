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

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import java.util.function.Supplier;
import org.sakaiproject.e2e.support.SakaiEnvironment;
import org.sakaiproject.e2e.support.SakaiHelper;
import org.sakaiproject.e2e.support.SakaiHelper.TestUser;

/** A disposable student with an independent browser session for the duration of a test. */
class SamigoStudent implements AutoCloseable {
    final TestUser user;
    private final BrowserContext session;
    final Page page;
    final SamigoUi ui;
    final SakaiHelper sakai;

    private final String assessmentListUrl;

    SamigoStudent(TestUser user, Supplier<BrowserContext> newContext, String assessmentListUrl) {
        this(user, newContext, assessmentListUrl, false);
    }

    SamigoStudent(TestUser user, Supplier<BrowserContext> newContext, String assessmentListUrl, boolean startOnList) {
        this.user = user;
        this.assessmentListUrl = assessmentListUrl;
        BrowserContext opened = null;
        try {
            opened = newContext.get();
            session = opened;
            page = session.newPage();
            sakai = new SakaiHelper(page, SakaiEnvironment.baseUrl(), session.request());
            ui = new SamigoUi(page, sakai);
            if (startOnList) {
                sakai.login(user.username(), assessmentListUrl);
            } else {
                sakai.login(user.username());
            }
        } catch (RuntimeException | Error failure) {
            // The caller cannot close a partially constructed student.
            try (user; BrowserContext failedSession = opened) {
                throw failure;
            }
        }
    }

    void list() {
        ui.openTool(assessmentListUrl);
    }

    /** The recorded score of the student's submissions, the third column of their list. */
    Locator recordedScore(String title) {
        return page.locator("[id='selectIndexForm:reviewTable'] tr").filter(new Locator.FilterOptions().setHasText(title))
            .first().locator("td").nth(2);
    }

    @Override
    public void close() {
        try (user) {
            session.close();
        }
    }
}
