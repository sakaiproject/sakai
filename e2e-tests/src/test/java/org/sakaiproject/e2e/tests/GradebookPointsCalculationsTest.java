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

import java.util.List;

/** The Gradebook Calculations regression script, tab "Points": the items are worth points. */
class GradebookPointsCalculationsTest extends GradebookCalculationsTestBase {

    @Override
    Script script() {
        return new Script("gb_points_import.csv", null,
            List.of("Final", "HW01", "HW02", "HW03", "HW04", "Midterm", "Quiz01", "Quiz02"),
            List.of("100.0", "25.0", "25.0", "25.0", "25.0", "100.0", "50.0", "50.0"),
            List.of(List.of("75", "25", "23", "20", "18", "100", "50", "45"),
                List.of("60", "25", "20", "15", "10", "75", "40", "35"),
                List.of("", "20", "15", "5", "", "50", "30", "")),
            List.of("67.50", "23.33", "19.33", "13.33", "14.00", "75.00", "40.00", "40.00"),
            "100", "gb-calc-points");
    }
}
