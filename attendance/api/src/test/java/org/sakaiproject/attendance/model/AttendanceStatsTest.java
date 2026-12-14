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
 * Basic unit tests for AttendanceStats counters.
 */
package org.sakaiproject.attendance.model;

import org.junit.Test;

import static org.junit.Assert.*;

public class AttendanceStatsTest {

    @Test
    public void negativeValuesClampedToZero() {
        AttendanceStats stats = new AttendanceStats();
        stats.setPresent(-5);
        stats.setUnexcused(-1);
        stats.setExcused(-2);
        stats.setLate(-3);
        stats.setLeftEarly(-4);

        assertEquals(0, stats.getPresent());
        assertEquals(0, stats.getUnexcused());
        assertEquals(0, stats.getExcused());
        assertEquals(0, stats.getLate());
        assertEquals(0, stats.getLeftEarly());
    }

    @Test
    public void positiveValuesPersist() {
        AttendanceStats stats = new AttendanceStats();
        stats.setPresent(3);
        stats.setUnexcused(1);
        stats.setExcused(2);
        stats.setLate(4);
        stats.setLeftEarly(5);

        assertEquals(3, stats.getPresent());
        assertEquals(1, stats.getUnexcused());
        assertEquals(2, stats.getExcused());
        assertEquals(4, stats.getLate());
        assertEquals(5, stats.getLeftEarly());
    }
}

