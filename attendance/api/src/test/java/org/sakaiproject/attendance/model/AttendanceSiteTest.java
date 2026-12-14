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
/*
 * Basic unit tests for AttendanceSite convenience getters and defaults.
 */
package org.sakaiproject.attendance.model;

import org.junit.Test;

import static org.junit.Assert.*;

public class AttendanceSiteTest {

    @Test
    public void defaultsFromConstructor() {
        AttendanceSite site = new AttendanceSite("site-123");

        assertEquals("site-123", site.getSiteID());
        assertNotNull(site.getDefaultStatus());

        // New sites use manual grading until explicitly configured.
        assertFalse(site.getUseAutoGrading());

        // Constructor sets booleans to false
        assertFalse(site.getSendToGradebook());
        assertFalse(site.getIsGradeShown());
        assertFalse(site.getIsSyncing());
        assertFalse(site.getShowCommentsToStudents());
    }

    @Test
    public void nullBooleansReturnSafeDefaults() {
        AttendanceSite site = new AttendanceSite("x");
        site.setSendToGradebook(null);
        site.setIsSyncing(null);
        site.setShowCommentsToStudents(null);

        assertFalse(site.getSendToGradebook());
        assertFalse(site.getIsSyncing());
        assertFalse(site.getShowCommentsToStudents());
        site.setShowCommentsToStudents(true);
        assertTrue(site.getShowCommentsToStudents());
        site.setShowCommentsToStudents(false);
        assertFalse(site.getShowCommentsToStudents());
    }
    @Test
    public void autoGradingRequiresAnEnabledMethod() {
        AttendanceSite site = new AttendanceSite("site");
        site.setGradingMethod(null);
        assertFalse(site.getUseAutoGrading());
        for (int method : new int[] { 1, 2, 3 }) {
            site.setGradingMethod(method);
            assertTrue(site.getUseAutoGrading());
        }
    }
}

