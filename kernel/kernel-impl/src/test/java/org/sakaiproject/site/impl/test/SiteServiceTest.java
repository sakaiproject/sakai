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

import org.sakaiproject.authz.api.Role;
import org.sakaiproject.authz.api.AuthzGroup;
import org.sakaiproject.authz.api.AuthzGroupService;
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
	public void userSiteCacheDoesNotRetainCallerEdits() throws Exception {
		workAsAdmin();
		SiteService sites = getService(SiteService.class);
		UserDirectoryService users = getService(UserDirectoryService.class);
		String member = "cache-site-member";
		users.commitEdit(users.addUser(member, member));
		Site site = sites.addSite("cached-membership", "test");
		site.setTitle("Original");
		site.setPublished(true);
		site.addMember(member, "access", true, false);
		sites.save(site);

		List<Site> first = sites.getUserSites(false, member);
		first.get(0).setTitle("Unsaved");
		Assert.assertEquals("Original", sites.getUserSites(false, member).get(0).getTitle());
		first.clear();
		Assert.assertEquals("Original", sites.getUserSites(false, member).get(0).getTitle());
	}

	@Test
	public void hardDeleteEvictsCachedSitesForMembers() throws Exception {
		workAsAdmin();
		SiteService sites = getService(SiteService.class);
		UserDirectoryService users = getService(UserDirectoryService.class);
		String member = "deleted-site-member";
		users.commitEdit(users.addUser(member, member));
		Site site = sites.addSite("deleted-site", "test");
		site.setTitle("Deleted site");
		site.setPublished(true);
		site.addMember(member, "access", true, false);
		sites.save(site);
		Assert.assertEquals(1, sites.getUserSites(false, member).size());

		sites.removeSite(sites.getSite(site.getId()), true);

		Assert.assertTrue(sites.getUserSites(false, member).isEmpty());
	}

	@Test
	public void removingMemberEvictsTheirCachedSites() throws Exception {
		workAsAdmin();
		SiteService sites = getService(SiteService.class);
		UserDirectoryService users = getService(UserDirectoryService.class);
		String member = "removed-cache-member";
		users.commitEdit(users.addUser(member, member));
		Site site = sites.addSite("removed-membership", "test");
		site.setTitle("Membership");
		site.setPublished(true);
		site.addMember(member, "maintain", true, false);
		sites.save(site);
		Assert.assertEquals(1, sites.getUserSites(false, member).size());
		SecurityService security = getService(SecurityService.class);
		Assert.assertTrue(security.unlock(member, SiteService.SECURE_UPDATE_SITE, site.getReference()));

		site.removeMember(member);
		sites.saveSiteMembership(site);
		Assert.assertTrue(sites.getUserSites(false, member).isEmpty());
		Assert.assertFalse(security.unlock(member, SiteService.SECURE_UPDATE_SITE, site.getReference()));
	}

	@Test
	public void groupQueryResultsAreIsolatedByMembershipAndCaller() throws Exception {
		workAsAdmin();
		SiteService sites = getService(SiteService.class);
		AuthzGroupService realms = getService(AuthzGroupService.class);
		String user = "cache-query-member";
		UserDirectoryService users = getService(UserDirectoryService.class);
		users.commitEdit(users.addUser(user, user));
		Site site = sites.addSite("query-Aa", "test");
		site.setTitle("Group query");
		site.addMember(user, "access", true, false);
		sites.save(site);
		ArrayList<String> query = new ArrayList<>(List.of(site.getReference()));
		List<?> result = realms.getAuthzUserGroupIds(query, user);
		Assert.assertEquals(query, result);
		result.clear();
		Assert.assertEquals(query, realms.getAuthzUserGroupIds(query, user));
		// Aa and BB have equal String hash codes but refer to different realms.
		Assert.assertTrue(realms.getAuthzUserGroupIds(new ArrayList<>(List.of("/site/query-BB")), user).isEmpty());
		site.removeMember(user);
		sites.saveSiteMembership(site);
		Assert.assertTrue(realms.getAuthzUserGroupIds(query, user).isEmpty());
	}

	@Test
	public void unsavedLockChangesStayOnTheEditedRealm() throws Exception {
		workAsAdmin();
		AuthzGroupService realms = getService(AuthzGroupService.class);
		String id = "/site/lock-isolation";
		realms.addAuthzGroup(id);
		AuthzGroup first = realms.getAuthzGroup(id);
		first.setLockForReference("assignment", RealmLockMode.ALL);
		Assert.assertEquals(RealmLockMode.NONE, realms.getAuthzGroup(id).getLockForReference("assignment"));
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
