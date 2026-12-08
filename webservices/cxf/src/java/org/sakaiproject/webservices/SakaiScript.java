/**
 * Copyright (c) 2005 The Apereo Foundation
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
package org.sakaiproject.webservices;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import jakarta.jws.WebMethod;
import jakarta.jws.WebParam;
import jakarta.jws.WebService;
import jakarta.jws.soap.SOAPBinding;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;

import org.apache.commons.lang3.LocaleUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.sakaiproject.authz.api.AuthzGroup;
import org.sakaiproject.authz.api.Member;
import org.sakaiproject.authz.api.Role;
import org.sakaiproject.calendar.api.Calendar;
import org.sakaiproject.calendar.api.CalendarEdit;
import org.sakaiproject.calendar.api.CalendarEvent;
import org.sakaiproject.calendar.api.CalendarEventEdit;
import org.sakaiproject.calendar.api.RecurrenceRule;
import org.sakaiproject.entity.api.ResourceProperties;
import org.sakaiproject.entity.api.ResourcePropertiesEdit;
import org.sakaiproject.event.api.UsageSession;
import org.sakaiproject.event.api.UsageSessionService;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.site.api.Group;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SitePage;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.SiteService.SelectionType;
import org.sakaiproject.site.api.SiteService.SortType;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.time.api.TimeRange;
import org.sakaiproject.time.api.TimeService;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.Tool;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserEdit;
import org.sakaiproject.user.api.UserNotDefinedException;
import org.sakaiproject.userauditservice.api.UserAuditService;
import org.sakaiproject.userauditservice.api.model.UserAuditEntry;
import org.sakaiproject.util.ResourceLoader;
import org.sakaiproject.util.Xml;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import lombok.extern.slf4j.Slf4j;

/**
 * SakaiScript.jws
 * <p/>
 * A set of administrative web services for Sakai
 */

@WebService
@SOAPBinding(style = SOAPBinding.Style.RPC, use = SOAPBinding.Use.LITERAL)
@Slf4j
public class SakaiScript extends AbstractWebService {

    private static final String ADMIN_SITE_REALM = "/site/!admin";
    private static final String SESSION_ATTR_NAME_ORIGIN = "origin";
    private static final String SESSION_ATTR_VALUE_ORIGIN_WS = "sakai-axis";

    /**
     * Check if a session is active
     *
     * @param sessionid the id of the session to check
     * @return the sessionid if active, or "null" if not.
     */
    @WebMethod
    @Path("/checkSession")
    @Produces("text/plain")
    @GET
    public String checkSession(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid) {


        Session s = sessionManager.getSession(sessionid);

        if (s == null) {
            return "";
        } else {
            return sessionid;
        }
    }

