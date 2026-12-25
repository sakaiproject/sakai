/**
 * Copyright (c) 2010-2017 The Apereo Foundation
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
* Licensed to The Apereo Foundation under one or more contributor license
* agreements. See the NOTICE file distributed with this work for
* additional information regarding copyright ownership.
*
* The Apereo Foundation licenses this file to you under the Educational
* Community License, Version 2.0 (the "License"); you may not use this file
* except in compliance with the License. You may obtain a copy of the
* License at:
*
* http://opensource.org/licenses/ecl2.txt
*
* Unless required by applicable law or agreed to in writing, software
* distributed under the License is distributed on an "AS IS" BASIS,
* WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
* See the License for the specific language governing permissions and
* limitations under the License.
*/

package org.sakaiproject.roster.api;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class RosterMemberTest {

    @Test
    public void emailAndVisitDataStayWithEachResponse() {
        RosterMember cached = new RosterMember("user");
        cached.setEmail("member@example.org");
        cached.addGroup("group", "Original");

        RosterMember restricted = new RosterMember(cached, false);
        restricted.setTotalSiteVisits(12);
        restricted.addGroup("group", "Changed");
        RosterMember instructor = new RosterMember(cached, true);

        assertNull(restricted.getEmail());
        assertEquals("member@example.org", instructor.getEmail());
        assertEquals("Original", instructor.getGroups().get("group"));
        assertEquals(0, instructor.getTotalSiteVisits());
    }
}
