/**
 * Copyright (c) 2003-2021 The Apereo Foundation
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
package org.sakaiproject.entitybroker.providers;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.entitybroker.EntityBrokerManager;
import org.sakaiproject.entitybroker.EntityReference;
import org.sakaiproject.entitybroker.config.EntityRestTestConfiguration;
import org.sakaiproject.entitybroker.entityprovider.extension.RequestStorage.RequestOrigin;
import org.sakaiproject.entitybroker.entityprovider.extension.RequestStorage.ReservedKeys;
import org.sakaiproject.entitybroker.entityprovider.extension.RequestStorageWrite;
import org.sakaiproject.entitybroker.entityprovider.search.Search;
import org.sakaiproject.entitybroker.exception.EntityException;
import org.sakaiproject.entitybroker.exception.EntityNotFoundException;
import org.sakaiproject.entitybroker.providers.EntityRequestHandler;
import org.sakaiproject.entitybroker.providers.model.EntityUser;
import org.sakaiproject.entitybroker.util.http.EntityHttpServletRequest;
import org.sakaiproject.entitybroker.util.http.EntityHttpServletResponse;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserEdit;
import org.sakaiproject.user.api.UserNotDefinedException;
import org.sakaiproject.user.api.UserPermissionException;
import org.sakaiproject.util.BaseResourceProperties;
import org.sakaiproject.util.BaseResourcePropertiesEdit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ContextConfiguration(classes = EntityRestTestConfiguration.class)
@RunWith(SpringJUnit4ClassRunner.class)
public class UserEntityProviderRestrictedViewTest {

    private static final String ADMIN_EMAIL = "admin@example.invalid";
    private static final EntityReference ADMIN_REF = new EntityReference("/user/admin");
    private static final EntityReference DIRECTORY_REF = new EntityReference("/user");

    @Autowired private UserEntityProvider provider;
    @Autowired private EntityBrokerManager entityBrokerManager;
    @Autowired private EntityRequestHandler entityRequestHandler;
    @Autowired private UserDirectoryService userDirectoryService;
    @Autowired private SessionManager sessionManager;
    @Autowired private ServerConfigurationService serverConfigurationService;
    @Autowired private SecurityService securityService;
    @Autowired private SiteService siteService;

    private RequestStorageWrite requestStorage;

    @Before
    public void setUp() throws Exception {
        requestStorage = entityBrokerManager.getRequestStorage();

        User admin = mock(User.class);
        when(admin.getId()).thenReturn("admin");
        when(admin.getReference()).thenReturn(ADMIN_REF.toString());
        when(admin.getEmail()).thenReturn(ADMIN_EMAIL);
        when(admin.getProperties()).thenReturn(new BaseResourceProperties());

        when(userDirectoryService.getUserByAid(anyString())).thenThrow(UserNotDefinedException.class);
        when(userDirectoryService.getUser("admin")).thenReturn(admin);
        when(userDirectoryService.getUserEid("admin")).thenReturn("admin");
        when(userDirectoryService.getUsers(1, 50)).thenReturn(List.of(admin));
        when(userDirectoryService.getUsers(51, 100)).thenReturn(List.of(admin));
        when(userDirectoryService.findUsersByEmail(ADMIN_EMAIL)).thenReturn(List.of(admin));
        when(userDirectoryService.searchUsers("admin", 1, 50)).thenReturn(List.of(admin));
        when(serverConfigurationService.getInt("entity.users.maxlimit", 50)).thenReturn(50);
        when(sessionManager.getCurrentSessionUserId()).thenReturn("student");
    }

    @After
    public void cleanUp() {
        requestStorage.reset();
        reset(userDirectoryService, sessionManager, serverConfigurationService, securityService, siteService);
    }

    @Test
    public void onlySuperusersCanChooseInternalIds() throws Exception {
        when(serverConfigurationService.getString("user.registrationTypes", "registered")).thenReturn("registered");
        when(serverConfigurationService.getString("user.nonAdminTypes", "guest")).thenReturn("guest");
        when(securityService.isSuperUser("admin")).thenReturn(true);

        when(sessionManager.getCurrentSessionUserId()).thenReturn(null);
        assertCreatedId("registered", "path-id", "body-id", null);
        assertCreatedId("registered", null, "body-id", null);

        when(sessionManager.getCurrentSessionUserId()).thenReturn("student");
        assertCreatedId("guest", "path-id", "body-id", null);
        assertCreatedId("guest", null, "body-id", null);
        assertThrows(SecurityException.class, () -> provider.createEntity(DIRECTORY_REF, new EntityUser(), Map.of()));

        when(sessionManager.getCurrentSessionUserId()).thenReturn("admin");
        assertCreatedId("staff", "path-id", "body-id", "path-id");
        assertCreatedId("staff", null, "body-id", "body-id");
        assertCreatedId("staff", null, null, null);
    }

    private void assertCreatedId(String type, String pathId, String bodyId, String expectedId) throws Exception {
        EntityUser user = new EntityUser();
        user.setType(type);
        user.setEid("login");
        user.setId(bodyId);
        UserEdit edit = mock(UserEdit.class);
        when(edit.getId()).thenReturn(expectedId == null ? "generated" : expectedId);
        doAnswer(invocation -> {
            assertEquals(expectedId, invocation.getArgument(0));
            assertEquals("login", invocation.getArgument(1));
            return edit;
        }).when(userDirectoryService).addUser(nullable(String.class), anyString());
        EntityReference ref = pathId == null ? DIRECTORY_REF : new EntityReference("user", pathId);

        assertEquals(edit.getId(), provider.createEntity(ref, user, Map.of()));
        verify(userDirectoryService).commitEdit(edit);
    }

    @Test
    public void rejectsCommonPasswordBeforeReservingAccount() throws Exception {
        when(sessionManager.getCurrentSessionUserId()).thenReturn(null);
        when(serverConfigurationService.getString("user.registrationTypes", "registered")).thenReturn("registered");
        EntityUser user = new EntityUser();
        user.setType("registered");
        user.setEid("registration");
        user.setPassword("password");

        assertThrows(IllegalArgumentException.class, () -> provider.createEntity(DIRECTORY_REF, user, Map.of()));
        verify(userDirectoryService, never()).addUser(nullable(String.class), anyString());
    }

    @Test
    public void treatsInaccessibleUserLookupsLikeMissingUsers() {
        for (String method : List.of("GET", "HEAD")) {
            assertUserNotFound(method, "/direct/user/admin.json");
            assertUserNotFound(method, "/direct/user/missing.json");
        }
    }

    @Test
    public void checksExistenceOnlyForVisibleUsers() {
        assertUserNotFound("GET", "/direct/user/admin/exists.json");
        assertUserNotFound("GET", "/direct/user/missing/exists.json");

        when(sessionManager.getCurrentSessionUserId()).thenReturn("admin");
        EntityHttpServletRequest request = new EntityHttpServletRequest("GET", "/direct/user/admin/exists.json");
        EntityHttpServletResponse response = new EntityHttpServletResponse();
        entityRequestHandler.handleEntityAccess(request, response, null);
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    public void treatsInaccessibleUserWritesLikeMissingUsers() throws Exception {
        when(userDirectoryService.editUser("admin")).thenThrow(
                new UserPermissionException("student", UserDirectoryService.SECURE_UPDATE_USER_ANY, ADMIN_REF.toString()));

        for (String method : List.of("PUT", "DELETE")) {
            assertUserNotFound(method, "/direct/user/admin");
            assertUserNotFound(method, "/direct/user/missing");
        }
    }

    @Test
    public void permitsAuthorizedUserWrites() throws Exception {
        UserEdit edit = mock(UserEdit.class);
        when(edit.getPropertiesEdit()).thenReturn(new BaseResourcePropertiesEdit());
        when(userDirectoryService.editUser("admin")).thenReturn(edit);

        for (String method : List.of("PUT", "DELETE")) {
            EntityHttpServletResponse response = new EntityHttpServletResponse();
            entityRequestHandler.handleEntityAccess(userRequest(method, "/direct/user/admin"), response, null);
            assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        }
        verify(edit).setFirstName("Updated");
        verify(edit, never()).setLastName(nullable(String.class));
        verify(edit, never()).setEmail(nullable(String.class));
        verify(userDirectoryService).commitEdit(edit);
        verify(userDirectoryService).removeUser(edit);
    }

    @Test
    public void preservesOmittedFieldsInJsonUpdates() throws Exception {
        UserEdit edit = mock(UserEdit.class);
        when(edit.getPropertiesEdit()).thenReturn(new BaseResourcePropertiesEdit());
        when(userDirectoryService.editUser("admin")).thenReturn(edit);

        EntityHttpServletRequest request = new EntityHttpServletRequest("PUT", "/direct/user/admin.json");
        request.setContentType("application/json");
        request.setContent("{\"lastName\":\"Updated\",\"email\":null}");
        EntityHttpServletResponse response = new EntityHttpServletResponse();
        entityRequestHandler.handleEntityAccess(request, response, null);

        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        verify(edit).setLastName("Updated");
        verify(edit).setEmail(null);
        verify(edit, never()).setFirstName(nullable(String.class));
    }

    @Test
    public void omitsUnauthorizedUsersFromDirectoryAndSearch() {
        assertUserCollectionHidesAdmin("/direct/user.json?_limit=100");
        assertUserCollectionHidesAdmin("/direct/user.json?_start=51&_limit=100");
        assertUserCollectionHidesAdmin("/direct/user.json?email=" + ADMIN_EMAIL);
        assertUserCollectionHidesAdmin("/direct/user.json?search=admin&_limit=100");

        verify(userDirectoryService).getUsers(1, 50);
        verify(userDirectoryService).getUsers(51, 100);
        verify(userDirectoryService).findUsersByEmail(ADMIN_EMAIL);
        verify(userDirectoryService).searchUsers("admin", 1, 50);
    }

    @Test
    public void deniesAnotherUsersWorkspaceRoster() throws Exception {
        Site workspace = mock(Site.class);
        when(workspace.getId()).thenReturn("~admin");
        when(workspace.getReference()).thenReturn("/site/~admin");
        when(siteService.getSite("~admin")).thenReturn(workspace);

        EntityHttpServletRequest request = new EntityHttpServletRequest("GET",
                "/direct/membership.json?locationReference=/site/~admin");
        EntityHttpServletResponse response = new EntityHttpServletResponse();

        EntityException denied = assertThrows(EntityException.class,
                () -> entityRequestHandler.handleEntityAccess(request, response, null));
        assertEquals(HttpServletResponse.SC_FORBIDDEN, denied.responseCode);
        verify(siteService).allowViewRoster("~admin");
    }

    @Test
    public void omitsMembershipsForSitesCallerCannotRoster() throws UserNotDefinedException {
        Site workspace = mock(Site.class);
        when(workspace.getId()).thenReturn("~admin");
        when(siteService.getUserSites(false, "admin")).thenReturn(List.of(workspace));

        when(userDirectoryService.getUserEid("missing")).thenThrow(UserNotDefinedException.class);

        String inaccessible = getMembershipResponseForUser("admin");
        assertFalse(inaccessible.contains("~admin"));
        assertEquals(inaccessible, getMembershipResponseForUser("missing"));
        verify(siteService).allowViewRoster("~admin");
    }

    @Test
    public void permitsLookupAndListingWithViewPermission() {
        when(securityService.unlock("student", UserDirectoryService.SECURE_VIEW_USER_ANY, ADMIN_REF.toString()))
                .thenReturn(true);

        setRestRequest(ADMIN_REF);
        assertEquals(ADMIN_EMAIL, ((EntityUser) provider.getEntity(ADMIN_REF)).getEmail());

        setRestRequest(DIRECTORY_REF);
        List<?> results = provider.getEntities(DIRECTORY_REF, new Search());
        assertEquals(1, results.size());
        assertEquals(ADMIN_EMAIL, ((EntityUser) results.get(0)).getEmail());
    }

    @Test
    public void permitsSelfLookup() {
        setRestRequest(ADMIN_REF);
        when(sessionManager.getCurrentSessionUserId()).thenReturn("admin");
        assertEquals(ADMIN_EMAIL, ((EntityUser) provider.getEntity(ADMIN_REF)).getEmail());
    }

    @Test
    public void honorsExplicitViewAllSettingForSignedInUsers() {
        setRestRequest(ADMIN_REF);
        when(serverConfigurationService.getBoolean("entity.users.viewall", false)).thenReturn(true);
        assertEquals(ADMIN_EMAIL, ((EntityUser) provider.getEntity(ADMIN_REF)).getEmail());

        when(sessionManager.getCurrentSessionUserId()).thenReturn(null);
        assertThrows(EntityNotFoundException.class, () -> provider.getEntity(ADMIN_REF));
    }

    @Test
    public void permitsInternalLookup() {
        requestStorage.setRequestValue(ReservedKeys._requestOrigin.name(), RequestOrigin.INTERNAL.name());
        assertEquals(ADMIN_EMAIL, ((EntityUser) provider.getEntity(ADMIN_REF)).getEmail());
    }

    private void setRestRequest(EntityReference ref) {
        requestStorage.setRequestValue(ReservedKeys._requestOrigin.name(), RequestOrigin.REST.name());
        requestStorage.setRequestValue(ReservedKeys._requestEntityReference.name(), ref.toString());
    }

    private void assertUserNotFound(String method, String url) {
        EntityHttpServletRequest request = userRequest(method, url);
        EntityHttpServletResponse response = new EntityHttpServletResponse();
        EntityException notFound = assertThrows(EntityException.class,
                () -> entityRequestHandler.handleEntityAccess(request, response, null));
        assertEquals(HttpServletResponse.SC_NOT_FOUND, notFound.responseCode);
    }

    private EntityHttpServletRequest userRequest(String method, String url) {
        EntityHttpServletRequest request = new EntityHttpServletRequest(method, url);
        if ("PUT".equals(method)) {
            request.addParameter("firstName", "Updated");
        }
        return request;
    }

    private String getMembershipResponseForUser(String userId) {
        EntityHttpServletRequest request = new EntityHttpServletRequest("GET", "/direct/membership.json?userId=" + userId);
        EntityHttpServletResponse response = new EntityHttpServletResponse();
        entityRequestHandler.handleEntityAccess(request, response, null);
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        return response.getContentAsString();
    }

    private void assertUserCollectionHidesAdmin(String url) {
        EntityHttpServletRequest request = new EntityHttpServletRequest("GET", url);
        EntityHttpServletResponse response = new EntityHttpServletResponse();
        entityRequestHandler.handleEntityAccess(request, response, null);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertFalse(response.getContentAsString().contains(ADMIN_EMAIL));
        assertFalse(response.getContentAsString().contains("\"admin\""));
    }
}
