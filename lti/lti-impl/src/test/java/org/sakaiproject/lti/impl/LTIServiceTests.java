/**
 * Copyright (c) 2026 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *       http://www.opensource.org/licenses/ECL-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sakaiproject.lti.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;


import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;


import org.sakaiproject.lti.api.LTIService;
import org.sakaiproject.lti.api.model.LtiTool;
import org.sakaiproject.site.api.SiteService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.AbstractTransactionalJUnit4SpringContextTests;

@ContextConfiguration(classes = { LtiTestConfiguration.class })
public class LTIServiceTests extends AbstractTransactionalJUnit4SpringContextTests {

    @Autowired
    private LTIService ltiService;

    @Autowired
    private SiteService siteService;

    @Before
    public void setUp() {
        reset(siteService);
    }

    @Test
    public void getToolsLaunchableInNavigation() {

        String title1 = "Tool One";
        Long tool1Id = insertTool(title1, LTIService.ADMIN_SITE);
        String title2 = "Tool Two";
        Long tool2Id = insertTool(title2, LTIService.ADMIN_SITE);

        List<Map<String, Object>> tools = ltiService.getToolsLaunchCourseNav("site1", true);
        assertEquals(2, tools.size());
    }

    @Test
    public void adminInsertToolKeepsRequestedSiteId() {

        when(siteService.allowUpdateSite(LTIService.ADMIN_SITE)).thenReturn(true);

        Map<String, Object> props = toolProps("Site Tool");
        props.put(LTIService.LTI_SITE_ID, "site1");
        Long toolId = (Long) ltiService.insertTool(props, LTIService.ADMIN_SITE);

        assertEquals("site1", ltiService.getTool(toolId, LTIService.ADMIN_SITE).get(LTIService.LTI_SITE_ID));
    }

    @Test
    public void adminInsertToolWithoutSiteIdIsSystemWide() {

        when(siteService.allowUpdateSite(LTIService.ADMIN_SITE)).thenReturn(true);

        Long toolId = (Long) ltiService.insertTool(toolProps("System Tool"), LTIService.ADMIN_SITE);

        assertNull(ltiService.getTool(toolId, LTIService.ADMIN_SITE).get(LTIService.LTI_SITE_ID));
    }

    @Test
    public void nonAdminInsertToolUsesCurrentSite() {

        when(siteService.allowUpdateSite(LTIService.ADMIN_SITE)).thenReturn(true);
        when(siteService.allowUpdateSite("site1")).thenReturn(true);

        Map<String, Object> props = toolProps("Maintainer Tool");
        props.put(LTIService.LTI_SITE_ID, "site2");
        Long toolId = (Long) ltiService.insertTool(props, "site1");

        assertEquals("site1", ltiService.getTool(toolId, LTIService.ADMIN_SITE).get(LTIService.LTI_SITE_ID));
    }

    private Map<String, Object> toolProps(String title) {

        Map<String, Object> props = new HashMap<>();
        props.put(LTIService.LTI_TITLE, title);
        props.put(LTIService.LTI_LAUNCH, "https://foo.com/launch");
        return props;
    }

    private Long insertTool(String title, String siteId) {

        Map<String, Object> props = new HashMap<>();
        props.put(LTIService.LTI_TITLE, title);
        props.put(LTIService.LTI_MT_LAUNCH, 1);
        props.put(LTIService.LTI_VISIBLE, 1);
        props.put(LTIService.LTI_PL_COURSENAV, 1);
        props.put(LTIService.LTI_LAUNCH, "https://foo.com/launch");

        Long toolId = (Long) ltiService.insertTool(props, siteId);
        assertNotNull(toolId);
        return toolId;
    }
}
