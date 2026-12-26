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
package org.sakaiproject.authz.impl;

import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.sakaiproject.authz.api.AuthzGroup;
import org.sakaiproject.authz.api.AuthzGroupService;
import org.sakaiproject.authz.api.GroupProvider;
import org.sakaiproject.authz.api.Role;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.test.SakaiKernelTestBase;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.UserDirectoryService;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.when;

public class SecurityServiceTest extends SakaiKernelTestBase {
    private SecurityService security;
    private AuthzGroupService realms;

    @BeforeClass
    public static void startKernel() throws Exception {
        oneTimeSetup();
    }

    @Before
    public void setUp() {
        Session session = getService(SessionManager.class).getCurrentSession();
        session.setUserId("admin");
        session.setUserEid("admin");
        security = getService(SecurityService.class);
        realms = getService(AuthzGroupService.class);
    }

    @Test
    public void roleChangesInvalidateAllowedAndDeniedDecisionsAcrossResources() throws Exception {
        SiteService sites = getService(SiteService.class);
        Site site = sites.addSite("permissions", "test");
        site.setTitle("Permissions");
        sites.save(site);
        String id = site.getReference();
        String user = "permission-member";
        UserDirectoryService users = getService(UserDirectoryService.class);
        users.commitEdit(users.addUser(user, user));
        AuthzGroup realm = realms.getAuthzGroup(id);
        realm.addRole("editor").allowFunction(SiteService.SECURE_UPDATE_SITE);
        realm.addRole("viewer");
        realm.addMember(user, "editor", true, false);
        realms.save(realm);

        String content = "/content/group/permissions/file";
        assertTrue(security.unlock(user, SiteService.SECURE_UPDATE_SITE, id, List.of(id)));
        assertFalse(security.unlock(user, SiteService.SITE_VISIT, content, List.of(id)));
        assertFalse(canUpdateAsViewer(user, id));

        realm = realms.getAuthzGroup(id);
        Role editor = realm.getRole("editor");
        editor.disallowFunction(SiteService.SECURE_UPDATE_SITE);
        editor.allowFunction(SiteService.SITE_VISIT);
        realm.getRole("viewer").allowFunction(SiteService.SECURE_UPDATE_SITE);
        realms.save(realm);

        assertFalse(security.unlock(user, SiteService.SECURE_UPDATE_SITE, id, List.of(id)));
        assertTrue(security.unlock(user, SiteService.SITE_VISIT, content, List.of(id)));
        assertTrue(canUpdateAsViewer(user, id));
    }

    private boolean canUpdateAsViewer(String user, String id) {
        Session session = getService(SessionManager.class).getCurrentSession();
        session.setUserId(user);
        session.setUserEid(user);
        session.setAttribute("delegatedaccess.accessmapflag", true);
        session.setAttribute("delegatedaccess.accessmap", Map.of(id, new String[] { id, "editor" }));
        try {
            security.setUserEffectiveRole(id, "viewer");
            return security.unlock(user, SiteService.SECURE_UPDATE_SITE, id, List.of(id));
        } finally {
            security.setUserEffectiveRole(id, null);
            session.removeAttribute("delegatedaccess.accessmap");
            session.removeAttribute("delegatedaccess.accessmapflag");
            session.setUserId("admin");
            session.setUserEid("admin");
        }
    }

    @Test
    public void failedProviderReplacementInvalidatesRevokedPermission() throws Exception {
        String user = "provider-member";
        UserDirectoryService users = getService(UserDirectoryService.class);
        users.commitEdit(users.addUser(user, user));
        SiteService sites = getService(SiteService.class);
        Site site = sites.addSite("provider-permissions", "test");
        site.setTitle("Provider permissions");
        sites.save(site);
        String id = site.getReference();
        AuthzGroup realm = realms.getAuthzGroup(id);
        GroupProvider provider = getService(GroupProvider.class);
        when(provider.unpackId("provider-course")).thenReturn(new String[] { "provider-course" });
        realm.setProviderGroupId("provider-course");
        realm.addRole("editor").allowFunction(SiteService.SECURE_UPDATE_SITE);
        realm.addMember(user, "editor", true, true);
        realms.save(realm);
        assertTrue(security.unlock(user, SiteService.SECURE_UPDATE_SITE, id, List.of(id)));

        // The old grant is deleted before the unknown role fails the replacement insert.
        when(provider.getGroupRolesForUser(user)).thenReturn(Map.of("provider-course", "missing-role"));
        RuntimeException failure = assertThrows(RuntimeException.class, () -> realms.refreshUser(user));
        assertTrue(failure.getCause() instanceof SQLIntegrityConstraintViolationException);
        assertFalse(security.unlock(user, SiteService.SECURE_UPDATE_SITE, id, List.of(id)));
    }

    @Test
    public void adminMembershipChangesInvalidateSuperuserDecisions() throws Exception {
        String user = "authorization-admin";
        UserDirectoryService users = getService(UserDirectoryService.class);
        users.commitEdit(users.addUser(user, user));
        assertFalse(security.isSuperUser(user));
        AuthzGroup admin = realms.getAuthzGroup("/site/!admin");
        admin.addMember(user, admin.getMaintainRole(), true, false);
        realms.save(admin);
        assertTrue(security.isSuperUser(user));

        admin = realms.getAuthzGroup("/site/!admin");
        admin.removeMember(user);
        realms.save(admin);
        assertFalse(security.isSuperUser(user));
    }
}
