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

/**
 * The Gradebook Calculations regression script, tab "Percent": the grades are entered as percentages, and the
 * points of the items only weigh them, which gives the same figures as the "Points" tab.
 */
class GradebookPercentCalculationsTest extends GradebookCalculationsTestBase {

    @Override
    Script script() {
        return new Script("gb_percent_import.csv", "Percentages",
            List.of("Final", "Midterm", "HW01", "HW02", "HW03", "HW04", "Quiz01", "Quiz02"),
            List.of("4.0", "4.0", "1.0", "1.0", "1.0", "1.0", "2.0", "2.0"),
            List.of(List.of("75", "100", "100", "92", "80", "72", "100", "90"),
                List.of("60", "75", "100", "80", "60", "40", "80", "70"),
                List.of("", "50", "80", "60", "20", "", "60", "")),
            List.of("67.50", "75.00", "93.33", "77.33", "53.33", "56.00", "80.00", "80.00"),
            "4", "gb-calc-percent");
    }
}