    /**
     * Create a new user account
     *
     * @param sessionid the id of a valid session
     * @param eid       the login username (ie jsmith26) of the new user
     * @param firstname the new user's first name
     * @param lastname  the new user's last name
     * @param email     the new user's email address
     * @param type      the type of account (ie registered, guest etc). Should either match one of the !user.template.XXX realms (where XXX is the type) or be blank to inherit the !user.template permission
     * @param password  the password for the new user
     * @return success or exception message
     * @throws RuntimeException This is the preferred method of adding user accounts whereby their internal ID is automatically assigned a UUID.
     */
    @WebMethod
    @Path("/addNewUser")
    @Produces("text/plain")
    @GET
    public String addNewUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "firstname", partName = "firstname") @QueryParam("firstname") String firstname,
            @WebParam(name = "lastname", partName = "lastname") @QueryParam("lastname") String lastname,
            @WebParam(name = "email", partName = "email") @QueryParam("email") String email,
            @WebParam(name = "type", partName = "type") @QueryParam("type") String type,
            @WebParam(name = "password", partName = "password") @QueryParam("password") String password) {
        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser()) {
            log.warn("NonSuperUser trying to add accounts: " + session.getUserId());
            throw new RuntimeException("NonSuperUser trying to add accounts: " + session.getUserId());
        }
        try {

            User addeduser = null;
            addeduser = userDirectoryService.addUser(null, eid, firstname, lastname, email, password, type, null);

        } catch (Exception e) {
            log.warn("WS addNewUser(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Create a new user account
     *
     * @param sessionid the id of a valid session
     * @param id        the id of the new user that will be used internally by Sakai
     * @param eid       the login username (ie jsmith26) of the new user
     * @param firstname the new user's first name
     * @param lastname  the new user's last name
     * @param email     the new user's email address
     * @param type      the type of account (ie registered, guest etc). Should either match one of the !user.template.XXX realms (where XXX is the type) or be blank to inherit the !user.template permission
     * @param password  the password for the new user
     * @return success or exception message
     * @throws RuntimeException This form of addUser() should only be used when you need control over the user's internal ID. Otherwise use the other form.
     */
    @WebMethod
    @Path("/addNewUserWithInternalId")
    @Produces("text/plain")
    @GET
    public String addNewUserWithInternalId(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "id", partName = "id") @QueryParam("id") String id,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "firstname", partName = "firstname") @QueryParam("firstname") String firstname,
            @WebParam(name = "lastname", partName = "lastname") @QueryParam("lastname") String lastname,
            @WebParam(name = "email", partName = "email") @QueryParam("email") String email,
            @WebParam(name = "type", partName = "type") @QueryParam("type") String type,
            @WebParam(name = "password", partName = "password") @QueryParam("password") String password) {
        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser()) {
            log.warn("NonSuperUser trying to add accounts: " + session.getUserId());
            throw new RuntimeException("NonSuperUser trying to add accounts: " + session.getUserId());
        }
        try {

            User addeduser = null;
            addeduser = userDirectoryService.addUser(id, eid, firstname, lastname, email, password, type, null);

        } catch (Exception e) {
            log.warn("WS addNewUser(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove a user account
     *
     * @param sessionid the id of a valid session
     * @param eid       the login username (ie jsmith26) of the user whose account you want to remove
     * @return success or exception message
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/removeUser")
    @Produces("text/plain")
    @GET
    public String removeUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {
        Session session = establishSession(sessionid);

        UserEdit userEdit = null;
        try {
            String userid = userDirectoryService.getUserByEid(eid).getId();
            userEdit = userDirectoryService.editUser(userid);
            userDirectoryService.removeUser(userEdit);
        } catch (Exception e) {
            // release the edit lock if we obtained it but the removal failed, otherwise the user stays locked
            if (userEdit != null && userEdit.isActiveEdit()) {
                userDirectoryService.cancelEdit(userEdit);
            }
            log.error("WS removeUser(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Edit a user's account details
     *
     * @param sessionid the id of a valid session
     * @param eid       the login username (ie jsmith26) of the user you want to edit
     * @param firstname the updated firstname for the user
     * @param lastname  the updated last name for the user
     * @param email     the updated email address for the user
     * @param type      the updated user type
     * @param password  the updated password for the user
     * @return success or exception message
     * @throws RuntimeException Note that if you only want to change individual properties of a user's account like their email address or password, see the related web services.
     */
    @WebMethod
    @Path("/changeUserInfo")
    @Produces("text/plain")
    @GET
    public String changeUserInfo(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "firstname", partName = "firstname") @QueryParam("firstname") String firstname,
            @WebParam(name = "lastname", partName = "lastname") @QueryParam("lastname") String lastname,
            @WebParam(name = "email", partName = "email") @QueryParam("email") String email,
            @WebParam(name = "type", partName = "type") @QueryParam("type") String type,
            @WebParam(name = "password", partName = "password") @QueryParam("password") String password) {
        Session session = establishSession(sessionid);

        UserEdit userEdit = null;
        try {
            String userid = userDirectoryService.getUserByEid(eid).getId();
            userEdit = userDirectoryService.editUser(userid);
            userEdit.setFirstName(firstname);
            userEdit.setLastName(lastname);
            userEdit.setEmail(email);
            userEdit.setType(type);
            userEdit.setPassword(password);
            userDirectoryService.commitEdit(userEdit);
        } catch (Exception e) {
            if (userEdit != null && userEdit.isActiveEdit()) {
                userDirectoryService.cancelEdit(userEdit);
            }
            log.error("WS changeUserInfo(): {} : {}", e.getClass().getName(), e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Edit a user's eid
     * Commonly needed when a user changes legal name and username changes at institution
     *
     * @param sessionid the id of a valid session
     * @param eid       the current username (ie jsmith26) of the user you want to edit
     * @param mewEid    the new username
     * @return success or exception message
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeUserEid")
    @Produces("text/plain")
    @GET
    public String changeUserEid(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "newEid", partName = "newEid") @QueryParam("newEid") String newEid) {
        Session session = establishSession(sessionid);

        try {
            String userid = userDirectoryService.getUserByEid(eid).getId();
            boolean success = userDirectoryService.updateUserEid(userid, newEid);
            return success ? "success" : "failure";
        } catch (Exception e) {
            log.error("WS changeUserEid(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
    }

    /**
     * Edit a user's firstname/lastname
     *
     * @param sessionid the id of a valid session
     * @param eid       the login username (ie jsmith26) of the user you want to edit
     * @param firstname the updated firstname for the user
     * @param lastname  the updated last name for the user
     * @return success or exception message
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeUserName")
    @Produces("text/plain")
    @GET
    public String changeUserName(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "firstname", partName = "firstname") @QueryParam("firstname") String firstname,
            @WebParam(name = "lastname", partName = "lastname") @QueryParam("lastname") String lastname) {
        Session session = establishSession(sessionid);

        UserEdit userEdit = null;
        try {
            String userid = userDirectoryService.getUserByEid(eid).getId();
            userEdit = userDirectoryService.editUser(userid);
            userEdit.setFirstName(firstname);
            userEdit.setLastName(lastname);
            userDirectoryService.commitEdit(userEdit);
        } catch (Exception e) {
            if (userEdit != null && userEdit.isActiveEdit()) {
                userDirectoryService.cancelEdit(userEdit);
            }
            log.error("WS changeUserName(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Edit a user's email address
     *
     * @param sessionid the id of a valid session
     * @param eid       the login username (ie jsmith26) of the user you want to edit
     * @param email     the updated email address for the user
     * @return success or exception message
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeUserEmail")
    @Produces("text/plain")
    @GET
    public String changeUserEmail(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "email", partName = "email") @QueryParam("email") String email) {
        Session session = establishSession(sessionid);

        UserEdit userEdit = null;
        try {
            String userid = userDirectoryService.getUserByEid(eid).getId();
            userEdit = userDirectoryService.editUser(userid);
            userEdit.setEmail(email);
            userDirectoryService.commitEdit(userEdit);
        } catch (Exception e) {
            if (userEdit != null && userEdit.isActiveEdit()) {
                userDirectoryService.cancelEdit(userEdit);
            }
            log.error("WS changeUserEmail(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Edit a user's user type
     *
     * @param sessionid the id of a valid session
     * @param eid       the login username (ie jsmith26) of the user you want to edit
     * @param type      the updated user type. See addNewUser() for an explanation of what this field means
     * @return success or exception message
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeUserType")
    @Produces("text/plain")
    @GET
    public String changeUserType(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "type", partName = "type") @QueryParam("type") String type) {
        Session session = establishSession(sessionid);

        UserEdit userEdit = null;
        try {
            String userid = userDirectoryService.getUserByEid(eid).getId();
            userEdit = userDirectoryService.editUser(userid);
            userEdit.setType(type);
            userDirectoryService.commitEdit(userEdit);
        } catch (Exception e) {
            if (userEdit != null && userEdit.isActiveEdit()) {
                userDirectoryService.cancelEdit(userEdit);
            }
            log.error("WS changeUserType(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Edit a user's password
     *
     * @param sessionid the id of a valid session
     * @param eid       the login username (ie jsmith26) of the user you want to edit
     * @param password  the password for the user
     * @return success or exception message
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeUserPassword")
    @Produces("text/plain")
    @GET
    public String changeUserPassword(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "password", partName = "password") @QueryParam("password") String password) {
        Session session = establishSession(sessionid);

        UserEdit userEdit = null;
        try {
            String userid = userDirectoryService.getUserByEid(eid).getId();
            userEdit = userDirectoryService.editUser(userid);
            userEdit.setPassword(password);
            userDirectoryService.commitEdit(userEdit);
        } catch (Exception e) {
            if (userEdit != null && userEdit.isActiveEdit()) {
                userDirectoryService.cancelEdit(userEdit);
            }
            log.error("WS changeUserPassword(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Edit a user's locale
     *
     * @param sessionid the id of a valid session
     * @param eid       the login username (ie jsmith26) of the user you want to edit
     * @param locale  the locale for the user
     * @return success or exception message
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeUserLocale")
    @Produces("text/plain")
    @GET
    public String changeUserLocale(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "locale", partName = "locale") @QueryParam("locale") String locale) {
        Session session = establishSession(sessionid);

        try{
            Locale localeParam = LocaleUtils.toLocale(locale);
            if(!LocaleUtils.isAvailableLocale(localeParam)){
                log.warn("WS changeUserLocale(): Locale not available");
                return "error : Locale not available";
            }
        } catch(Exception e){
            log.warn("WS changeUserLocale(): {}", e.toString());
            return "error : " + e.getMessage();
        }

        String userId = null;
        try {
            User user = userDirectoryService.getUserByEid(eid);
            userId = user.getId();
        } catch (Exception e) {
            log.warn("WS changeUserLocale(): {}", e.toString());
            return "error : " + e.getMessage();
        }

        if (userId != null) {
            preferencesService.applyEditWithAutoCommit(userId, edit -> {
                ResourcePropertiesEdit props = edit.getPropertiesEdit(ResourceLoader.APPLICATION_ID);
                props.addProperty(ResourceLoader.LOCALE_KEY, locale);
            });
        } else {
            return "error : could not set locale for user [" + eid + "]";
        }
        return "success";
    }

    /**
     * Get a user's email address based on their session id
     *
     * @param sessionid the session id of the user who's email address you wish to retrieve
     * @return the email address for the user
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/getUserEmailForCurrentUser")
    @Produces("text/plain")
    @GET
    public String getUserEmailForCurrentUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid) {
        Session session = establishSession(sessionid);
        User user = userDirectoryService.getCurrentUser();
        return user.getEmail();
    }

    /**
     * Gets the email address for a given user
     * <p/>
     * Differs from original above as that one uses the session to get the email address hence you must know this in advance or be logged in to the web services
     * with that user. This uses a eid as well so we could be logged in as admin and retrieve the email address for any user.
     *
     * @param sessionid the id of a valid session
     * @param eid    the login username (ie jsmith26) of the user you want the email address for
     * @return the email address for the user
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/getUserEmail")
    @Produces("text/plain")
    @GET
    public String getUserEmail(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {
        Session session = establishSession(sessionid);
        try {
            User user = userDirectoryService.getUserByEid(eid);
            return user.getEmail();
        } catch (Exception e) {
            log.error("WS getUserEmail() failed for user: " + eid + " : " + e.getClass().getName() + " : " + e.getMessage());
            return "";
        }
    }

    /**
     * Get a user's display name based on their session id
     *
     * @param sessionid the session id of the user who's display name you wish to retrieve
     * @return success or exception message
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/getUserDisplayNameForCurrentUser")
    @Produces("text/plain")
    @GET
    public String getUserDisplayNameForCurrentUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid) {
        Session session = establishSession(sessionid);
        User user = userDirectoryService.getCurrentUser();
        return user.getDisplayName();
    }

    /**
     * Gets the display name for a given user
     * <p/>
     * Differs from original above as that one uses the session to get the displayname hence you must know this in advance or be logged in to the web services
     * with that user. This uses a eid as well so we could be logged in as admin and retrieve the display name for any user.
     *
     * @param sessionid the id of a valid session
     * @param eid    the login username (ie jsmith26) of the user you want the display name for
     * @return the display name for the user
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/getUserDisplayName")
    @Produces("text/plain")
    @GET
    public String getUserDisplayName(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {
        Session session = establishSession(sessionid);
        try {
            return userDirectoryService.getUserByEid(eid).getDisplayName();
        } catch (UserNotDefinedException unde) {
            try {
                return userDirectoryService.getUser(eid).getDisplayName();
            } catch (UserNotDefinedException unde2) {
                log.error("WS getUserDisplayName() failed for user: " + eid + " : " + unde2.getClass().getName() + " : " + unde2.getMessage());
                return "";
            }
        } catch (Exception e) {
            log.error("WS getUserDisplayName() failed for user: " + eid + " : " + e.getClass().getName() + " : " + e.getMessage());
            return "";
        }
    }

    /**
     * Create user-group to specified worksite (as if it had been added in Worksite Setup)
     *
     * @param sessionid    the id of a valid session
     * @param siteid        the id of the site you want the group created in
     * @param grouptitle    the name of the new group
     * @param groupdesc    the description of the new group
     * @return groupid        if successful/exception
     */
    private static final String GROUP_PROP_WSETUP_CREATED = "group_prop_wsetup_created";

    @WebMethod
    @Path("/addGroupToSite")
    @Produces("text/plain")
    @GET
    public String addGroupToSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "grouptitle", partName = "grouptitle") @QueryParam("grouptitle") String grouptitle,
            @WebParam(name = "groupdesc", partName = "groupdesc") @QueryParam("groupdesc") String groupdesc) {
        Session session = establishSession(sessionid);
        try {
            Site site = siteService.getSite(siteid);
            Group group = site.addGroup();
            group.setTitle(grouptitle);
            group.setDescription(groupdesc);
            group.getProperties().addProperty(GROUP_PROP_WSETUP_CREATED, Boolean.TRUE.toString());

            // SAK-22849 clear the provider id
            group.setProviderGroupId(null);

            // SAK-22849 clear the role provider id property
            group.getProperties().removeProperty("group_prop_role_providerid");

            siteService.save(site);
            return group.getId();
        } catch (Exception e) {
            log.error("WS addGroupToSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return "";

        }
    }

    /**
     * Add member to specified worksite group
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site that the group is in
     * @param groupid   the id of the group you want to add the user to
     * @param userid    the internal userid of the member to add
     * @return true        if successful/exception
     * <p/>
     * TODO: This is not returning false if it fails (ie if user isn't in site to begin with). SAK-15334
     */
    @WebMethod
    @Path("/addMemberToGroup")
    @Produces("text/plain")
    @GET
    public boolean addMemberToGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "groupid", partName = "groupid") @QueryParam("groupid") String groupid,
            @WebParam(name = "userid", partName = "userid") @QueryParam("userid") String userid) {
        Session session = establishSession(sessionid);
        try {
            Site site = siteService.getSite(siteid);
            Group group = site.getGroup(groupid);
            if (group == null) {
                log.error("addMemberToGroup called with group that does not exist: " + groupid);
                return false;
            }

            Role r = site.getUserRole(userid);
            Member m = site.getMember(userid);
            try {
                group.insertMember(userid, r != null ? r.getId() : "", m != null ? m.isActive() : true, false);
                siteService.saveGroupMembership(site);
            } catch (IllegalStateException e) {
                log.error(".addMemberToGroup: User with id {} cannot be inserted in group with id {} because the group is locked", userid, group.getId());
                return false;
            }
            return true;
        } catch (Exception e) {
            log.error("WS addMemberToGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }

    /**
     * Get list of groups in a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to retrieve the group list for
     * @return xml doc of the list of groups, title and description
     * @throws RuntimeException returns <exception /> string if exception encountered and logs it
     */
    @WebMethod
    @Path("/getGroupsInSite")
    @Produces("text/plain")
    @GET
    public String getGroupsInSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {

        Session s = establishSession(sessionid);

        try {

            Site site = siteService.getSite(siteid);

            Document dom = Xml.createDocument();
            Node list = dom.createElement("list");
            dom.appendChild(list);


            for (Iterator iter = site.getGroups().iterator(); iter.hasNext(); ) {
                Group group = (Group) iter.next();

                Node groupNode = dom.createElement("group");

                Node groupId = dom.createElement("id");
                groupId.appendChild(dom.createTextNode(group.getId()));

                Node groupTitle = dom.createElement("title");
                groupTitle.appendChild(dom.createTextNode(group.getTitle()));

                Node groupDesc = dom.createElement("description");
                groupDesc.appendChild(dom.createTextNode(group.getDescription()));

                groupNode.appendChild(groupId);
                groupNode.appendChild(groupTitle);
                groupNode.appendChild(groupDesc);

                Node propertiesNode = dom.createElement("properties");
                groupNode.appendChild(propertiesNode);
                ResourceProperties groupProperties = group.getProperties();
                if (groupProperties != null) {
                    for (Iterator propertiesIter = groupProperties.getPropertyNames(); propertiesIter.hasNext(); ) {
                        Node propertyNode = dom.createElement("property");

                        String propertyName = (String) propertiesIter.next();
                        Object propertyValue = (Object) groupProperties.get(propertyName);

                        Node propertyNameNode = dom.createElement("propertyName");
                        propertyNameNode.appendChild(dom.createTextNode(propertyName));
                        Node propertyValueNode = dom.createElement("propertyValue");
                        propertyValueNode.appendChild(dom.createTextNode(propertyValue.toString()));

                        propertyNode.appendChild(propertyNameNode);
                        propertyNode.appendChild(propertyValueNode);
                        propertiesNode.appendChild(propertyNode);
                    }
                }

                list.appendChild(groupNode);


            }
            return Xml.writeDocumentToString(dom);
        } catch (Exception e) {
            log.error("WS getGroupsInSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return "<exception/>";

        }
    }

    /**
     * Create a new authzgroup (realm)
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the new authzgroup
     * @return success or exception message
     */

    @WebMethod
    @Path("/addNewAuthzGroup")
    @Produces("text/plain")
    @GET
    public String addNewAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = null;
            authzgroup = authzGroupService.addAuthzGroup(authzgroupid);
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS addNewAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove an authzgroup (realm)
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup to remove
     * @return success or exception message
     */
    @WebMethod
    @Path("/removeAuthzGroup")
    @Produces("text/plain")
    @GET
    public String removeAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            authzGroupService.removeAuthzGroup(authzgroup);

        } catch (Exception e) {
            log.error("WS removeAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Add a role to an authzgroup (realm)
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup to add the role to
     * @param roleid       the id of the role to add
     * @param description  the description for the new role
     * @return success or exception message
     */
    @WebMethod
    @Path("/addNewRoleToAuthzGroup")
    @Produces("text/plain")
    @GET
    public String addNewRoleToAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid,
            @WebParam(name = "description", partName = "description") @QueryParam("description") String description) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            Role role = authzgroup.addRole(roleid);
            role.setDescription(description);
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS addNewRoleToAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove all roles that exist in an authzgroup (realm)
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup to remove the roles from
     * @return success or exception message
     */
    @WebMethod
    @Path("/removeAllRolesFromAuthzGroup")
    @Produces("text/plain")
    @GET
    public String removeAllRolesFromAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            authzgroup.removeRoles();
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS removeAllRolesFromAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove a role from an authzgroup (realm)
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup to remove the role from
     * @param roleid       the id of the role to remove
     * @return success or exception message
     * <p/>
     * Note: This web service has been modified, see SAK-15334
     */
    @WebMethod
    @Path("/removeRoleFromAuthzGroup")
    @Produces("text/plain")
    @GET
    public String removeRoleFromAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            //check Role exists
            Role role = authzgroup.getRole(roleid);
            if (role == null) {
                //log warning, but still continue so as not to break any existing implementations
                log.warn("WS removeRoleFromAuthzGroup(): authzgroup: " + authzgroupid + " does not contain role: " + roleid);
            }
            authzgroup.removeRole(roleid);
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS removeRoleFromAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Add a function to a role in an authzgroup (realm)
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup that the role is in
     * @param roleid       the id of the role to add a function to
     * @param functionname the name of the new function eg content.new
     * @return success or exception message
     * <p/>
     * TODO: fix for if the functionname doesn't exist, it is still returning success - SAK-15334
     */
    @WebMethod
    @Path("/allowFunctionForRole")
    @Produces("text/plain")
    @GET
    public String allowFunctionForRole(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid,
            @WebParam(name = "functionname", partName = "functionname") @QueryParam("functionname") String functionname) {
        Session session = establishSession(sessionid);

        // check that ONLY super user's are accessing this (see SAK-18494)
        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS allowFunctionForRole(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS allowFunctionForRole(): Permission denied. Restricted to super users.");
        }

        try {
            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            Role role = authzgroup.getRole(roleid);
            role.allowFunction(functionname);
            authzGroupService.save(authzgroup);
        } catch (Exception e) {
            log.error("WS allowFunctionForRole(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove all functions from a role in an authzgroup (realm)
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup that the role is in
     * @param roleid       the id of the role to remove the functions from
     * @return success or exception message
     */
    @WebMethod
    @Path("/disallowAllFunctionsForRole")
    @Produces("text/plain")
    @GET
    public String disallowAllFunctionsForRole(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            Role role = authzgroup.getRole(roleid);
            role.disallowAll();
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS disallowAllFunctionsForRole(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove a function from a role in an authzgroup (realm)
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup that the role is in
     * @param roleid       the id of the role to remove the function from
     * @param functionname the name of the function to remove
     * @return success or exception message
     * <p/>
     * TODO: fix for if the functionname doesn't exist, it is still returning success - SAK-15334
     */
    @WebMethod
    @Path("/disallowFunctionForRole")
    @Produces("text/plain")
    @GET
    public String disallowFunctionForRole(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid,
            @WebParam(name = "functionname", partName = "functionname") @QueryParam("functionname") String functionname) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            Role role = authzgroup.getRole(roleid);
            role.disallowFunction(functionname);
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS disallowFunctionForRole(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Edit a role's description
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup that the role exists in
     * @param roleid       the id of the role to edit
     * @param description  the updated description for the role
     * @return success or exception message
     */
    @WebMethod
    @Path("/setRoleDescription")
    @Produces("text/plain")
    @GET
    public String setRoleDescription(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid,
            @WebParam(name = "description", partName = "description") @QueryParam("description") String description) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            Role role = authzgroup.getRole(roleid);
            role.setDescription(description);
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS setRoleDescription(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Add a user to an authgroup with the given role
     *
     * @param sessionid    the id of a valid session
     * @param eid          the login username (ie jsmith26) of the user you want to add
     * @param authzgroupid the id of the authzgroup to add the user to
     * @param roleid       the id of the role to add the user to in the authzgroup
     * @return success or exception message
     * <p/>
     * Note: This web service has been modified, see SAK-15334
     */
    @WebMethod
    @Path("/addMemberToAuthzGroupWithRole")
    @Produces("text/plain")
    @GET
    public String addMemberToAuthzGroupWithRole(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            //check Role exists
            Role role = authzgroup.getRole(roleid);
            if (role == null) {
                //log warning and return error as it would return success even if it failed
                log.error("WS addMemberToAuthzGroupWithRole(): authzgroup: " + authzgroupid + " does not contain role: " + roleid);
                return "WS addMemberToAuthzGroupWithRole(): authzgroup: " + authzgroupid + " does not contain role: " + roleid;
            }

            String userid = userDirectoryService.getUserByEid(eid).getId();
            authzgroup.addMember(userid, roleid, true, false);
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS addMemberToAuthzGroupWithRole(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove a user from an authgroup
     *
     * @param sessionid    the id of a valid session
     * @param eid          the login username (ie jsmith26) of the user you want to remove
     * @param authzgroupid the id of the authzgroup to remove the user from
     * @return success or exception message
     */
    @WebMethod
    @Path("/removeMemberFromAuthzGroup")
    @Produces("text/plain")
    @GET
    public String removeMemberFromAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            String userid = userDirectoryService.getUserByEid(eid).getId();
            authzgroup.removeMember(userid);
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS removeMemberFromAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove all users from an authgroup
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup to remove the users from
     * @return success or exception message
     */
    @WebMethod
    @Path("/removeAllMembersFromAuthzGroup")
    @Produces("text/plain")
    @GET
    public String removeAllMembersFromAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup realmEdit = authzGroupService.getAuthzGroup(authzgroupid);
            realmEdit.removeMembers();
            authzGroupService.save(realmEdit);

        } catch (Exception e) {
            log.error("WS removeAllMembersFromAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Set the role that allows maintenance on the given authgroup
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup to edit
     * @param roleid       the id of the role to to set
     * @return success or exception message
     * <p/>
     * Note: This web service has been modified, see SAK-15334
     */
    @WebMethod
    @Path("/setRoleForAuthzGroupMaintenance")
    @Produces("text/plain")
    @GET
    public String setRoleForAuthzGroupMaintenance(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid) {
        Session session = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);

            //check Role exists
            Role role = authzgroup.getRole(roleid);
            if (role == null) {
                log.warn("WS setRoleForAuthzGroupMaintenance(): authzgroup: " + authzgroupid + " does not contain role: " + roleid);
                return "WS setRoleForAuthzGroupMaintenance(): authzgroup: " + authzgroupid + " does not contain role: " + roleid;
            }

            authzgroup.setMaintainRole(roleid);
            authzGroupService.save(authzgroup);

        } catch (Exception e) {
            log.error("WS setRoleForAuthzGroupMaintenance(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Add a user to a site with a given role
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to add the user to
     * @param eid       the login username (ie jsmith26) of the user you want to add to the site
     * @param roleid    the id of the role to to give the user in the site
     * @return success or exception message
     * <p/>
     * TODO: fix for if the role doesn't exist in the site, it is still returning success - SAK-15334
     */
    @WebMethod
    @Path("/addMemberToSiteWithRole")
    @Produces("text/plain")
    @GET
    public String addMemberToSiteWithRole(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid) {
        Session session = establishSession(sessionid);

        try {
            Site site = siteService.getSite(siteid);
            String userid = userDirectoryService.getUserByEid(eid).getId();
            site.addMember(userid, roleid, true, false);
            siteService.saveSiteMembership(site);

            List<UserAuditEntry> userAuditList = Collections.singletonList(UserAuditEntry.of(siteid, userid, roleid,
                    UserAuditService.USER_AUDIT_ACTION_ADD, userAuditRegistration.getDatabaseSourceKey(),
                    userDirectoryService.getCurrentUser().getId()));
            userAuditService.addToUserAuditing(userAuditList);
        } catch (Exception e) {
            log.error("WS addMemberToSiteWithRole(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Add a user to a site with a given role
     *
     * @param 	sessionid 	the id of a valid session
     * @param 	siteid 		the id of the site to add the user to
     * @param 	eids		the login usernames (ie jsmith26) separated by commas of the user you want to add to the site
     * @param 	roleid		the id of the role to to give the user in the site
     * @return				success or exception message
     *
     * TODO: fix for if the role doesn't exist in the site, it is still returning success - SAK-15334
     */
    @WebMethod
    @Path("/addMemberToSiteWithRoleBatch")
    @Produces("text/plain")
    @GET
    public String addMemberToSiteWithRoleBatch(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "eids", partName = "eids") @QueryParam("eids") String eids,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid) {

        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("NonSuperUser trying to addMemberToSiteWithRoleBatch: " + session.getUserId());
            throw new RuntimeException("NonSuperUser trying to addMemberToSiteWithRoleBatch: " + session.getUserId());
        }

        try {
            Site site = siteService.getSite(siteid);
            List<String> eidsList = Arrays.asList(eids.split(","));
            List<UserAuditEntry> userAuditList = new ArrayList<UserAuditEntry>();
            for (String eid : eidsList) {
                String userid = userDirectoryService.getUserByEid(eid).getId();
                site.addMember(userid,roleid,true,false);
                userAuditList.add(UserAuditEntry.of(siteid, userid, roleid, UserAuditService.USER_AUDIT_ACTION_ADD,
                        userAuditRegistration.getDatabaseSourceKey(), userDirectoryService.getCurrentUser().getId()));
            }
            siteService.save(site);
            if (!userAuditList.isEmpty())
            {
                userAuditService.addToUserAuditing(userAuditList);
            }
        }
        catch (Exception e) {
            log.error("WS addMemberToSiteWithRoleBatch(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Create a new site
     *
     * @param sessionid   the id of a valid session
     * @param siteid      the id of the new site (ie test123)
     * @param title       the title of the new site
     * @param description the full description for the new site
     * @param shortdesc   the short description for the new site
     * @param iconurl     the url to an icon for the site (on the default skin should not be more than 100px wide)
     * @param infourl     the url to a page of information about the site (this is added to the Site Information portlet)
     * @param joinable    should this site be joinable?
     * @param joinerrole  if joinable, the role to assign users that join this site
     * @param published   should this site be made available to participants of the site now?
     * @param publicview  should this site be shown on the public list of sites?
     * @param skin        the id of the skin for this site, from the list in /library/skin/SKIN
     * @param type        the type of site ie project, course, etc, or any type defined as !site.template.TYPE. If blank will inherit !site.template roles/permissions
     * @return success or exception message
     * <p/>
     * Note that this will create an empty site with no tools. If you would like to create a site from a template, ie inherit its tool structure (not content), see copySite()
     */
    @WebMethod
    @Path("/addNewSite")
    @Produces("text/plain")
    @GET
    public String addNewSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "title", partName = "title") @QueryParam("title") String title,
            @WebParam(name = "description", partName = "description") @QueryParam("description") String description,
            @WebParam(name = "shortdesc", partName = "shortdesc") @QueryParam("shortdesc") String shortdesc,
            @WebParam(name = "iconurl", partName = "iconurl") @QueryParam("iconurl") String iconurl,
            @WebParam(name = "infourl", partName = "infourl") @QueryParam("infourl") String infourl,
            @WebParam(name = "joinable", partName = "joinable") @QueryParam("joinable") boolean joinable,
            @WebParam(name = "joinerrole", partName = "joinerrole") @QueryParam("joinerrole") String joinerrole,
            @WebParam(name = "published", partName = "published") @QueryParam("published") boolean published,
            @WebParam(name = "publicview", partName = "publicview") @QueryParam("publicview") boolean publicview,
            @WebParam(name = "skin", partName = "skin") @QueryParam("skin") String skin,
            @WebParam(name = "type", partName = "type") @QueryParam("type") String type) {
        Session session = establishSession(sessionid);

        try {

            // check description
            if (description != null) {
                StringBuilder alertMsg = new StringBuilder();
                description = formattedText.processFormattedText(description, alertMsg);
                if (description == null) {
                    throw new RuntimeException("Site description markup rejected: " + alertMsg.toString());
                }
            }

            Site siteEdit = null;
            siteEdit = siteService.addSite(siteid, type);
            siteEdit.setTitle(title);
            siteEdit.setDescription(description);
            siteEdit.setShortDescription(shortdesc);
            siteEdit.setIconUrl(iconurl);
            siteEdit.setInfoUrl(infourl);
            siteEdit.setJoinable(joinable);
            siteEdit.setJoinerRole(joinerrole);
            siteEdit.setPublished(published);
            siteEdit.setPubView(publicview);
            siteEdit.setSkin(skin);
            siteEdit.setType(type);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS addNewSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to remove
     * @return success or exception message
     */
    @WebMethod
    @Path("/removeSite")
    @Produces("text/plain")
    @GET
    public String removeSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            siteService.removeSite(siteEdit);

        } catch (Exception e) {
            log.error("WS removeSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Create a new site based on another site. This will copy its tool structure, but not its content
     *
     * @param sessionid    the id of a valid session
     * @param siteidtocopy the id of the site to base this new site on
     * @param newsiteid    the id of the new site (ie test123)
     * @param title        the title of the new site
     * @param description  the full description for the new site
     * @param shortdesc    the short description for the new site
     * @param iconurl      the url to an icon for the site (on the default skin should not be more than 100px wide)
     * @param infourl      the url to a page of information about the site (this is added to the Site Information portlet)
     * @param joinable     should this site be joinable?
     * @param joinerrole   if joinable, the role to assign users that join this site
     * @param published    should this site be made available to participants of the site now?
     * @param publicview   should this site be shown on the public list of sites?
     * @param skin         the id of the skin for this site, from the list in /library/skin/SKIN
     * @param type         the type of site ie project, course, etc, or any type defined as !site.template.TYPE. If blank will inherit !site.template roles/permissions
     * @return success or exception message
     */
    @WebMethod
    @Path("/copySite")
    @Produces("text/plain")
    @GET
    public String copySite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteidtocopy", partName = "siteidtocopy") @QueryParam("siteidtocopy") String siteidtocopy,
            @WebParam(name = "newsiteid", partName = "newsiteid") @QueryParam("newsiteid") String newsiteid,
            @WebParam(name = "title", partName = "title") @QueryParam("title") String title,
            @WebParam(name = "description", partName = "description") @QueryParam("description") String description,
            @WebParam(name = "shortdesc", partName = "shortdesc") @QueryParam("shortdesc") String shortdesc,
            @WebParam(name = "iconurl", partName = "iconurl") @QueryParam("iconurl") String iconurl,
            @WebParam(name = "infourl", partName = "infourl") @QueryParam("infourl") String infourl,
            @WebParam(name = "joinable", partName = "joinable") @QueryParam("joinable") boolean joinable,
            @WebParam(name = "joinerrole", partName = "joinerrole") @QueryParam("joinerrole") String joinerrole,
            @WebParam(name = "published", partName = "published") @QueryParam("published") boolean published,
            @WebParam(name = "publicview", partName = "publicview") @QueryParam("publicview") boolean publicview,
            @WebParam(name = "skin", partName = "skin") @QueryParam("skin") String skin,
            @WebParam(name = "type", partName = "type") @QueryParam("type") String type) {
        Session session = establishSession(sessionid);

        try {

            Site site = siteService.getSite(siteidtocopy);

            // If not admin, check maintainer membership in the source site
            if (!securityService.isSuperUser(session.getUserId()) &&
                    !securityService.unlock(SiteService.SECURE_UPDATE_SITE, site.getReference())) {
                log.warn("WS copySite(): Permission denied. Must be super user to copy a site in which you are not a maintainer.");
                throw new RuntimeException("WS copySite(): Permission denied. Must be super user to copy a site in which you are not a maintainer.");
            }

            // check description
	    if (description != null) {
                StringBuilder alertMsg = new StringBuilder();
                description = formattedText.processFormattedText(description, alertMsg);
                if (description == null) {
                    throw new RuntimeException("Site description markup rejected: " + alertMsg.toString());
                }
	    } 

            Site siteEdit = siteService.addSite(newsiteid, site);
            siteEdit.setTitle(title);
            siteEdit.setDescription(description);
            siteEdit.setShortDescription(shortdesc);
            siteEdit.setIconUrl(iconurl);
            siteEdit.setInfoUrl(infourl);
            siteEdit.setJoinable(joinable);
            siteEdit.setJoinerRole(joinerrole);
            siteEdit.setPublished(published);
            siteEdit.setPubView(publicview);
            siteEdit.setSkin(skin);
            siteEdit.setType(type);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS copySite(): " + e.getClass().getName() + " : " + e.getMessage());
	    e.printStackTrace();
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Create a new page in a site. A page holds one or more tools and is shown in the main navigation section. You will still need to add tools to this page.
     *
     * @param sessionid  the id of a valid session
     * @param siteid     the id of the site to add the page to
     * @param pagetitle  the title of the new page
     * @param pagelayout single or double column (0 or 1). Any other value will revert to 0.
     * @return success or exception message
     */
    @WebMethod
    @Path("/addNewPageToSite")
    @Produces("text/plain")
    @GET
    public String addNewPageToSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle,
            @WebParam(name = "pagelayout", partName = "pagelayout") @QueryParam("pagelayout") int pagelayout) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = null;
            SitePage sitePageEdit = null;
            siteEdit = siteService.getSite(siteid);
            sitePageEdit = siteEdit.addPage();
            sitePageEdit.setTitle(pagetitle);
            sitePageEdit.setLayout(pagelayout);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS addNewPageToSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Remove a page from a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to remove the page from
     * @param pagetitle the title of the page to remove
     * @return success or exception message
     * <p/>
     * TODO: fix for if the page title is blank it removes nothing and is still returning success - SAK-15334
     * TODO: fix for ConcurrentModficationException being thrown - SAK-15337. Is this because it removes via pagetitle but can allow multiple page titles of the same name?
     */
    @WebMethod
    @Path("/removePageFromSite")
    @Produces("text/plain")
    @GET
    public String removePageFromSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            ArrayList remPages = new ArrayList();
            List pageEdits = siteEdit.getPages();
            for (Iterator i = pageEdits.iterator(); i.hasNext(); ) {
                SitePage pageEdit = (SitePage) i.next();
                if (pageEdit.getTitle().equals(pagetitle)) {
                    remPages.add(pageEdit);
                }
            }

            for (Iterator i = remPages.iterator(); i.hasNext(); ) {
                SitePage pageEdit = (SitePage) i.next();
                siteEdit.removePage(pageEdit);
            }

            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS removePageFromSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Add a new tool to a page in a site
     *
     * @param sessionid   the id of a valid session
     * @param siteid      the id of the site to add the page to
     * @param pagetitle   the title of the page to add the tool to
     * @param tooltitle   the title of the new tool (ie Resources)
     * @param toolid      the id of the new tool (ie sakai.resources)
     * @param layouthints where on the page this tool should be added, in 'row, col' and 0 based, ie first column, first tool='0,0'; Second column third tool = '1,2'
     * @return success or exception message
     * <p/>
     * TODO: fix for if any values (except sessionid and siteid) are blank or invalid, it is still returning success - SAK-15334
     */
    @WebMethod
    @Path("/addNewToolToPage")
    @Produces("text/plain")
    @GET
    public String addNewToolToPage(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle,
            @WebParam(name = "tooltitle", partName = "tooltitle") @QueryParam("tooltitle") String tooltitle,
            @WebParam(name = "toolid", partName = "toolid") @QueryParam("toolid") String toolid,
            @WebParam(name = "layouthints", partName = "layouthints") @QueryParam("layouthints") String layouthints) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = siteService.getSite(siteid);

            // Check that the tool is visible (not stealthed) and available for this site type (category)
            if (!securityService.isSuperUser(session.getUserId())) {

                Set categories = new HashSet<String>();
                Set<Tool> visibleTools = toolManager.findTools(categories, null);

                boolean toolVisible = false;
                for (Tool tool : visibleTools) {
                    if (tool.getId().equals(toolid)) {
                        toolVisible = true;
                    }
                }

                if (!toolVisible) {
                    log.warn("WS addNewToolToPage(): Permission denied. Must be super user to add a stealthed tool to a site.");
                    throw new RuntimeException("WS addNewToolToPage(): Permission denied. Must be super user to add a stealthed tool to a site.");
                }

                categories.add(siteEdit.getType());
                Set<Tool> availableTools = toolManager.findTools(categories, null);

                boolean toolAvailable = false;
                for (Tool tool : availableTools) {
                    if (tool.getId().equals(toolid)) {
                        toolAvailable = true;
                    }
                }

                if (!toolAvailable) {
                    log.warn("WS addNewToolToPage(): Permission denied. Must be super user to add a tool which is not available for this site type.");
                    throw new RuntimeException("WS addNewToolToPage(): Permission denied. Must be super user to add a tool which is not available for this site type.");
                }
            }

            List pageEdits = siteEdit.getPages();
            for (Iterator i = pageEdits.iterator(); i.hasNext(); ) {
                SitePage pageEdit = (SitePage) i.next();
                if (pageEdit.getTitle().equals(pagetitle)) {
                    ToolConfiguration tool = pageEdit.addTool();
                    Tool t = tool.getTool();

                    tool.setTool(toolid, toolManager.getTool(toolid));
                    tool.setTitle(tooltitle);
                    //toolEdit.setTitle(tooltitle);
                    //toolEdit.setToolId(toolid);
                    tool.setLayoutHints(layouthints);
                }
            }
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS addNewToolToPage(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Add a property to a tool on a page in a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to add the page to
     * @param pagetitle the title of the page the tool exists in
     * @param tooltitle the title of the tool to add the property to
     * @param propname  the name of the property
     * @param propvalue the value of the property
     * @return success or exception message
     * <p/>
     * TODO: fix for if any values (except sessionid and siteid) are blank or invalid, it is still returning success - SAK-15334
     */
    @WebMethod
    @Path("/addConfigPropertyToTool")
    @Produces("text/plain")
    @GET
    public String addConfigPropertyToTool(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle,
            @WebParam(name = "tooltitle", partName = "tooltitle") @QueryParam("tooltitle") String tooltitle,
            @WebParam(name = "propname", partName = "propname") @QueryParam("propname") String propname,
            @WebParam(name = "propvalue", partName = "propvalue") @QueryParam("propvalue") String propvalue) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = siteService.getSite(siteid);
            List pageEdits = siteEdit.getPages();
            for (Iterator i = pageEdits.iterator(); i.hasNext(); ) {
                SitePage pageEdit = (SitePage) i.next();
                if (pageEdit.getTitle().equals(pagetitle)) {
                    List toolEdits = pageEdit.getTools();
                    for (Iterator j = toolEdits.iterator(); j.hasNext(); ) {
                        ToolConfiguration tool = (ToolConfiguration) j.next();
                        Tool t = tool.getTool();
                        if (tool.getTitle().equals(tooltitle)) {
                            Properties propsedit = tool.getPlacementConfig();
                            propsedit.setProperty(propname, propvalue);
                        }
                    }
                }
            }
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS addConfigPropertyToTool(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Add a property to a page in a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to add the page to
     * @param pagetitle the title of the page the tool exists in
     * @param propname  the name of the property
     * @param propvalue the value of the property
     * @return success or exception message
     * <p/>
     * TODO: fix for if any values (except sessionid and siteid) are blank or invalid, it is still returning success - SAK-15334
     */
    @WebMethod
    @Path("/addConfigPropertyToPage")
    @Produces("text/plain")
    @GET
    public String addConfigPropertyToPage(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle,
            @WebParam(name = "propname", partName = "propname") @QueryParam("propname") String propname,
            @WebParam(name = "propvalue", partName = "propvalue") @QueryParam("propvalue") String propvalue) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = siteService.getSite(siteid);
            List pageEdits = siteEdit.getPages();
            for (Iterator i = pageEdits.iterator(); i.hasNext(); ) {
                SitePage pageEdit = (SitePage) i.next();
                if (pageEdit.getTitle().equals(pagetitle)) {
                    ResourcePropertiesEdit propsedit = pageEdit.getPropertiesEdit();
                    propsedit.addProperty(propname, propvalue); // is_home_page = true
                }
            }
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS addConfigPropertyToPage(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Check if a user exists (either as an account in Sakai or in any external provider)
     *
     * @param sessionid the id of a valid session
     * @param eid       the login username (ie jsmith26) of the user to check for
     * @return true/false
     */
    @WebMethod
    @Path("/checkForUser")
    @Produces("text/plain")
    @GET
    public boolean checkForUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {
        Session s = establishSession(sessionid);

        try {
            User u = null;
            String userid = userDirectoryService.getUserByEid(eid).getId();
            u = userDirectoryService.getUser(userid);
            if (u != null) {
                return true;
            } else {
                return false;
            }
        } catch (Exception e) {
            log.error("WS checkForUser(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }

    /**
     * Check if a site exists
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to check for
     * @return true/false
     */
    @WebMethod
    @Path("/checkForSite")
    @Produces("text/plain")
    @GET
    public boolean checkForSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {
        Session s = establishSession(sessionid);

        try {
            Site site = null;
            site = siteService.getSite(siteid);
            if (site != null) {
                return true;
            } else {
                return false;
            }
        } catch (Exception e) {
            log.error("WS checkForSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }

    /**
     * Check if a user exists in the authzgroup (or site) with the given role
     *
     * @param sessionid    the id of a valid session
     * @param eid          the login username (ie jsmith26) of the user to check for
     * @param authzgroupid the id of the authzgroup to check in. If this is a site it should be of the form /site/SITEID
     * @param role         the id of the role for the user in the site
     * @return true/false
     */
    @WebMethod
    @Path("/checkForMemberInAuthzGroupWithRole")
    @Produces("text/plain")
    @GET
    public boolean checkForMemberInAuthzGroupWithRole(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "role", partName = "role") @QueryParam("role") String role) {
        Session s = establishSession(sessionid);

        if (ADMIN_SITE_REALM.equalsIgnoreCase(authzgroupid) && !securityService.isSuperUser(s.getUserId())) {
            log.warn("WS checkForMemberInAuthzGroupWithRole(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS checkForMemberInAuthzGroupWithRole(): Permission denied. Restricted to super users.");
        }

        try {
            AuthzGroup authzgroup = null;
            authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            if (authzgroup == null) {
                return false;
            } else {
                String userid = userDirectoryService.getUserByEid(eid).getId();
                return authzgroup.hasRole(userid, role);
            }
        } catch (Exception e) {
            log.error("WS checkForMemberInAuthzGroupWithRole(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }

    /**
     * Return XML document listing all sites user has read or write access based on their session id.
     *
     * @param sessionid the session id of a user who's list of sites you want to retrieve
     * @return xml or an empty list <list/>. The return XML format is below:
     * <list>
     * <item>
     * <siteId>!admin</siteId>
     * <siteTitle>Administration Workspace</siteTitle>
     * </item>
     * <item>
     * ...
     * </item>
     * ...
     * </list>
     */
    @WebMethod
    @Path("/getSitesCurrentUserCanAccess")
    @Produces("text/plain")
    @GET
    public String getSitesCurrentUserCanAccess(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid) {
        Session s = establishSession(sessionid);

        try {
            List allSites = siteService.getSites(SelectionType.ACCESS, null, null,
                    null, SortType.TITLE_ASC, null);
            List moreSites = siteService.getSites(SelectionType.UPDATE, null, null,
                    null, SortType.TITLE_ASC, null);

            if ((allSites == null || moreSites == null) || (allSites.size() == 0 && moreSites.size() == 0)) {
                return "<list/>";
            }

            // Remove duplicates and combine two lists
            allSites.removeAll(moreSites);
            allSites.addAll(moreSites);

            return getSiteListXml(allSites);
            
        } catch (Exception e) {
            log.error("WS getSitesCurrentUserCanAccess(): " + e.getClass().getName() + " : " + e.getMessage());
            return "<exception/>";
        }
    }

    /**
     * Return XML document listing all sites the given user has read or write access to.
     *
     * @param sessionid the session id of a super user
     * @param eid    eid (eg jsmith26) if the user you want the list for
     * @return
     * @		if not super user or any other error occurs from main method
     */
    @WebMethod
    @Path("/getSitesUserCanAccess")
    @Produces("text/plain")
    @GET
    public String getSitesUserCanAccess(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {

        //get a session for the other user, reuse if possible
        String newsessionid = getSessionForUser(sessionid, eid, true);

        //might be an exception that was returned, so check session is valid.
        Session session = establishSession(newsessionid);

        //ok, so hand over to main method to get the list for us
        return getSitesCurrentUserCanAccess(newsessionid);

    }

    /**
     * Return XML document listing all sites user has read or write access based on their session id, including My Workspace sites
     *
     * @param sessionid the session id of a user who's list of sites you want to retrieve
     * @return xml or an empty list <list/>. The return XML format is below:
     * <list>
     * <item>
     * <siteId>!admin</siteId>
     * <siteTitle>Administration Workspace</siteTitle>
     * </item>
     * <item>
     * ...
     * </item>
     * ...
     * </list>
     */

    @WebMethod
    @Path("/getAllSitesForCurrentUser")
    @Produces("text/plain")
    @GET
    public String getAllSitesForCurrentUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid) {
        Session s = establishSession(sessionid);

        try {
            List<Site> allSites = siteService.getSites(SelectionType.ACCESS, null, null, null, SortType.TITLE_ASC, null);
            List<Site> moreSites = siteService.getSites(SelectionType.UPDATE, null, null, null, SortType.TITLE_ASC, null);

            // Remove duplicates and combine
            allSites.removeAll(moreSites);
            allSites.addAll(moreSites);

            try {
                Site myWorkspace = siteService.getSiteVisit(siteService.getUserSiteId(s.getUserId()));
                allSites.add(myWorkspace);
            } catch (Exception e) {
                log.error("WS getAllSitesForCurrentUser(): cannot add My Workspace site: " + e.getClass().getName() + " : " + e.getMessage());
            }

            if (allSites == null || (allSites.size() == 0)) {
                return "<list/>";
            }

            return this.getSiteListXml(allSites);
        } catch (Exception e) {
            log.error("WS getAllSitesForCurrentUser(): " + e.getClass().getName() + " : " + e.getMessage());
            return "<exception/>";
        }
    }


    /**
     * Return XML document listing all sites user has read or write access based on their session id, including My Workspace sites
     *
     * @param sessionid the session id of a super user
     * @param eid    eid (eg jsmith26) if the user you want the list for
     * @return
     * @		if not super user or any other error occurs from main method
     */
    @WebMethod
    @Path("/getAllSitesForUser")
    @Produces("text/plain")
    @GET
    public String getAllSitesForUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {

        //get a session for the other user, reuse if possible
        String newsessionid = getSessionForUser(sessionid, eid, true);

        //might be an exception that was returned, so check session is valid.
        Session session = establishSession(newsessionid);

        //ok, so hand over to main method to get the list for us
        return getAllSitesForCurrentUser(newsessionid);
    }


    /**
     * Get a site's title
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want the title of
     * @return title of the site or string containing error
     * @
     */
    @WebMethod
    @Path("/getSiteTitle")
    @Produces("text/plain")
    @GET
    public String getSiteTitle(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {

        Session s = establishSession(sessionid);

        String siteTitle = "";

        try {
            Site site = siteService.getSite(siteid);
            siteTitle = site.getTitle();
        } catch (Exception e) {
            log.error("WS getSiteTitle(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }

        return siteTitle;
    }

    /**
     * Get a site's description
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want the description of
     * @return description of the site or string containing error
     * @throws RuntimeException
     */

    @WebMethod
    @Path("/getSiteDescription")
    @Produces("text/plain")
    @GET
    public String getSiteDescription(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {

        Session s = establishSession(sessionid);

        String siteDescription = "";

        try {
            Site site = siteService.getSite(siteid);
            siteDescription = site.getDescription();
        } catch (Exception e) {
            log.error("WS getSiteDescription(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }

        return siteDescription;
    }


    /**
     * Get a site's skin
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want the skin of
     * @return description of the site or string containing error
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/getSiteSkin")
    @Produces("text/plain")
    @GET
    public String getSiteSkin(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {

        Session s = establishSession(sessionid);

        String siteSkin = "";

        try {
            Site site = siteService.getSite(siteid);
            siteSkin = site.getSkin();
        } catch (Exception e) {
            log.error("WS getSiteSkin(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }

        return siteSkin;
    }


    /**
     * Get a site's joinable status
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want the joinable status of
     * @return true if joinable, false if not or error (and logs any errors)
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/isSiteJoinable")
    @Produces("text/plain")
    @GET
    public boolean isSiteJoinable(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {
        Session s = establishSession(sessionid);

        try {
            Site site = siteService.getSite(siteid);
            if (site.isJoinable()) {
                return true;
            } else {
                return false;
            }
        } catch (Exception e) {
            log.error("WS isSiteJoinable(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }


    /**
     * Change the title of a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want to change the title of
     * @param title     the new title
     * @return success or string containing error
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeSiteTitle")
    @Produces("text/plain")
    @GET
    public String changeSiteTitle(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "title", partName = "title") @QueryParam("title") String title) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            siteEdit.setTitle(title);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS changeSiteTitle(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Change the skin of a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want to change the skin of
     * @param skin      the new skin value (make sure its in /library/skin/<yourskin>)
     * @return success or string containing error
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeSiteSkin")
    @Produces("text/plain")
    @GET
    public String changeSiteSkin(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "skin", partName = "skin") @QueryParam("skin") String skin) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            siteEdit.setSkin(skin);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS changeSiteSkin(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Make a site joinable or not, depending on the params sent
     *
     * @param sessionid  the id of a valid session
     * @param siteid     the id of the site you want to change the status of
     * @param joinable   boolean if its joinable or not
     * @param joinerrole the role that users who join the site will be given
     * @param @WebMethod publicview        boolean if the site is to be public or not. if its joinable it should probably be public so people can find it, but if its public it doesnt necessarily need to be joinable.
     * @return success or string containing error
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeSiteJoinable")
    @Produces("text/plain")
    @GET
    public String changeSiteJoinable(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "joinable", partName = "joinable") @QueryParam("joinable") boolean joinable,
            @WebParam(name = "joinerrole", partName = "joinerrole") @QueryParam("joinerrole") String joinerrole,
            @WebParam(name = "publicview", partName = "publicview") @QueryParam("publicview") boolean publicview) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            siteEdit.setJoinable(joinable);
            siteEdit.setJoinerRole(joinerrole);
            siteEdit.setPubView(publicview);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS changeSiteJoinable(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Change the icon of a site (top left hand corner of site)
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want to change the icon of
     * @param iconurl   the new icon value ( @WebMethod publically accessible url - suggest its located in Resources for the site or another  @WebMethod public location)
     * @return success or string containing error
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeSiteIconUrl")
    @Produces("text/plain")
    @GET
    public String changeSiteIconUrl(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "iconurl", partName = "iconurl") @QueryParam("iconurl") String iconurl) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            siteEdit.setIconUrl(iconurl);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS changeSiteIconUrl(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Change the description of a site
     *
     * @param sessionid   the id of a valid session
     * @param siteid      the id of the site you want to change the title of
     * @param description the new description
     * @return success or string containing error
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeSiteDescription")
    @Produces("text/plain")
    @GET
    public String changeSiteDescription(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "description", partName = "description") @QueryParam("description") String description) {
        Session session = establishSession(sessionid);

        try {

            // check description
            if (description != null) {
                StringBuilder alertMsg = new StringBuilder();
                description = formattedText.processFormattedText(description, alertMsg);
                if (description == null) {
                    throw new RuntimeException("Site description markup rejected: " + alertMsg.toString());
                }
            }

            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            siteEdit.setDescription(description);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS changeSiteDescription(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Get a custom property of a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want to get the property from
     * @param propname  the name of the property you want
     * @return the property or blank if not found/property is blank
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/getSiteProperty")
    @Produces("text/plain")
    @GET
    public String getSiteProperty(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "propname", partName = "propname") @QueryParam("propname") String propname) {
        Session session = establishSession(sessionid);

        try {
            //get site handle
            Site site = siteService.getSite(siteid);

            //get list of properties for this site
            ResourceProperties props = site.getProperties();

            //get the property that we wanted, as a string. this wont return multi valued ones
            //would need to use getPropertyList() for that, but then need to return XML since its a list.
            String propvalue = props.getProperty(propname);
            return propvalue;

        } catch (Exception e) {
            log.error("WS getSiteProperty(): " + e.getClass().getName() + " : " + e.getMessage());
            return "";
        }
    }


    /**
     * Set a custom property for a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want to set the property for
     * @param propname  the name of the property you want to set
     * @param propvalue the name of the property you want to set
     * @return success if true or exception
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/setSiteProperty")
    @Produces("text/plain")
    @GET
    public String setSiteProperty(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "propname", partName = "propname") @QueryParam("propname") String propname,
            @WebParam(name = "propvalue", partName = "propvalue") @QueryParam("propvalue") String propvalue) {
        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser()) {
            log.warn("WS setSiteProperty(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS setSiteProperty(): Permission denied. Restricted to super users.");
        }

        try {
            //get site handle
            Site site = siteService.getSite(siteid);

            //get properties in edit mode
            ResourcePropertiesEdit props = site.getPropertiesEdit();

            //add property
            props.addProperty(propname, propvalue);

            //save site
            siteService.save(site);

        } catch (Exception e) {
            log.error("WS setSiteProperty(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Remove a custom property for a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want to remove the property from
     * @param propname  the name of the property you want to remove
     * @return success if true or exception
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/removeSiteProperty")
    @Produces("text/plain")
    @GET
    public String removeSiteProperty(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "propname", partName = "propname") @QueryParam("propname") String propname) {
        Session session = establishSession(sessionid);

        try {
            //get site handle
            Site site = siteService.getSite(siteid);

            //get properties in edit mode
            ResourcePropertiesEdit props = site.getPropertiesEdit();

            //remove property
            //if the property doesn't exist it will still return success. this is fine.
            props.removeProperty(propname);

            //save site
            siteService.save(site);

        } catch (Exception e) {
            log.error("WS removeSiteProperty(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Check if a role exists in a given authzgroup
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup you want to check
     * @param roleid       the id of the role you want to check for
     * @return true/false
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/checkForRoleInAuthzGroup")
    @Produces("text/plain")
    @GET
    public boolean checkForRoleInAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid) {
        Session session = establishSession(sessionid);

        try {
            //open authzgroup
            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);

            //see if we can get the role in this authzgroup. will either return the Role, or null
            Role role = authzgroup.getRole(roleid);
            if (role != null) {
                return true;
            }
            return false;

        } catch (Exception e) {
            log.error("WS checkForRoleInAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }


    /**
     * Check if a given authzgroup lacks roles
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup you want to check
     * @return true/false
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/checkForEmptyRolesInAuthzGroup")
    @Produces("text/plain")
    @GET
    public boolean checkForEmptyRolesInAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid) {
        Session session = establishSession(sessionid);

        try {
            //open authzgroup
            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);

            boolean roleEmpty = authzgroup.isEmpty();
            return roleEmpty;

        } catch (Exception e) {
            log.error("WS checkForEmptyRolesInAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }


    /**
     * Search all the users that match this criteria in id or email, first or last name, returning
     * a subset of records within the record range given (sorted by sort name).
     * As of September 2008, the Sakai API that does the searching is not searching provided users
     * nor limiting the returned results (ie first and last are ignored)
     * <p/>
     * This web service is returning everything it receives correctly though, so when
     * userDirectoryService.searchUsers() is amended, this will be even more complete.
     * <p/>
     * See: SAK-6792 and SAK-14268 for the relevant JIRA tickets.
     *
     * @param sessionid the id of a valid session
     * @param criteria  the search criteria.
     * @param first     the first record position to return.
     * @param last      the last record position to return.
     * @return xml doc of list of records
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/searchForUsers")
    @Produces("text/plain")
    @GET
    public String searchForUsers(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "criteria", partName = "criteria") @QueryParam("criteria") String criteria,
            @WebParam(name = "first", partName = "first") @QueryParam("first") int first,
            @WebParam(name = "last", partName = "last") @QueryParam("last") int last) {
        Session session = establishSession(sessionid);


        try {

            //validate input
            if (("").equals(criteria)) {
                log.warn("WS searchForUsers(): no search criteria");
                return "<exception/>";
            }

            if (first == 0 || last == 0) {
                log.warn("WS searchForUsers(): invalid ranges");
                return "<exception/>";
            }


            List users = userDirectoryService.searchUsers(criteria, first, last);
            List externalUsers = userDirectoryService.searchExternalUsers(criteria, first, last);
            users.addAll(externalUsers);

            Document dom = Xml.createDocument();
            Node list = dom.createElement("list");
            dom.appendChild(list);


            for (Iterator i = users.iterator(); i.hasNext(); ) {
                User user = (User) i.next();

                try {

                    Node userNode = dom.createElement("user");

                    Node userId = dom.createElement("id");
                    userId.appendChild(dom.createTextNode(user.getId()));

                    Node userEid = dom.createElement("eid");
                    userEid.appendChild(dom.createTextNode(user.getEid()));

                    Node userName = dom.createElement("name");
                    userName.appendChild(dom.createTextNode(user.getDisplayName()));

                    Node userEmail = dom.createElement("email");
                    userEmail.appendChild(dom.createTextNode(user.getEmail()));

                    userNode.appendChild(userId);
                    userNode.appendChild(userEid);
                    userNode.appendChild(userName);
                    userNode.appendChild(userEmail);
                    list.appendChild(userNode);

                } catch (Exception e) {
                    //log this error and continue to the next user, otherwise we get nothing
                    log.warn("WS searchForUsers(): " + e.getClass().getName() + " : " + e.getMessage());
                }

            }

            //add total size node (nice attribute to save the end user doing an XSLT count every time)
            Node total = dom.createElement("total");
            total.appendChild(dom.createTextNode(Integer.toString(users.size())));
            list.appendChild(total);

            return Xml.writeDocumentToString(dom);

        } catch (Exception e) {
            log.error("WS searchForUsers(): " + e.getClass().getName() + " : " + e.getMessage());
            return "<exception/>";

        }
    }


    /**
     * Check if an authzgroup exists, similar to checkForSite, but does authzgroup instead
     * (e.g. might be used to check if !site.template exists which checkForSite() cannot do.)
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup you want to check
     * @return true if exists, false if not or error.
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/checkForAuthzGroup")
    @Produces("text/plain")
    @GET
    public boolean checkForAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid) {
        Session s = establishSession(sessionid);

        try {

            AuthzGroup authzgroup = null;
            authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            if (authzgroup != null) {
                return true;
            } else {
                return false;
            }
        } catch (Exception e) {
            log.error("WS checkForAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }


    /**
     * Removes a member from a given site, similar to removeMembeForAuthzGroup but acts on Site directly
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site you want to remove the user from
     * @return success or string containing error
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/removeMemberFromSite")
    @Produces("text/plain")
    @GET
    public String removeMemberFromSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {

        Session session = establishSession(sessionid);

        try {
            Site site = siteService.getSite(siteid);
            String userid = userDirectoryService.getUserByEid(eid).getId();
            List<UserAuditEntry> userAuditList = Collections.singletonList(UserAuditEntry.of(siteid, userid,
                    site.getUserRole(userid).getId(), UserAuditService.USER_AUDIT_ACTION_REMOVE,
                    userAuditRegistration.getDatabaseSourceKey(), userDirectoryService.getCurrentUser().getId()));
            site.removeMember(userid);
            siteService.saveSiteMembership(site);
            userAuditService.addToUserAuditing(userAuditList);
        } catch (Exception e) {
            log.error("WS removeMemberFromSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Removes a member from a given site, similar to removeMembeForAuthzGroup but acts on Site directly and uses a
     * list of users
     *
     * @param	sessionid	the id of a valid session
     * @param	siteid		the id of the site you want to remove the users from
     * @param   eids         comma separated list of users eid
     * @return				success or string containing error
     * @throws	AxisFault
     *
     */
    @Path("/removeMemberFromSiteBatch")
    @Produces("text/plain")
    @GET
    public String removeMemberFromSiteBatch(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "eids", partName = "eid") @QueryParam("eids") String eids) {

        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("NonSuperUser trying to removeMemberFromSiteBatch: " + session.getUserId());
            throw new RuntimeException("NonSuperUser trying to removeMemberFromSiteBatch: " + session.getUserId());
        }

        try {
            Site site = siteService.getSite(siteid);
            List<String> eidsList = Arrays.asList(eids.split(","));
            List<UserAuditEntry> userAuditList = new ArrayList<UserAuditEntry>();
            for (String eid : eidsList) {
                String userid = userDirectoryService.getUserByEid(eid).getId();
                UserAuditEntry userAuditEntry = UserAuditEntry.of(siteid, userid, site.getUserRole(userid).getId(),
                        UserAuditService.USER_AUDIT_ACTION_REMOVE, userAuditRegistration.getDatabaseSourceKey(),
                        userDirectoryService.getCurrentUser().getId());
                site.removeMember(userid);
                userAuditList.add(userAuditEntry);
            }
            siteService.save(site);
            userAuditService.addToUserAuditing(userAuditList);
        } catch (Exception e) {
            log.error("WS removeMemberFromSiteBatch(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Check if a user is in a particular authzgroup
     *
     * @param sessionid    the id of a valid session, generally the admin user
     * @param authzgroupid the id of the authzgroup or site you want to check (if site: /site/SITEID)
     * @param eid          the user eid of the person you want to check
     * @return true if in site, false if not or error.
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/checkForUserInAuthzGroup")
    @Produces("text/plain")
    @GET
    public boolean checkForUserInAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {
        Session s = establishSession(sessionid);

        if (ADMIN_SITE_REALM.equalsIgnoreCase(authzgroupid) && !securityService.isSuperUser(s.getUserId())) {
            log.warn("WS checkForUserInAuthzGroup(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS checkForUserInAuthzGroup(): Permission denied. Restricted to super users.");
        }

        try {
            AuthzGroup azg = authzGroupService.getAuthzGroup(authzgroupid);
            for (Iterator i = azg.getUsers().iterator(); i.hasNext(); ) {
                String id = (String) i.next();
                User user = userDirectoryService.getUser(id);
                if (user.getEid().equals(eid)) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            log.error("WS checkForUserInAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }


    /**
     * Get list of users in an authzgroup with the given role(s)
     *
     * @param sessionid       the id of a valid session
     * @param authzgroupid    the id of the authzgroup, site or group you want to get the users in (if site: /site/SITEID, if group: /site/SITEID/group/GROUPID)
     * @param authzgrouproles the roles that you want to filter on (string with commas as delimiters)
     * @return xml doc of the list of users, display name and roleid
     * @throws RuntimeException returns <exception /> string if exception encountered and logs it
     */
    @WebMethod
    @Path("/getUsersInAuthzGroupWithRole")
    @Produces("text/plain")
    @GET
    public String getUsersInAuthzGroupWithRole(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "authzgrouproles", partName = "authzgrouproles") @QueryParam("authzgrouproles") String authzgrouproles) {

        Session s = establishSession(sessionid);

        if (ADMIN_SITE_REALM.equalsIgnoreCase(authzgroupid) && !securityService.isSuperUser(s.getUserId())) {
            log.warn("WS getUsersInAuthzGroupWithRole(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS getUsersInAuthzGroupWithRole(): Permission denied. Restricted to super users.");
        }

        try {

            AuthzGroup azg = authzGroupService.getAuthzGroup(authzgroupid);

            Document dom = Xml.createDocument();
            Node list = dom.createElement("list");
            dom.appendChild(list);

            //get the authzgroup role(s)
            String[] authzgrouprolesArr = StringUtils.split(authzgrouproles, ',');
            List<String> authzgrouprolesList = Arrays.asList(authzgrouprolesArr);

            //iterate over each role in the list...
            for (Iterator j = authzgrouprolesList.iterator(); j.hasNext(); ) {
                String role = (String) j.next();

                //now get all the users in the authzgroup with this role and add to xml doc
                for (Iterator k = azg.getUsersHasRole(role).iterator(); k.hasNext(); ) {
                    String id = (String) k.next();

                    try {
                        User user = userDirectoryService.getUser(id);
                        Node userNode = dom.createElement("user");
                        Node userId = dom.createElement("id");
                        userId.appendChild(dom.createTextNode(user.getEid()));
                        Node userName = dom.createElement("name");
                        userName.appendChild(dom.createTextNode(user.getDisplayName()));
                        Node userRole = dom.createElement("role");
                        userRole.appendChild(dom.createTextNode(role));

                        userNode.appendChild(userId);
                        userNode.appendChild(userName);
                        userNode.appendChild(userRole);
                        list.appendChild(userNode);

                    } catch (Exception e) {
                        //Exception with this user, log the error, skip this user and continue to the next
                        log.warn("WS getUsersInAuthzGroupWithRole(): error processing user " + id + " : " + e.getClass().getName() + " : " + e.getMessage());
                    }
                }
            }
            return Xml.writeDocumentToString(dom);
        } catch (Exception e) {
            log.error("WS getUsersInAuthzGroupWithRole(): " + e.getClass().getName() + " : " + e.getMessage());
            return "<exception/>";

        }
    }


    /**
     * Gets list of ALL users in an authzgroup
     *
     * @param sessionid    the id of a valid session
     * @param authzgroupid the id of the authzgroup, site or group you want to get the users in (if site: /site/SITEID, if group: /site/SITEID/group/GROUPID)
     * @return xml doc of the list of users, display name and roleid
     * @throws RuntimeException returns <exception /> string if exception encountered
     */
    @WebMethod
    @Path("/getUsersInAuthzGroup")
    @Produces("text/plain")
    @GET
    public String getUsersInAuthzGroup(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid) {

        Session s = establishSession(sessionid);

        if (ADMIN_SITE_REALM.equalsIgnoreCase(authzgroupid) && !securityService.isSuperUser(s.getUserId())) {
            log.warn("WS getUsersInAuthzGroup(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS getUsersInAuthzGroup(): Permission denied. Restricted to super users.");
        }

        try {

            AuthzGroup azg = authzGroupService.getAuthzGroup(authzgroupid);

            Document dom = Xml.createDocument();
            Node list = dom.createElement("list");
            dom.appendChild(list);

            for (Iterator i = azg.getUsers().iterator(); i.hasNext(); ) {
                String id = (String) i.next();
                try {
                    User user = userDirectoryService.getUser(id);

                    //wrapping user node
                    Node userNode = dom.createElement("user");

                    //id child node
                    Node userId = dom.createElement("id");
                    userId.appendChild(dom.createTextNode(user.getEid()));

                    //name child node
                    Node userName = dom.createElement("name");
                    userName.appendChild(dom.createTextNode(user.getDisplayName()));

                    //role child node
                    Node userRole = dom.createElement("role");
                    String role = azg.getUserRole(id).getId();
                    userRole.appendChild(dom.createTextNode(role));

                    //add all clicd nodes into the parent node
                    userNode.appendChild(userId);
                    userNode.appendChild(userName);
                    userNode.appendChild(userRole);
                    list.appendChild(userNode);

                } catch (Exception e) {
                    //Exception with this user, log the error, skip this user and continue to the next
                    log.warn("WS getUsersInAuthzGroup(): error processing user " + id + " : " + e.getClass().getName() + " : " + e.getMessage());
                }
            }
            return Xml.writeDocumentToString(dom);
        } catch (Exception e) {
            log.error("WS getUsersInAuthzGroup(): " + e.getClass().getName() + " : " + e.getMessage());
            return "<exception/>";
        }
    }

   /**
     * Add a new single calendar event
     * 
     * @param sessionid    			the id of a valid session
     * @param sourceSiteId 			the id of the site containing the calendar entries you want copied from
     * @param startTime 			start time in java milliseconds
     * @param endTime		    	end time in java milliseconds
     * @param startIncluded 		to include start in range
     * @param endIncluded 			to include end in range
     * @param displayName 			display name for the calendar
     * @param description			description for the calendar
     * @param type					calendar type (must match defined types)
     * @param location				calendar location
     * @param descriptionFormatted	formatted description
     * @param recurrenceFrequency 	recurrence frequency, must match a recurrence rule defined in RecurrenceRule.java 
     * @param recurrenceInterval	recurrence interval
     * @return success or exception
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/addCalendarEvent")
    @Produces("text/plain")
    @GET
    public String addCalendarEvent(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "sourceSiteId", partName = "sourceSiteId") @QueryParam("sourceSiteId") String sourceSiteId,
            @WebParam(name = "startTime", partName = "startTime") @QueryParam("startTime") long startTime,
            @WebParam(name = "endTime", partName = "endTime") @QueryParam("endTime") long endTime, 
            @WebParam(name = "startIncluded", partName = "startIncluded") @QueryParam("startIncluded") boolean startIncluded,
            @WebParam(name = "endIncluded", partName = "endIncluded") @QueryParam("endIncluded") boolean endIncluded,
            @WebParam(name = "displayName", partName = "displayName") @QueryParam("displayName") String displayName,
            @WebParam(name = "description", partName = "description") @QueryParam("description") String description,
            @WebParam(name = "type", partName = "type") @QueryParam("type") String type,
            @WebParam(name = "location", partName = "location") @QueryParam("location") String location,
            @WebParam(name = "descriptionFormatted", partName = "descriptionFormatted") @QueryParam("descriptionFormatted") String descriptionFormatted,
            @WebParam(name = "recurrenceFrequency", partName = "recurrenceFrequency") @QueryParam("recurrenceFrequency") String recurrenceFrequency,
            @WebParam(name = "recurrenceInterval", partName = "recurrenceInterval") @QueryParam("recurrenceInterval") int recurrenceInterval){

        Session session = establishSession(sessionid);

        //setup source and target calendar strings
        String calId = "/calendar/calendar/" + sourceSiteId + "/main";

        CalendarEdit calendar = null;

    	try {
    		//get calendars
    		calendar = calendarService.editCalendar(calId);

    		CalendarEventEdit cedit = calendar.addEvent();
    		TimeRange timeRange = timeService.newTimeRange(timeService.newTime(startTime), timeService.newTime(endTime), startIncluded, endIncluded);
    		cedit.setRange(timeRange);
    		cedit.setDisplayName(displayName);
    		cedit.setDescription(description);
    		cedit.setType(type);
    		cedit.setLocation(location);
    		cedit.setDescriptionFormatted(descriptionFormatted);
    		if (recurrenceFrequency != null) {
    			RecurrenceRule rule = calendarService.newRecurrence(recurrenceFrequency, recurrenceInterval);
    			cedit.setRecurrenceRule(rule);
    		}
    		calendar.commitEvent(cedit);
    		calendarService.commitCalendar(calendar);

    	} catch (Exception e) {
    		calendarService.cancelCalendar(calendar);
    		log.error("WS addCalendarEvent(): error " + e.getClass().getName() + " : " + e.getMessage());
    		return e.getClass().getName() + " : " + e.getMessage();
    	}
    	return "success";
    }

    /**
     * Copy the calendar events from one site to another
     *
     * @param sessionid    the id of a valid session
     * @param sourceSiteId the id of the site containing the calendar entries you want copied from
     * @param targetSiteId the id of the site you want to copy the calendar entries to
     * @return success or exception
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/copyCalendarEvents")
    @Produces("text/plain")
    @GET
    public String copyCalendarEvents(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "sourceSiteId", partName = "sourceSiteId") @QueryParam("sourceSiteId") String sourceSiteId,
            @WebParam(name = "targetSiteId", partName = "targetSiteId") @QueryParam("targetSiteId") String targetSiteId) {

        Session session = establishSession(sessionid);

        //setup source and target calendar strings
        String calId1 = "/calendar/calendar/" + sourceSiteId + "/main";
        String calId2 = "/calendar/calendar/" + targetSiteId + "/main";

        Calendar calendar1 = null;
        CalendarEdit calendar2 = null;
        try {
            //get calendars
            calendar1 = calendarService.getCalendar(calId1);
            calendar2 = calendarService.editCalendar(calId2);

            //for every event in calendar1, add it to calendar2
            List eventsList = calendar1.getEvents(null, null);

            for (Iterator i = eventsList.iterator(); i.hasNext(); ) {
                CalendarEvent cEvent = (CalendarEvent) i.next();
                CalendarEventEdit cedit = calendar2.addEvent();
                cedit.setRange(cEvent.getRange());
                cedit.setDisplayName(cEvent.getDisplayName());
                cedit.setDescription(cEvent.getDescription());
                cedit.setType(cEvent.getType());
                cedit.setLocation(cEvent.getLocation());
                cedit.setDescriptionFormatted(cEvent.getDescriptionFormatted());
                cedit.setRecurrenceRule(cEvent.getRecurrenceRule());
                calendar2.commitEvent(cedit);
                //log.warn(cEvent.getDisplayName()); 
            }
            //save calendar 2
            calendarService.commitCalendar(calendar2);

        } catch (Exception e) {
            calendarService.cancelCalendar(calendar2);
            log.error("WS copyCalendarEvents(): error " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Get a user's type (for their account)
     *
     * @param sessionid the id of a valid session
     * @param eid    the user eid of the person you want the type for
     * @return type if set or blank
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/getUserType")
    @Produces("text/plain")
    @GET
    public String getUserType(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {
        Session session = establishSession(sessionid);
        try {
            User user = userDirectoryService.getUserByEid(eid);
            return user.getType();
        } catch (Exception e) {
            log.warn("WS getUserType() failed for user: " + eid);
            return "";
        }

    }


    /**
     * Adds a tool to all My Workspace sites
     *
     * @param pagelayout single or double column (0 or 1). Any other value will revert to 0.
     * @param sessionid  the id of a valid session for the admin user
     * @param toolid     the id of the tool you want to add (ie sakai.announcements)
     * @param pagetitle  the title of the page shown in the site navigation
     * @param tooltitle  the title of the tool shown in the main portlet
     * @param position   integer specifying the position within other pages on the site (0 means top, for right at the bottom a large enough number, ie 99)
     * @param popup      boolean for if it should be a popup window or not
     * @return success or exception
     * @throws RuntimeException Sakai properties:
     *                          #specify the list of users to ignore separated by a comma, no spaces. Defaults to 'admin,postmaster'.
     *                          webservice.specialUsers=admin,postmaster
     */
    @WebMethod
    @Path("/addNewToolToAllWorkspaces")
    @Produces("text/plain")
    @GET
    public String addNewToolToAllWorkspaces(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "toolid", partName = "toolid") @QueryParam("toolid") String toolid,
            @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle,
            @WebParam(name = "tooltitle", partName = "tooltitle") @QueryParam("tooltitle") String tooltitle,
            @WebParam(name = "pagelayout", partName = "pagelayout") @QueryParam("pagelayout") int pagelayout,
            @WebParam(name = "position", partName = "position") @QueryParam("position") int position,
            @WebParam(name = "popup", partName = "popup") @QueryParam("popup") boolean popup) {
        Session session = establishSession(sessionid);

        //check that ONLY admin is accessing this	
        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS addNewToolToAllWorkspaces() failed. Restricted to admin users.");
            throw new RuntimeException("WS failed. Restricted to admin users.");
        }

        try {

            //get special users
            String config = serverConfigurationService.getString("webservice.specialUsers", "admin,postmaster");
            String[] items = StringUtils.split(config, ',');
            List<String> specialUsers = Arrays.asList(items);

            //now get all users
            List<String> allUsers = new ArrayList<String>();
            List<User> users = userDirectoryService.getUsers();
            for (Iterator i = users.iterator(); i.hasNext(); ) {
                User user = (User) i.next();
                allUsers.add(user.getId());
            }

            //remove special users
            allUsers.removeAll(specialUsers);

            //now add a page to each site, and the tool to that page
            for (Iterator j = allUsers.iterator(); j.hasNext(); ) {
                String userid = StringUtils.trim((String) j.next());

                log.info("Processing user:" + userid);

                String myWorkspaceId = siteService.getUserSiteId(userid);

                Site siteEdit = null;
                SitePage sitePageEdit = null;

                try {
                    siteEdit = siteService.getSite(myWorkspaceId);
                } catch (IdUnusedException e) {
                    log.error("No workspace for user: " + myWorkspaceId + ", skipping...");
                    continue;
                }

                sitePageEdit = siteEdit.addPage();
                sitePageEdit.setTitle(pagetitle);
                sitePageEdit.setLayout(pagelayout);

                sitePageEdit.setPosition(position);
                sitePageEdit.setPopup(popup);

                ToolConfiguration tool = sitePageEdit.addTool();
                Tool t = tool.getTool();

                tool.setTool(toolid, toolManager.getTool(toolid));
                tool.setTitle(tooltitle);

                siteService.save(siteEdit);
                log.info("Page added for user:" + userid);

            }
            return "success";
        } catch (Exception e) {
            log.error("WS addNewToolToAllWorkspaces(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
    }

    /**
     * Copies a role from one authzgroup to another. Useful for mass population/synchronisation
     * <p/>
     * The sessionid argument must be a valid session for a super user ONLY otherwise it will fail.
     * The authzgroup arguments for sites should start with /site/SITEID, likewise for site groups etc
     *
     * @param sessionid        the sessionid of a valid session for the admin user
     * @param authzgroupid1    the authgroupid of the site you want to copy the role FROM
     * @param authzgroupid2    the authgroupid of the site you want to copy the role TO
     * @param roleid           the id of the role you want to copy
     * @param description      the description of the new role
     * @param removeBeforeSync if synchronising roles, whether or not to remove the functions from the target role before adding the set in. This will
     *                         mean that no additional permissions will remain, if they already exist in that role
     * @return success or RuntimeException
     * @throws RuntimeException if not a super user, if new role cannot be created, if functions differ after the new role is made
     */
    @WebMethod
    @Path("/copyRole2")
    @Produces("text/plain")
    @GET
    public String copyRole2(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid1", partName = "authzgroupid1") @QueryParam("authzgroupid1") String authzgroupid1,
            @WebParam(name = "authzgroupid2", partName = "authzgroupid2") @QueryParam("authzgroupid2") String authzgroupid2,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid,
            @WebParam(name = "description", partName = "description") @QueryParam("description") String description,
            @WebParam(name = "removeBeforeSync", partName = "removeBeforeSync") @QueryParam("removeBeforeSync") boolean removeBeforeSync) {
        Session session = establishSession(sessionid);

        Set existingfunctions;
        Set newfunctions;
        Set existingroles;
        ArrayList existingroleids;
        Iterator iRoles;
        boolean createRole = false;
        Role role2;

        //check that ONLY super user's are accessing this	
        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS copyRole2(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS copyRole(): Permission denied. Restricted to super users.");
        }

        try {
            //open authzgroup1
            AuthzGroup authzgroup1 = authzGroupService.getAuthzGroup(authzgroupid1);
            //get role that we want to copy
            Role role1 = authzgroup1.getRole(roleid);
            //get functions that are in this role
            existingfunctions = role1.getAllowedFunctions();

            log.warn("WS copyRole(): existing functions in role " + roleid + " in " + authzgroupid1 + ": " + new ArrayList(existingfunctions).toString());

            //open authzgroup2
            AuthzGroup authzgroup2 = authzGroupService.getAuthzGroup(authzgroupid2);
            //get roles in authzgroup2
            existingroles = authzgroup2.getRoles();

            existingroleids = new ArrayList();

            //iterate over roles, get the roleId from the role, add to arraylist for checking
            for (iRoles = existingroles.iterator(); iRoles.hasNext(); ) {
                Role existingrole = (Role) iRoles.next();
                existingroleids.add(existingrole.getId());
            }
            log.warn("WS copyRole2(): existing roles in " + authzgroupid2 + ": " + existingroleids.toString());


            //if this roleid exists in the authzgroup already...
            if (existingroleids.contains(roleid)) {
                log.warn("WS copyRole2(): role " + roleid + " exists in " + authzgroupid2 + ". This role will updated.");
            } else {
                log.warn("WS copyRole2(): role " + roleid + " does not exist in " + authzgroupid2 + ". This role will be created.");

                //create this role in authzgroup2
                role2 = authzgroup2.addRole(roleid);
                //save authzgroup change
                authzGroupService.save(authzgroup2);

                //reopen authzgroup2 for checking
                authzgroup2 = authzGroupService.getAuthzGroup(authzgroupid2);

                //check the role was actually created by getting set again and iterating
                existingroles = authzgroup2.getRoles();

                existingroleids = new ArrayList();

                //iterate over roles, get the roleId from the role, add to arraylist for checking
                for (iRoles = existingroles.iterator(); iRoles.hasNext(); ) {
                    Role existingrole = (Role) iRoles.next();
                    existingroleids.add(existingrole.getId());
                }

                log.warn("WS copyRole2(): existing roles in " + authzgroupid2 + " after addition: " + existingroleids.toString());

                //if role now exists, ok, else fault.
                if (existingroleids.contains(roleid)) {
                    log.warn("WS copyRole2(): role " + roleid + " was created in " + authzgroupid2 + ".");
                } else {
                    log.warn("WS copyRole2(): role " + roleid + " could not be created in " + authzgroupid2 + ".");
                    throw new RuntimeException("WS copyRole2(): role " + roleid + " could not be created in " + authzgroupid2 + ".");
                }

            }

            //get this role
            role2 = authzgroup2.getRole(roleid);

            //if removing permissions before syncing (SAK-18019)
            if (removeBeforeSync) {
                role2.disallowAll();
            }

            //add Set of functions to this role
            role2.allowFunctions(existingfunctions);

            //set description
            role2.setDescription(description);

            //save authzgroup change
            authzGroupService.save(authzgroup2);

            //reopen authzgroup2 for checking
            authzgroup2 = authzGroupService.getAuthzGroup(authzgroupid2);

            //get role we want to check
            role2 = authzgroup2.getRole(roleid);
            //get Set of functions that are now in this role
            newfunctions = role2.getAllowedFunctions();

            //compare existingfunctions with newfunctions to see that they match
            if (newfunctions.containsAll(existingfunctions)) {
                log.warn("WS copyRole2(): functions added successfully to role " + roleid + " in " + authzgroupid2 + ".");
            } else {
                log.warn("WS copyRole2(): functions in roles differ after addition.");
                throw new RuntimeException("WS copyRole(): functions in roles differ after addition.");
            }

        } catch (Exception e) {
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Copies a role from one authzgroup to another. Useful for mass population/synchronisation
     * <p/>
     * The sessionid argument must be a valid session for a super user ONLY otherwise it will fail.
     * The authzgroup arguments for sites should start with /site/SITEID, likewise for site groups etc
     *
     * @param sessionid     the sessionid of a valid session for the admin user
     * @param authzgroupid1 the authgroupid of the site you want to copy the role FROM
     * @param authzgroupid2 the authgroupid of the site you want to copy the role TO
     * @param roleid        the id of the role you want to copy
     * @param description   the description of the new role
     * @return success or RuntimeException
     * @throws RuntimeException if not a super user, if new role cannot be created, if functions differ after the new role is made
     */
    @WebMethod
    @Path("/copyRole")
    @Produces("text/plain")
    @GET
    public String copyRole(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid1", partName = "authzgroupid1") @QueryParam("authzgroupid1") String authzgroupid1,
            @WebParam(name = "authzgroupid2", partName = "authzgroupid2") @QueryParam("authzgroupid2") String authzgroupid2,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid,
            @WebParam(name = "description", partName = "description") @QueryParam("description") String description) {
        return copyRole2(sessionid, authzgroupid1, authzgroupid2, roleid, description, false);

    }


    /**
     * Gets all user accounts as XML. Currently returns userId, eid, displayName and type.
     *
     * @param sessionid the id of a valid session for the admin user
     * @return XML or exception
     * @throws RuntimeException Optional sakai.properties:
     *                          #specify the list of users to ignore separated by a comma, no spaces. Defaults to 'admin,postmaster'.
     *                          webservice.specialUsers=admin,postmaster
     */
    @WebMethod
    @Path("/getAllUsers")
    @Produces("text/plain")
    @GET
    public String getAllUsers(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid) {
        Session session = establishSession(sessionid);

        //check that ONLY admin is accessing this	
        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS getAllUsers() failed. Restricted to admin users.");
            throw new RuntimeException("WS failed. Restricted to admin users.");
        }

        try {

            //get special users
            String config = serverConfigurationService.getString("webservice.specialUsers", "admin,postmaster");
            String[] items = StringUtils.split(config, ',');
            List<String> specialUsers = Arrays.asList(items);

            //get all users
            List<User> allUsers = userDirectoryService.getUsers();

            //check size
            if (allUsers == null || allUsers.size() == 0) {
                return "<list/>";
            }

            Document dom = Xml.createDocument();
            Node list = dom.createElement("list");
            dom.appendChild(list);
            for (Iterator i = allUsers.iterator(); i.hasNext(); ) {
                User user = (User) i.next();

                //skip if this user is in the specialUser list
                if (specialUsers.contains(user.getEid())) {
                    continue;
                }

                Node item = dom.createElement("item");
                Node userId = dom.createElement("userId");
                userId.appendChild(dom.createTextNode(user.getId()));
                Node eid = dom.createElement("eid");
                eid.appendChild(dom.createTextNode(user.getEid()));
                Node displayName = dom.createElement("displayName");
                displayName.appendChild(dom.createTextNode(user.getDisplayName()));
                Node type = dom.createElement("type");
                type.appendChild(dom.createTextNode(user.getType()));

                item.appendChild(userId);
                item.appendChild(eid);
                item.appendChild(displayName);
                item.appendChild(type);
                list.appendChild(item);
            }

            return Xml.writeDocumentToString(dom);

        } catch (Exception e) {
            log.error("WS getAllUsers(): " + e.getClass().getName() + " : " + e.getMessage());
            return "<exception/>";
        }

    }

    /**
     * Creates and returns the session ID for a given user.
     * <p/>
     * The sessionid argument must be a valid session for a super user ONLY otherwise it will fail.
     * The eid argument must be the EID (ie jsmith) of a valid user.
     * This new sessionid can then be used with getSitesUserCanAccess() to get the sites for the given user.
     *
     * @param sessionid the sessionid of a valid session for a super user
     * @param eid       the eid of the user you want to create a session for
     * @param wsonly    should the session created be tied to the web services only?
     *                  the initial implementation of this will just set an attribute on the Session that identifies it as originating from the web services.
     *                  but in essence it will be just like a normal session. However this attribute is used elsewhere for filtering for these web service sessions.
     * @return the sessionid for the user specified
     * @throws RuntimeException if any data is missing,
     *                          not super user,
     *                          or session cannot be established
     */
    @WebMethod
    @Path("/getSessionForUser")
    @Produces("text/plain")
    @GET
    public String getSessionForUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "wsonly", partName = "wsonly") @QueryParam("wsonly") boolean wsonly) {

        Session session = establishSession(sessionid);

        //check that ONLY super user's are accessing this	
        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS getSessionForUser(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS getSessionForUser(): Permission denied. Restricted to super users.");
        }

        try {

            //check for empty userid
            if (StringUtils.isBlank(eid)) {
                log.warn("WS getSessionForUser() failed. Param eid empty.");
                throw new RuntimeException("WS failed. Param eid empty.");
            }

            //if dealing with web service sessions, re-use is ok
            if (wsonly) {
                //do we already have a web service session for the given user? If so, reuse it.
                List<Session> existingSessions = sessionManager.getSessions();
                for (Session existingSession : existingSessions) {
                    if (StringUtils.equals(existingSession.getUserEid(), eid)) {

                        //check if the origin attribute, if set, is set for web services
                        String origin = (String) existingSession.getAttribute(SESSION_ATTR_NAME_ORIGIN);
                        if (StringUtils.equals(origin, SESSION_ATTR_VALUE_ORIGIN_WS)) {
                            log.warn("Reusing existing web service session for user {}", eid);
                            return existingSession.getId();
                        }
                    }
                }
            }

            //get ip address for establishing session
            Message message = PhaseInterceptorChain.getCurrentMessage();
            HttpServletRequest request = (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
            String ipAddress = request.getRemoteAddr();

            //start a new session
            Session newsession = sessionManager.startSession();
            sessionManager.setCurrentSession(newsession);

            //inject this session with new user values
            User user = userDirectoryService.getUserByEid(eid);
            newsession.setUserEid(eid);
            newsession.setUserId(user.getId());

            //if wsonly, inject the origin attribute
            if (wsonly) {
                newsession.setAttribute(SESSION_ATTR_NAME_ORIGIN, SESSION_ATTR_VALUE_ORIGIN_WS);
                log.warn("Set web service session origin for user {}", eid);
            }

            //register the session with presence
            UsageSession usagesession = usageSessionService.startSession(user.getId(), ipAddress, "SakaiScript.jws getSessionForUser()");

            // update the user's externally provided realm definitions
            authzGroupService.refreshUser(user.getId());

            // post the login event
            eventTrackingService.post(eventTrackingService.newEvent(UsageSessionService.EVENT_LOGIN_WS, null, true));

            if (newsession == null) {
                log.warn("WS getSessionForUser() failed. Unable to establish session for userid=" + eid + ", ipAddress=" + ipAddress);
                throw new RuntimeException("WS failed. Unable to establish session");
            } else {
                log.warn("Established web service session for user {} ipAddress={}", eid, ipAddress);
                return newsession.getId();
            }
        } catch (Exception e) {
            return e.getClass().getName() + " : " + e.getMessage();
        }

    }

    /**
     * Alternate (original) form of getSessionForUser that creates normal sessions for users.
     *
     * @param sessionid the sessionid of a valid session for a super user
     * @param eid       the eid of the user you want to create a session for
     * @return the sessionid for the user specified
     * @throws RuntimeException if any data is missing,
     *                          not super user,
     *                          or session cannot be established
     */
    @WebMethod
    @Path("/getSessionForCurrentUser")
    @Produces("text/plain")
    @GET
    public String getSessionForCurrentUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {
        return getSessionForUser(sessionid, eid, false);
    }


    /**
     * Create a new page in a site. A page holds one or more tools and is shown in the main navigation section. You will still need to add tools to this page.
     *
     * @param sessionid  the id of a valid session
     * @param siteid     the id of the site to add the page to
     * @param pagetitle  the title of the new page
     * @param pagelayout single or double column (0 or 1). Any other value will revert to 0.
     * @param position   and integer specifying the position within other pages on the site (0 means top, for right at the bottom a large enough number, ie 99)
     * @param popup      boolean for if it should be a popup window or not
     * @return success or exception message
     */
    @WebMethod
    @Path("/addNewPageToSiteWithPosition")
    @Produces("text/plain")
    @GET
    public String addNewPageToSiteWithPosition(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle,
            @WebParam(name = "pagelayout", partName = "pagelayout") @QueryParam("pagelayout") int pagelayout,
            @WebParam(name = "position", partName = "position") @QueryParam("position") int position,
            @WebParam(name = "popup", partName = "popup") @QueryParam("popup") boolean popup) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = null;
            SitePage sitePageEdit = null;
            siteEdit = siteService.getSite(siteid);
            sitePageEdit = siteEdit.addPage();
            sitePageEdit.setTitle(pagetitle);
            sitePageEdit.setLayout(pagelayout);

            sitePageEdit.setPosition(position);
            sitePageEdit.setPopup(popup);
            siteService.save(siteEdit);

        } catch (Exception e) {
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Gets the user ID for a given eid.
     *
     * @param sessionid the sessionid of a valid session for a super user or the sessionid for the user making the request for their own user ID
     * @param eid       the login username (ie jsmith26) of the user you want the user ID for
     * @return the user ID (generally a UUID) for the user specified or an empty string ""
     * @throws RuntimeException if not a super user and the eid supplied does not match the eid of the session, if user does not exist
     */
    @WebMethod
    @Path("/getUserId")
    @Produces("text/plain")
    @GET
    public String getUserId(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {
        Session session = establishSession(sessionid);

        //if eids don't match and we aren't a super user, abort	
        if (!StringUtils.equals(eid, session.getUserEid()) && !securityService.isSuperUser(session.getUserId())) {
            log.warn("WS getUserId(): Permission denied. Restricted to super users or own user.");
            throw new RuntimeException("WS getUserId(): Permission denied. Restricted to super users or own user.");
        }

        try {
            return userDirectoryService.getUserId(eid);
        } catch (Exception e) {
            log.warn("WS getUserId() failed for user: " + eid);
            return "";
        }
    }

    /**
     * Gets the user ID associated with the sessionid
     *
     * @param sessionid sessionid for a valid session.
     * @return the user ID (generally a UUID) for the user associated with the given session, or an empty string ""
     * @
     */
    @WebMethod
    @Path("/getUserIdForCurrentUser")
    @Produces("text/plain")
    @GET
    public String getUserIdForCurrentUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid) {
        Session session = establishSession(sessionid);

        try {
            return session.getUserId();
        } catch (Exception e) {
            log.warn("Could not retrieve user ID for web service session");
            return "";
        }
    }

    /**
     * Return XML document listing all pages and tools in those pages for a given site.
     * The session id must be of a valid, active user in that site, or a super user, or it will throw an exception.
     * If a page is hidden in a site, the page and all tools in that page will be skipped from the returned document, as they are in the portal.
     * Super user's can request any site to retrieve the full list.
     *
     * @param sessionid the session id of a user in a site, or a super user
     * @param siteid    the site to retrieve the information for
     * @return xml or an empty list <site/>. The return XML format is below:
     * <site id="9ec48d9e-b690-4090-a300-10a44ed7656e">
     * <pages>
     * <page id="ec1b0ab8-90e8-4d4d-bf64-1e586035f08f">
     * <page-title>Home</page-title>
     * <tools>
     * <tool id="dafd2a4d-8d3f-4f4c-8e12-171968b259cd">
     * <tool-id>sakai.iframe.site</tool-id>
     * <tool-title>Welcome</tool-title>
     * </tool>
     * ...
     * </tools>
     * </page>
     * <page>
     * ...
     * </page>
     * ...
     * </pages>
     * </site>
     * @throws RuntimeException if not a super user and the user attached to the session is not in the site, if site does not exist
     */
    @WebMethod
    @Path("/getPagesAndToolsForSiteForCurrentUser")
    @Produces("text/plain")
    @GET
    public String getPagesAndToolsForSiteForCurrentUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {
        Session session = establishSession(sessionid);

        //check if site exists
        Site site;
        try {
            site = siteService.getSite(siteid);
        } catch (Exception e) {
            log.warn("WS getPagesAndToolsForSiteForCurrentUser(): Error looking up site: " + siteid + ":" + e.getClass().getName() + " : " + e.getMessage());
            throw new RuntimeException("WS getPagesAndToolsForSiteForCurrentUser(): Error looking up site: " + siteid + ":" + e.getClass().getName() + " : " + e.getMessage());
        }

        String userId = session.getUserId();

        //check if super user
        boolean isSuperUser = false;
        if (securityService.isSuperUser(userId)) {
            isSuperUser = true;
        }

        //if not super user, check user is a member of the site, and get their Role
        Role role;
        if (!isSuperUser) {
            Member member = site.getMember(userId);
            if (member == null || !member.isActive()) {
                log.warn("WS getPagesAndToolsForSiteForCurrentUser(): User: " + userId + " does not exist in site : " + siteid);
                throw new RuntimeException("WS getPagesAndToolsForSiteForCurrentUser(): User: " + userId + " does not exist in site : " + siteid);
            }
            role = member.getRole();
        }


        //get list of pages in the site, if none, return empty list
        List<SitePage> pages = site.getPages();
        if (pages.isEmpty()) {
            return "<site id=\"" + site.getId() + "\"/>";
        }

        //site node
        Document dom = Xml.createDocument();
        Element siteNode = dom.createElement("site");
        Attr siteIdAttr = dom.createAttribute("id");
        siteIdAttr.setNodeValue(site.getId());
        siteNode.setAttributeNode(siteIdAttr);

        //pages node
        Element pagesNode = dom.createElement("pages");

        for (SitePage page : pages) {

            //page node
            Element pageNode = dom.createElement("page");
            Attr pageIdAttr = dom.createAttribute("id");
            pageIdAttr.setNodeValue(page.getId());
            pageNode.setAttributeNode(pageIdAttr);

            //pageTitle
            Element pageTitleNode = dom.createElement("page-title");
            pageTitleNode.appendChild(dom.createTextNode(page.getTitle()));

            //get tools in page
            List<ToolConfiguration> tools = page.getTools();

            Element toolsNode = dom.createElement("tools");

            boolean includePage = true;
            for (ToolConfiguration toolConfig : tools) {
                //if we not a superAdmin, check the page properties
                //if any tool on this page is hidden, skip the rest of the tools and exclude this page from the output
                //this makes the behaviour consistent with the portal

                //if not superUser, process  tool function requirements
                if (!isSuperUser) {

                    //skip processing tool if we've skipped tools previously on this page
                    if (!includePage) {
                        continue;
                    }

                    //skip this tool if not visible, ultimately hiding the whole page
                    if (!toolManager.isVisible(site, toolConfig)) {
                        includePage = false;
                        break;
                    }
                }

                //if we got this far, add the details about the tool to the document
                Element toolNode = dom.createElement("tool");

                //tool uuid
                Attr toolIdAttr = dom.createAttribute("id");
                toolIdAttr.setNodeValue(toolConfig.getId());
                toolNode.setAttributeNode(toolIdAttr);

                //registration (eg sakai.announcements)
                Element toolIdNode = dom.createElement("tool-id");
                toolIdNode.appendChild(dom.createTextNode(toolConfig.getToolId()));
                toolNode.appendChild(toolIdNode);

                Element toolTitleNode = dom.createElement("tool-title");
                toolTitleNode.appendChild(dom.createTextNode(toolConfig.getTitle()));
                toolNode.appendChild(toolTitleNode);

                toolsNode.appendChild(toolNode);

            }

            //if the page is not hidden, add the elements
            if (includePage) {
                pageNode.appendChild(pageTitleNode);
                pageNode.appendChild(toolsNode);
                pagesNode.appendChild(pageNode);
            }
        }

        //add the main nodes
        siteNode.appendChild(pagesNode);
        dom.appendChild(siteNode);

        return Xml.writeDocumentToString(dom);
    }

    /**
     * Alternative method signature which will first get a session for the given user,
     * and then get the list of pages & tools visible to that user in the site.
     *
     * @param sessionid must be a valid session for a superuser
     * @param eid    eid, eg jsmith26
     * @param siteid    site to get the list for.
     * @return
     * @
     */
    @WebMethod
    @Path("/getPagesAndToolsForSite")
    @Produces("text/plain")
    @GET
    public String getPagesAndToolsForSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {

        //get a session for the other user, reuse if possible
        String newsessionid = getSessionForUser(sessionid, eid, true);

        //might be an exception that was returned, so check session is valid.
        Session session = establishSession(newsessionid);

        //ok, so hand over to main method to get the list for us
        return getPagesAndToolsForSiteForCurrentUser(newsessionid, siteid);

    }

    /**
     * Copy the resources from a site to another site.
     *
     * @param sessionid         the id of a valid session
     * @param sourcesiteid      the id of the source site
     * @param destinationsiteid the id of the destiny site
     * @return success or exception message
     */
    @WebMethod
    @Path("/copyResources")
    @Produces("text/plain")
    @GET
    public String copyResources(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "sourcesiteid", partName = "sourcesiteid") @QueryParam("sourcesiteid") String sourcesiteid,
            @WebParam(name = "destinationsiteid", partName = "destinationsiteid") @QueryParam("destinationsiteid") String destinationsiteid) {

        Session session = establishSession(sessionid);

        try {

            //check if both sites exist
            Site site = siteService.getSite(sourcesiteid);
            site = siteService.getSite(destinationsiteid);

            // If not admin, check maintainer membership in the source site
            if (!securityService.isSuperUser(session.getUserId()) &&
                    !securityService.unlock(SiteService.SECURE_UPDATE_SITE, site.getReference())) {
                log.warn("WS copyResources(): Permission denied. Must be super user to copy a site in which you are not a maintainer.");
                throw new RuntimeException("WS copyResources(): Permission denied. Must be super user to copy a site in which you are not a maintainer.");
            }

            Map<String, List<String>> toolsToImport = new HashMap<>();
            toolsToImport.put("sakai.resources", Arrays.asList(new String[]{sourcesiteid}));
            siteManageService.importToolsIntoSiteThread(site, new ArrayList<>(), toolsToImport, new HashMap<>(), new HashMap<>(), false);

        } catch (Exception e) {
            log.error("WS copyResources(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Change the short description of a site
     *
     * @param sessionid        the id of a valid session
     * @param siteid           the id of the site you want to change the title of
     * @param shortDescription the new short description
     * @return success or string containing error
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/changeSiteShortDescription")
    @Produces("text/plain")
    @GET
    public String changeSiteShortDescription(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "shortDescription", partName = "shortDescription") @QueryParam("shortDescription") String shortDescription) {

        Session session = establishSession(sessionid);

        try {

            // check short description
            if (shortDescription != null) {
                StringBuilder alertMsg = new StringBuilder();
                shortDescription = formattedText.processFormattedText(shortDescription, alertMsg);
                if (shortDescription == null) {
                    throw new RuntimeException("Site short description markup rejected: " + alertMsg.toString());
                }
            }

            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            siteEdit.setShortDescription(shortDescription);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS changeSiteShortDescription(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }


    /**
     * Adds a tool to a site, includes adding a page.
     *
     * @param pagelayout if you want the page to be single or double column (0 or 1). Any other value will revert to 0.
     * @param sessionid  the id of a valid session for the admin user
     * @param siteid     the id of the site to add the page to
     * @param toolid     the id of the tool you want to add (ie sakai.announcements)
     * @param pagetitle  the desired title for the page shown in the site navigation. If null, will use default from tool configuration.
     * @param tooltitle  the desired title for the tool shown in the main portlet.  If null, will use default from tool configuration. Custom tool titles only respected if you also have a custom page title.
     * @param position   integer specifying the position of this page within other pages on the site (0 means top, for right at the bottom a large enough number, ie 99)
     * @param popup      boolean for if it should be a popup window or not
     * @return success or exception
     * @throws RuntimeException
     */
    @WebMethod
    @Path("/addToolAndPageToSite")
    @Produces("text/plain")
    @GET
    public String addToolAndPageToSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "toolid", partName = "toolid") @QueryParam("toolid") String toolid,
            @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle,
            @WebParam(name = "tooltitle", partName = "tooltitle") @QueryParam("tooltitle") String tooltitle,
            @WebParam(name = "pagelayout", partName = "pagelayout") @QueryParam("pagelayout") int pagelayout,
            @WebParam(name = "position", partName = "position") @QueryParam("position") int position,
            @WebParam(name = "popup", partName = "popup") @QueryParam("popup") boolean popup) {
        Session session = establishSession(sessionid);

        //do we want a custom title, or use the defaults from the tool?
        boolean customTitle = false;
        if (StringUtils.isNotBlank(pagetitle)) {
            customTitle = true;
        }

        try {

            //get site
            Site siteEdit = siteService.getSite(siteid);

            //add the page
            SitePage sitePageEdit = siteEdit.addPage();

            if (customTitle) {
                sitePageEdit.setTitle(pagetitle);
                sitePageEdit.setTitleCustom(true);
            }
            sitePageEdit.setLayout(pagelayout);

            sitePageEdit.setPosition(position);
            sitePageEdit.setPopup(popup);

            // Check that the tool is visible (not stealthed) and available for this site type (category)
            if (!securityService.isSuperUser(session.getUserId())) {

                Set categories = new HashSet<String>();
                Set<Tool> visibleTools = toolManager.findTools(categories, null);

                boolean toolVisible = false;
                for (Tool tool : visibleTools) {
                    if (tool.getId().equals(toolid)) {
                        toolVisible = true;
                    }
                }

                if (!toolVisible) {
                    log.warn("WS addToolAndPageToSite(): Permission denied. Must be super user to add a stealthed tool to a site.");
                    throw new RuntimeException("WS addToolAndPageToSite(): Permission denied. Must be super user to add a stealthed tool to a site.");
                }

                categories.add(siteEdit.getType());
                Set<Tool> availableTools = toolManager.findTools(categories, null);

                boolean toolAvailable = false;
                for (Tool tool : availableTools) {
                    if (tool.getId().equals(toolid)) {
                        toolAvailable = true;
                    }
                }

                if (!toolAvailable) {
                    log.warn("WS addToolAndPageToSite(): Permission denied. Must be super user to add a tool which is not available for this site type.");
                    throw new RuntimeException("WS addToolAndPageToSite(): Permission denied. Must be super user to add a tool which is not available for this site type.");
                }
            }

            //add the tool
            ToolConfiguration tool = sitePageEdit.addTool();

            tool.setTool(toolid, toolManager.getTool(toolid));

            //set custom tool title if we have a custom page title and custom tool title is sent, otherwise set default from tool config
            if (customTitle && StringUtils.isNotBlank(tooltitle)) {
                tool.setTitle(tooltitle);
            } else {
                tool.setTitle(toolManager.getTool(toolid).getTitle());
            }

            siteService.save(siteEdit);
            log.info("Page and tool added for site:" + siteid);

            return "success";
        } catch (Exception e) {
            log.error("WS addToolAndPageToSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
    }


    /**
     * Get a user property.
     *
     * @param sessionid    valid session
     * @param eid          id of the user to query
     * @param propertyName name of the property to retrieve
     * @return
     * @
     */
    @WebMethod
    @Path("/getUserProperty")
    @Produces("text/plain")
    @GET
    public String getUserProperty(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "propertyName", partName = "propertyName") @QueryParam("propertyName") String propertyName) {
        Session session = establishSession(sessionid);
        try {
            User user = userDirectoryService.getUserByEid(eid);
            return user.getProperties().getProperty(propertyName);
        } catch (Exception e) {
            log.error("WS getUserProperty() failed for user: " + eid + " : " + e.getClass().getName() + " : " + e.getMessage());
            return "";
        }
    }

    /**
     * Sets a property for the user
     *
     * @param sessionid
     *            The session id.
     * @param eid
     *            The user eid.
     * @param key
     *            The property key.
     * @param value
     *             The property value.
     * @return
     *			  Success or exception message
     */
    @WebMethod
    @Path("/setUserProperty")
    @Produces("text/plain")
    @GET
    public String setUserProperty(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "key", partName = "key") @QueryParam("key") String key,
            @WebParam(name = "value", partName = "value") @QueryParam("value") String value){
        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS setUserProperty(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS setUserProperty(): Permission denied. Restricted to super users.");
        }

        UserEdit user = null;
        try {
            String userid = userDirectoryService.getUserByEid(eid).getId();
            user = userDirectoryService.editUser(userid);
            user.getPropertiesEdit().addProperty(key, value);
            userDirectoryService.commitEdit(user);
        }
        catch (Exception e) {
            // release the edit lock if we obtained it but the commit failed, otherwise the user stays locked
            if (user != null && user.isActiveEdit()) {
                userDirectoryService.cancelEdit(user);
            }
            log.warn("WS setUserProperty(): " + e.getClass().getName() + " : " + e.getMessage(), e);
            return "failure";
        }
        return "success";
    }

    /**
     * Find Sites that have a particular propertySet regardless of the value - Returns empty <list/> if not found
     *
     * @param sessionid    valid session
     * @param propertyName name of the property to search for.
     * @return Sites as xml
     */
    @WebMethod
    @Path("/findSitesByProperty")
    @Produces("text/plain")
    @GET
    public String findSitesByProperty(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "propertyName", partName = "propertyName") @QueryParam("propertyName") String propertyName) {
        //register the session with presence
        Session s = establishSession(sessionid);

        Map propertyCriteria = new HashMap();

        // search for anything that has propertyName set, "%" will do it
        propertyCriteria.put(propertyName, "%");
        return findSites(propertyCriteria);
    }

    /**
     * Find Sites with a property set to a specified value - Returns empty <list/> if not found
     *
     * @param sessionid     valid session
     * @param propertyName  name of the property to search for
     * @param propertyValue value that the property much have to satisfy the query
     * @return Sites as xml
     */
    @WebMethod
    @Path("/findSitesByPropertyValue")
    @Produces("text/plain")
    @GET
    public String findSitesByPropertyValue(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "propertyName", partName = "propertyName") @QueryParam("propertyName") String propertyName,
            @WebParam(name = "propertyValue", partName = "propertyValue") @QueryParam("propertyValue") String propertyValue) {
        //register the session with presence
        Session s = establishSession(sessionid);

        Map propertyCriteria = new HashMap();

        propertyCriteria.put(propertyName, propertyValue);
        return findSites(propertyCriteria);
    }

    /**
     * Helper method to find sites based on a property criteria
     *
     * @param propertyCriteria site properties with values that wil lbe used in the search
     * @returnSites as xml
     */
    private String findSites(Map propertyCriteria) {

        Document dom = Xml.createDocument();
        Node list = dom.createElement("list");
        dom.appendChild(list);

        try {
            List siteList = siteService.getSites(SelectionType.ANY, null, null,
                    propertyCriteria, SortType.NONE, null);

            if (siteList != null && siteList.size() > 0) {
                for (Iterator i = siteList.iterator(); i.hasNext(); ) {
                    Site site = (Site) i.next();
                    Node item = dom.createElement("site");
                    Node siteId = dom.createElement("siteId");
                    siteId.appendChild(dom.createTextNode(site.getId()));
                    Node siteTitle = dom.createElement("siteTitle");
                    siteTitle.appendChild(dom.createTextNode(site.getTitle()));
                    item.appendChild(siteId);
                    item.appendChild(siteTitle);
                    if (site.getProperties() != null) {
                        for (Iterator j = site.getProperties().getPropertyNames(); j.hasNext(); ) {
                            String name = (String) j.next();
                            Node siteProperty = dom.createElement(name);
                            siteProperty.appendChild(dom.createTextNode((String) site.getProperties().get(name)));
                            item.appendChild(siteProperty);
                        }
                    }
                    list.appendChild(item);
                }
            }
        } catch (Throwable t) {
            log.warn(this + ".findSite: Error encountered" + t.getMessage(), t);
        }

        return Xml.writeDocumentToString(dom);
    }

    /**
     * Get all site IDs for which the criteria fully or partially matches the title, the description or the skin.
     *
     * @param sessionid     valid session
     * @param criteria      string to search for
     * @return The site IDs
     */
    @WebMethod
    @Path("/findSitesByTitle")
    @Produces("text/plain")
    @GET
    public String findSitesByTitle(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "criteria", partName = "criteria") @QueryParam("criteria") String criteria) {
        Session s = establishSession(sessionid);
        String siteIDs = "";
        try {
            List<String> siteIdsList = siteService.getSiteIds(SelectionType.ANY, null, criteria,
                    null, SortType.NONE, null);
            if (siteIdsList != null && !siteIdsList.isEmpty()) {
            	StringBuilder sb = new StringBuilder();
                for (String siteId : siteIdsList) {
                    sb.append(siteId).append(",");
                }
                siteIDs = sb.substring(0, sb.length() - 1);
            }
        } catch (Throwable t) {
            log.warn("Error encountered {}", t.getMessage());
        }
        return siteIDs;
    }
    
    /**
     * Get the placement ID for a given tool in the given site
     *
     * @param sessionid valid session
     * @param siteId    ID of the site we are looking at
     * @param toolId    tool id eg. "sakai.gradebook.gwt.rpc", we are looking for
     * @return first placement id found in the site for the given tool. If the tool/site is not found, the response will be empty.
     * @
     */
    @WebMethod
    @Path("/getPlacementId")
    @Produces("text/plain")
    @GET
    public String getPlacementId(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteId", partName = "siteId") @QueryParam("siteId") String siteId,
            @WebParam(name = "toolId", partName = "toolId") @QueryParam("toolId") String toolId) {
        // register the session with presence
        Session s = establishSession(sessionid);
        try {
            Site site = siteService.getSite(siteId);
            // log.warn("found site" + siteId);
            if (site != null) {

                ToolConfiguration toolConfiguration = site.getToolForCommonId(toolId);
                if (toolConfiguration != null) {
                    return toolConfiguration.getId();
                }

            }
        } catch (Throwable t) {
            log.warn(this + "getPlacementId(): Error encountered: " + t.getMessage(), t);
        }
        return "";
    }

    /**
     * Copy the content from a site to another site. It creates a list of tools in the source site and transfers that content
     * to the destination site.
     *
     * @param sessionid         the id of a valid session
     * @param sourcesiteid      the id of the source site
     * @param destinationsiteid the id of the destiny site
     * @return success or exception message
     */
    @WebMethod
    @Path("/copySiteContent")
    @Produces("text/plain")
    @GET
    public String copySiteContent(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "sourcesiteid", partName = "sourcesiteid") @QueryParam("sourcesiteid") String sourcesiteid,
            @WebParam(name = "destinationsiteid", partName = "destinationsiteid") @QueryParam("destinationsiteid") String destinationsiteid) {
	    return copySiteContentImpl(sessionid, sourcesiteid, destinationsiteid, true, null);
    }

    /**
     * Copy the content from a site to another site, but include Forums content which is otherwise skipped by 'copySiteContent'.
     *
     * @param sessionid         the id of a valid session
     * @param sourcesiteid      the id of the source site
     * @param destinationsiteid the id of the destiny site
     * @return success or exception message
     */
    @WebMethod
    @Path("/copySiteContentIncludingForums")
    @Produces("text/plain")
    @GET
    public String copySiteContentIncludingForums(
						 @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
						 @WebParam(name = "sourcesiteid", partName = "sourcesiteid") @QueryParam("sourcesiteid") String sourcesiteid,
						 @WebParam(name = "destinationsiteid", partName = "destinationsiteid") @QueryParam("destinationsiteid") String destinationsiteid) {
	    return copySiteContentImpl(sessionid, sourcesiteid, destinationsiteid, false, null);
    }

    public String copySiteContentPlus(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "sourcesiteid", partName = "sourcesiteid") @QueryParam("sourcesiteid") String sourcesiteid,
            @WebParam(name = "destinationsiteid", partName = "destinationsiteid") @QueryParam("destinationsiteid") String destinationsiteid,
            @WebParam(name = "description", partName = "description") @QueryParam("description") String description,
	    String pageId, String toolId, String siteTitle)
	{
	    Runnable task = () -> {

		    try {
			    changeSiteDescription(sessionid, destinationsiteid, description);
			    changeWorksiteInformationPanelTitle(sessionid, destinationsiteid, pageId, toolId, siteTitle);
		    } catch (Exception e) {
			    e.printStackTrace();
		    }
	    };

	    return copySiteContentImpl(sessionid, sourcesiteid, destinationsiteid, true, task);
    }

    private String copySiteContentImpl(String sessionid, String sourcesiteid, String destinationsiteid,
				       boolean skipForums, Runnable task) {
        Session session = establishSession(sessionid);

        try {

            //check if both sites exist
            Site sourceSite = siteService.getSite(sourcesiteid);
            Site site = siteService.getSite(destinationsiteid);

            //check if super user
            boolean isSuperUser = false;
            if (securityService.isSuperUser(session.getUserId())) {
                isSuperUser = true;
            }

            // If not admin, check maintainer membership in the source site
            if (!isSuperUser && !securityService.unlock(SiteService.SECURE_UPDATE_SITE, site.getReference())) {
                log.warn("WS copySiteContent(): Permission denied. Must be super user to copy a site in which you are not a maintainer.");
                throw new RuntimeException("WS copySiteContent(): Permission denied. Must be super user to copy a site in which you are not a maintainer.");
            }

            List<SitePage> pages = sourceSite.getPages();
            Map<String, List<String>> toolsToImport = new HashMap<>();
            for (SitePage page : pages) {
                //get tools in page
                List<ToolConfiguration> tools = page.getTools();
                boolean includePage = true;
                for (ToolConfiguration toolConfig : tools) {
                    //if we not a superAdmin, check the page properties
                    //if any tool on this page is hidden, skip the rest of the tools and exclude this page from the output
                    //this makes the behaviour consistent with the portal

                    //if not superUser, process  tool function requirements
                    if (!isSuperUser) {

                        //skip processing tool if we've skipped tools previously on this page
                        if (!includePage) {
                            continue;
                        }

                        //skip this tool if not visible, ultimately hiding the whole page
                        if (!toolManager.isVisible(sourceSite, toolConfig)) {
                            includePage = false;
                            break;
                        }
                    }

		    // Skip the following tools so that the copying process does not
                    // distort what was already copied when creating the site from the template
		    String toolToAlwaysSkip = "sakai.iframe";
		    String[] toolsToSkip = {"sakai.forums", toolToAlwaysSkip};
                    if (skipForums) {
			    boolean skipTool = false;
			    for (String str : toolsToSkip) {
				    if (str.equals(toolConfig.getToolId())) {
					    skipTool = true;
					    break;
				    }
			    }
			    if (! skipTool) {
				    toolsToImport.put(toolConfig.getToolId(), Arrays.asList(new String[]{sourcesiteid}));
			    }
                    }
                    else {
			    if (! toolToAlwaysSkip.matches(toolConfig.getToolId())) {
				    toolsToImport.put(toolConfig.getToolId(), Arrays.asList(new String[]{sourcesiteid}));
			    }
                    }

                }
            }

            if (task == null) {
		siteManageService.importToolsIntoSiteThread(site,  new ArrayList<>(), toolsToImport, new HashMap<>(), new HashMap<>(), true);
	    }
	    else {
		siteManageService.importToolsIntoSiteThreadAlternative(site, new ArrayList<>(), toolsToImport, new HashMap<>(), new HashMap<>(), true, task);
	    }

        } catch (Exception e) {
            log.error("WS copySiteContentImpl(): " + e.getClass().getName() + " : " + e.getMessage(), e);
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Copy the content from a site to another site for only the content of the specified tool
     *
     * @param sessionid         the id of a valid session
     * @param sourcesiteid      the id of the source site
     * @param destinationsiteid the id of the destiny site
     * @param toolid            the tool id for which content should be copied
     * @return success or exception message
     */
    @WebMethod
    @Path("/copySiteContentForTool")
    @Produces("text/plain")
    @GET
    public String copySiteContentForTool(
    		@WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
    		@WebParam(name = "sourcesiteid", partName = "sourcesiteid") @QueryParam("sourcesiteid") String sourcesiteid,
    		@WebParam(name = "destinationsiteid", partName = "destinationsiteid") @QueryParam("destinationsiteid") String destinationsiteid,
    		@WebParam(name = "toolid", partName = "toolid") @QueryParam("toolid") String toolid)
    {
    	Session session = establishSession(sessionid);

    	try
    	{
    		//check if both sites exist
    		Site site = siteService.getSite(sourcesiteid);
    		site = siteService.getSite(destinationsiteid);

    		// If not admin, check maintainer membership in the source site
    		if (!securityService.isSuperUser(session.getUserId()) && !securityService.unlock(SiteService.SECURE_UPDATE_SITE, site.getReference()))
    		{
    			log.warn("WS copySiteContentForTool(): Permission denied. Must be super user to copy a site in which you are not a maintainer.");
    			throw new RuntimeException("WS copySiteContentForTool(): Permission denied. Must be super user to copy a site in which you are not a maintainer.");
    		}

    		Map<String, List<String>> toolsToImport = new HashMap<>();
    		toolsToImport.put(toolid, Arrays.asList(new String[]{sourcesiteid}));
			siteManageService.importToolsIntoSiteThread(site, new ArrayList<>(), toolsToImport, new HashMap<>(), new HashMap<>(), true);
    	}
    	catch (Exception e)
    	{
    		log.error("WS copySiteContentForTool(): " + e.getClass().getName() + " : " + e.getMessage(), e);
    		return e.getClass().getName() + " : " + e.getMessage();
    	}
    	return "success";
    }

    /**
     * Get any subsites for a given site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to retrieve the list of subsites for
     * @return xml doc of the list of sites
     * @throws RuntimeException returns <exception /> string if exception encountered and logs it
     */
    @WebMethod
    @Path("/getSubSites")
    @Produces("text/plain")
    @GET
    public String getSubSites(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {

        Session s = establishSession(sessionid);

        try {
            List<Site> subSites = siteService.getSubSites(siteid);
            String xml = getSiteListXml(subSites);
            return xml;
        } catch (Exception e) {
            log.error("WS getSubSites(): " + e.getClass().getName() + " : " + e.getMessage());
            return "<exception/>";

        }
    }
    
    /**
     * Get the parent siteId for a site, if it is a child site.
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to retrieve the parent site id for
     * @return the siteId of the parent site, if there is one
     */
    @WebMethod
    @Path("/getParentSite")
    @Produces("text/plain")
    @GET
    public String getParentSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {

        Session s = establishSession(sessionid);
        String parent = siteService.getParentSite(siteid);
        if (parent == null) {
            parent = "";
        }
        return parent;
    }
    
    /**
     * Renders a list of sites as XML to ensure consistency amongst webservice requests
     * 
     * @param sites List of sites
     * @return XML string
     */
    private String getSiteListXml(List<Site> sites) {
    	Document dom = Xml.createDocument();
        Node list = dom.createElement("list");
        dom.appendChild(list);

        for (Site site: sites) {
            Node item = dom.createElement("item");
            Node siteId = dom.createElement("siteId");
            siteId.appendChild(dom.createTextNode(site.getId()));
            Node siteTitle = dom.createElement("siteTitle");
            siteTitle.appendChild(dom.createTextNode(site.getTitle()));

            item.appendChild(siteId);
            item.appendChild(siteTitle);
            list.appendChild(item);
        }

        return Xml.writeDocumentToString(dom);
    }

/**
     * Adds LTI tool to a site 
     *
     * @param    sessionid    a valid session id
     * @param    siteId        site identifier where to add the LTI tool
     * @param    toolTitle    custom title for the tool. May be empty for default value 
     * @param    properties    comma separated list of LTI properties. Example : final.allowlori:false,final.allowroster:false,imsti.allowlori:,imsti.allowroster:on,imsti.allowoutcomes:,final.allowoutcomes:false,imsti.allowsettings:,final.allowsettings:false,imsti.contentlink:,final.contentlink:false,imsti.custom:,final.custom:false,final.debug:false,imsti.encryptedsecret:,imsti.frameheight:,final.frameheight:false,imsti.key:KEY,final.key:false,imsti.launch:http://MYURL,final.launch:false,final.maximize:false,final.newpage:false,imsti.pagetitle:Virtual Meeting,final.pagetitle:false,final.releaseemail:false,final.releasename:false,imsti.secret:SECRETKEY,final.secret:false,imsti.splash:,final.splash:false,imsti.tooltitle:Virtual Meeting,final.tooltitle:false,imsti.xml:,final.xml:false,imsti.maximize:,imsti.newpage:,imsti.debug:,imsti.releaseemail:on,imsti.releasename:on
     * @return    Success or exception message    
     *
     */
    @WebMethod
    @Path("/addLTITool")
    @Produces("text/plain")
    @GET
    public String addLTITool(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteId", partName = "siteId") @QueryParam("siteId") String siteId,
            @WebParam(name = "toolTitle", partName = "toolTitle") @QueryParam("toolTitle") String toolTitle,
            @WebParam(name = "properties", partName = "properties") @QueryParam("properties") String properties
        ){
        
        Session session = establishSession(sessionid);

        boolean customTitle = false;

        String toolid = "sakai.basiclti";

        try {

            //get site
            Site siteEdit = siteService.getSite(siteId);

            //add the page
            SitePage sitePageEdit = siteEdit.addPage();
            sitePageEdit.setTitle(toolTitle);
            sitePageEdit.setTitleCustom(true);
            sitePageEdit.setLayout(0);
            sitePageEdit.setPosition(0);
            sitePageEdit.setPopup(false);

            // Check that the tool is visible (not stealthed) and available for this site type (category)
            if (!securityService.isSuperUser(session.getUserId())) {

                Set categories = new HashSet<String>();
                Set<Tool> visibleTools = toolManager.findTools(categories, null);

                boolean toolVisible = false;
                for (Tool tool : visibleTools) {
                    if (tool.getId().equals(toolid)) {
                        toolVisible = true;
                    }
                }

                if (!toolVisible) {
                    log.warn("WS addLTITool(): Permission denied. Must be super user to add a stealthed tool to a site.");
                    throw new RuntimeException("WS addLTITool(): Permission denied. Must be super user to add a stealthed tool to a site.");
                }

                categories.add(siteEdit.getType());
                Set<Tool> availableTools = toolManager.findTools(categories, null);

                boolean toolAvailable = false;
                for (Tool tool : availableTools) {
                    if (tool.getId().equals(toolid)) {
                        toolAvailable = true;
                    }
                }

                if (!toolAvailable) {
                    log.warn("WS addLTITool(): Permission denied. Must be super user to add a tool which is not available for this site type.");
                    throw new RuntimeException("WS addLTITool(): Permission denied. Must be super user to add a tool which is not available for this site type.");
                }
            }

            //add the tool
            ToolConfiguration tool = sitePageEdit.addTool();
            
            //set LTI properties
            setToolProperties(tool, properties);

            tool.setTool(toolid, toolManager.getTool(toolid));

            if (StringUtils.isNotBlank(toolTitle)) {
                tool.setTitle(toolTitle);
            } else {
                tool.setTitle(toolManager.getTool(toolid).getTitle());
            }

            siteService.save(siteEdit);
            log.info("WS addLTITool(): LTI tool added for site:" + siteId);

            return "success";
        } catch (Exception e) {
            log.error("WS addLTITool(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
    }
    
    private void setToolProperties(ToolConfiguration tool, String propList) {
        if(propList != null) {
            for(String prop : propList.split(",")) {
                if(StringUtils.isNotEmpty(prop)) {
                    int index = prop.indexOf(":");
                    if(index >= 0) {
                        try {
                            String propName = prop.substring(0, index);
                            String propValue = prop.substring(index+1);
                            
                            if(StringUtils.isNotEmpty(propValue)) {
                                Properties propsedit = tool.getPlacementConfig();
                                propsedit.setProperty(propName, propValue);
                            }
                        } catch(Exception e){
                            log.error("SakaiScript: setToolProperties(): " + e.getClass().getName() + " : " + e.getMessage());
                        }
                    }
                }
            }
        }
    }

    @WebMethod
    @Path("/getSessionCountForServer")
    @Produces("text/plain")
    @GET
    public Integer getSessionCountForServer(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "serverid", partName = "serverid") @QueryParam("serverid") String serverid,
            @WebParam(name = "millisBeforeExpire", partName = "millisBeforeExpire") @QueryParam("millisBeforeExpire") int millisBeforeExpire) {
        //register the session with presence
        Session s = establishSession(sessionid);

        if (!securityService.isSuperUser()) {
            log.warn("NonSuperUser trying to get Session Count For Server: " + s.getUserId());
            throw new RuntimeException("NonSuperUser trying to get Session Count For Server: " + s.getUserId());
        }
        try {
            Map servers = usageSessionService.getOpenSessionsByServer();
            List matchingServers = (List) getServersByServerId(servers).get(serverid);

            if (matchingServers.size() == 0) {
                log.warn("can't find any sessions for server with id=" + serverid);
                return Integer.valueOf(0);
            }

            Collections.sort(matchingServers);
            // find the latest started server with matching id
            String serverKey = (String) matchingServers.get(matchingServers.size() - 1);

            return getSessionCountForServer(servers, serverKey, millisBeforeExpire);
        } catch (Exception e) {
            log.error("error in getSessionsForServer() ws call:" + e.getMessage(), e);
        }
        return Integer.valueOf(0);
    }


    @WebMethod
    @Path("/getSessionTotalCount")
    @Produces("text/plain")
    @GET
    public int getSessionTotalCount(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "millisBeforeExpire", partName = "millisBeforeExpire") @QueryParam("millisBeforeExpire") int millisBeforeExpire) {
        //register the session with presence
        Session s = establishSession(sessionid);
        if (!securityService.isSuperUser()) {
            log.warn("NonSuperUser trying to get Total Session Count: " + s.getUserId());
            throw new RuntimeException("NonSuperUser trying to get Total Session Count: " + s.getUserId());
        }
        int count = 0;

        try {
            Map servers = usageSessionService.getOpenSessionsByServer();
            Map serversByServerId = getServersByServerId(servers);


            for (Iterator i = serversByServerId.keySet().iterator(); i.hasNext(); ) {
                String serverKey = (String) i.next();
                List matchingServers = (List) serversByServerId.get(serverKey);
                Collections.sort(matchingServers);
                // find the latest started server, and add to count
                count += getSessionCountForServer(servers, (String) matchingServers.get(matchingServers.size() - 1), millisBeforeExpire);
            }
        } catch (Exception e) {
            log.error("error in getSessionsForServer() ws call:" + e.getMessage(), e);
        }
        return Integer.valueOf(count);
    }

    private Integer getSessionCountForServer(Map servers, String serverKey, int millisBeforeExpire) {
        int count = 0;
        List selectedServer = (List) servers.get(serverKey);

        if (selectedServer != null) {
            for (Iterator i = selectedServer.iterator(); i.hasNext(); ) {
                UsageSession session = (UsageSession) i.next();
                Long lastActivityTime = activityService.getLastEventTimeForUser(session.getUserId());
                if (lastActivityTime != null &&
                        ((new Date().getTime() - lastActivityTime) < millisBeforeExpire)) {
                    log.warn("adding count for " + serverKey);
                    count++;
                } else {
                    log.warn("not including user:" + session.getUserEid() +
                            " in active session count last activity was more than " +
                            millisBeforeExpire + " ago or no activity detected.");
                }
            }
        } else {
            log.warn("can't find any sessions for server with id=" + serverKey);
        }
        return Integer.valueOf(count);

    }

    protected Map getServersByServerId(Map servers) {
        Map serverByServerId = new HashMap();

        // create Map of servers key'd by serverId only
        for (Iterator i = servers.keySet().iterator(); i.hasNext(); ) {
            String key = (String) i.next();
            List matchingServers;
            String serverKey = key.split("-")[0];
            if (!serverByServerId.containsKey(serverKey)) {
                matchingServers = new ArrayList();
                serverByServerId.put(serverKey, matchingServers);
            } else {
                matchingServers = (List) serverByServerId.get(serverKey);
            }

            log.warn("adding " + key + " to " + serverKey + " list");
            matchingServers.add(key);
        }
        return serverByServerId;
    }

    /**
     * Check if a user exists (either as an account in Sakai or in any external provider)
     *
     * @param sessionid the id of a valid session
     * @param userid    the internal user id
     * @return true/false
     */
    @WebMethod
    @Path("/checkForUserById")
    @Produces("text/plain")
    @GET
    public boolean checkForUserById(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "userid", partName = "userid") @QueryParam("userid") String userid) {
        Session s = establishSession(sessionid);
        if (!securityService.isSuperUser()) {
            log.warn("NonSuperUser trying to checkForUserById: " + s.getUserId());
            throw new RuntimeException("NonSuperUser trying to checkForUserById: " + s.getUserId());
        }

        try {
            User u = null;
            u = userDirectoryService.getUser(userid);
            if (u != null) {
                return true;
            } else {
                return false;
            }
        } catch (Exception e) {
            log.error("WS checkForUserById(): " + e.getClass().getName() + " : " + e.getMessage());
            return false;
        }
    }


    @WebMethod
    @Path("/isSuperUser")
    @Produces("text/plain")
    @GET
    public boolean isSuperUser(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid) {
        Session s = establishSession(sessionid);

        return securityService.isSuperUser(s.getUserId());

    }

    @WebMethod
    @Path("/resetAllUserWorkspace")
    @Produces("text/plain")
    @GET
    public boolean resetAllUserWorkspace(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid) {
        Session session = establishSession(sessionid);
        //check that ONLY super user's are accessing this
        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS resetAllUserWorkspace(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS resetAllUserWorkspace(): Permission denied. Restricted to super users.");
        }

        try {
            List<String> siteList = siteService.getSiteIds(SelectionType.ANY, null, null,
                    null, SortType.NONE, null);
            if (siteList != null && siteList.size() > 0) {
                for (Iterator i = siteList.iterator(); i.hasNext(); ) {
                    String siteId =  (String) i.next();
                    if (siteService.isUserSite(siteId) && !(siteId.equals("~admin"))){
                        siteService.removeSite(siteService.getSite(siteId));
                    }
                }
            }
        } catch (Throwable t) {
            log.warn(this + ".resetAllUserWorkspace: Error encountered" + t.getMessage(), t);
            return false;
        }

        return true;
    }


    @Path("/changeSitePublishStatus")
    @Produces("text/plain")
    @GET
    public String changeSitePublishStatus(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "published", partName = "published") @QueryParam("published") boolean published) {
        Session session = establishSession(sessionid);

        try {

            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            siteEdit.setPublished(published);
            siteService.save(siteEdit);

        } catch (Exception e) {
            log.error("WS changeSitePublishStatus(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    @WebMethod
    @Path("/checkForMemberInSite")
    @Produces("text/plain")
    @GET
    public boolean checkForMemberInSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid) {
        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS checkForMemberInSite(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS checkForMemberInSite(): Permission denied. Restricted to super users.");
        }

        try {
            Site site = siteService.getSite(siteid);
            String userid = userDirectoryService.getUserByEid(eid).getId();
            Member member = site.getMember(userid);
            if (member == null) {
                return false;
            } else {
                return true;
            }
        } catch (Exception e) {
            return false;
        }
    }

    @WebMethod
    @Path("/getAvailableRoles")
    @Produces("text/plain")
    @GET
    public String getAvailableRoles(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid) {
        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS getAvailableRoles(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS getAvailableRoles(): Permission denied. Restricted to super users.");
        }

        Set roles;
        Iterator iRoles;

        Document dom = Xml.createDocument();
        Node list = dom.createElement("list");
        dom.appendChild(list);
        try {
            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            roles = authzgroup.getRoles();
            for (iRoles = roles.iterator(); iRoles.hasNext(); ) {
                Role r = (Role) iRoles.next();
                Node item = dom.createElement("role");
                Node roleId = dom.createElement("roleId");
                roleId.appendChild(dom.createTextNode(r.getId()));
                Node roleDescription = dom.createElement("roleDescription");
                roleDescription.appendChild(dom.createTextNode(r.getDescription()));
                item.appendChild(roleId);
                item.appendChild(roleDescription);
                list.appendChild(item);
            }
        } catch (Exception e) {
            log.error("WS getAvailableRoles(): " + e.getClass().getName() + " : " + e.getMessage(), e);
            return "";
        }
        return Xml.writeDocumentToString(dom);
    }

    @WebMethod
    @Path("/getExistingFunctions")
    @Produces("text/plain")
    @GET
    public String getExistingFunctions(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionId,
            @WebParam(name = "authzgroupid", partName = "authzgroupid") @QueryParam("authzgroupid") String authzgroupid,
            @WebParam(name = "roleid", partName = "roleid") @QueryParam("roleid") String roleid) {
        Session session = establishSession(sessionId);

        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS getAvailableRoles(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS getAvailableRoles(): Permission denied. Restricted to super users.");
        }

        Document dom = Xml.createDocument();
        Node list = dom.createElement("list");
        dom.appendChild(list);

        try {
            AuthzGroup authzgroup = authzGroupService.getAuthzGroup(authzgroupid);
            Role role = authzgroup.getRole(roleid);

            //get functions that are in this role
            Set existingfunctions = role.getAllowedFunctions();
            Iterator it = existingfunctions.iterator();

            Node item = dom.createElement("functions");
            while (it.hasNext()) {
                Node function = dom.createElement("function");
                function.appendChild(dom.createTextNode((String) it.next()));
                item.appendChild(function);
            }
            list.appendChild(item);
        } catch (Exception e) {
            log.error("WS getAvailableRoles(): " + e.getClass().getName() + " : " + e.getMessage(), e);
            return "";
        }
        return Xml.writeDocumentToString(dom);
    }

    @WebMethod
    @Path("/getSiteDefaultJoinerRole")
    @Produces("text/plain")
    @GET
    public String getSiteDefaultJoinerRole(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid) {

        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS getSiteDefaultJoinerRole(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS getSiteDefaultJoinerRole(): Permission denied. Restricted to super users.");
        }

        try {
            Site site = siteService.getSite(siteid);
            if (site != null) {
                return site.getJoinerRole();
            } else {
                log.warn("WS getSiteDefaultJoinerRole() failed. Unable to find site:" + siteid);
                throw new RuntimeException("WS failed. Unable to find site:" + siteid);
            }
        } catch (Exception e) {
            log.warn("WS getSiteDefaultJoinerRole():"+ e.getClass().getName() + " : " + e.getMessage(), e);
            return e.getClass().getName() + " : " + e.getMessage();
        }
    }

    /**
     * Sets the TimeZone for the user
     *
     * @param sessionid
     *            The session id.
     * @param eid
     *            The user eid.
     * @param timeZoneId
     *            The TimeZone id.
     * @return
     *			  Success or exception message
     */

    @WebMethod
    @Path("/setUserTimeZone")
    @Produces("text/plain")
    @GET
    public String setUserTimeZone(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "timeZoneId", partName = "timeZoneId") @QueryParam("timeZoneId") String timeZoneId){

        Session session = establishSession(sessionid);

        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS setUserTimeZone(): Permission denied. Restricted to super users.");
            throw new RuntimeException("WS setUserTimeZone(): Permission denied. Restricted to super users.");
        }

        String userId = null;
        try {
            User user = userDirectoryService.getUserByEid(eid);
            userId = user.getId();
        } catch (Exception e) {
            log.warn("WS setUserTimeZone() could not fetch user with eid [{}]: {}", eid, e.toString());
            return "error : " + e.getMessage();
        }

        if (userId != null) {
            preferencesService.applyEditWithAutoCommit(userId, edit -> {
                ResourcePropertiesEdit props = edit.getPropertiesEdit(timeService.APPLICATION_ID);
                props.addProperty(TimeService.TIMEZONE_KEY, timeZoneId);
            });
        } else {
            log.warn("WS setUserTimeZone() could not fetch preferences for user [{}]", eid);
            return "error : could not set timezone for user [" + eid + "]";
        }
        return "success";
    }

    /**
     * Activate/Deactivate an user in a site
     *
     * @param 	sessionid 	a valid session id
     * @param 	siteid 		the id of the site
     * @param 	eid 		the id of the user to activate/deactivate
     * @param 	active 		true for activate, false to deactivate
     * @return	true if all went ok or exception otherwise
     * @return	Success or exception message
     */

    @WebMethod
    @Path("/changeSiteMemberStatus")
    @Produces("text/plain")
    @GET
    public String changeSiteMemberStatus(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
            @WebParam(name = "eid", partName = "eid") @QueryParam("eid") String eid,
            @WebParam(name = "active", partName = "active") @QueryParam("active") boolean active){

        Session session = establishSession(sessionid);

        try {
            User user = userDirectoryService.getUserByEid(eid);
            String realmId = siteService.siteReference(siteid);
            if (!authzGroupService.allowUpdate(realmId) || !siteService.allowUpdateSiteMembership(siteid)) {
                String errorMessage = "WS changeSiteMemberStatus(): Site : " + siteid +" membership not updatable ";
                log.warn(errorMessage);
                return errorMessage;
            }
            AuthzGroup realmEdit = authzGroupService.getAuthzGroup(realmId);
            Member userMember = realmEdit.getMember(user.getId());
            if(userMember == null) {
                String errorMessage = "WS changeSiteMemberStatus(): User: " + user.getId() + " does not exist in site : " + siteid ;
                log.warn(errorMessage);
                return errorMessage;
            }
            userMember.setActive(active);
            authzGroupService.save(realmEdit);

            String role = userMember.getRole() != null ? userMember.getRole().getId() : "s";
            List<UserAuditEntry> userAuditList = Collections.singletonList(UserAuditEntry.of(siteid, user.getId(), role,
                    UserAuditService.USER_AUDIT_ACTION_UPDATE, userAuditRegistration.getDatabaseSourceKey(),
                    userDirectoryService.getCurrentUser().getId()));
            userAuditService.addToUserAuditing(userAuditList);
        } catch (Exception e) {
            log.error("WS changeSiteMemberStatus(): " + e.getClass().getName() + " : " + e.getMessage(), e);
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";

    }


    @WebMethod
    @Path("/archiveSite")
    @Produces("text/plain")
    @GET
    public String archiveSite(
            @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
            @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid){

        Session session = establishSession(sessionid);

        // Require user to be an admin
        if (!securityService.isSuperUser(session.getUserId())) {
            log.warn("WS archiveSite(): Permission denied. Must be super user to create a site archive");
            throw new RuntimeException("WS archiveSite(): Permission denied. Must be super user to create a site archive");
        }

        try {
            Site archiveTarget = siteService.getSite(siteid);
        } catch (IdUnusedException e) {
            log.warn("Unable to archive site {}: invalid site id", siteid);
	    return "failed: siteid " + siteid + " not found";
        }

	log.info("Archiving site {}", siteid);

        try {
            String msg = archiveService.archiveAndZip(siteid);
            log.info("Successfully archived site {} - {}", siteid, msg);
        } catch (Exception e) {
            log.error("Failed to archive site: {} - {}", siteid, e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }

        return "success";
    }

    /******************************/
    /** Begin PLU Custom Methods **/
    /******************************/

    /**
     * Add member to specified worksite group
     *
     * @param       sessionid       the id of a valid session
     * @param       siteid          the id of the site that the group is in
     * @param       groupid         the id of the group you want to add the user to
     * @param       eid_list        comma-separated list of eid's for members to add
     * @return      'success'       if successful/exception
     *
     * TODO: This is not returning false if it fails (ie if user isn't in site to begin with). SAK-15334
     */
    public String addListOfMembersToGroup( String sessionid, String siteid, String groupid, String eid_list )
    {
	Session session = establishSession(sessionid);
        try
	    {
                Site site = siteService.getSite(siteid);
                Group group = site.getGroup(groupid);
                if ( group == null )
		    throw new Exception("Could not find group with ID '" + groupid + "'.");

		/* SAKAITWTR-237: Need resiliency regarding locked groups */
		// TODO: Ascertain if this check which worked for 12.x has a more recent alternative 
		/*		if (group.isLocked()) 
				return "failure"; */

                List<String> lEid = Arrays.asList(eid_list.split("\\s*,\\s*"));

                for (String eid : lEid) {
		    eid = eid.trim();
		    // Check if user exists in Sakai.
		    String userid = getInternalUserId(sessionid, eid);
		    if (userid == "")
			throw new Exception("No user defined in Sakai with eid '" + eid + "'.");
		    Role r = site.getUserRole(userid);
		    Member m = site.getMember(userid);
		    group.addMember(userid, r != null ? r.getId() : "", m != null ? m.isActive() : true,    false);
                }
                siteService.save(site);
	    }
        catch (Exception e)
	    {
                String msg = "WS addMemberToGroup(): " + e.getClass().getName() + " : " + e.getMessage();
                log.error(msg);
                return msg;
	    }
        return "success";
    }

    /**
     * Gets the user ID for a given eid.
     *
     * @param       sessionid       the sessionid of a valid session for a super user or the sessionid for the user making the request for their own user ID
     * @param       eid                     the login username (ie jsmith26) of the user you want the user ID for
     * @return                              the user ID (generally a UUID) for the user specified or an empty string ""
     * @throws      Exception       if not a super user and the eid supplied does not match the eid of the session, if user does not exist
     *
     */
    public String getInternalUserId(String sessionid, String eid) throws Exception
    {
        Session session = establishSession(sessionid);

        //if eids don't match and we aren't a super user, abort
        if(!StringUtils.equals(eid, session.getUserEid()) && !securityService.isSuperUser(session.getUserId())) {
	    log.warn("WS getUserId(): Permission denied. Restricted to super users or own user.");
	    //throw new AxisFault("WS getUserId(): Permission denied. Restricted to super users or own user.");
	    throw new Exception("WS getUserId(): Permission denied. Restricted to super users or own user.");
        }

        try {
	    log.warn("WS getInternalUserId called for '" + eid + "', returning '" + userDirectoryService.getUserId(eid) + "'.");
	    return userDirectoryService.getUserId(eid);
        } catch (Exception e) {
	    log.warn("WS getInternalUserId() failed for user: " + eid);
	    return "";
        }
    }

    /**
     * Add a comma-separated string of users to a site with a given role
     *
     * @param      sessionid       the id of a valid session
     * @param      siteid          the id of the site to add the user to
     * @param      eid_list        comma-separated list of login usernames (e.g., "jsmith26,hornersa") you want to add to the site
     * @param      roleid          the id of the role to to give the user in the site
     * @return                             success or exception message
     *
     * TODO: fix for if the role doesn't exist in the site, it is still returning success - SAK-15334
     */
    public String addListOfMembersToSiteWithRole(String sessionid, String siteid, String eid_list, String roleid) throws Exception
    {
        Session session = establishSession(sessionid);

        try {
	    Site site = siteService.getSite(siteid);
	    List<String> lEid = Arrays.asList(eid_list.split("\\s*,\\s*"));

	    for (String eid : lEid) {
		eid = eid.trim();
		// Check if user exists in Sakai.
		if (! checkForUser(sessionid, eid))
		    throw new Exception("No user defined in Sakai with eid '" + eid + "'.");
		String userid = userDirectoryService.getUserByEid(eid).getId();
		site.addMember(userid,roleid,true,false);
	    }
	    siteService.save(site);
        }
        catch (Exception e) {
	    log.error("WS addListOfMembersToSiteWithRole(): " + e.getClass().getName() + " : " + e.getMessage());
	    return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    /**
     * Get all members (both within and without groups) associated with a site
     *
     * @param      sessionid       the id of a valid session
     * @param      siteid          the id of the site to add the user to
     * @return                             XML string of members
     *
     */
    public String getSiteMembership(String sessionid, String siteid) throws Exception
    {
        Session session = establishSession(sessionid);

        try {
	    Set<String> membershipInGroups = new HashSet<String>(); // Used to tally which members are in groups
	    Site site = siteService.getSite(siteid);

	    Document dom = Xml.createDocument();
	    Node list = dom.createElement("list");
	    dom.appendChild(list);

	    for (Iterator itrGroup = site.getGroups().iterator(); itrGroup.hasNext();) {
		Group group = (Group) itrGroup.next();

		Node groupNode = dom.createElement("group");

		Node groupId = dom.createElement("id");
		groupId.appendChild(dom.createTextNode(group.getId()));

		Node groupTitle = dom.createElement("title");
		groupTitle.appendChild(dom.createTextNode(group.getTitle()));

		Node groupDesc = dom.createElement("description");
		groupDesc.appendChild(dom.createTextNode(group.getDescription()));

		groupNode.appendChild(groupId);
		groupNode.appendChild(groupTitle);
		groupNode.appendChild(groupDesc);

		Set<Member> groupMembers = group.getMembers();
		if (groupMembers != null && ! groupMembers.isEmpty()) {
		    Node membershipNode = dom.createElement("membership");
		    for (Iterator itrMember = groupMembers.iterator(); itrMember.hasNext();) {
			Member member = (Member) itrMember.next();
			membershipInGroups.add(member.getUserId());
			membershipNode.appendChild(createMemberNode(dom, member));
		    }
		    groupNode.appendChild(membershipNode);
		}

		list.appendChild(groupNode);
	    }

	    for (Iterator itrAllMembers = site.getMembers().iterator(); itrAllMembers.hasNext();) {
		Member member = (Member) itrAllMembers.next();
		if (! membershipInGroups.contains(member.getUserId())) {
		    Node memberNode = createMemberNode(dom, member);
		    list.appendChild(memberNode);
		}
	    }

	    return Xml.writeDocumentToString(dom);
        }
        catch (Exception e) {
	    log.error("WS getSiteMembership(): " + e.getClass().getName() + " : " + e.getMessage());
	    return e.getClass().getName() + " : " + e.getMessage();
        }
    }

    private Node createMemberNode(Document dom, Member member) {
	Node memberNode = dom.createElement("member");

	Node memberId = dom.createElement("id");
	memberId.appendChild(dom.createTextNode(member.getUserId()));

	Node memberEid = dom.createElement("eid");
	memberEid.appendChild(dom.createTextNode(member.getUserEid()));

	Node memberName = dom.createElement("name");
	memberName.appendChild(dom.createTextNode(member.getUserDisplayId()));

	Node memberRoleId = dom.createElement("roleid");
	memberRoleId.appendChild(dom.createTextNode(member.getRole().getId()));

	memberNode.appendChild(memberId);
	memberNode.appendChild(memberEid);
	memberNode.appendChild(memberRoleId);
	memberNode.appendChild(memberName);

	return memberNode;
    }

    /**
     * Return XML document listing all sites user has read or write access based on their session id.
     *
     * @param       sessionid               the session id of a user who's list of sites you want to retrieve
     * @return                                      xml or an empty list <list/>. The return XML format is below:
     *<list>
     *      <item>
     *              <siteId>!admin</siteId>
     *              <siteTitle>Administration Workspace</siteTitle>
     *      </item>
     *      <item>
     *              ...
     *      </item>
     *      ...
     *</list>
     *
     */
    public String getAllSites(String sessionid) throws Exception
    {
        Session s = establishSession(sessionid);

        try
	    {
                //check that ONLY admin is accessing this
                if(!s.getUserId().equals(userDirectoryService.ADMIN_ID)) {
		    log.warn("WS getAllSites() failed. Restricted to admin user.");
		    throw new Exception("WS failed. Restricted to admin user.");
                }

                List allSites = siteService.getSites(SelectionType.ANY, null, null,
						     null, SortType.TITLE_ASC, null);

                if (allSites == null || allSites.size() == 0) {
		    return "<list/>";
                }


                Document dom = Xml.createDocument();
                Node list = dom.createElement("list");
                dom.appendChild(list);

                for (Iterator i = allSites.iterator(); i.hasNext();)
		    {
			Site site = (Site)i.next();
                        Node item = dom.createElement("item");
                        Node siteId = dom.createElement("siteId");
                        siteId.appendChild( dom.createTextNode(site.getId()) );
                        Node siteTitle = dom.createElement("siteTitle");
                        siteTitle.appendChild( dom.createTextNode(site.getTitle()) );

                        item.appendChild(siteId);
                        item.appendChild(siteTitle);
                        list.appendChild(item);
		    }

                return Xml.writeDocumentToString(dom);
	    }
        catch (Exception e)
	    {
                log.error("WS getSitesUserCanAccess(): " + e.getClass().getName() + " : " + e.getMessage());
                return "<exception/>";
	    }
    }

    public String getAllCourseInstructors(String sessionid) throws Exception
    {
        Session s = establishSession(sessionid);

        try
	    {
                //check that ONLY admin is accessing this
                if(!s.getUserId().equals(userDirectoryService.ADMIN_ID)) {
		    log.warn("WS getAllCourseInstructors() failed. Restricted to admin user.");
		    throw new Exception("WS failed. Restricted to admin user.");
                }

                List allCourseSites = siteService.getSites(SelectionType.ANY, "course", null,
							   null, SortType.TITLE_ASC, null);

                if (allCourseSites == null || allCourseSites.size() == 0) {
		    return "<list/>";
                }

                Document dom = Xml.createDocument();
                Node list = dom.createElement("list");
                dom.appendChild(list);
                HashMap<String, Set<String>> map = new HashMap<String, Set<String>>();

                for (Iterator i = allCourseSites.iterator(); i.hasNext();)
		    {
                        Site site = (Site)i.next();
                        Set<String> instructors_InternalIDs = site.getUsersHasRole("Instructor");
                        for (Iterator j = instructors_InternalIDs.iterator(); j.hasNext();)
			    {
                                String userID = (String) j.next();
                                if (! map.containsKey(userID))
				    {
                                        Set<String> setOfSites = new HashSet<String>();
                                        setOfSites.add(site.getId());
                                        map.put(userID, setOfSites);
				    }
                                else
				    {
                                        Set<String> setOfSites = (Set<String>) map.get(userID);
                                        setOfSites.add(site.getId());
				    }
			    }
		    }
                for (Iterator k = map.keySet().iterator(); k.hasNext();)
		    {
                        String userID = (String) k.next();
                        Set<String> setOfSites = (Set<String>) map.get(userID);
                        String eid = null;
                        try {
			    eid = userDirectoryService.getUser(userID).getEid();
                        }
                        catch (UserNotDefinedException e) {
			    log.warn("An invalid internal user id for an instructor '" + userID + "' is associated with the following sites: " + setOfSites.toString() + ".");
			    e.printStackTrace();
			    continue;
                        }
                        Node item = dom.createElement("item");
                        Node instructorId = dom.createElement("eid");
                        instructorId.appendChild( dom.createTextNode(eid) );

                        Node sites = dom.createElement("sites");
                        sites.appendChild(dom.createTextNode(setOfSites.toString()));

                        item.appendChild(instructorId);
                        item.appendChild(sites);
                        list.appendChild(item);
		    }
                return Xml.writeDocumentToString(dom);
	    }
        catch (Exception e)
	    {
                log.error("WS getAllCourseInstructors(): " + e.getClass().getName() + " : " + e.getMessage());
                e.printStackTrace();
                return "<exception/>";
	    }
    }

    /**
     * Change the short description of a site
     *
     * @param       sessionid               the id of a valid session
     * @param       siteid                  the id of the site you want to change the title of
     * @param       shortDescription        the new description
     * @return                              success or string containing error
     * @throws      Exception
     *
     */
    /*    public String changeSiteShortDescription( String sessionid, String siteid, String shortDescription) throws Exception
    {
        Session session = establishSession(sessionid);

        try {

	    Site siteEdit = null;
	        siteEdit = siteService.getSite(siteid);
		    siteEdit.setShortDescription(shortDescription);
		        siteService.save(siteEdit);

        }
        catch (Exception e) {
	    log.error("WS changeSiteShortDescription(): " + e.getClass().getName() + " : " + e.getMessage());
	        return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
	}*/

    /**
     * Removes a member from a group in a given site
     *
     * @param       sessionid       the id of a valid session
     * @param       siteid          the id of the site you want to remove the user from
     * @param       eid                     the enterprise id of the user that you want to remove from site
     * @param       groupid         the id of the group
     * @return                              success or string containing error
     * @throws      Exception
     *
     */
    public String removeMemberFromGroup(String sessionid, String siteid, String eid, String groupid) throws Exception {

	Session session = establishSession(sessionid);

	try {
	    Site site = siteService.getSite(siteid);
	    String userid = userDirectoryService.getUserByEid(eid).getId();
	    Group group = site.getGroup(groupid);
	    group.removeMember(userid);
	    siteService.save(site);
	} catch (Exception e) {
	    log.error("WS removeMemberFromGroup(): " + e.getClass().getName() + " : " + e.getMessage());
	    return e.getClass().getName() + " : " + e.getMessage();
	}
	return "success";
    }

    /**
     * Removes a group from a given site
     *
     * @param       sessionid       the id of a valid session
     * @param       siteid          the id of the site you want to remove the group from
     * @param       groupid         the id of the group
     * @return                              success or string containing error
     * @throws      Exception
     *
     */
    public String removeGroupFromSite(String sessionid, String siteid, String groupid) throws Exception {

	Session session = establishSession(sessionid);

	try {
	    Site site = siteService.getSite(siteid);
	    Group group = site.getGroup(groupid);
	    site.removeGroup(group);
	    siteService.save(site);
	} catch (Exception e) {
	    log.error("WS removeGroupFromSite(): " + e.getClass().getName() + " : " + e.getMessage());
	    return e.getClass().getName() + " : " + e.getMessage();
	}
	return "success";
    }

    /**
     * Gets the site ID for a given tool ID. Useful for identifying a site from an bug report email
     * which usually provides the ID for the tool, but not the site in which an exceeption occurred.
     *
     * @param       sessionid       the sessionid of a valid session for a super user
     * @param       tooid           a tool ID for a tool used on a particular site
     * @return                              the site ID containing the tool in question. Otherwise, returns null.
     * @throws      Exception       if not a super user
     *
     */

    public String getSiteIdFromToolId(String sessionid, String toolid) throws Exception
    {
        String siteid = null;
        Session s = establishSession(sessionid);

        try
	    {
                //check that ONLY admin is accessing this
                if(!s.getUserId().equals(userDirectoryService.ADMIN_ID)) {
		    log.warn("WS getAllSites() failed. Restricted to admin user.");
		    throw new Exception("WS failed. Restricted to admin user.");
                }
                ToolConfiguration toolConfig = siteService.findTool(toolid);
                String toolTitle = toolConfig.getTitle();
                siteid = toolConfig.getContainingPage().getSiteId();
                siteid += " [Tool Title: '" + toolTitle + "'; Tool: '" + toolConfig.getTool().getId() + "']";
	    }
        catch (Exception e)
	    {
                log.error("WS getSiteIdFromToolId(): " + e.getClass().getName() + " : " + e.getMessage());
	    }

        return siteid;
    }

    /*    public String addTurningPointCloudToSite(String sessionid, String ltiId, String siteId) throws Exception
    {
        String result = null;
        Session s = establishSession(sessionid);

        try {
            //check that ONLY super user's are accessing this
            if(! securityService.isSuperUser(s.getUserId())) {
                String msg = "WS addTurningPointCloudToSite: Permission denied. Restricted to super users.";
                throw new Exception(msg);
            }

            Site site = siteService.getSite(siteId);
            String type = site.getType();

            // We cannot add TT tool to non-course sites.
            if (! type.equalsIgnoreCase("course"))
                throw new Exception("WS addTurningPointCloudToSite: Must be a course site.");

            // Check TT tool
            boolean isTurningTechToolPresent = true;
            String tt_registration = "sakai.turningtool";
            Collection<ToolConfiguration> col_tt = site.getTools(tt_registration);
            if ((col_tt == null) || (col_tt.size() == 0))
                isTurningTechToolPresent = false;
            else if (col_tt.size() > 1)
                throw new Exception("WS addTurningPointCloudToSite: More than one Turning Technologies tool present in site.");

            if (! isTurningTechToolPresent) {
                String tt = "TurningTechnologies";
                // TODO: Check for failure and throw exception?
                String r1 = this.addNewPageToSite(sessionid, siteId, tt, 0);
                String r2 = this.addNewToolToPage(sessionid, siteId, tt, tt, tt_registration, "0,0");

                // Refresh the site object
                site = siteService.getSite(siteId);
            }

            // Is tt tool page hidden? - See SitePageEditHanlder.pageVisibilityHelper in site-manage
            // If visible, then hide this tool because the TT tool is irrelevant to students.
            col_tt = site.getTools(tt_registration);
            if (col_tt.size() != 1)
                throw new Exception("WS addTurningPointCloudToSite: One Turning Technologies tool should now be present in the site.");
            Iterator<ToolConfiguration> iterator = col_tt.iterator();
            ToolConfiguration tc = iterator.next();
            Properties placeConfig = tc.getPlacementConfig();
            String PORTAL_VISIBLE = "sakai-portal:visible";
            String visibility = placeConfig.getProperty(PORTAL_VISIBLE);

            if (visibility == null || "true".equalsIgnoreCase(visibility)) {
                placeConfig.setProperty(PORTAL_VISIBLE, "false");
                tc.save();
                siteService.save(site);
            }
            // Check if TPC external tool exists in site
            String tpc_title = "Turning Account";
            boolean isTurningPointCloudToolPresent = false;
            Collection<ToolConfiguration> col_tpc = site.getTools("sakai.web.168");
            if (! (col_tpc == null || col_tt.size() == 0)) {
                Iterator<ToolConfiguration> itr = col_tpc.iterator();
                while (itr.hasNext()) {
                    tc = itr.next();
                    if (tpc_title.equals(tc.getTitle())) {
                        isTurningPointCloudToolPresent = true;
                        break;
                    }
                }
            }

            if (! isTurningPointCloudToolPresent) {
                // Add TPC tool from the admin External Tools helper
                Properties prop = new Properties();
                prop.setProperty("tool_id", ltiId);
                prop.setProperty("SITE_ID", siteId);

		LTIService ltiService = (LTIService) ComponentManager.get(LTIService.class.getName());
                Object retval = ltiService.insertToolContent(null, ltiId, prop, "!admin");
                if (retval instanceof String) {
                    return "ERROR: " + (String) retval;
                }

                String id = ((Long) retval).toString();
                //SAK-32360 ltiservice always requires siteID
		retval = ltiService.insertToolSiteLink(id, tpc_title, siteId);
            }

            // TODO: Check if ltiTool already has been mapped to this site.
            // (i.e., look for tool_id, SITE_ID entry in lti_content)

            result = "Success";
        }
        catch (Exception e)
	    {
                e.printStackTrace();
                log.error("WS addTurningPointCloudToSite(): " + e.getClass().getName() + " : " + e.getMessage());
	    }

        if (result != null)
            return result;
        else
            return "Failed";
	    } */

    /*    public String archiveSite(String sessionId, String siteId) throws Exception {
	Session s = establishSession(sessionId);

        if(! securityService.isSuperUser(s.getUserId())) {
            String msg = "WS archiveSite: Permission denied. Restricted to super users.";
            throw new Exception(msg);
        }

	ArchiveService archiveService = (org.sakaiproject.archive.api.ArchiveService) ComponentManager.get(org.sakaiproject.archive.api.ArchiveService.class);

        return archiveService.archive(siteId);
	} */


    /*    public String addInstructorNotesGroupAndImportSite(String sessionId, String siteId, String fileId) throws Exception {
	return importSiteImpl(sessionId, siteId, fileId, true);
    }	

    public String importSite(String sessionId, String siteId, String fileId) throws Exception {
	return importSiteImpl(sessionId, siteId, fileId, false);
	} */

    /*    private String importSiteImpl(String sessionId, String siteId, String fileId, boolean addInstructorNotesGroup) throws Exception {

	Session s = establishSession(sessionId);

        if(! securityService.isSuperUser(s.getUserId())) {
            String msg = "WS importSite: Permission denied. Restricted to super users.";
            throw new Exception(msg);
        }

	ArchiveService archiveService = (org.sakaiproject.archive.api.ArchiveService) ComponentManager.get(org.sakaiproject.archive.api.ArchiveService.class);

        return archiveService.merge(fileId, siteId, null, addInstructorNotesGroup);
	} */

    /**
     * Remove a page from a site
     *
     * @param sessionid the id of a valid session
     * @param siteid    the id of the site to remove the page from
     * @param pagetitle the title of the page to remove
     * @return success or exception message
     * <p/>
     * TODO: fix for if the page title is blank it removes nothing and is still returning success - SAK-15334\
     * TODO: fix for ConcurrentModficationException being thrown - SAK-15337. Is this because it removes via pagetitle but can allow multiple page titles of the same name?
    */
    @WebMethod
    @Path("/removePageFromSite")
    @Produces("text/plain")
    @GET
    public String removeSecondPageFromSiteWithTitle (
				     @WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,
				     @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,
				     @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle) throws Exception {
        Session session = establishSession(sessionid);
	if(! securityService.isSuperUser(session.getUserId())) {
            String msg = "WS removeSecondPageFromSiteWithTitle: Permission denied. Restricted to super users.";
            throw new Exception(msg);
        }
        try {
	    boolean firstFound = false;
	    Site siteEdit = null;
	    siteEdit = siteService.getSite(siteid);
	    SitePage toRemove = null;
	    List pageEdits = siteEdit.getPages();
	    Iterator i = pageEdits.iterator();
	    while (i.hasNext() && toRemove == null) {
		SitePage pageEdit = (SitePage) i.next();
		if (pageEdit.getTitle().equals(pagetitle)) {
		    if (firstFound) {
			toRemove = pageEdit;
		    } else {
			firstFound = true;
		    }
		}
	    }

	    siteEdit.removePage(toRemove);
	    siteService.save(siteEdit);
	    
	    /*
            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            ArrayList remPages = new ArrayList();
            List pageEdits = siteEdit.getPages();
            for (Iterator i = pageEdits.iterator(); i.hasNext(); ) {
                SitePage pageEdit = (SitePage) i.next();
                if (pageEdit.getTitle().equals(pagetitle)) {
                    remPages.add(pageEdit);
                }
            }

            for (Iterator i = remPages.iterator(); i.hasNext(); ) {
                SitePage pageEdit = (SitePage) i.next();
                siteEdit.removePage(pageEdit);
            }

            siteService.save(siteEdit);
	    */

        } catch (Exception e) {
            log.error("WS removeSecondPageFromSiteWithTitle(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }

    public String removeFirstPageFromSiteWithTitle(@WebParam(name = "sessionid", partName = "sessionid") @QueryParam("sessionid") String sessionid,						      @WebParam(name = "siteid", partName = "siteid") @QueryParam("siteid") String siteid,							         @WebParam(name = "pagetitle", partName = "pagetitle") @QueryParam("pagetitle") String pagetitle) throws Exception {
        Session session = establishSession(sessionid);

        try {
            Site siteEdit = null;
            siteEdit = siteService.getSite(siteid);
            SitePage toRemove = null;
            List pageEdits = siteEdit.getPages();
            Iterator i = pageEdits.iterator();
            while (i.hasNext() && toRemove == null) {
                SitePage pageEdit = (SitePage) i.next();
                if (pageEdit.getTitle().equals(pagetitle)) {
		    toRemove = pageEdit;
                }
            }

            siteEdit.removePage(toRemove);
            siteService.save(siteEdit);
        } catch (Exception e) {
            log.error("WS removePageFromSite(): " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }
    
    /*    public String postPABanner(String sessionid) throws Exception{
	Session session = establishSession(sessionid);
	String returnVal = "";
	if(! securityService.isSuperUser(session.getUserId())) {
            String msg = "WS postPABanner: Permission denied. Restricted to super users.";
            throw new Exception(msg);
        }

	try {
	    //Banner b = new Banner(String message, String hosts, boolean active, long startTime, long endTime, String type);
	    long now = Instant.now().toEpochMilli();
	    Banner b = new Banner("The system will shut down shortly for maintentance",
				  null, true,
				  now, now + 3600000, "high");

	    PASystem paSystem = ComponentManager.get(PASystem.class);
	    returnVal = paSystem.getBanners().createBanner(b);
	} catch (Exception e) {
	    log.error("WS postPABanner: " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
	}
	return returnVal;
	
    }

    public String deletePABanner(String sessionid, String uuid) throws Exception{
	Session session = establishSession(sessionid);

        if(! securityService.isSuperUser(session.getUserId())) {
            String msg = "WS postPABanner: Permission denied. Restricted to super users.";
            throw new Exception(msg);
	}

	try {
	    PASystem paSystem = ComponentManager.get(PASystem.class);
	    paSystem.getBanners().deleteBanner(uuid);
	} catch (Exception e) {
            log.error("WS postPABanner: " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";

	} */
	/*
    public String lookupUserByEmail(String sessionid, String email) throws Exception
    {
        Session session = establishSession(sessionid);

        try {
            if(! securityService.isSuperUser(session.getUserId())) {
                String msg = "WS lookupUserByEmail: Permission denied. Restricted to super users.";
                throw new Exception(msg);
            }

            log.warn("UserDirectoryService implemented by: " + userDirectoryService.getClass().getName());

            Collection<User> users = userDirectoryService.findUsersByEmail(email);

            if ((users == null) || (users.isEmpty())) {
                log.warn("No users found with email address: " + email);
            }
            else {
                for (Iterator<User> i = users.iterator(); i.hasNext();) {
		    User u = (User) i.next();
		    log.warn("User '" + u.getEid() + "' found with email address: " + email);
                }
            }

        }
        catch (Exception e) {
	    log.error("WS lookupUserByEmail: " + e.getClass().getName() + " : " + e.getMessage());
	    return e.getClass().getName() + " : " + e.getMessage();
        }
        return "success";
    }
	*/
    public String changeWorksiteInformationPanelTitle(String sessionid, String siteid, String pageId,
						      String toolId, String siteTitle) throws Exception
    {
	Session session = establishSession(sessionid);
	
	try {
	    if(! securityService.isSuperUser(session.getUserId())) {
		String msg = "WS changeWorksiteInformationPanelTitle: Permission denied. Restricted to super users.";
		throw new Exception(msg);
	    }

	    Site siteEdit = siteService.getSite(siteid);

	    SitePage page = siteEdit.getPage(pageId);
	    ToolConfiguration toolConfig = page.getTool(toolId);

	    // We're changing "Worksite Information" to the title of the site
	    toolConfig.setTitle(siteTitle);
	    siteService.save(siteEdit);
	}
	catch (Exception e) {  
		log.error("WS changeWorksiteInformationPanelTitle: " + e.getClass().getName() + " : " + e.getMessage());
	 	return e.getClass().getName() + " : " + e.getMessage();
	}
	return "success";
    }

    /** This method is developed at PLU solely for use with the Preview Course in Sakai 12 
        form, which needs to remove an extra forum for sites copied from the production server                                             
        to the demo server. The extra forum pre-exists copying content into                                                                
        the site via a Site Archive xml import.                                                                                            
    */
    /*     public String removeExtraForum(String sessionid, String siteid)
    {
	String forumsTool = "sakai.forums";
	Session session = establishSession(sessionid);
	String result = "failure";
	
	try {
	    if(! securityService.isSuperUser(session.getUserId())) {
		String msg = "WS removeExtraForums: Permission denied. Restricted to super users.";
		throw new Exception(msg);
	    }

	    boolean foundForums = false;
	    Site site = siteService.getSite(siteid);
	    String siteTitle = site.getTitle();

	    DiscussionForumService dfs = null;
	    for (Iterator i = entityManager.getEntityProducers().iterator(); i.hasNext();) {
    		EntityProducer ep = (EntityProducer) i.next();
		if (ep instanceof DiscussionForumService) {
		    dfs = (DiscussionForumService) ep;
		    break;
		}
	    }

	    result = dfs.removeExtraForum(siteid, siteTitle);
	}
	catch (Exception e) {  
		log.error("WS removeExtraForums: " + e.getClass().getName() + " : " + e.getMessage());
	 	return e.getClass().getName() + " : " + e.getMessage();
	}
	return result;

	} */

    /**
     * This method is to be used only once for updating COLLECTION_CONTENT folder properties 
     * during the upgrade from Sakai 2.9 to 12 so that the DAV:displayname should be set to "Home" and not "My Workspace".
     *
     * This method is coded with the assumption that database queries upstream have been performed
     * such that this method will be called only for those folders that still have "My Workspace" set for their
     * DAV:displayname property, which is stored in the database as a binary blob.
     */
    public String updateHomeResourcesFolder(String sessionid, String folderid) throws Exception
    {
	String home = "Home";

	Session session = establishSession(sessionid);
	
	try {
	    if(! securityService.isSuperUser(session.getUserId())) {
		String msg = "WS updateHomeResourcesFolder: Permission denied. Restricted to super users.";
		throw new Exception(msg);
	    }

	    String propertyName = ResourceProperties.PROP_DISPLAY_NAME;
	    contentHostingService.addProperty(folderid, propertyName, home);
	}
	catch (Exception e) {  
		log.error("WS updateHomeResourcesFolder: " + e.getClass().getName() + " : " + e.getMessage());
	 	return e.getClass().getName() + " : " + e.getMessage();
	}
	return "success";
    }

    /*    public String checkQuota(String sessionid, String siteid) throws Exception
    {
	Session session = establishSession(sessionid);
	
	try {
	    if(! securityService.isSuperUser(session.getUserId())) {
		String msg = "WS checkQuota: Permission denied. Restricted to super users.";
		throw new Exception(msg);
	    }

	    String collectionId = "/group/" + siteid + "/";
	    ContentCollection collection = contentHostingService.getCollection(collectionId);
	    long quota = contentHostingService.getQuota(collection);
	    long usage = collection.getBodySizeK();

	    Long u = new Long(usage);
	    log.info("Usage for " + siteid + ": " + u.toString());

	    String result = null;

	    if (quota > 0) {
		Long up = new Long(usage * 100 / quota);
		result = up.toString();
		log.info("Usage percentage for " + siteid + ": " + up.toString());
	    }
	    else {
		result = "99999";
		log.warn("Usage percentage for " + siteid + " is UNLIMITED!!!");
	    }
	    
	    return result;
		
	}
	catch (Exception e) {  
		log.error("WS checkQuota: " + e.getClass().getName() + " : " + e.getMessage());
	 	return e.getClass().getName() + " : " + e.getMessage();
	}

	} */

    public String getUserSessionStats(String sessionid) throws Exception
    {
	Session session = establishSession(sessionid);
	
	try {
	    if(! securityService.isSuperUser(session.getUserId())) {
		String msg = "WS getUserSessionStats: Permission denied. Restricted to super users.";
		throw new Exception(msg);
	    }

	    StringBuffer result = new StringBuffer();

	    Map<String,List<UsageSession>> sessionsByServer = 
		org.sakaiproject.event.cover.UsageSessionService.getOpenSessionsByServer();
	    
	    int total = 0;
	    Iterator<Map.Entry<String,List<UsageSession>>> itr = sessionsByServer.entrySet().iterator();
	    while (itr.hasNext()) {
		Map.Entry<String,List<UsageSession>> entry = itr.next();
		result.append("Server name: " + entry.getKey() + "; ");
		List<UsageSession> val = entry.getValue();
		int numUsers = val.size();
		total += numUsers;
		result.append("Number of sessions: " + Integer.toString(numUsers) + "; ");
	    }
	    result.append("Total: " + Integer.toString(total));

	    String stat = result.toString();
	    log.info(stat);

	    return stat;
		
	}
	catch (Exception e) {  
		log.error("WS getUserSessionStats: " + e.getClass().getName() + " : " + e.getMessage());
	 	return e.getClass().getName() + " : " + e.getMessage();
	}

    }

    public String testUserDirectoryService(String sessionid) throws Exception
    {
        Session session = establishSession(sessionid);

        try {
            if(! securityService.isSuperUser(session.getUserId())) {
                String msg = "WS testUserDirectoryService: Permission denied. Restricted to super users.";
                throw new Exception(msg);
            }

            String result;
            if (userDirectoryService == null)
                result = "FAILURE: UDS not configured correctly for LDAP";
            else {
                result = "SUCCESS: UDS is an object of class '" + userDirectoryService.getClass().getName() + "'";
            }
            return result;

        }
        catch (Exception e) {
            log.error("WS testUserDirectoryService: " + e.getClass().getName() + " : " + e.getMessage());
            return e.getClass().getName() + " : " + e.getMessage();
        }

    }


    public String createEmptyCourseSite(String sessionId, String siteId, String siteTitle) throws Exception {
	if (!checkForSite(sessionId, siteId)) {
		addNewSite(sessionId, siteId, siteTitle, "", "", "", "", false, "Student", false, false, "", "course");
	}

	return "Success";
    }


}
