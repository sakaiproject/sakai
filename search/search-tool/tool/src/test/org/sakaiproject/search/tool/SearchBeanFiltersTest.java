/**********************************************************************************
 *
 * Copyright (c) 2026 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0
 * (the "License"); you may not use this file except in compliance with the
 * License. You may obtain a copy of the License at
 *
 *             http://opensource.org/licenses/ecl2
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 **********************************************************************************/

package org.sakaiproject.search.tool;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Properties;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.Before;
import org.junit.Test;
import org.sakaiproject.component.cover.ComponentManager;
import org.sakaiproject.portal.api.PortalService;
import org.sakaiproject.search.api.EntityContentProducer;
import org.sakaiproject.search.api.SearchIndexBuilder;
import org.sakaiproject.search.api.SearchService;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.tool.api.Placement;
import org.sakaiproject.tool.api.Tool;
import org.sakaiproject.tool.api.ToolManager;

public class SearchBeanFiltersTest {

	private static final String CURRENT_SITE = "current-site";
	private static final String OTHER_SITE = "other-site";

	private HttpServletRequest request;
	private SearchService searchService;
	private SearchIndexBuilder searchIndexBuilder;
	private SiteService siteService;
	private ToolManager toolManager;

	@Before
	public void setUp() throws Exception {
		ComponentManager.testingMode = true;

		request = mock(HttpServletRequest.class);
		when(request.getParameter("search")).thenReturn("essay");
		when(request.getRequestURL()).thenReturn(new StringBuffer("http://localhost/portal"));

		Placement placement = mock(Placement.class);
		when(placement.getContext()).thenReturn(CURRENT_SITE);
		when(placement.getPlacementConfig()).thenReturn(new Properties());
		when(placement.getConfig()).thenReturn(new Properties());
		toolManager = mock(ToolManager.class);
		when(toolManager.getCurrentPlacement()).thenReturn(placement);
		when(toolManager.getCurrentTool()).thenReturn(mock(Tool.class));

		EntityContentProducer resources = mock(EntityContentProducer.class);
		when(resources.getTool()).thenReturn("content");
		EntityContentProducer forums = mock(EntityContentProducer.class);
		when(forums.getTool()).thenReturn("forums");
		searchIndexBuilder = mock(SearchIndexBuilder.class);
		when(searchIndexBuilder.getContentProducers()).thenReturn(List.of(resources, forums));

		searchService = mock(SearchService.class);
		siteService = mock(SiteService.class);
	}

	private SearchBeanImpl newSearchBean() throws Exception {
		return new SearchBeanImpl(request, searchService, searchIndexBuilder, mock(PortalService.class), siteService, toolManager,
				mock(org.sakaiproject.user.api.UserDirectoryService.class), null, null);
	}

	@Test
	public void searchesAnotherAccessibleSiteAloneWithTheChosenTool() throws Exception {
		when(request.getParameter("scope")).thenReturn(OTHER_SITE);
		when(request.getParameter("tool")).thenReturn("forums");
		when(siteService.allowAccessSite(OTHER_SITE)).thenReturn(true);

		SearchBeanImpl bean = newSearchBean();
		bean.search();

		verify(searchService).search(eq("essay"), eq(List.of(OTHER_SITE)), eq(List.of("forums")),
				anyInt(), anyInt(), anyString(), anyString());
		assertFalse(bean.isScope("SITE"));
		assertFalse(bean.isScope("MINE"));
	}

	@Test
	public void ignoresSitesWithoutAccessAndUnknownTools() throws Exception {
		when(request.getParameter("scope")).thenReturn(OTHER_SITE);
		when(request.getParameter("tool")).thenReturn("not-indexed");
		when(siteService.allowAccessSite(OTHER_SITE)).thenReturn(false);

		SearchBeanImpl bean = newSearchBean();
		bean.search();

		verify(searchService).search(eq("essay"), eq(List.of(CURRENT_SITE)), isNull(),
				anyInt(), anyInt(), anyString(), anyString());
		assertTrue(bean.isScope("SITE"));
	}

	@Test
	public void deniedSiteInAWorkspaceSearchesTheWorkspaceOnly() throws Exception {
		when(request.getParameter("scope")).thenReturn(OTHER_SITE);
		when(siteService.allowAccessSite(OTHER_SITE)).thenReturn(false);
		when(siteService.isUserSite(CURRENT_SITE)).thenReturn(true);

		SearchBeanImpl bean = newSearchBean();
		bean.search();

		verify(searchService).search(eq("essay"), eq(List.of(CURRENT_SITE)), isNull(),
				anyInt(), anyInt(), anyString(), anyString());
		assertTrue(bean.isScope("SITE"));
	}

	@Test
	public void workspaceDefaultsToAllMySites() throws Exception {
		when(siteService.isUserSite(CURRENT_SITE)).thenReturn(true);

		assertTrue(newSearchBean().isScope("MINE"));
	}

	@Test
	public void currentSiteAsScopeIsThisSite() throws Exception {
		when(request.getParameter("scope")).thenReturn(CURRENT_SITE);
		when(siteService.allowAccessSite(CURRENT_SITE)).thenReturn(true);

		SearchBeanImpl bean = newSearchBean();
		bean.search();

		verify(searchService).search(eq("essay"), eq(List.of(CURRENT_SITE)), isNull(),
				anyInt(), anyInt(), anyString(), anyString());
		assertTrue(bean.isScope("SITE"));
	}
}
