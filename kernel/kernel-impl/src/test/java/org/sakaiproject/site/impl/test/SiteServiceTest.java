/**
 * Copyright (c) 2003-2016 The Apereo Foundation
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
package org.sakaiproject.site.impl.test;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.HashMap;
import java.util.Stack;
import java.util.UUID;
import java.util.TreeSet;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import org.sakaiproject.authz.api.AuthzGroupService;
import org.sakaiproject.authz.api.Role;
import org.sakaiproject.authz.api.AuthzGroup.RealmLockMode;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.exception.IdInvalidException;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.IdUsedException;
import org.sakaiproject.exception.PermissionException;
import org.sakaiproject.site.api.Group;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SitePage;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.site.impl.BaseSitePage;
import org.sakaiproject.site.impl.BaseSiteService;
import org.sakaiproject.test.SakaiKernelTestBase;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.UserAlreadyDefinedException;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserEdit;
import org.sakaiproject.user.api.UserIdInvalidException;
import org.sakaiproject.user.api.UserPermissionException;
import org.sakaiproject.util.Xml;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

@Slf4j
public class SiteServiceTest extends SakaiKernelTestBase {
	@BeforeClass
	public static void beforeClass() {
		try {
			log.debug("starting oneTimeSetup");
			oneTimeSetup(null);
			log.debug("finished oneTimeSetup");
		} catch (Exception e) {
			log.warn(e.getMessage(), e);
		}
	}
	
	@Test
	public void testNullSiteId() {
		SiteService siteService = getService(SiteService.class);
		workAsAdmin();

		try {
			siteService.addSite("", "other");
			Assert.fail();
		} catch (IdInvalidException e) {
			log.info("when passed a null id the test correctly responded with an IdInvalidException");
		} catch (IdUsedException e) {
			log.error(e.getMessage(), e);
		} catch (PermissionException e) {
			log.error(e.getMessage(), e);
		} 


	}

	@Test
	public void testSiteIdWithSpaces() {

		SiteService siteService = getService(SiteService.class);
		workAsAdmin();

		try {
			siteService.addSite("abc def ghi", "other");
			Assert.fail();
		} catch (IdInvalidException e) {
			log.info("when passed a null id the test correctly responded with an IdInvalidException");
		} catch (IdUsedException e) {
			log.error(e.getMessage(), e);
		} catch (PermissionException e) {
			log.error(e.getMessage(), e);
		}
	}

	private void workAsAdmin() {
		workAsUser("admin", "admin");
	}

	private void workAsUser(String eid, String id) {
		SessionManager sessionManager = getService(SessionManager.class);
		Session session = sessionManager.getCurrentSession();
		session.setUserEid(eid);
		session.setUserId(id);
	}

	@Test
	public void testNonExistentSiteId() {
		/*
		 * See KNL-512 sending a realm ID that doesn't exit to 
		 * .BaseSiteService.setUserSecurity causes a db error
		 * 
		 */

		SiteService siteService = getService(SiteService.class);
		workAsAdmin();

		Set<String> siteSet =  new TreeSet<String>();
		siteSet.add("nosuchSite");
		try { 
			siteService.setUserSecurity("admin", siteSet, siteSet, siteSet);
		}
		catch (Exception e) {
			log.error(e.getMessage(), e);
			Assert.fail();
		}
	}

	/**
	 * Check that when a site is unpublished a user roleswapped user can still access the site when switching to a role which can't access the unpublished site.
	 */
	@Test
	public void testRoleSwapSiteVisit() throws IdUnusedException, PermissionException, IdInvalidException, IdUsedException, UserIdInvalidException, UserAlreadyDefinedException, UserPermissionException {
		
		SiteService siteService = (SiteService) getService(SiteService.class);
		
		SecurityService securityService = (SecurityService) getService(SecurityService.class);
		workAsAdmin();
		
		// Create another user.
		UserDirectoryService userService = (UserDirectoryService) getService(UserDirectoryService.class);
		UserEdit accessUser = userService.addUser("access", "access");
		userService.commitEdit(accessUser);
		UserEdit maintainUser = userService.addUser("maintain", "maintain");
		userService.commitEdit(maintainUser);
		
		Site  site = siteService.addSite("roleSwapSiteVisit", "test");
		site.addMember("access", "access", true, false);
		site.addMember("maintain", "maintain", true, false);
		site.setPublished(false); // This is the default, but we this is what we are wanting to test.
		Role maintain = site.getRole("maintain");
		maintain.allowFunction(SiteService.SITE_ROLE_SWAP);
		siteService.save(site);
		
		workAsUser("maintain", "maintain");
		// Check maintainer has same access through allowAccess as getSiteVisit.
		Assert.assertTrue(siteService.allowAccessSite("roleSwapSiteVisit"));
		try {
			siteService.getSiteVisit("roleSwapSiteVisit");
		} catch (PermissionException pe) {
			Assert.fail("Should have been able to get the site fine.");
		}
		
		Assert.assertTrue(securityService.setUserEffectiveRole(site.getReference(), "access"));
		// Check accessor as well
		Assert.assertTrue(siteService.allowAccessSite("roleSwapSiteVisit"));
		try {
			siteService.getSiteVisit("roleSwapSiteVisit");
		} catch (PermissionException pe) {
			Assert.fail("Should have been able to get the site fine.");
		}
		
	}
	
	@Test
	public void userSiteSummariesIsolateEditsAndRestoreDetails() throws Exception {
		workAsAdmin();
		SiteService sites = getService(SiteService.class);
		UserDirectoryService users = getService(UserDirectoryService.class);
		String member = UUID.randomUUID().toString();
		users.commitEdit(users.addUser(member, member));
		Site site = sites.addSite(UUID.randomUUID().toString(), "test");
		site.setTitle("Published");
		site.setDescription("Course description");
		site.setPublished(true);
		site.addMember(member, "access", true, false);
		site.getPropertiesEdit().addProperty("color", "blue");
		site.addPage().setTitle("Resources");
		site.addGroup().setTitle("Section A");
		sites.save(site);
		Site hidden = sites.addSite(UUID.randomUUID().toString(), "test");
		hidden.setPublished(false);
		hidden.addMember(member, "access", true, false);
		sites.save(hidden);

		workAsUser(member, member);
		try {
			assertEquals(1, sites.getUserSites(false).size());
			Assert.assertTrue(sites.getUserSites(false, false, List.of(site.getId())).isEmpty());
			assertEquals(2, sites.getUserSites(false, true).size());
			Site copy = sites.getUserSites().get(0);
			assertEquals("Course description", copy.getDescription());
			copy.setTitle("Unsaved");
			copy.getPropertiesEdit().addProperty("color", "red");
			List<Site> warm = sites.getUserSites();
			assertEquals(1, warm.size());
			Site restored = warm.get(0);
			assertEquals(site.getReference(), restored.getReference());
			assertEquals("Published", restored.getTitle());
			assertEquals("blue", restored.getProperties().getProperty("color"));
			assertEquals("Resources", restored.getPages().get(0).getTitle());
			assertEquals("Section A", restored.getGroups().iterator().next().getTitle());
		} finally {
			workAsAdmin();
		}
	}

	@Test
	public void groupQueriesIsolateResultsAndUseExactRealmSets() throws Exception {
		workAsAdmin();
		AuthzGroupService groups = getService(AuthzGroupService.class);
		SiteService sites = getService(SiteService.class);
		UserDirectoryService users = getService(UserDirectoryService.class);
		String member = UUID.randomUUID().toString();
		users.commitEdit(users.addUser(member, member));
		String prefix = UUID.randomUUID().toString();
		Site first = sites.addSite(prefix + "Aa", "test");
		Site second = sites.addSite(prefix + "BB", "test");
		first.addMember(member, "access", true, false);
		sites.save(first);
		sites.save(second);
		// The two references have equal String hash codes but different memberships.
		ArrayList<String> one = new ArrayList<>(List.of(first.getReference()));
		ArrayList<String> two = new ArrayList<>(List.of(second.getReference()));
		assertEquals(one, groups.getAuthzUserGroupIds(one, member));
		Assert.assertTrue(groups.getAuthzUserGroupIds(two, member).isEmpty());
		ArrayList<String> both = new ArrayList<>(List.of(first.getReference(), second.getReference()));
		assertEquals(one, groups.getAuthzUserGroupIds(both, member));
		groups.getAuthzUserGroupIds(both, member).clear();
		assertEquals(one, groups.getAuthzUserGroupIds(new ArrayList<>(both.reversed()), member));
	}

    @Test
    public void testDuplicateSiteRemapsGroupGradebookPlacements() throws Exception {
        SiteService service = getService(SiteService.class);
        workAsAdmin();
        Site source = service.addSite(UUID.randomUUID().toString(), "test");
        Group group = source.addGroup();
        group.setTitle("Section A");
        String sourceGroupId = group.getId();
        ToolConfiguration groupGradebook = source.addPage().addTool("sakai.gradebookng");
        groupGradebook.getPlacementConfig().setProperty("gb-group", sourceGroupId);
        source.addPage().addTool("sakai.gradebookng");
        source.addPage().addTool("sakai.gradebookng").getPlacementConfig().setProperty("gb-group", "missing-group");
        service.save(source);

        source = service.getSite(source.getId());
        assertEquals(sourceGroupId, source.getTool(groupGradebook.getId()).getPlacementConfig().getProperty("gb-group"));
        Site duplicate = service.addSite(UUID.randomUUID().toString(), source);
        duplicate = service.getSite(duplicate.getId());

        Group copiedGroup = duplicate.getGroups().iterator().next();
        Assert.assertNotEquals(sourceGroupId, copiedGroup.getId());
        List<ToolConfiguration> copiedGradebooks = duplicate.getPages().stream()
            .flatMap(page -> page.getTools().stream())
            .filter(tool -> "sakai.gradebookng".equals(tool.getToolId()))
            .toList();
        assertEquals(Set.of(copiedGroup.getId(), ""), copiedGradebooks.stream()
            .map(tool -> tool.getPlacementConfig().getProperty("gb-group", ""))
            .collect(Collectors.toSet()));
        assertEquals(2, copiedGradebooks.size());
        assertEquals(sourceGroupId, service.getSite(source.getId()).getTool(groupGradebook.getId())
            .getPlacementConfig().getProperty("gb-group"));
    }

    @Test
    public void testXmlMergePreservesGradebookPlacementOnSharedPage() throws Exception {
        SiteService service = getService(SiteService.class);
        workAsAdmin();
        Site source = service.addSite(UUID.randomUUID().toString(), "test");
        Group group = source.addGroup();
        group.setTitle("Section A");
        SitePage page = source.addPage();
        page.setTitle("Course tools");
        page.setTitleCustom(true);
        page.addTool("sakai.iframe");
        page.addTool("sakai.gradebookng").getPlacementConfig().setProperty("gb-group", group.getId());
        service.save(source);

        Document archive = Xml.createSecureDocumentBuilderFactory().newDocumentBuilder().newDocument();
        Element siteXml = source.toXml(archive, new Stack<>());
        // This merge path accepts legacy timestamps. The placement test does not need them.
        siteXml.removeAttribute("created-time");
        siteXml.removeAttribute("modified-time");
        String targetId = UUID.randomUUID().toString();
        assertEquals("", service.merge(targetId, siteXml, "admin"));

        List<SitePage> pages = service.getSite(targetId).getPages();
        assertEquals(1, pages.size());
        assertEquals(2, pages.getFirst().getTools().size());
        ToolConfiguration gradebook = pages.getFirst().getTools().stream()
            .filter(tool -> "sakai.gradebookng".equals(tool.getToolId()))
            .findFirst().orElseThrow();
        assertEquals(group.getId(), gradebook.getPlacementConfig().getProperty("gb-group"));
    }

    @Test
    public void testCopyGroupPreservesSettingsWithoutSourceReferencesOrMemberships() throws Exception {
        SiteService service = getService(SiteService.class);
        workAsAdmin();
        Site source = service.addSite(UUID.randomUUID().toString(), "test");
        Site destination = service.addSite(UUID.randomUUID().toString(), "test");
        Map<String, Map<String, String>> settings = Map.of(
            "Section", Map.of("sections_category", "lecture", "sections_max_enrollments", "25",
                "sections_location", "Room 52946", "sections_monday", "true", "sections_start_time", "9:00 AM"),
            "Joinable", Map.of(Group.GROUP_PROP_JOINABLE_SET, "Study groups",
                Group.GROUP_PROP_JOINABLE_SET_MAX, "7", Group.GROUP_PROP_JOINABLE_SET_PREVIEW, "true",
                Group.GROUP_PROP_JOINABLE_UNJOINABLE, "true"),
            "Ordinary", Map.of(Group.GROUP_PROP_VIEW_MEMBERS, "true"));
        for (Map.Entry<String, Map<String, String>> entry : settings.entrySet()) {
            Group group = source.addGroup();
            group.setTitle(entry.getKey());
            group.setDescription(entry.getKey() + " description");
            entry.getValue().forEach(group.getProperties()::addProperty);
            group.getProperties().addProperty("lessonbuilder_ref", "/lessonbuilder/source/item/123");
            group.getProperties().addProperty("sections_eid", "source-section");
            group.getProperties().addProperty(Group.GROUP_PROP_FILTERED_BY, "source-group");
            group.getProperties().addProperty("group_prop_role_providerid", "source-role-provider");
            group.addMember("admin", "maintain", true, false);
            group.setProviderGroupId("source-provider");
            group.setLockForReference("source-assignment", RealmLockMode.ALL);
        }
        service.save(source);
        source = service.getSite(source.getId());
        Map<String, String> copiedIds = new HashMap<>();
        for (Group original : source.getGroups()) {
            Group copy = service.copyGroup(original, destination);
            Assert.assertNotEquals(original.getId(), copy.getId());
            copiedIds.put(copy.getTitle(), copy.getId());
            assertEquals("/lessonbuilder/source/item/123", original.getProperties().getProperty("lessonbuilder_ref"));
        }
        service.save(destination);
        destination = service.getSite(destination.getId());
        assertEquals(3, destination.getGroups().size());
        for (Map.Entry<String, Map<String, String>> entry : settings.entrySet()) {
            Group copy = destination.getGroup(copiedIds.get(entry.getKey()));
            assertEquals(entry.getKey(), copy.getTitle());
            assertEquals(entry.getKey() + " description", copy.getDescription());
            entry.getValue().forEach((key, value) -> assertEquals(value, copy.getProperties().getProperty(key)));
            Assert.assertNull(copy.getProperties().getProperty("lessonbuilder_ref"));
            Assert.assertNull(copy.getProperties().getProperty("sections_eid"));
            Assert.assertNull(copy.getProperties().getProperty(Group.GROUP_PROP_FILTERED_BY));
            Assert.assertNull(copy.getProperties().getProperty("group_prop_role_providerid"));
            assertEquals("true", copy.getProperties().getProperty(Group.GROUP_PROP_WSETUP_CREATED));
            Assert.assertTrue(copy.getMembers().isEmpty());
            Assert.assertTrue(copy.getProviderGroupId() == null || copy.getProviderGroupId().isEmpty());
            assertEquals(RealmLockMode.NONE, copy.getRealmLock());
        }
    }

	@Test
	public void testGroupSave() throws IdInvalidException, IdUsedException, PermissionException, IdUnusedException {
		SiteService siteService = (SiteService) getService(SiteService.class);
		workAsAdmin();
		
		Site site = siteService.addSite("groupTestSite", "test");
		siteService.save(site);
		
		//this should work
		Group group1 = site.addGroup();
		group1.setTitle("group1");
		siteService.save(site);
		
		site.addGroup();
		Assert.assertThrows(IllegalArgumentException.class, () -> siteService.save(site));
	}
	
	@Test
	public void testPagePosition() throws Exception{
		BaseSiteService siteService = (BaseSiteService) getService(SiteService.class);
		workAsUser("admin", "admin");

		Site site = siteService.addSite("test", "test");
		//Add 5 pages
		SitePage page1 = site.addPage();
		SitePage page2 = site.addPage();
		SitePage page3 = site.addPage();

		// Just set some positions that should work fine title property set.
		page1.setPosition(0);
		page2.setPosition(1);
		page3.setPosition(10);
		//Assert it goes at the end and other pages are still in position
		assertEquals(0, page1.getPosition());
		assertEquals(1, page2.getPosition());
		assertEquals(2, page3.getPosition());
		//Now put page 1 at the end
		page1.setPosition(10);

		//Assert page one is at the end now
		assertEquals(2, page1.getPosition());
		assertEquals(0, page2.getPosition());
		assertEquals(1, page3.getPosition());

	}

	/**
	 * Placement-only save (the JSR-168 / Pluto path) must be visible on the next findTool()
	 * and getSite(), not hidden by a stale site-cache entry.
	 */
	@Test
	public void testToolConfigSaveVisibleOnNextFindTool() throws Exception {
		SiteService siteService = getService(SiteService.class);
		workAsAdmin();

		Site site = siteService.addSite("toolConfigSaveSite", "test");
		SitePage page = site.addPage();
		ToolConfiguration tool = page.addTool("sakai.iframe");
		tool.getPlacementConfig().setProperty("source", "https://example.com/original");
		siteService.save(site);

		String toolId = tool.getId();

		// Prime the site cache with the original placement config
		siteService.getSite("toolConfigSaveSite");

		ToolConfiguration found = siteService.findTool(toolId);
		Assert.assertNotNull(found);
		found.getPlacementConfig().setProperty("source", "https://example.com/updated");
		found.save();

		ToolConfiguration reloaded = siteService.findTool(toolId);
		Assert.assertEquals("https://example.com/updated", reloaded.getPlacementConfig().getProperty("source"));

		Site reloadedSite = siteService.getSite("toolConfigSaveSite");
		ToolConfiguration fromSite = reloadedSite.getTool(toolId);
		Assert.assertEquals("https://example.com/updated", fromSite.getPlacementConfig().getProperty("source"));
	}
}
