/**
 * Copyright (c) 2003-2017 The Apereo Foundation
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
package org.sakaiproject.component.impl;

import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.junit.Assert.*;

public class ToolConfigurationServiceTest {

    private ToolConfigurationService service;

    @Before
    public void setUp() {
        service = new ToolConfigurationService();
    }

    @Test
    public void testEmptyInit() {
        service.init();
    }

    @Test
    public void emptyToolOrderFile() {
        service.setToolOrderFile(getClass().getResource("emptyToolOrder.xml").getFile());
        service.init();
    }

    @Test
    public void simpleToolOrder() {
        service.setToolOrderFile(getClass().getResource("simpleToolOrder.xml").getFile());
        service.init();

        List<String> projectOrder = service.getToolOrder("project");
        assertThat(projectOrder, contains("tool1", "tool2", "tool3"));
        assertTrue(service.getToolOrder("course").isEmpty());

        assertThat(service.getToolsRequired("project"), contains("tool1"));
        assertThat(service.getDefaultTools("project"), contains("tool1"));

        assertTrue(service.getToolsRequired("course").isEmpty());
        assertTrue(service.getDefaultTools("course").isEmpty());
    }

}
