/**********************************************************************************
 * $URL$
 * $Id$
 ***********************************************************************************
 *
 * Copyright (c) 2003, 2004, 2005, 2006, 2007, 2008 Sakai Foundation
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
 *
 **********************************************************************************/

package org.sakaiproject.authz.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Stack;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.sakaiproject.authz.api.AuthzGroupService;
import org.sakaiproject.authz.api.SecurityAdvisor;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.entity.api.EntityManager;
import org.sakaiproject.entity.api.Reference;
import org.sakaiproject.exception.IllegalSecurityAdvisorException;
import org.sakaiproject.ignite.AuthorizationCache;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.thread_local.api.ThreadLocalManager;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Implementation of the SecurityService interface that provides security and authorization 
 * functionality for the Sakai system. This class manages permission checking, security advisors, 
 * role swapping, and caching of security decisions.
 *
 * <p>The SakaiSecurity service handles:
 * <ul>
 * <li>Permission checking (unlock operations) for users, functions, and entity references</li>
 * <li>Security advisor stack management for temporary permission overrides</li>
 * <li>Role swapping functionality for viewing content as different roles</li>
 * <li>Caching of security decisions to improve performance</li>
 * <li>Super user privilege checking</li>
 * <li>Integration with Sakai's authorization group (realm) system</li>
 * <li>Event-based cache invalidation when realms or permissions change</li>
 * </ul>
 *
 * <p>This implementation uses a multi-level caching strategy with separate caches for 
 * super user permissions and regular content permissions. Cache entries are automatically 
 * invalidated when relevant realm changes occur through the event system.
 *
 * <p>Thread-local storage is used to maintain security advisor stacks, allowing temporary 
 * permission modifications within specific execution contexts.
 *
 * <p>DbAuthzGroupService observes realm changes and invalidates the authorization caches.
 */
@Slf4j
public class SakaiSecurity implements SecurityService {
    protected final static String ADVISOR_STACK = "SakaiSecurity.advisor.stack"; // ThreadLocalManager key for our SecurityAdvisor Stack
    protected static final String ROLE_VIEW = "role.view";

    @Setter protected AuthzGroupService authzGroupService;
    @Setter protected EntityManager entityManager;
    @Setter protected CacheManager cacheManager;
    @Setter protected SessionManager sessionManager;
    @Setter protected ThreadLocalManager threadLocalManager;
    @Setter protected UserDirectoryService userDirectoryService;
    @Setter protected ServerConfigurationService serverConfigurationService;

    protected Cache m_callCache = null; // A cache of calls to the service and the results
    private Cache m_contentCache; // holds the content authz check cached results
    private Cache m_superCache; // holds the superuser check cached results
    protected int m_cacheMinutes = 3; // The # minutes to cache the security answers. 0 disables the cache
    boolean cacheDebug = false; // Enable cache debugging output in the logs [memory.SecurityService.debug=true]
    boolean cacheDebugDetailed = false; // Show extra details in the debugging including hits and misses, adds, ref conversions, all current entries data [memory.SecurityService.debugDetails=true]
    private List<SecurityAdvisor> registeredSecurityAdvisors = new CopyOnWriteArrayList<>();

    public void init() {
        // <= 0 minutes indicates no caching desired
        if (m_cacheMinutes > 0) {
            cacheDebug = serverConfigurationService.getBoolean("memory.SecurityService.debug", false);
            if (cacheDebug) {
                log.warn("SecurityService DEBUG logging is enabled... this is very bad for PRODUCTION and should only be used for DEVELOPMENT");
                cacheDebugDetailed = serverConfigurationService.getBoolean("memory.SecurityService.debugDetails", cacheDebugDetailed);
            } else {
                cacheDebugDetailed = false;
            }

            m_callCache = AuthorizationCache.PERMISSIONS.get(cacheManager);
            m_superCache = AuthorizationCache.SUPER.get(cacheManager);
            m_contentCache = AuthorizationCache.CONTENT.get(cacheManager);
        }
    }

    /**
     * Set the # minutes to cache a security answer.
     *
     * @param time
     *        The # minutes to cache a security answer (as an integer string).
     */
    public void setCacheMinutes(String time) {
        m_cacheMinutes = Integer.parseInt(time);
    }

    private Boolean cachedDecision(Cache cache, String key) {
        if (cache == null) {
            return null;
        }
        Boolean decision = cache.get(key, Boolean.class);
        if (cacheDebugDetailed) {
            log.info("Security cache lookup for {} returned {}", key, decision);
        }
        return decision;
    }

    private void cacheDecision(Cache cache, String key, boolean decision) {
        if (cache != null) {
            cache.put(key, decision);
            if (cacheDebugDetailed) {
                log.info("Cached security decision for {} as {}", key, decision);
            }
        }
    }

