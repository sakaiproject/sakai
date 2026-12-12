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
package org.sakaiproject.entitybroker.test;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.entitybroker.DeveloperHelperService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = EntityBrokerTestConfiguration.class)
public class DeveloperHelperServiceTest {

    @Autowired
    private DeveloperHelperService developerHelperService;

    @Autowired
    private SecurityService securityService;

    @Test
    public void keepsCompleteIdWhenCheckingAdministratorPermission() {
        String userId = "legacy/account.json";
        String reference = developerHelperService.getUserRefFromUserId(userId);

        developerHelperService.isUserAdmin(reference);

        verify(securityService).isSuperUser(userId);
    }

    @Test
    public void rejectsInvalidUserReferenceEvenWhenCurrentUserHasPermission() {
        String siteReference = "/site/example";
        String permission = "site.upd";
        when(securityService.unlock(permission, siteReference)).thenReturn(true);

        assertFalse(developerHelperService.isUserAllowedInEntityReference("/user/", permission, siteReference));
    }

    @Test
    public void resolvesOnlyUserReferencesAndBareIds() {
        assertEquals("account.json", developerHelperService.getUserIdFromRef("/user/account.json"));
        assertEquals("account", developerHelperService.getUserIdFromRef("account"));
        assertNull(developerHelperService.getUserIdFromRef("/site/account"));
        assertNull(developerHelperService.getUserIdFromRef("/user/"));
        assertNull(developerHelperService.getUserIdFromRef(null));
    }
}
