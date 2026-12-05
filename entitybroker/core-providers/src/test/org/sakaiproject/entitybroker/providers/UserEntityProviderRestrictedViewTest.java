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

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.entitybroker.DeveloperHelperService;
import org.sakaiproject.entitybroker.EntityReference;
import org.sakaiproject.entitybroker.EntityView;
import org.sakaiproject.entitybroker.entityprovider.search.Search;
import org.sakaiproject.entitybroker.exception.EntityNotFoundException;
import org.sakaiproject.entitybroker.providers.model.EntityUser;
import org.sakaiproject.user.api.UserEdit;
import org.sakaiproject.user.api.UserPermissionException;
import org.sakaiproject.util.BaseResourcePropertiesEdit;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;
import org.sakaiproject.util.BaseResourceProperties;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verify user visibility and partial updates through the provider.
 */
@RunWith(MockitoJUnitRunner.class)
public class UserEntityProviderRestrictedViewTest {

    private UserEntityProvider provider;

    @Mock
    private DeveloperHelperService developerHelperService;
    @Mock
    private ServerConfigurationService serverConfigurationService;
    @Mock
    private UserDirectoryService userDirectoryService;
    @Mock
    private User user;
    @Mock
    private User admin;

    @Before
    public void setUp() throws Exception {
        provider = new UserEntityProvider();
        provider.setDeveloperHelperService(developerHelperService);
        provider.setServerConfigurationService(serverConfigurationService);
        provider.setUserDirectoryService(userDirectoryService);

        when(developerHelperService.getConfigurationSetting("user.explicit.id.only", false)).thenReturn(false);
        when(developerHelperService.getConfigurationSetting("entity.users.viewall", false)).thenReturn(false);
        // Setup the 2 users.
        when(user.getId()).thenReturn("1");
        when(admin.getId()).thenReturn("admin");
        when(user.getCreatedBy()).thenReturn(admin);
        when(user.getProperties()).thenReturn(new BaseResourceProperties());

        when(userDirectoryService.getUserByAid(any())).thenThrow(UserNotDefinedException.class);
        when(userDirectoryService.getUser("1")).thenReturn(user);
        when(userDirectoryService.getUser("admin")).thenReturn(admin);
    }

    @Test
    public void testGetEntityInternal() throws Exception {
        EntityReference ref = new EntityReference("/user/1");

        when(developerHelperService.isEntityRequestInternal("/user/1")).thenReturn(true);
        when(developerHelperService.getCurrentUserId()).thenReturn("admin");

        Object entity = provider.getEntity(ref);
        assertNotNull(entity);
        assertTrue(entity instanceof EntityUser);
        assertEquals("/user/admin", ((EntityUser)entity).getOwner()); // Full details
    }

    @Test
    public void testGetEntityAdmin() throws Exception {
        EntityReference ref = new EntityReference("/user/1");

        when(developerHelperService.isEntityRequestInternal("/user/1")).thenReturn(false);
        when(developerHelperService.getCurrentUserReference()).thenReturn("/user/admin");
        when(developerHelperService.getCurrentUserId()).thenReturn("admin");
        when(developerHelperService.isUserAllowedInEntityReference(eq("/user/admin"), eq(UserDirectoryService.SECURE_VIEW_USER_ANY), any())).thenReturn(true);

        Object entity = provider.getEntity(ref);
        assertNotNull(entity);
        assertTrue(entity instanceof EntityUser);
        assertEquals("/user/admin", ((EntityUser)entity).getOwner()); // Full details
    }

    @Test
    public void testGetEntityFullDetails() throws Exception {
        EntityReference ref = new EntityReference("/user/1");

        when(developerHelperService.getConfigurationSetting("entity.users.viewall", false)).thenReturn(true);
        when(developerHelperService.getCurrentUserId()).thenReturn("admin");

        Object entity = provider.getEntity(ref);
        assertNotNull(entity);
        assertTrue(entity instanceof EntityUser);
        assertEquals("/user/admin", ((EntityUser)entity).getOwner()); // Full details
    }

    @Test
    public void testGetEntitySelf() throws Exception {
        EntityReference ref = new EntityReference("/user/1");

        when(developerHelperService.isEntityRequestInternal("/user/1")).thenReturn(false);
        when(developerHelperService.getCurrentUserId()).thenReturn("1");

        Object entity = provider.getEntity(ref);
        assertNotNull(entity);
        assertTrue(entity instanceof EntityUser);
        assertEquals("/user/admin", ((EntityUser)entity).getOwner()); // Full details
    }

    @Test
    public void inaccessibleAndMissingUsersAreIndistinguishable() throws Exception {
        when(developerHelperService.getCurrentUserId()).thenReturn("1");
        when(userDirectoryService.getUser("missing")).thenThrow(UserNotDefinedException.class);
        when(userDirectoryService.editUser("admin")).thenThrow(UserPermissionException.class);

        for (String id : List.of("admin", "missing")) {
            EntityReference ref = new EntityReference("/user/" + id);
            assertFalse(provider.checkUserExists(new EntityView(ref.toString())));
            assertThrows(EntityNotFoundException.class, () -> provider.getEntity(ref));
            assertThrows(EntityNotFoundException.class, () -> provider.updateEntity(ref, new EntityUser(), Map.of()));
            assertThrows(EntityNotFoundException.class, () -> provider.deleteEntity(ref, Map.of()));
        }
        assertTrue(provider.checkUserExists(new EntityView("/user/1")));
    }

    @Test
    public void anonymousRequestsCannotUseViewAll() {
        when(developerHelperService.getCurrentUserId()).thenReturn("admin");
        when(developerHelperService.getConfigurationSetting("entity.users.viewall", false)).thenReturn(true);
        assertNotNull(provider.getEntity(new EntityReference("/user/1")));
        when(developerHelperService.getCurrentUserId()).thenReturn(null);
        assertThrows(EntityNotFoundException.class, () -> provider.getEntity(new EntityReference("/user/1")));
    }

    @Test
    public void directoryOnlyIncludesVisibleUsers() {
        when(developerHelperService.getCurrentUserId()).thenReturn("1");
        when(developerHelperService.getConfigurationSetting("entity.users.maxlimit", 50)).thenReturn(50);
        when(userDirectoryService.getUsers(1, 50)).thenReturn(List.of(user, admin));
        List<?> visible = provider.getEntities(new EntityReference("/user"), new Search());
        assertEquals(1, visible.size());
        assertEquals("1", ((EntityUser) visible.get(0)).getId());
    }

    @Test
    public void partialUpdatePreservesOmittedFields() throws Exception {
        UserEdit edit = mock(UserEdit.class);
        when(edit.getPropertiesEdit()).thenReturn(new BaseResourcePropertiesEdit());
        when(userDirectoryService.editUser("1")).thenReturn(edit);
        EntityUser update = new EntityUser();
        update.setLastName("Updated");
        update.setEmail(null);
        provider.updateEntity(new EntityReference("/user/1"), update, Map.of());
        verify(edit).setLastName("Updated");
        verify(edit).setEmail(null);
        verify(edit, never()).setFirstName(any());
        verify(userDirectoryService).commitEdit(edit);
    }
}