    private String permissionKey(String userId, String role, String function, String reference) {
        if (role == null) role = "";
        // SPECIAL conversion to reduce duplicate caching data
        if (!reference.startsWith("/site") && !reference.startsWith("/content")) {
            // try to convert this from a special reference down to the authzgroup ref
            Reference ref = entityManager.newReference(reference);
            Collection<String> azgs = ref.getAuthzGroups(userId);
            for (String azgRef : azgs) {
                if (azgRef.startsWith("/site")) {
                    if (cacheDebug) log.warn("SScache:converted ref {} to {}", reference, azgRef);
                    reference = azgRef;
                    break;
                }
            }
        }
        // NOTE: userId can be a null for this, others cannot be
        return "unlock@" + userId + "@" + role + "@" + function + "@" + reference;
    }

    public void destroy() {
        log.info("destroy()");
    }

    @Override
    public boolean isSuperUser() {
        User user = userDirectoryService.getCurrentUser();
        if (user == null) return false;

        return isSuperUser(user.getId());
    }

    @Override
    public boolean isSuperUser(String userId) {
        // if no user or the no-id user (i.e., the anon user)
        if ((userId == null) || (userId.isEmpty())) return false;

        // check the cache
        String key = "super@" + userId;
        Boolean cached = cachedDecision(m_superCache, key);
        if (cached != null) return cached;

        boolean rv = false;

        // these known ids are super
        if (UserDirectoryService.ADMIN_ID.equalsIgnoreCase(userId)) {
            rv = true;
        } else if ("postmaster".equalsIgnoreCase(userId)) {
            rv = true;
        } else {
            // if the user has site modification rights in the "!admin" site, welcome aboard!
            if (authzGroupService.isAllowed(userId, SiteService.SECURE_UPDATE_SITE, "/site/!admin")) {
                rv = true;
            }
        }

        // cache
        cacheDecision(m_superCache, key, rv);

        return rv;
    }

    @Override
    public boolean unlock(String lock, String resource) {
        return unlock(userDirectoryService.getCurrentUser(), lock, resource);
    }

    @Override
    public boolean unlock(User u, String function, String entityRef) {
        // pick up the current user if needed
        User user = u;
        if (user == null) {
            user = userDirectoryService.getCurrentUser();
        }
        return unlock(user.getId(), function, entityRef);
    }

    @Override
    public boolean unlock(String userId, String function, String entityRef) {
        return unlock(userId, function, entityRef, null);
    }

    @Override
    public boolean unlock(String userId, String function, String entityRef, Collection<String> azgs) {
        // make sure we have complete parameters (azgs is optional)
        if (userId == null || function == null || entityRef == null) {
            log.warn("unlock(): null: {} {} {}", userId, function, entityRef);
            return false;
        }

        // if super user or site.visit.unp for users that are in role view mode
        // when a better way of ensuring certain users have specific permissions, this should be removed
        if (isSuperUser(userId) || (SiteService.SITE_VISIT_UNPUBLISHED.equals(function) && isUserRoleSwapped())) {
            return true;
        }

        // let the advisors have a crack at it, if we have any
        // Note: this cannot be cached without taking into consideration the exact advisor configuration -ggolden
        SecurityAdvisor.SecurityAdvice advice = adviseIsAllowed(userId, function, entityRef);
        if (advice != SecurityAdvisor.SecurityAdvice.PASS) {
            return advice == SecurityAdvisor.SecurityAdvice.ALLOWED;
        }

        // check with the AuthzGroups appropriate for this entity
        return checkAuthzGroups(userId, function, entityRef, azgs);
    }

    /**
     * Check the appropriate AuthzGroups for the answer - this may be cached
     *
     * @param userId
     *        The user id.
     * @param function
     *        The security function.
     * @param entityRef
     *        The entity reference string.
     * @return true if allowed, false if not.
     */
    protected boolean checkAuthzGroups(String userId, String function, String entityRef, Collection<String> azgs) {
        // get this entity's AuthzGroups if needed
        if (azgs == null) {
            // make a reference for the entity
            Reference ref = entityManager.newReference(entityRef);
            azgs = ref.getAuthzGroups(userId);
        }

        // need to know whether role swap is in effect, since we can't share the cache entry between sessions
        // that are swapped and not swapped

        String roleswap = getUserEffectiveRole();

        // check the cache
        String key = permissionKey(userId, roleswap, function, entityRef);
        Cache cache = key.contains("@/content") ? m_contentCache : m_callCache;
        Boolean cached = cachedDecision(cache, key);
        if (cached != null) return cached;

        boolean allowed = authzGroupService.isAllowed(userId, function, azgs);
        cacheDecision(cache, key, allowed);
        return allowed;
    }

    /**
     * Access the List the Users who can unlock the lock for use with this resource.
     *
     * @param lock
     *        The lock id string.
     * @param reference
     *        The resource reference string.
     * @return A List (User) of the users can unlock the lock (maybe empty).
     */
    @Override
    public List<User> unlockUsers(String lock, String reference) {
        if (reference == null) {
            log.warn("unlockUsers(): null resource: {}", lock);
            return new ArrayList<>();
        }

        // make a reference for the resource
        Reference ref = entityManager.newReference(reference);

        // get this resource's Realms
        Collection<String> realms = ref.getAuthzGroups();

        // get the users who can unlock in these realms
        List<String> ids = new ArrayList<>(authzGroupService.getUsersIsAllowed(lock, realms));

        // convert the set of Users into a sorted list of users
        // and filter them so that only real users are displayed (not simulated users for the role view)
        return userDirectoryService.getUsers(ids).stream()
                .filter(user -> !UserDirectoryService.ROLEVIEW_USER_TYPE.equals(user.getType()))
                .sorted()
                .collect(Collectors.toList());
    }

    /**
     * Get the thread-local security advisor stack, possibly creating it
     *
     * @param force
     *        if true, create if missing
     */
    @SuppressWarnings("unchecked")
    protected Stack<SecurityAdvisor> getAdvisorStack(boolean force) {
        Stack<SecurityAdvisor> advisors = (Stack<SecurityAdvisor>) threadLocalManager.get(ADVISOR_STACK);
        if ((advisors == null) && force) {
            advisors = new Stack<>();
            threadLocalManager.set(ADVISOR_STACK, advisors);
        }

        return advisors;
    }

    /**
     * Remove the thread-local security advisor stack
     */
    protected void dropAdvisorStack() {
        threadLocalManager.set(ADVISOR_STACK, null);
    }

    /**
     * Check the advisor stack - if anyone declares ALLOWED or NOT_ALLOWED, stop and return that, else, while they PASS, keep checking.
     *
     * @param userId
     *        The user id.
     * @param function
     *        The security function.
     * @param reference
     *        The Entity reference.
     * @return ALLOWED or NOT_ALLOWED if an advisor makes a decision, or PASS if there are no advisors, or they cannot make a decision.
     */
    protected SecurityAdvisor.SecurityAdvice adviseIsAllowed(String userId, String function, String reference) {
        Stack<SecurityAdvisor> advisors = getAdvisorStack(false);
        if (((advisors == null) || (advisors.isEmpty())) && registeredSecurityAdvisors.isEmpty()) return SecurityAdvisor.SecurityAdvice.PASS;

        if (advisors != null) {
            // a Stack grows to the right - process from top to bottom
            for (int i = advisors.size() - 1; i >= 0; i--) {
                SecurityAdvisor advisor = advisors.elementAt(i);

                SecurityAdvisor.SecurityAdvice advice = advisor.isAllowed(userId, function, reference);
                if (advice != SecurityAdvisor.SecurityAdvice.PASS) {
                    return advice;
                }
            }
        }

        for (SecurityAdvisor registeredAdvisor : registeredSecurityAdvisors) {
            SecurityAdvisor.SecurityAdvice advice = registeredAdvisor.isAllowed(userId, function, reference);
            if (advice != SecurityAdvisor.SecurityAdvice.PASS) {
                return advice;
            }
        }

        return SecurityAdvisor.SecurityAdvice.PASS;
    }

    @Override
    public void registerAdvisor(SecurityAdvisor advisor) {
        registeredSecurityAdvisors.add(advisor);
    }

    @Override
    public void unregisterAdvisor(SecurityAdvisor advisor) {
        registeredSecurityAdvisors.remove(advisor);
    }

    @Override
    public void pushAdvisor(SecurityAdvisor advisor) {
        Stack<SecurityAdvisor> advisors = getAdvisorStack(true);
        advisors.push(advisor);
    }

    @Override
    public SecurityAdvisor popAdvisor(SecurityAdvisor advisor) {
        Stack<SecurityAdvisor> advisors = getAdvisorStack(false);
        if (advisors == null) return null;

        SecurityAdvisor rv = null;

        if (!advisors.isEmpty()) {
            if (advisor == null) {
                // TODO: This seems dangerous to me. What if null is accidentally supplied and this
                // results in another advisor being popped off the stack? Seems like a very bad idea
                rv = advisors.pop();
            } else {
                SecurityAdvisor sa = advisors.peek();
                if (advisor.equals(sa)) {
                    rv = advisors.pop();
                } else {
                    // Code is attempting to popAdvisor in the wrong order, so we destroy the stack to be safe
                    dropAdvisorStack();
                    throw new IllegalSecurityAdvisorException("SecurityAdvisor not called in correct order");
                }
            }
        }

        if (advisors.isEmpty()) dropAdvisorStack();
        return rv;
    }

    @Override
    public SecurityAdvisor popAdvisor() {
        return popAdvisor(null);
    }

    @Override
    public boolean hasAdvisors() {

        Stack<SecurityAdvisor> advisors = getAdvisorStack(false);

        if (advisors != null && !advisors.isEmpty()) return true;

        return false;
    }

    @Override
    public boolean setUserEffectiveRole(String azGroupId, String role) {
        // set the session attribute with the roleid
        sessionManager.getCurrentSession().setAttribute(ROLE_VIEW, role);

        return true;
    }

    @Override
    public String getUserEffectiveRole() {
        return (String) sessionManager.getCurrentSession().getAttribute(ROLE_VIEW);
    }

    @Override
    public boolean isUserRoleSwapped() {
        final String effectiveRole = getUserEffectiveRole();
        return StringUtils.isNotBlank(effectiveRole);
    }
}
