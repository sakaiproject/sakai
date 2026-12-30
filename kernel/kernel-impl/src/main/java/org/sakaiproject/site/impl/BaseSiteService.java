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

package org.sakaiproject.site.impl;

import java.io.PrintWriter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Observable;
import java.util.Objects;
import java.util.Observer;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.Vector;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.validator.routines.UrlValidator;
import org.sakaiproject.authz.api.AuthzGroup;
import org.sakaiproject.authz.api.AuthzGroupService;
import org.sakaiproject.authz.api.AuthzPermissionException;
import org.sakaiproject.authz.api.AuthzRealmLockException;
import org.sakaiproject.authz.api.FunctionManager;
import org.sakaiproject.authz.api.GroupNotDefinedException;
import org.sakaiproject.authz.api.Member;
import org.sakaiproject.authz.api.SecurityAdvisor;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.component.cover.ComponentManager;
import org.sakaiproject.entity.api.ContextObserver;
import org.sakaiproject.entity.api.Entity;
import org.sakaiproject.entity.api.EntityAccessOverloadException;
import org.sakaiproject.entity.api.EntityCopyrightException;
import org.sakaiproject.entity.api.EntityManager;
import org.sakaiproject.entity.api.EntityNotDefinedException;
import org.sakaiproject.entity.api.EntityPermissionException;
import org.sakaiproject.entity.api.EntityProducer;
import org.sakaiproject.entity.api.HardDeleteAware;
import org.sakaiproject.entity.api.HttpAccess;
import org.sakaiproject.entity.api.Reference;
import org.sakaiproject.entity.api.ResourceProperties;
import org.sakaiproject.entity.api.ResourcePropertiesEdit;
import org.sakaiproject.event.api.Event;
import org.sakaiproject.event.api.EventTrackingService;
import org.sakaiproject.event.api.Notification;
import org.sakaiproject.event.api.NotificationAction;
import org.sakaiproject.event.api.NotificationService;
import org.sakaiproject.event.api.UsageSessionService;
import org.sakaiproject.exception.IdInvalidException;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.IdUsedException;
import org.sakaiproject.exception.PermissionException;
import org.sakaiproject.exception.SakaiException;
import org.sakaiproject.id.api.IdManager;
import org.sakaiproject.javax.PagingPosition;
import org.sakaiproject.messaging.api.MicrosoftMessage;
import org.sakaiproject.messaging.api.MicrosoftMessagingService;
import org.sakaiproject.site.api.AllowedJoinableAccount;
import org.sakaiproject.site.api.Group;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteAdvisor;
import org.sakaiproject.site.api.SitePage;
import org.sakaiproject.site.api.SiteRemovalAdvisor;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.SiteTitleAdvisor;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.thread_local.api.ThreadLocalManager;
import org.sakaiproject.time.api.TimeService;
import org.sakaiproject.tool.api.ActiveToolManager;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.PreferencesService;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;
import org.sakaiproject.util.BasicConfigItem;
import org.sakaiproject.util.Resource;
import org.sakaiproject.util.ResourceLoader;
import org.sakaiproject.util.StringUtil;
import org.sakaiproject.util.Validator;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * <p>
 * BaseSiteService is a base implementation of the SiteService.
 * </p>
 */
@Slf4j
public abstract class BaseSiteService implements SiteService, Observer
{
	/**
	 * Security advisor when updating sites. We only have one so we can check we pop the same one off the stack
	 * that we put on.
	 */
	private final static SecurityAdvisor ALLOW_ADVISOR;

	static {
		ALLOW_ADVISOR = new SecurityAdvisor(){
			public SecurityAdvice isAllowed(String userId, String function, String reference)
			{
				return SecurityAdvice.ALLOWED;
			}
		};
	}

	/** The layouts in human readable form (localized) */
	private static final String DEFAULT_RESOURCECLASS = "org.sakaiproject.localization.util.SiteImplProperties";
	private static final String DEFAULT_RESOURCEBUNDLE = "org.sakaiproject.localization.bundle.siteimpl.site-impl";
	private static final String RESOURCECLASS = "resource.class.siteimpl";
	private static final String RESOURCEBUNDLE = "resource.bundle.siteimpl";
	private static final String ORIGINAL_SITE_ID_PROPERTY = "original-site-id";

	private final UrlValidator siteIdValidator
		= new UrlValidator(UrlValidator.ALLOW_LOCAL_URLS | UrlValidator.ALLOW_2_SLASHES);

	private ResourceLoader rb = null;
	// protected ResourceLoader rb = new ResourceLoader("site-impl");

	/** Storage manager for this service. */
	private Storage m_storage = null;

	/** The initial portion of a relative access point URL. */
	protected String m_relativeAccessPoint = null;

	/** A site cache. */
	protected SiteCache m_siteCache = null;

	/** The name/bean for the User-Site cache. */
	protected static final String USER_SITE_CACHE = "org.sakaiproject.site.api.SiteService.userSiteCache";

	/** Cache for sites accessible to a given user. */
	protected Cache m_userSiteCache = null;
	private Cache accessibleSiteIdsCache;

	/** A set of observers watching site removals **/
	protected Set<SiteRemovalAdvisor> siteRemovalAdvisors;

	/** A list of observers watching site save events **/
	protected List<SiteAdvisor> siteAdvisors;
        
    /** sfoster9@uwo.ca - A delegate class to contain the join methods **/
    protected JoinSiteDelegate joinSiteDelegate;

	/**********************************************************************************************************************************************************************************************************************************************************
	 * Abstractions, etc.
	 *********************************************************************************************************************************************************************************************************************************************************/

	/**
	 * Construct storage for this service.
	 */
	protected abstract Storage newStorage();

	/**
	 * Access the partial URL that forms the root of resource URLs.
	 * 
	 * @param relative
	 *        if true, form within the access path only (i.e. starting with /content)
	 * @return the partial URL that forms the root of resource URLs.
	 */
	protected String getAccessPoint(boolean relative)
	{
		return (relative ? "" : serverConfigurationService.getAccessUrl()) + m_relativeAccessPoint;
	}

	/**
	 * Access the site id extracted from a site reference.
	 * 
	 * @param ref
	 *        The site reference string.
	 * @return The the site id extracted from a site reference.
	 */
	protected String siteId(String ref)
	{
		String start = getAccessPoint(true) + Entity.SEPARATOR;
		int i = ref.indexOf(start);
		if (i == -1) return ref;
		String id = ref.substring(i + start.length());
		return id;
	}

	/**
	 * Check security permission.
	 * 
	 * @param lock
	 *        The lock id string.
	 * @param resource
	 *        The resource reference string, or null if no resource is involved.
	 * @return true if allowd, false if not
	 */
	protected boolean unlockCheck(String lock, String resource)
	{
		if (!securityService.unlock(lock, resource))
		{
			return false;
		}

		return true;
	}

	/**
	 * Check security permission.
	 * 
	 * @param lock
	 *        The lock id string.
	 * @param resource
	 *        The resource reference string, or null if no resource is involved.
	 * @exception PermissionException
	 *            Thrown if the user does not have access
	 */
	protected void unlock(String lock, String resource) throws PermissionException
	{
		if (!unlockCheck(lock, resource))
		{
			throw new PermissionException(sessionManager.getCurrentSessionUserId(), lock, resource);
		}
	}

	/**
	 * Check security permission.
	 * 
	 * @param lock1
	 *        The lock id string.
	 * @param lock2
	 *        The lock id string.
	 * @param resource
	 *        The resource reference string, or null if no resource is involved.
	 * @return true if either allowed, false if not
	 */
	protected boolean unlockCheck2(String lock1, String lock2, String resource)
	{
		if (!securityService.unlock(lock1, resource))
		{
			if (!securityService.unlock(lock2, resource))
			{
				return false;
			}
		}

		return true;
	}

	/**
	 * Check security permission.
	 * 
	 * @param lock1
	 *        The lock id string.
	 * @param lock2
	 *        The lock id string.
	 * @param resource
	 *        The resource reference string, or null if no resource is involved.
	 * @exception PermissionException
	 *            Thrown if the user does not have access to either.
	 */
	protected void unlock2(String lock1, String lock2, String resource) throws PermissionException
	{
		if (!unlockCheck2(lock1, lock2, resource))
		{
			throw new PermissionException(sessionManager.getCurrentSessionUserId(), lock1 + "/" + lock2, resource);
		}
	}

	/**
	 * Update the live properties for a site for when modified.
	 */
	protected void addLiveUpdateProperties(BaseSite site)
	{
		String current = sessionManager.getCurrentSessionUserId();

		site.m_lastModifiedUserId = current;
		site.m_lastModifiedTime = Instant.now();
	}

	/**
	 * Create the live properties for the site.
	 */
	protected void addLiveProperties(BaseSite site)
	{
		String current = sessionManager.getCurrentSessionUserId();

		site.m_createdUserId = current;
		site.m_lastModifiedUserId = current;


		site.m_createdTime = Instant.now();
		site.m_lastModifiedTime = Instant.now();
	}

	/**
	 * Return the url unchanged, unless it's a reference, then return the reference url
	 */
	protected String convertReferenceUrl(String url)
	{
		// make a reference
		Reference ref = entityManager.newReference(url);

		// if it didn't recognize this, return it unchanged
		if (!ref.isKnownType()) return url;

		// return the reference's url
		return ref.getUrl();
	}

	/**
	 * Regenerate the page and tool ids for all sites.
	 */
	protected void regenerateAllSiteIds()
	{
		List<Site> sites = m_storage.getAll();
		for (Iterator<Site> iSites = sites.iterator(); iSites.hasNext();)
		{
			Site site = (Site) iSites.next();
			if (site != null)
			{
				Site edit = m_storage.get(site.getId());
				edit.regenerateIds();
				m_storage.save(edit);

				log.info("regenerateAllSiteIds: site: " + site.getId());
			}
			else
			{
				log.warn("regenerateAllSiteIds: null site in list");
			}
		}
	}

	/**********************************************************************************************************************************************************************************************************************************************************
	 * Configuration
	 *********************************************************************************************************************************************************************************************************************************************************/

	/** If true, run the regenerate ids pass on all sites at startup. */
	protected boolean m_regenerateIds = false;

	/**
	 * Configuration: regenerate all site;'s page and tool ids to assure uniqueness.
	 * 
	 * @param value
	 *        The regenerate ids value
	 */
	public void setRegenerateIds(String value)
	{
		m_regenerateIds = Boolean.valueOf(value).booleanValue();
	}

	/** The # seconds to cache the site queries. 0 disables the cache. */
	protected int m_cacheSeconds = 3 * 60;

	/**
	 * Set the # minutes to cache the site queries.
	 * 
	 * @param time
	 *        The # minutes to cache the site queries (as an integer string).
	 */
	public void setCacheMinutes(String time)
	{
		m_cacheSeconds = Integer.parseInt(time) * 60;
	}

	/** The # seconds to cache gets. 0 disables the cache. */
	protected int m_cacheCleanerSeconds = 15 * 60;

	/**
	 * Set the # minutes between cache cleanings.
	 * 
	 * @param time
	 *        The # minutes between cache cleanings. (as an integer string).
	 */
	public void setCacheCleanerMinutes(String time)
	{
		m_cacheCleanerSeconds = Integer.parseInt(time) * 60;
	}

	/**********************************************************************************************************************************************************************************************************************************************************
	 * Dependencies
	 *********************************************************************************************************************************************************************************************************************************************************/

	@Setter protected ActiveToolManager activeToolManager;
	@Setter protected AuthzGroupService authzGroupService;
	@Setter protected EntityManager entityManager;
	@Setter protected EventTrackingService eventTrackingService;
	@Setter protected FunctionManager functionManager;
	@Setter protected IdManager idManager;
	@Setter protected CacheManager cacheManager;
	@Setter protected MicrosoftMessagingService microsoftMessagingService;
	@Setter protected NotificationService notificationService;
	@Setter protected SecurityService securityService;
	@Setter protected ServerConfigurationService serverConfigurationService;
	@Setter protected SessionManager sessionManager;
	@Setter protected ThreadLocalManager threadLocalManager;
	@Setter protected TimeService timeService;
	@Setter protected UsageSessionService usageSessionService;
	@Setter protected UserDirectoryService userDirectoryService;

	/**********************************************************************************************************************************************************************************************************************************************************
	 * Init and Destroy
	 *********************************************************************************************************************************************************************************************************************************************************/

	/**
	 * Final initialization, once all dependencies are set.
	 */
	public void init()
	{
		siteAdvisors = new ArrayList<SiteAdvisor>();
		// Concurrent so that we never get ConcurrentModificationException when iterating.
		siteRemovalAdvisors = new CopyOnWriteArraySet<SiteRemovalAdvisor>();

		try
		{
			// Get resource bundle
			String resourceClass = serverConfigurationService.getString(RESOURCECLASS, DEFAULT_RESOURCECLASS);
			String resourceBundle = serverConfigurationService.getString(RESOURCEBUNDLE, DEFAULT_RESOURCEBUNDLE);
			rb = Resource.getResourceLoader(resourceClass, resourceBundle);
			
			m_relativeAccessPoint = REFERENCE_ROOT;

			// construct storage and read
			m_storage = newStorage();
			m_storage.open();

			if (m_regenerateIds)
			{
				regenerateAllSiteIds();
				m_regenerateIds = false;
			}

			// <= 0 minutes indicates no caching desired
			if (m_cacheSeconds > 0)
			{
				m_siteCache = new SiteCacheSafe(cacheManager, this);
			}

			// Register our user-site cache property
			serverConfigurationService.registerConfigItem(BasicConfigItem.makeDefaultedConfigItem(PROP_CACHE_USER_SITES, true, "org.sakaiproject.api.SiteService"));

			// Get the user-site cache from the CacheManager.
			// Also register as an observer so we can catch site updates and invalidate.
			if (serverConfigurationService.getBoolean(PROP_CACHE_USER_SITES, true))
			{
				m_userSiteCache = cacheManager.getCache(USER_SITE_CACHE);
				accessibleSiteIdsCache = cacheManager.getCache(USER_SITE_CACHE + ".accessibleIds");
				// Local-only is sufficient for update()'s cache-clearing branches, since
				// m_userSiteCache (and m_siteCache) are Ignite-shared - the synchronous local
				// notification on whichever node handles the mutation already evicts the shared
				// cache entry cluster-wide. This also fixes a latent duplicate-notification bug
				// in update()'s gradebook-notification branch: on the old cross-cluster tier, a
				// single membership change fired notifySiteParticipant() once locally and then
				// again on every other node when each independently replayed the same event
				// from the DB poll; local-only fires it exactly once, on the node that actually
				// handled the mutation.
				eventTrackingService.addLocalObserver(this);
			}

			// register as an entity producer
			entityManager.registerEntityProducer(this, REFERENCE_ROOT);

			// register functions
			functionManager.registerFunction(SITE_ROLE_SWAP);
			functionManager.registerFunction(SITE_VISIT);
			functionManager.registerFunction(SITE_VISIT_UNPUBLISHED);
			functionManager.registerFunction(SECURE_ADD_SITE);
			functionManager.registerFunction(SECURE_ADD_USER_SITE);
			functionManager.registerFunction(SECURE_REMOVE_SITE);
			functionManager.registerFunction(SECURE_UPDATE_SITE);
			functionManager.registerFunction(SECURE_VIEW_ROSTER);
			functionManager.registerFunction(SECURE_UPDATE_SITE_MEMBERSHIP);
			functionManager.registerFunction(SECURE_UPDATE_GROUP_MEMBERSHIP);
			functionManager.registerFunction(SECURE_ADD_COURSE_SITE);
			functionManager.registerFunction(SITE_VISIT_SOFTLY_DELETED);
			functionManager.registerFunction(SECURE_REMOVE_SOFTLY_DELETED_SITE);
			functionManager.registerFunction(SECURE_ADD_PROJECT_SITE);
			functionManager.registerFunction(SECURE_IMPORT_ARCHIVE);
			
                        
            // sfoster9@uwo.ca
            // assign a new JoinSiteDelegate to handle the join methods; provide it services from this class
            joinSiteDelegate = new JoinSiteDelegate( this, securityService, userDirectoryService);
		}
		catch (Exception t)
		{
			log.error(".init(): ", t);
		}
	}

	/**
	 * Returns to uninitialized state.
	 */
	public void destroy()
	{
		m_storage.close();
		m_storage = null;

		// Stop listening for site update events
		eventTrackingService.deleteObserver(this);

		log.info("destroy()");
	}

	/**********************************************************************************************************************************************************************************************************************************************************
	 * SiteService implementation
	 *********************************************************************************************************************************************************************************************************************************************************/

	/**
	 * @inheritDoc
	 */
	public String[] getLayoutNames()
	{
		String[] rv = new String[2];
		rv[0] = rb.getString("sitpag.lay_sngl");
		rv[1] = rb.getString("sitpag.lay_dbl");
		return rv;
	}

	/**
	 * @inheritDoc
	 */
	public boolean allowAccessSite(String id)
	{
		boolean rv = false;

		try
		{
			Site site = getSite(id);
			
			allowAccessSite(site);
			rv = true;
		}
		catch (Exception ignore)
		{
			// Not needed but makes the code clearer.
			rv = false;
		}

		return rv;
	}
	
	/**
	 * Checks to see if the current user has access to the site and throws an exception if they don't.
	 * This was extracted to keep the code common to getSiteVisit and allowSiteAccess
	 * @throws PermissionException If the user isn't allowed to access the site.
	 */
	protected void allowAccessSite(Site site) throws PermissionException
	{
		if (site.isSoftlyDeleted())
		{
			unlock(SITE_VISIT_SOFTLY_DELETED, site.getReference());
		}
		else
		{
			if (site.isPublished())
			{
				unlock(SITE_VISIT, site.getReference());
			}
			else
			{
				unlock(SITE_VISIT_UNPUBLISHED, site.getReference());
			}
		}
	}


	/**
	 * Access site object from Cache (if available)
	 * 
	 * @param id
	 *        The site id string.
	 * @return A site object containing the site information or null
	 *            if not found
	 */
	protected Site getCachedSite(String id) 
	{
		if (id == null) return null;

		Site rv = null;

		// check the cache
		String ref = siteReference(id);
		if (m_siteCache != null)
		{
			// some cached things are Booleans (site exists), not sites
			Object o = m_siteCache.get(ref);
			if ((o != null) && (o instanceof Site))
			{
				rv = (Site) o;

				// return a copy of the site from the cache
				rv = new BaseSite(this,rv, true);

				return rv;
			}
		}
		return null;
	}

	/**
	 * Cache a copy of a site if caching is enabled.
	 *
	 * @param site the Site to cache
	 * @return true when the site was cached, false when the site is null or caching is disabled
	 */
	protected boolean cacheSite(Site site)
	{
		if (site != null && m_siteCache != null)
		{
			String ref = siteReference(site.getId());
			Site copy = new BaseSite(this, site, true);
			m_siteCache.put(ref, copy);
			return true;
		}
		return false;
	}

	/**
	 * Evict a site from the site cache, including its tool/page/group satellite entries.
	 * Placement-only saves write the tool row without going through {@link #doSave}, so
	 * the cached Site still holds the previous placement config. Evict so the next
	 * {@link #findTool(String)} / {@link #getSite(String)} reloads from storage.
	 *
	 * @param siteId the site id to evict; ignored when null or caching is disabled
	 */
	protected void invalidateCachedSite(String siteId)
	{
		if (m_siteCache != null && siteId != null)
		{
			m_siteCache.remove(siteReference(siteId));
		}
	}

	/**
	 * Access an already defined site object.
	 * 
	 * @param id
	 *        The site id string.
	 * @return A site object containing the site information
	 * @exception IdUnusedException
	 *            if not found
	 */
	protected Site getDefinedSite(String id) throws IdUnusedException
	{
		if (id == null) throw new IdUnusedException("<null>");

		Site rv = getCachedSite(id);

		// Return the site from cache only if it is a BaseSite, marked fully loaded,
		// and its page collection is not still lazy. A stale fullyLoaded flag with
		// lazy/empty pages is what makes Site Info Manage Tools look tool-less.
		if ( rv != null && rv instanceof BaseSite)
		{
			BaseSite cached = (BaseSite) rv;
			if (cached.isFullyLoaded() && !cached.hasLazyPages()) return rv;
		}

		// Get the whole site, including the description.
		rv = m_storage.get(id);

		// if not found
		if (rv == null) throw new IdUnusedException(id);

		// get all of the site loaded
		rv.loadAll();

		// track it - we don't track site access -ggolden
		// EventTrackingService.post(EventTrackingService.newEvent(SECURE_ACCESS_SITE, site.getReference()));

		// cache a copy
		cacheSite(rv);

		return rv;
	}

	/**
	 * @inheritDoc
	 */
	public boolean siteExists(String id)
	{
		if (id != null)
		{
			// check the cache
			String ref = siteReference(id);
			if (m_siteCache != null)
			{
				Object o = m_siteCache.get(ref);
				if (o != null)
				{
					if (o instanceof Site)
					{
						return true;
					}

					if (o instanceof Boolean)
					{
						// misses are cached, too
						return o == Boolean.TRUE;
					}
				}
			}

			// check the exists cache
			if (m_storage.check(id))
			{
				// cache it
				if (m_siteCache != null)
				{
					m_siteCache.put(siteReference(id), Boolean.TRUE);
				}

				return true;
			}

			else
			{
				// cache the miss
				if (m_siteCache != null)
				{
					m_siteCache.put(siteReference(id), Boolean.FALSE);
				}
			}
		}

		return false;
	}

	@Override
	public Optional<Site> getOptionalSite(String id) {
		try {
			return Optional.ofNullable(getSite(id));
		} catch (Exception e) {
			log.debug("Site [{}] not found, {}", id, e.toString());
		}
		return Optional.empty();
	}

	@Override
	public Collection<String> getToolPlacementPropertyValues(String siteId, String commonToolId, String propertyName) {
		return getOptionalSite(siteId).stream()
				.flatMap(s -> s.getTools(commonToolId).stream())
				.map(ToolConfiguration::getPlacementConfig)
				.map(pc -> pc.getProperty(propertyName))
				.filter(Objects::nonNull)
				.toList();
	}

	/**
	 * @inheritDoc
	 */
	public Site getSite(String id) throws IdUnusedException
	{
		if (StringUtils.isBlank(id))
		{
			throw new IdUnusedException("null");
		}

		if (StringUtils.startsWith(id, REFERENCE_ROOT)) {
			id = entityManager.newReference(id).getId();
		}

		try
		{
			return getDefinedSite(id);
		}
		catch (IdUnusedException e)
		{
			// if this is the current user's site, we can create it
			if (isUserSite(id) && id.substring(1).equals(sessionManager.getCurrentSessionUserId()))
			{
				// pick a template, type based, to clone it exactly but set this as the id
				BaseSite template = null;
				try
				{
					User user = userDirectoryService.getUser(sessionManager.getCurrentSessionUserId());
					template = (BaseSite) getDefinedSite(USER_SITE_TEMPLATE + "." + user.getType());
				}
				catch (Exception t)
				{
				}

				// if a type based template was not found, use the generic one
				// will throw IdUnusedException all the way out of this method if that's not defined
				if (template == null)
				{
					template = (BaseSite) getDefinedSite(USER_SITE_TEMPLATE);
				}

				// reserve a site with this id from the info store - if it's in use, this will return null
				try
				{
					// check security (throws if not permitted)
					unlock(SECURE_ADD_USER_SITE, siteReference(id));

					// reserve a site with this id from the info store - if it's in use, this will return null
					BaseSite site = (BaseSite) m_storage.put(id);
					if (site == null)
					{
						throw new IdUsedException(id);
					}

					site.setEvent(SECURE_ADD_SITE);

					// copy in the template
					site.set(template, false);
					
					// Localize the page & tool titles
					for ( Iterator it=site.getPages().iterator(); it.hasNext(); )
					{
						SitePage page = (SitePage)it.next();
						if (!page.getTitleCustom()) {
							page.localizePage();
						}
					}

					doSave(site, true);

					return site;
				}
				catch (IdUsedException ee)
				{
					throw e;
				}
				catch (PermissionException ee)
				{
					throw e;
				}
			}
			else
			{
				throw e;
			}
		}
	}
   
	/**
	 * @inheritDoc
	 */
	public Site getSiteVisit(String id) throws IdUnusedException, PermissionException
	{
		// get the site
		Site rv = getSite(id);
		
		// Check is user has access, throws PermissionException if the user doesn't
		allowAccessSite(rv);

		return rv;
	}

	/**
	 * @inheritDoc
	 */
	public boolean allowUpdateSite(String id)
	{
		return unlockCheck(SECURE_UPDATE_SITE, siteReference(id));
	}

	/**
	 * @inheritDoc
	 */
	public boolean allowUpdateSiteMembership(String id)
	{
		return unlockCheck(SECURE_UPDATE_SITE_MEMBERSHIP, siteReference(id));
	}

	/**
	 * @inheritDoc
	 */
	public boolean allowUpdateGroupMembership(String id)
	{
		return unlockCheck(SECURE_UPDATE_GROUP_MEMBERSHIP, siteReference(id));
	}

	/**
	 * @inheritDoc
	 */
	public boolean allowUpdateGroupMembership(String siteId, String groupId)
	{
		return unlockCheck(SECURE_UPDATE_GROUP_MEMBERSHIP, siteGroupReference(siteId, groupId));
	}

	/**
	 * @inheritDoc
	 */
	public boolean allowRoleSwap(String id)
	{
		return unlockCheck(SITE_ROLE_SWAP, siteReference(id));
	}
	
	/**
	 * @inheritDoc
	 */
	public void save(Site site) throws IdUnusedException, PermissionException
	{
		if (site.getId() == null) throw new IdUnusedException("<null>");

		String siteRef = site.getReference();

		if (!unlockCheck(SECURE_UPDATE_GROUP_MEMBERSHIP, siteRef) && !unlockCheck(SECURE_UPDATE_SITE_MEMBERSHIP, siteRef))
		{
			// check security (throws if not permitted)
			unlock(SECURE_UPDATE_SITE, siteRef);
		}

		// check for existance
		if (!m_storage.check(site.getId()))
		{
			throw new IdUnusedException(site.getId());
		}
		
		// Save the site
		doSave((BaseSite) site, false);
	}

	/**
	 * @inheritDoc
	 */
	public void saveSiteMembership(Site site) throws IdUnusedException, PermissionException
	{
		if (site.getId() == null) throw new IdUnusedException("<null>");

		// check security (throws if not permitted)
		unlock2(SECURE_UPDATE_SITE_MEMBERSHIP, SECURE_UPDATE_SITE, site.getReference());

		// check for existance
		if (!m_storage.check(site.getId()))
		{
			throw new IdUnusedException(site.getId());
		}
		
		clearUserCacheForSite(site);
		cacheSite(site);

		try
		{
			enableAzgSecurityAdvisor();
			saveSiteAzg(site);
		}
		finally
		{
			disableAzgSecurityAdvisor();
		}

		// track it
		eventTrackingService.post(eventTrackingService.newEvent(SECURE_UPDATE_SITE_MEMBERSHIP, site.getReference(), true));
	}

	/**
	 * @inheritDoc
	 */
	public void saveGroupMembership(Site site) throws IdUnusedException, PermissionException
	{
		if (site.getId() == null) throw new IdUnusedException("<null>");

		// check security (throws if not permitted)
		unlock2(SECURE_UPDATE_GROUP_MEMBERSHIP, SECURE_UPDATE_SITE, site.getReference());

		// check for existance
		if (!m_storage.check(site.getId()))
		{
			throw new IdUnusedException(site.getId());
		}
		
		clearUserCacheForSite(site);
		cacheSite(site);

		try
		{
			enableAzgSecurityAdvisor();
			saveGroupAzgs(site);
		}
		finally
		{
			disableAzgSecurityAdvisor();
		}

		// track it
		eventTrackingService.post(eventTrackingService.newEvent(SECURE_UPDATE_GROUP_MEMBERSHIP, site.getReference(), true));
	}

	/**
	 * Comlete the save process.
	 * 
	 * @param site
	 *        The site to save.
	 */
	protected void doSave(BaseSite site, boolean isNew)
	{
		if (isNew)
		{
			addLiveProperties(site);
		}

		// update the properties
		addLiveUpdateProperties(site);

		// Give the site advisors, if any, a chance to make last minute changes to the site
		for(Iterator<SiteAdvisor> iter = siteAdvisors.iterator(); iter.hasNext();) {
			try {
				iter.next().update(site);
			}
			catch (Exception e)
			{
				log.error("Advisor error in doSave()", e);
			}
		}

		// Never cache a skeleton site as fully loaded. doSave used to force this
		// flag even when pages/tools were still lazy; after Ignite that copy is
		// what getSite() returns, so Site Info Manage Tools sees an empty tool list.
		if (!site.isFullyLoaded())
		{
			site.loadAll();
		}

		// complete the edit
		m_storage.save(site);
		
		clearUserCacheForSite(site);
		cacheSite(site);

		// save any modified azgs
		try
		{
			enableAzgSecurityAdvisor();
			saveSiteAzg(site);
			saveGroupAzgs(site);
		}
		finally
		{
			disableAzgSecurityAdvisor();
		}

		// sync up with all other services
		// TODO: do this under the security advisor, too, so we don't need all the various service security on site creation? -ggolden
		enableRelated(site, isNew);

		// track it
		String event = site.getEvent();
		if (event == null) event = SECURE_UPDATE_SITE;
		eventTrackingService.post(eventTrackingService.newEvent(event, site.getReference(), site.getId(), true, NotificationService.NOTI_OPTIONAL));

		// clear the event for next time
		site.setEvent(null);
	}

	/**
	 * Establish a security advisor to allow the "embedded" azg work to occur with no need for additional security permissions.
	 */
	protected void enableAzgSecurityAdvisor()
	{
		// put in a security advisor so we can do our azg work without need of further permissions
		// TODO: could make this more specific to the AuthzGroupService.SECURE_UPDATE_AUTHZ_GROUP permission -ggolden
		securityService.pushAdvisor(ALLOW_ADVISOR);
	}

	/**
	 * Disabled the security advisor.
	 */
	protected void disableAzgSecurityAdvisor()
	{
		SecurityAdvisor popped = securityService.popAdvisor();
		if (!ALLOW_ADVISOR.equals(popped)) {
			if (popped == null)
			{
				log.warn("Someone has removed our advisor.");
			}
			else
			{
				log.warn("Removed someone elses advisor, adding it back.");
				securityService.pushAdvisor(popped);
			}
		}
	}

	/**
	 * Save the site's azg if modified.
	 * 
	 * @param site
	 *        The site to save.
	 */
	protected void saveSiteAzg(Site site)
	{
		if (((BaseSite) site).m_azgChanged)
		{
			try
			{
				authzGroupService.save(((BaseSite) site).m_azg);
			}
			catch (Exception t)
			{
				log.warn(".saveAzgs - site: " + t);
			}
			((BaseSite) site).m_azgChanged = false;
		}
	}

	/**
	 * Save group azgs that are modified.
	 * 
	 * @param site
	 *        The site to save.
	 */
	protected void saveGroupAzgs(Site site)
	{
		for (Iterator i = site.getGroups().iterator(); i.hasNext();)
		{
			BaseGroup group = (BaseGroup) i.next();
			if (group.m_azgChanged)
			{
				try
				{
					authzGroupService.save(group.m_azg);
					// track it
					eventTrackingService.post(eventTrackingService.newEvent(SECURE_UPDATE_GROUP_MEMBERSHIP, group.getId(), true));
				}
				catch (Exception t)
				{
					log.warn(".saveAzgs - group: " + group.getTitle() + " : " + t);
				}
				group.m_azgChanged = false;
			}
		}
	}

	/**
	 * @inheritDoc
	 */
	public void saveSiteInfo(String id, String description, String infoUrl) throws IdUnusedException, PermissionException
	{
		Site site = getSite(id);
		site.setDescription(description);
		site.setInfoUrl(infoUrl);
		save(site);
	}

	/**
	 * @inheritDoc
	 */
	public boolean allowAddSite(String id)
	{
		// check security (throws if not permitted)
		if (id != null && isUserSite(id))
		{
			return unlockCheck(SECURE_ADD_USER_SITE, siteReference(id));
		}
		else if (id != null && isCourseSite(id)) {
			return unlockCheck(SECURE_ADD_COURSE_SITE, siteReference(id));
		}
		else if (id != null && isProjectSite(id)) {
			return unlockCheck(SECURE_ADD_PROJECT_SITE, siteReference(id));
		}
		else
		{
			return unlockCheck(SECURE_ADD_SITE, siteReference(id));
		}
	}
	
	/**
	 * read the site Type definition from configuration files
	 */
	public List<String> getSiteTypeStrings(String type)
	{
		String[] siteTypes = serverConfigurationService.getStrings(type + "SiteType");
		if (siteTypes == null || siteTypes.length == 0)
		{
			siteTypes = new String[] {type};
		}
		return Arrays.asList(siteTypes);
	}

	/**
	 * @inheritDoc
	 */
	@Override
	public void silentlyUnpublish(List<String> siteIds)
	{
		if (siteIds == null)
		{
			throw new IllegalArgumentException("siteIds cannot be null");
		}

		String currentUser = sessionManager.getCurrentSessionUserId();
		Instant lastModifiedTime = Instant.now();

		// complete the edit
		m_storage.unpublish(siteIds, currentUser, lastModifiedTime);

		// track it
		String event = SECURE_UPDATE_SITE;
		for (String siteId : siteIds)
		{
			String siteReference = siteReference(siteId);
			eventTrackingService.post(eventTrackingService.newEvent(event, siteReference, true));
		}
	}

	/**
	 * Saves a site property for the sites with the specified IDs using the specified name-value pair in a single transaction.
	 * NB: inserts only; doesn't do any duplicate checking. Vulnerable to unique constraint violations
	 * Use this only when making very minimal changes in performance critical tasks.
	 */
	@Override
	public void saveSitePropertyOnSites(String propertyName, String propertyValue, String... siteIds)
	{
		m_storage.writeProperty(propertyName, propertyValue, siteIds);
	}

	private boolean isCourseSite(String siteId) {
		boolean rv = false;
		try {
			Site s = getSite(siteId);
			List<String> courseSiteTypes = getSiteTypeStrings("course");
			if (courseSiteTypes.contains(s.getType())) 
				return true;
				
		} catch (IdUnusedException e) {
			log.warn("isCourseSite(): no site with id: " + siteId);
		}
		
		return rv;
	}

	private boolean isProjectSite(String siteId) {
		boolean rv = false;
		try {
			Site s = getSite(siteId);
			List<String> projectSiteTypes = getSiteTypeStrings("project");
			if (projectSiteTypes.contains(s.getType())) 
				return true;
				
		} catch (IdUnusedException e) {
			log.warn("isProjectSite(): no site with id: " + siteId);
		}
		
		return rv;
	}
	
	public boolean allowAddCourseSite() {
		return unlockCheck(SECURE_ADD_COURSE_SITE, siteReference(null));
	}

	public boolean allowAddProjectSite() {
		return unlockCheck(SECURE_ADD_PROJECT_SITE, siteReference(null));
	}

	public boolean allowImportArchiveSite() {
		return unlockCheck(SECURE_IMPORT_ARCHIVE, siteReference(null));
	}
	
	/**
	 * @inheritDoc
	 */
	public Site addSite(String id, String type) throws IdInvalidException, IdUsedException, PermissionException
	{
		// check for a valid site id
		if (!Validator.checkResourceId(id)) {
			throw new IdInvalidException("Id " + id + " is not a valid id format");
		}

		id = Validator.escapeResourceName(id);

		if (!serverConfigurationService.getBoolean("site.api.allow_malformed_ids", false)
				&& !siteIdValidator.isValid("http://localhost/portal/site/" + id)) {
			String message
				= "Id " + id + " is not a valid id format. It can only contain url friendly characters";
			log.warn(".addSite(): " + message);
			throw new IdInvalidException(message);
		}

		// check for a valid site type
		if (!Validator.checkSiteType(type)) {
			throw new IdInvalidException("Type " + type + " is not a valid type format");			
		}
		
		// check security (throws if not permitted)
		unlock(SECURE_ADD_SITE, siteReference(id));
		
		
		// SAK-12631
		if (getSiteTypeStrings("course").contains(type)) {
			unlock(SECURE_ADD_COURSE_SITE, siteReference(id));
		}

		// KNL-952
		if (getSiteTypeStrings("project").contains(type)) {
			unlock(SECURE_ADD_PROJECT_SITE, siteReference(id));
		}

		// reserve a site with this id from the info store - if it's in use, this will return null
		Site site = m_storage.put(id);
		if (site == null)
		{
			throw new IdUsedException(id);
		}

		// set the type before we enable related, since the azg template for the site depends on type
		if (type != null)
		{
			site.setType(type);
		}

		((BaseSite) site).setEvent(SECURE_ADD_SITE);

		doSave((BaseSite) site, true);
		
		//send message to (ignite) MicrosoftMessagingService
		microsoftMessagingService.send(MicrosoftMessage.Topic.CREATE_ELEMENT, MicrosoftMessage.builder()
				.action(MicrosoftMessage.Action.CREATE)
				.type(MicrosoftMessage.Type.SITE)
				.siteId(id)
				.build()
		);

		return site;
	}

	public Site addSite(String id, Site other) throws IdInvalidException, IdUsedException, PermissionException
	{
		return addSite(id, other, null);
	}

	public Site addSite(String id, Site other, String realmTemplate) throws IdInvalidException, IdUsedException, PermissionException
	{
		// check for a valid site id
		if (!Validator.checkResourceId(id)) {
			throw new IdInvalidException("Id " + id + " is not valid");
		}

		id = Validator.escapeResourceName(id);

		// check security (throws if not permitted)
		if (isUserSite(id))
		{
			unlock(SECURE_ADD_USER_SITE, siteReference(id));
		}
		else
		{
			unlock(SECURE_ADD_SITE, siteReference(id));
		}
		
		// SAK=12631
		if ( isCourseSite(other.getId()) ) {
			unlock(SECURE_ADD_COURSE_SITE, siteReference(id));			
		}

		// KNL-952
		if ( isProjectSite(other.getId()) ) {
			unlock(SECURE_ADD_PROJECT_SITE, siteReference(id));			
		}

		// reserve a site with this id from the info store - if it's in use, this will return null
		Site site = m_storage.put(id);
		if (site == null)
		{
			throw new IdUsedException(id);
		}

		// make this site a copy of other, but with new ids (not an exact copy)
		((BaseSite) site).copyForDuplication((BaseSite) other);

		// copy the realm from the other site (to get permissions settings)
		// however, some sites are created without a realm assiciated with it, so we can take
		// the realm configuration from one of the template realms like !site.template
		AuthzGroup realm = null;
		try
		{
			try {
				realm = authzGroupService.getAuthzGroup(other.getReference());
			} catch (GroupNotDefinedException e) {
				if ( realmTemplate != null ) {
					realm = authzGroupService.getAuthzGroup(realmTemplate);
				} else {
					throw e;
				}
			}

			AuthzGroup re = authzGroupService.addAuthzGroup(site.getReference(), realm,
					userDirectoryService.getCurrentUser().getId());

			// clear the users from the copied realm, adding in the current user as a maintainer
			re.removeMembers();
			re.addMember(userDirectoryService.getCurrentUser().getId(), re.getMaintainRole(), true, false);

			authzGroupService.save(re);
		}
		catch (Exception e)
		{
			log.error(".addSite(): error copying realm", e);
		}

		// clear the site's notification id in properties
		site.getPropertiesEdit().removeProperty(ResourceProperties.PROP_SITE_EMAIL_NOTIFICATION_ID);

		// KNL-1103, store the site we are copying from
		site.getPropertiesEdit().addProperty(ORIGINAL_SITE_ID_PROPERTY, other.getId());

		((BaseSite) site).setEvent(SECURE_ADD_SITE);

		doSave((BaseSite) site, true);
		
		//send message to (ignite) MicrosoftMessagingService
		microsoftMessagingService.send(MicrosoftMessage.Topic.CREATE_ELEMENT, MicrosoftMessage.builder()
				.action(MicrosoftMessage.Action.CREATE)
				.type(MicrosoftMessage.Type.SITE)
				.siteId(id)
				.build()
		);

		return site;
	}

	/**
	 * @inheritDoc
	 */
	public boolean allowRemoveSite(String id)
	{
		String lock = SECURE_REMOVE_SITE;
		if(serverConfigurationService.getBoolean("site.soft.deletion", true))
		{
			try
			{
				Site site = getSite(id);
				if (site.isSoftlyDeleted())
				{
					lock = SECURE_REMOVE_SOFTLY_DELETED_SITE;
				}
			}
			catch (IdUnusedException e)
			{
				// Ignore
			}
		}
		return unlockCheck(lock, siteReference(id));
	}

	/**
	 * @inheritDoc
	 */
	public void removeSite(Site site) throws PermissionException, IdUnusedException
	{
		removeSite(site, false);
	}

	/**
	 * @inheritDoc
	 */
	public void removeSite(Site site, boolean isHardDelete) throws PermissionException, IdUnusedException
	{
		// check security (throws if not permitted)
		unlock(SECURE_REMOVE_SITE, site.getReference());

		// if soft site deletes are active
		if (!isHardDelete && serverConfigurationService.getBoolean("site.soft.deletion", true)) {
			
			log.debug("Soft site deletes are enabled.");
			
			//KNL-983 only soft delete if not user site
			//made it verbose for logging purposes
			if(isUserSite(site.getId())) {
				log.debug("Site: {} is user site and will be hard deleted.", site.getId());
				isHardDelete = true;
			} else if (isSpecialSite(site.getId())) {
				log.debug("Site: {} is special site and will be hard deleted.", site.getId());
				isHardDelete = true;
			} else {
				log.debug("Site: {} is not user or special site and will be soft deleted.", site.getId());
			
				// if site is not already softly deleted, softly delete it
				// if already marked for deletion, check permission to hard delete, if ok, let continue.
				if(!site.isSoftlyDeleted()) {
					site.setSoftlyDeleted(true);
					save(site);
					
					eventTrackingService.post(eventTrackingService.newEvent(SOFT_DELETE_SITE, site.getReference(), site.getId(), true, NotificationService.NOTI_OPTIONAL));
					return;
				} else {
					unlock(SECURE_REMOVE_SOFTLY_DELETED_SITE, site.getReference());
				}
			}
		}

		for (SiteRemovalAdvisor advisor: siteRemovalAdvisors)
		{
			advisor.removed(site);
		}

		clearUserCacheForSite(site);
		
		// complete the edit
		m_storage.remove(site);

		// invalidate the site cache entry (and its tool/page/group satellite entries)
		if (m_siteCache != null)
		{
			m_siteCache.remove(site.getReference());
		}

		// track it
		eventTrackingService.post(eventTrackingService.newEvent(SECURE_REMOVE_SITE, site.getReference(), true));

		// get the services related to this site setup for the site's removal
		disableRelated(site);

		// Use the HardDelete interface to purge content from database
		if (isHardDelete) {
			hardDelete(site);
			
			//send message to (ignite) MicrosoftMessagingService
			microsoftMessagingService.send(MicrosoftMessage.Topic.DELETE_ELEMENT, MicrosoftMessage.builder()
					.action(MicrosoftMessage.Action.DELETE)
					.type(MicrosoftMessage.Type.SITE)
					.siteId(site.getId())
					.build()
			);
		}
	}

	/**
	 * @inheritDoc
	 */
	public String siteReference(String id)
	{
		return getAccessPoint(true) + Entity.SEPARATOR + id;
	}

	@Override
	public String idFromSiteReference(String ref) {
		return entityManager.newReference(ref).getId();
	}

	/**
	 * @inheritDoc
	 */
	public String sitePageReference(String siteId, String pageId)
	{
		return getAccessPoint(true) + Entity.SEPARATOR + siteId + Entity.SEPARATOR + PAGE_SUBTYPE + Entity.SEPARATOR + pageId;
	}

	/**
	 * @inheritDoc
	 */
	public String siteToolReference(String siteId, String toolId)
	{
		return getAccessPoint(true) + Entity.SEPARATOR + siteId + Entity.SEPARATOR + TOOL_SUBTYPE + Entity.SEPARATOR + toolId;
	}

	/**
	 * @inheritDoc
	 */
	public String siteGroupReference(String siteId, String groupId)
	{
		return getAccessPoint(true) + Entity.SEPARATOR + siteId + Entity.SEPARATOR + GROUP_SUBTYPE + Entity.SEPARATOR + groupId;
	}

	/**
	 * @inheritDoc
	 */
	public boolean isUserSite(String site)
	{
		if (site == null) return false;

		// deal with a reference
		if (site.startsWith(siteReference("~")) && (!site.equals(siteReference("~")))) return true;

		// deal with an id
		return (site.startsWith("~") && (!site.equals("~")));
	}

	/**
	 * @inheritDoc
	 */
	public String getSiteUserId(String site)
	{
		// deal with a reference
		String ref = siteReference("~");
		if (site.startsWith(ref))
		{
			return site.substring(ref.length());
		}

		else if (site.startsWith("~"))
		{
			return site.substring(1);
		}

		return null;
	}

	/**
	 * @inheritDoc
	 */
	public String getUserSiteId(String userId)
	{
		return "~" + userId;
	}

	/**
	 * @inheritDoc
	 */
	public boolean isSpecialSite(String site)
	{
		if (site == null) return false;

		// Note: ! is special except if it's !admin, not considered special

		// deal with a reference
		if (site.startsWith(siteReference("!")) && !site.equals(siteReference("!admin"))) return true;

		// TODO: legacy code - we don't use the "~" site anymore (!user.template*) -ggolden
		if (site.equals(siteReference("~"))) return true;

		// deal with an id
		if (site.startsWith("!") && !site.equals("!admin")) return true;

		// TODO: legacy code - we don't use the "~" site anymore (!user.template*) -ggolden
		if (site.equals("~")) return true;

		return false;
	}

	/**
	 * @inheritDoc
	 */
	public String getSiteSpecialId(String site)
	{
		// deal with a reference
		String ref = siteReference("!");
		if (site.startsWith(ref))
		{
			return site.substring(ref.length());
		}

		else if (site.startsWith("!"))
		{
			return site.substring(1);
		}

		return null;
	}

	/**
	 * @inheritDoc
	 */
	public String getSpecialSiteId(String special)
	{
		return "!" + special;
	}

	/**
	 * @inheritDoc
	 */
	public String getSiteDisplay(String id)
	{
		String rv = "(" + id + ")";

		if (isUserSite(id))
		{
			String userName = id;
			try
			{
				User user = userDirectoryService.getUser(getSiteUserId(id));
				userName = user.getDisplayName();
			}
			catch (UserNotDefinedException ignore)
			{
			}

			rv = "\"" + rb.getFormattedMessage("sitdis.usr", new Object[]{userName}) + "\" " + rv;
		}

		else
		{
			Site site = null;
			try
			{
				site = getSite(id);
				rv = "\"" + site.getTitle() + "\" " + rv;
			}
			catch (IdUnusedException ignore)
			{
			}
		}

		return rv;
	}

	/**
	 * @inheritDoc
	 */
	public ToolConfiguration findTool(String id)
	{
		if (id == null)
			return null;
		
		ToolConfiguration rv = null;

		// check the site cache
		if (m_siteCache != null)
		{
			rv = m_siteCache.getTool(id);
			if (rv != null)
			{
				// return a copy from the cache
				rv = new BaseToolConfiguration(this, rv, rv.getContainingPage(), true);
				return rv;
			}

			// if not, get the tool's site id, cache the site, and try again
			String siteId = m_storage.findToolSiteId(id);
			if (siteId != null)
			{
				// read and cache the site, pages, tools, etc.
				try
				{
					Site site = getDefinedSite(siteId);

					// return what we find from the copy we got from the cache
					rv = site.getTool(id);

					return rv;
				}
				catch (IdUnusedException e)
				{
				}
			}

			return null;
		}

		rv = m_storage.findTool(id);

		return rv;
	}

	/**
	 * {@inheritDoc}
	 */
	public SitePage findPage(String id)
	{
		if (id == null)
			return null;
		
		SitePage rv = null;

		// check the site cache
		if (m_siteCache != null)
		{
			rv = m_siteCache.getPage(id);
			if (rv != null)
			{
				rv = new BaseSitePage(this,rv, rv.getContainingSite(), true);
				return rv;
			}

			// if not, get the page's site id, cache the site, and try again
			String siteId = m_storage.findPageSiteId(id);
			if (siteId != null)
			{
				// read and cache the site, pages, tools
				try
				{
					Site site = getDefinedSite(siteId);

					// return what we find from the site copy from the cache
					rv = site.getPage(id);
					return rv;
				}
				catch (IdUnusedException e)
				{
				}
			}

			return null;
		}

		rv = m_storage.findPage(id);

		return rv;
	}

	/**
	 * @inheritDoc
	 */
	public boolean allowViewRoster(String id)
	{
		return unlockCheck(SECURE_VIEW_ROSTER, siteReference(id));
	}

	/**
	 * @inheritDoc
	 */
	public void join(String id) throws IdUnusedException, PermissionException
	{
		String user = sessionManager.getCurrentSessionUserId();
		if (user == null) {
		    throw new PermissionException(null, AuthzGroupService.SECURE_UPDATE_OWN_AUTHZ_GROUP, siteReference(id));
		}

		// get the site
		Site site = getDefinedSite(id);

		// must be joinable
		if (!site.isJoinable())
		{
			throw new PermissionException(user, AuthzGroupService.SECURE_UPDATE_OWN_AUTHZ_GROUP, siteReference(id));
		}

		// the role to assign
		String roleId = site.getJoinerRole();
		if (roleId == null)
		{
			log.warn(".join(): null site joiner role for site: " + id);
			throw new PermissionException(user, AuthzGroupService.SECURE_UPDATE_OWN_AUTHZ_GROUP, siteReference(id));
		}

		// sfoster9@uwo.ca
        // once joined, add the user to the specified join group and send an email, if these join options are selected
        // if anything goes wrong with adding to a group or sending email, the join should still finish
		try
		{
			// do the join
			authzGroupService.joinGroup(siteReference(id), roleId);
		}
		catch(GroupNotDefinedException e)
		{
			throw new IdUnusedException(e.getId());
		}
		catch(AuthzPermissionException e)
		{
			throw new PermissionException(e.getUser(), e.getFunction(), e.getResource());
		}
		catch(Exception e)
		{
			log.error(String.format("Unexpected exception joining user %s to site %s: ", user, id), e);
			return;
	}
		
		try
		{
			// add joining user to the site's join group; the delegate method checks if there are any groups to join
            joinSiteDelegate.addJoinerToGroup(site);
		}
		catch(Exception e)
		{
			log.error(String.format("Unexpected exception joining user %s to group in site %s: ", user, id), e);
		}
	}
        
    /**
	 * @inheritDoc
	 */
	public boolean isAllowedToJoin(String siteID)
	{
        Site site = null;
        try 
        {
            // get the site
            site = getDefinedSite(siteID);
        }
        catch (IdUnusedException iue)
        {
            log.error("Site could not be determined for allowed to join method: " + iue.getMessage(), iue);
            return false;
        }
        
        // pass to the JoinDelegate method to handle the logic
        return joinSiteDelegate.isAllowedToJoin(site);
	}

	/**
	 * @inheritDoc
	 */
    public String getJoinGroupId(String siteID)
    {
        Site site = null;
                
        try 
        {
            // get the site
            site = getDefinedSite(siteID);
        }
        catch (IdUnusedException iue)
        {
            log.error("Site could not be determined for getting the join group: " + iue.getMessage(), iue);
        }
        
        // pass to the JoinDelegate method to handle the logic
        return joinSiteDelegate.getJoinGroupId(site);
    }

    /**
     * @inheritDoc
     */
	public boolean isCurrentUserMemberOfSite( String siteID )
	{
		if( siteID == null || "".equals( siteID ) )
        {
			return false;
        }
		
		try
		{
            // get the current user
            User user = userDirectoryService.getCurrentUser();
            if( user == null )
            {
            	return false;
            }
            
			// If current user is a member of the site, return true; otherwise return false
            return getSite( siteID ).getMember( user.getId() ) != null;
		}
		catch( IdUnusedException ex ) 
        { 
            log.debug( "isAlreadyMember()", ex ); 
        }
		
		// Otherwise they're not already a member, return false
		return false;
	}
    
    /** 
     * @inheritDoc
     */
    public boolean isLimitByAccountTypeEnabled(String siteID)
    {
        return joinSiteDelegate.isLimitByAccountTypeEnabled(siteID);
    }
    
    /** 
     * @inheritDoc
     */
    public LinkedHashSet<String> getAllowedJoinableAccountTypeCategories()
    {
    	return joinSiteDelegate.getAllowedJoinableAccountTypeCategories();
    }
    
    /** 
     * @inheritDoc
     */
    public List<String> getAllowedJoinableAccountTypes()
    {
    	return joinSiteDelegate.getAllowedJoinableAccountTypes();
    }
    
    /** 
     * @inheritDoc
     */
    public List<AllowedJoinableAccount> getAllowedJoinableAccounts()
	{
    	return joinSiteDelegate.getAllowedJoinableAccounts();
	}
    
    /** 
     * @inheritDoc
     */
    public boolean isGlobalJoinGroupEnabled()
    {
    	return joinSiteDelegate.getGlobalJoinGroupEnabled();
    }
    
    /** 
     * @inheritDoc
     */
    public boolean isGlobalJoinExcludedFromPublicListEnabled()
    {
    	return joinSiteDelegate.getGlobalJoinExcludeFromPublicListEnabled();
    }

    /** 
     * @inheritDoc
     */
    public boolean isGlobalJoinLimitByAccountTypeEnabled()
    {
    	return joinSiteDelegate.getGlobalJoinLimitByAccountTypeEnabled();
    }

    /** 
     * @inheritDoc
     */
    public boolean isGlobalJoinFromSiteBrowserEnabled()
    {
    	return joinSiteDelegate.getGlobalSiteBrowserJoinEnabled();
    }

	/**
	 * @inheritDoc
	 */
	public void unjoin(String id) throws IdUnusedException, PermissionException
	{
		try
		{
			authzGroupService.unjoinGroup(siteReference(id));
		}
		catch (GroupNotDefinedException e)
		{
			throw new IdUnusedException(e.getId());
		}
		catch (AuthzPermissionException e)
		{
			throw new PermissionException(e.getUser(), e.getFunction(), e.getResource());
		}
		catch (AuthzRealmLockException arle) {
			log.warn("GROUP LOCK REGRESSION: {}", arle.getMessage(), arle);
		}
	}

    @Override
    public boolean allowUnjoinSite(String id) {
        // First check if the user has basic permission to unjoin the AuthzGroup
        if (!authzGroupService.allowUnjoinGroup(siteReference(id))) return false;

        try {
            // Get the site
            Site site = getDefinedSite(id);

            // Only joinable sites can be unjoined
            return site.isJoinable();
        } catch (Exception e) {
            log.debug("User cannot unjoin site {}, {}", id, e.toString());
        }
        return false;
    }

	/**
	 * @inheritDoc
	 */
	public String getSiteSkin(String id)
	{
		// check the site cache
		if (m_siteCache != null)
		{
			try
			{
				// this gets the site from the cache, or reads the site / pages / tools and caches it
                Site s = getDefinedSite(id);
                return adjustSkin(s.getSkin(), s.isPublished());
			}
			catch (IdUnusedException e)
			{
                return adjustSkin(null,true);
			}
        }

        //No site cache. Check the db.
        return adjustSkin(m_storage.getSiteSkin(id),true);
	}

	/**
	 * {@inheritDoc}
	 */
	public List<String> getSiteTypes()
	{
		return m_storage.getSiteTypes();
	}

	@Override
	@SuppressWarnings("unchecked")
	public List<String> getAccessibleSiteIds(String userId)
	{
		String id = StringUtils.isBlank(userId) ? sessionManager.getCurrentSessionUserId() : userId;
		if (accessibleSiteIdsCache != null && id != null)
		{
			List<String> cached = accessibleSiteIdsCache.get(id, List.class);
			if (cached != null)
			{
				return Collections.unmodifiableList(cached);
			}
		}

		List<String> ids = new ArrayList<>(getSiteIds(SelectionType.ACCESS, null, null, null, null, SortType.TITLE_ASC, null, id));
		if (accessibleSiteIdsCache != null && id != null)
		{
			accessibleSiteIdsCache.put(id, ids);
		}
		return Collections.unmodifiableList(ids);
	}

	/**
	 * Convenience method to run the getSites() call common to all getUserSites* methods.
	 * @param requireDescription when true, full descriptions will be included; when false, full descriptions may be omitted.
	 * @param userID the returned sites will be those which can be accessed by the user with this internal ID. Uses the current user if null.
	 * @param includeUnpublishedSites when true, unpublished sites will be included; when false, unpublished sites will be omitted.
	 * @param excludedSites list with siteIDs to be excluded from being loaded. If no exclusions are required, set to NULL or empty list.
	 * @return 
	 */
	private List<Site> getUserSitesByPublishedStatus( boolean requireDescription, String userID, boolean includeUnpublishedSites, List excludedSites)
	{
		SortType sortType = SortType.TITLE_ASC;
		SelectionType selectionType = includeUnpublishedSites ? SelectionType.MEMBER : SelectionType.ACCESS;

		if( StringUtils.isBlank( userID ) )
		{
			return (List<Site>) getSites( selectionType, null, null, null, excludedSites, sortType, null, requireDescription );
		}
		else
		{
			return (List<Site>) getSites( selectionType, null, null, null, excludedSites, sortType, null, requireDescription, userID );
		}
	}

	/**
	 * @inheritDoc
	 */
	public List<String> getSiteIds(SelectionType type, Object ofType, String criteria, Map<String, String> propertyCriteria, Map<String, String> propertyRestrictions, SortType sort, PagingPosition page, String userId)
	{
		return m_storage.getSiteIds(type, ofType, criteria, propertyCriteria, propertyRestrictions, null, sort, page, userId);
	}

	/**
	 * @inheritDoc
	 */
	public List<Site> getUserSites() {
		return getUserSites(true);
	}

	@Override
	public List<Site> getUserSitesByIds(Collection<String> siteIds)
	{
		return siteIds.isEmpty() ? Collections.emptyList() : m_storage.getUserSitesByIds(new HashSet<>(siteIds));
	}

	/**
	 * @inheritDoc
	 */
	public List<Site> getUserSites(boolean requireDescription) {
		return getUserSites( requireDescription, false );
	}
	
	/**
	 * @inheritDoc
	 */
	public List<Site> getUserSites( boolean requireDescription, boolean includeUnpublishedSites ) {
		return getUserSites( requireDescription, false, null );
	}

	/**
	 * @inheritDoc
	 */
	public List<Site> getUserSites( boolean requireDescription, boolean includeUnpublishedSites, List excludedSites )
	{
		String userID = sessionManager.getCurrentSessionUserId();
		List<Site> userSites = getCachedUserSites( userID );
		

		// Retrieve sites on cache miss or anonymous user
		if( userSites == null )
		{
			userSites = getUserSitesByPublishedStatus( requireDescription, null, includeUnpublishedSites, excludedSites );

			// Cache the results
			setCachedUserSites( userID, userSites );
		}

		return userSites;
	}

	/**
	 * @inheritDoc
	 */
	public List<Site> getUserSites(boolean requireDescription, String userId)
	{
		return getUserSites( requireDescription, userId, false );
	}
	
	/**
	 * @inheritDoc
	 */
	public List<Site> getUserSites( boolean requireDescription, String userId, boolean includeUnpublishedSites )
	{
		return getUserSites( requireDescription, userId, includeUnpublishedSites, null );
	}

	/**
	 * @inheritDoc
	 */
	public List<Site> getUserSites( boolean requireDescription, String userID, boolean includeUnpublishedSites, List excludedSites )
	{
		List<Site> userSites = getCachedUserSites( userID );

		if( userSites == null )
		{
			userSites = getUserSitesByPublishedStatus( requireDescription, userID, includeUnpublishedSites, excludedSites );

			// Cache the results
			setCachedUserSites( userID, userSites );
		}

		return userSites;
	}

	/**
	 * Cache the list of accessible Sites for a user.
	 *
	 * @param userId the (internal) user ID for whom to cache sites; null will result in a no-op
	 * @param sites the list of sites that are accessible for the user; may be null to remove the user from the cache
	 */
	protected void setCachedUserSites(String userId, List<Site> sites)
	{
		if (m_userSiteCache != null && userId != null)
		{
			if (sites == null)
			{
				clearUserCacheForUser(userId);
			}
			else
			{
				m_userSiteCache.put(userId, sites);
			}
		}
	}

	/**
	 * Remove the list of cached sites for a specified user.
	 *
	 * @param userId the (internal) user ID for whom to purge sites; null will result in a no-op
	 */
	protected void clearUserCacheForUser(String userId)
	{
		if (m_userSiteCache != null && userId != null)
		{
			m_userSiteCache.evict(userId);
		}
		if (accessibleSiteIdsCache != null && userId != null)
		{
			accessibleSiteIdsCache.evict(userId);
		}
	}

	/**
	 * Clear site lists for all members even when the site itself is no longer cached.
	 *
	 * This is provided to force retrieval of the user-site list for all members of an updated site.
	 *
	 * If the site and user-site cache were more tightly integrated, we could update, but membership
	 * updates are relatively rare and the retrieval is relatively cheap when done occasionally.
	 *
	 * @param site The site for which all members' site cache should be cleared.
	 *
	 */
	protected void clearUserCacheForSite(Site site)
	{
		if ((m_userSiteCache != null || accessibleSiteIdsCache != null) && site != null)
		{
			for (Member member : site.getMembers())
			{
				clearUserCacheForUser(member.getUserId());
			}
		}
	}

	/**
	 * Get the list of sites that are accessible to a given user from the cache.
	 *
	 * @param userId the internal user ID to check in the cache; null results in a null return
	 * @return a List of Sites that are accessible to the user, null on cache miss
	 */
	@SuppressWarnings("unchecked")
	protected List<Site> getCachedUserSites(String userId)
	{
		List<Site> userSites = null;
		if (m_userSiteCache != null && userId != null)
		{
			List<Site> cached = m_userSiteCache.get(userId, List.class);
			if (cached != null)
			{
				// return fresh copies with live services re-attached, same as getCachedSite()
				userSites = new ArrayList<>(cached.size());
				for (Site site : cached)
				{
					userSites.add(new BaseSite(this, site, true));
				}
			}
		}
		return userSites;
	}

	/**
	 * @inheritDoc
	 */
	public List<Site> getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, SortType sort,
			PagingPosition page)
	{
		return getSites(type, ofType, criteria, propertyCriteria, sort, page, true);
	}
	
	/**
	 * @inheritDoc
	 */
	public List<Site> getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, SortType sort,
			PagingPosition page, boolean requireDescription)
	{
		return getSites(type, ofType, criteria, propertyCriteria, null, sort, page, requireDescription);
	}
	
	/**
	 * @inheritDoc
	 */
	public List<Site> getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, List excludedSites, SortType sort,
			PagingPosition page, boolean requireDescription)
	{
		return m_storage.getSites(type, ofType, criteria, propertyCriteria, excludedSites, sort, page, requireDescription);
	}

	/**
	 * @inheritDoc
	 */
	public List<Site> getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, SortType sort, PagingPosition page, boolean requireDescription, String userId)
	{
		return getSites(type, ofType, criteria, propertyCriteria, null, sort, page, requireDescription, userId);
	}
	
	/**
	 * @inheritDoc
	 */
	public List<Site> getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, List excludedSites, SortType sort, PagingPosition page, boolean requireDescription, String userId){
		return m_storage.getSites(type, ofType, criteria, propertyCriteria, excludedSites, sort, page, requireDescription, userId);
	}

	@Override
	public List<String> getSiteIds(SelectionType type, Object ofType, String criteria, Map<String, String> propertyCriteria, SortType sort, PagingPosition page) {
	    return m_storage.getSiteIds(type, ofType, criteria, propertyCriteria, sort, page);
	}


	/**
	 * @inheritDoc
	 */
	public List<Site> getSoftlyDeletedSites() {
		return m_storage.getSoftlyDeletedSites();
	}

	/**
	 * @inheritDoc
	 */
	public int countSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria)
	{
		return m_storage.countSites(type, ofType, criteria, propertyCriteria);
	}

	/**
	 * @inheritDoc
	 */
	public void setSiteSecurity(String siteId, Set updateUsers, Set visitUnpUsers, Set visitUsers)
	{
		m_storage.setSiteSecurity(siteId, updateUsers, visitUnpUsers, visitUsers);

		// the site's azg may have just been updated, so enforce site group subset membership
		enforceGroupSubMembership(siteId);

		Event invalidate = eventTrackingService.newEvent(EVENT_SITE_USER_INVALIDATE, siteReference(siteId), true);
		eventTrackingService.post(invalidate);
	}

	/**
	 * @inheritDoc
	 */
	public void setUserSecurity(String userId, Set<String> updateSites, Set<String> visitUnpSites, Set<String> visitSites)
	{
		//KNL-512 we need to filter out any non-existent sites from the list
		List<String> nonExistentIds = new ArrayList<String>();
		
		Iterator<String> updateIt = updateSites.iterator();
		while (updateIt.hasNext())
		{
			String id = updateIt.next();
			if (!nonExistentIds.contains(id)) 
			{
				if (!this.siteExists(id)) 
				{
					log.warn("setUserSecurity passed a non existent site Id it will be discarded: " + id);
					nonExistentIds.add(id);
				}
			}
		}
		
		
		Iterator<String> visitUnpIt = visitUnpSites.iterator();
		while (visitUnpIt.hasNext())
		{
			String id = visitUnpIt.next();
			if (!nonExistentIds.contains(id)) 
			{
				if (!this.siteExists(id)) 
				{
					log.warn("setUserSecurity passed a non existent site Id it will be discarded: " + id);
					nonExistentIds.add(id);
				}
			}
		}
		
		
		
		Iterator<String> visitIt = visitSites.iterator();
		while (visitIt.hasNext())
		{
			String id = visitIt.next();
			if (!nonExistentIds.contains(id)) 
			{
				if (!this.siteExists(id)) 
				{
					log.warn("setUserSecurity passed a non existent site Id it will be discarded: " + id);
					nonExistentIds.add(id);
				}
			}
		}
		
		for (int i = 0; i < nonExistentIds.size(); i++)
		{
			String id = nonExistentIds.get(i);
			updateSites.remove(id);
			visitUnpSites.remove(id);
			visitSites.remove(id);		}
		
		m_storage.setUserSecurity(userId, updateSites, visitUnpSites, visitSites);
	}

	/**********************************************************************************************************************************************************************************************************************************************************
	 * EntityProducer implementation
	 *********************************************************************************************************************************************************************************************************************************************************/

	/**
	 * {@inheritDoc}
	 */
	public String getLabel()
	{
		return "site";
	}

	/**
	 * {@inheritDoc}
	 */
	public boolean willArchiveMerge()
	{
		return false;
	}

	/**
	 * {@inheritDoc}
	 */
	public HttpAccess getHttpAccess()
	{
		return new HttpAccess()
		{
			public void handleAccess(HttpServletRequest req, HttpServletResponse res, Reference ref,
					Collection copyrightAcceptedRefs) throws EntityPermissionException, EntityNotDefinedException,
					EntityAccessOverloadException, EntityCopyrightException
			{
				try
				{
					Site site = (Site) ref.getEntity();
					String skin = getSiteSkin(site.getId());
					String skinRepo = serverConfigurationService.getString("skin.repo");
					String skinDefault = serverConfigurationService.getString("skin.default");

					// make sure that it points to the default if there is no skin
					if (skin == null)
					{
						skin = skinDefault;
					}

					res.setContentType("text/html; charset=UTF-8");
					PrintWriter out = res.getWriter();
					out
							.println("<!DOCTYPE html>");
					out.println("<html>");
					out.println("<head>");
					out.println("<meta http-equiv=\"Content-Type\" content=\"text/html; charset=UTF-8\" />");
					out.println("<meta http-equiv=\"Content-Style-Type\" content=\"text/css\" />");
					out.println("<link href=\"" + skinRepo
							+ "/tool_base.css\" type=\"text/css\" rel=\"stylesheet\" media=\"all\" />");
					out.println("<link href=\"" + skinRepo + "/" + skin
							+ "/tool.css\" type=\"text/css\" rel=\"stylesheet\" media=\"all\" />");
					out.println(serverConfigurationService.getString("portal.include.extrahead", ""));

					out.println("<title>");
					out.println(site.getTitle());
					out.println("</title>");
					out.println("</head><body class=\"siteDescriptionFrame\"><div class=\"portletBody siteDescription\">");					

					// get the description - if missing, use the site title
					String description = site.getDescription();

					if (description == null)
					{
						description = site.getTitle();
					}

					out.println(description);
					out.println("</div></body></html>");
				}
				catch (Exception t)
				{
					throw new EntityNotDefinedException(ref.getReference());
				}
			}
		};
	}

	/**
	 * {@inheritDoc}
	 */
	public boolean parseEntityReference(String reference, Reference ref)
	{
		// for site access
		if (reference.startsWith(REFERENCE_ROOT))
		{
			String id = null;
			String container = null;
			String subType = SITE_SUBTYPE;

			// we will get null, service, siteId, page | group | tool, page/group/tool id
			String[] parts = StringUtil.split(reference, Entity.SEPARATOR);

			if (parts.length > 2)
			{
				id = parts[2];
				container = id;

				if (parts.length > 4)
				{
					subType = parts[3];
					id = parts[4];
				}
			}

			ref.set(APPLICATION_ID, subType, id, container, null);

			return true;
		}

		return false;
	}

	/**
	 * {@inheritDoc}
	 */
	public String getEntityDescription(Reference ref)
	{
		// double check that it's mine
		if (!APPLICATION_ID.equals(ref.getType())) return null;

		String rv = rb.getFormattedMessage("entdsc.sit", new Object[]{ref.getReference()});

		try
		{
			Site site = getSite(ref.getId());
			rv = rb.getFormattedMessage("entdsc.sit_usr", new Object[]{
					site.getTitle() + " (" + site.getId() + ")",
					//TODO UserTimeService?
					site.getCreatedDate(),
					site.getCreatedBy().getDisplayName() + " (" + site.getCreatedBy().getDisplayId() + ")",
					StringUtils.abbreviate((site.getDescription() == null ? "" : site.getDescription()), 30)});
		}
		catch (IdUnusedException e)
		{
		}
		catch (NullPointerException e)
		{
		}

		return rv;
	}

	@Override
	public Entity getEntity(Reference reference) {
		Entity entity = null;
		if (reference != null && APPLICATION_ID.equals(reference.getType())) {
			try {
				entity = getSite(reference.getId());
			} catch (Exception e) {
				log.warn("Could not retrieve a site with id [{}], {}", reference.getId(), e.toString());
			}
		}
		return entity;
	}

	/**
	 * {@inheritDoc}
	 */
	public Collection getEntityAuthzGroups(Reference ref, String userId)
	{
		// double check that it's mine
		if (!APPLICATION_ID.equals(ref.getType())) return null;

		Collection rv = new Vector();

		try
		{
			// first, use the reference as an authzGroup (site, group, page or tool)
			rv.add(ref.getReference());

			// do NOT use the site if the reference is a group or other part
			// // if this is a sub-type, add the site's reference - container is site id
			// if (!SITE_SUBTYPE.equals(ref.getSubType()))
			// {
			// rv.add(siteReference(ref.getContainer()));
			// }

			// add the current user's realm
			ref.addUserAuthzGroup(rv, userId);

			// site helper
			rv.add("!site.helper");
		}
		catch (Exception e)
		{
			log.warn("getEntityRealms(): " + e);
		}

		return rv;
	}

	/**
	 * {@inheritDoc}
	 */
	public String getEntityUrl(Reference ref) {
		String url = null;
		if (ref != null) {
		    try {
		        Site site = getSite(ref.getId());
		        url = site.getUrl();
		    } catch (IdUnusedException e) {
		        // this could happen if the site reference is invalid
		        if (log.isDebugEnabled()) log.debug("getEntityUrl(): " + e);
		    } catch (Exception e) {
		        // this is a real failure
		        log.error("getEntityUrl(): "+e.getClass().getName()+": " + e, e);
		    }
		}
		return url;
	}

	/**********************************************************************************************************************************************************************************************************************************************************
	 *********************************************************************************************************************************************************************************************************************************************************/

	/**
	 * Sync up with all other services for a site that exists.
	 * 
	 * @param site
	 *        The site.
	 */
	protected void enableRelated(BaseSite site, boolean isNew)
	{
		// skip if special
		if (isSpecialSite(site.getId()))
		{
			return;
		}

		try
		{
			// take care of our AuthzGroups
			enableAzgSecurityAdvisor();
			enableAzg(site);
		}
		finally
		{
			disableAzgSecurityAdvisor();
		}

		// offer to all EntityProducers that are ContexObservers
		for (Iterator i = entityManager.getEntityProducers().iterator(); i.hasNext();)
		{
			EntityProducer ep = (EntityProducer) i.next();
			if (ep instanceof ContextObserver)
			{
				try
				{
					ContextObserver co = (ContextObserver) ep;

					// is this CO's tools in the site?
					boolean toolPlacement = !site.getTools(co.myToolIds()).isEmpty();

					if (isNew)
					{
						co.contextCreated(site.getId(), toolPlacement);
					}

					else
					{
						co.contextUpdated(site.getId(), toolPlacement);
					}
				}
				catch (Exception t)
				{
					log.error("Error encountered while notifying ContextObserver of Site Change", t);
				}
			}
		}
	}

	/**
	 * Sync up with all other services for a site that is going away.
	 * 
	 * @param site
	 *        The site.
	 */
	protected void disableRelated(Site site)
	{
		// skip if special
		if (isSpecialSite(site.getId()))
		{
			return;
		}

		// send to all EntityProducers that are ContextObservers
		for (Iterator i = entityManager.getEntityProducers().iterator(); i.hasNext();)
		{
			EntityProducer ep = (EntityProducer) i.next();
			if (ep instanceof ContextObserver)
			{
				try
				{
					ContextObserver co = (ContextObserver) ep;

					// is this CO's tools in the site?
					boolean toolPlacement = !site.getTools(co.myToolIds()).isEmpty();
					co.contextDeleted(site.getId(), toolPlacement);
				}
				catch (Exception t)
				{
					log.error("Error encountered while notifying ContextObserver of Site Change", t);
				}
			}
		}

		// disable the azgs last, so permissions were in place for the above
		try
		{
			enableAzgSecurityAdvisor();
			disableAzg(site);
		}
		finally
		{
			disableAzgSecurityAdvisor();
		}
	}
	
	/**
	 * Sync up with all other services for a site that content should be hard-deleted from database.
	 * 
	 * @param site
	 *        The site.
	 */
	protected void hardDelete(Site site) {
		// skip if special
		if (isSpecialSite(site.getId())) {
			return;
		}

		// leverage the entityproducer registration system
		for (EntityProducer ep : entityManager.getEntityProducers()) {
			//if a registered service implements hard delete, then ask it to delete itself
			if (ep instanceof HardDeleteAware) {
				HardDeleteAware hd = (HardDeleteAware) ep;
				log.info("Requesting hard delete for site: {}, tool: {}", site.getId(), ep.getLabel());
				hd.hardDelete(site.getId());
			}
		}
	}

	/**
	 * Enable the site and site group AuthzGroups.
	 * 
	 * @param site
	 *        The site.
	 */
	protected void enableAzg(BaseSite site)
	{
		// figure the site authorization group template
		String siteAzgTemplate = siteAzgTemplate(site);

		// try the site created-by user for the maintain role in the site
		String userId = site.getCreatedBy().getId();
		if (userId != null)
		{
			// make sure it's valid
			try
			{
				userDirectoryService.getUser(userId);
			}
			catch (UserNotDefinedException e1)
			{
				userId = null;
			}
		}

		// use the current user if needed
		if (userId == null)
		{
			User user = userDirectoryService.getCurrentUser();
			userId = user.getId();
		}

		enableAuthorizationGroup(site.getReference(), siteAzgTemplate, userId, "!site.template");

		// figure the group authorization group template
		String groupAzgTemplate = groupAzgTemplate(site);

		// enable a realm for each group: use the same template as for the site, but don't assign a user maintain in the group's azg
		for (Iterator iGroups = site.getGroups().iterator(); iGroups.hasNext();)
		{
			Group group = (Group) iGroups.next();
			enableAuthorizationGroup(group.getReference(), groupAzgTemplate, null, "!group.template");
		}

		// disable the authorization groups for any groups deleted in this edit
		for (Iterator iGroups = site.m_deletedGroups.iterator(); iGroups.hasNext();)
		{
			Group group = (Group) iGroups.next();
			disableAuthorizationGroup(group.getReference());
		}
	}

	/**
	 * Disable the site and site group azgs for a site that's being deleted.
	 * 
	 * @param site
	 *        The site.
	 */
	protected void disableAzg(Site site)
	{
		// disable a realm for each group
		for (Iterator iGroups = site.getGroups().iterator(); iGroups.hasNext();)
		{
			Group group = (Group) iGroups.next();
			disableAuthorizationGroup(group.getReference());
		}

		// disable realm last, to keep those permissions around
		disableAuthorizationGroup(site.getReference());
	}

	/**
	 * Figure the site's authorization group template, based on type and if it's a user site.
	 * 
	 * @param site
	 *        The site to figure the realm for.
	 * @return the site's authorization group template, based on type and if it's a user site.
	 */
	protected String siteAzgTemplate(Site site)
	{
		String azgTemplate = null;
		if (isUserSite(site.getId()))
		{
			azgTemplate = "!site.user";
		}
		else
		{
			// use the type's template, if defined
			azgTemplate = "!site.template";
			String type = site.getType();
			if (type != null)
			{
				azgTemplate = azgTemplate + "." + type;
			}
		}

		return azgTemplate;
	}

	/**
	 * Figure the authorization group template for a group of this site, based on type and if it's a user site.
	 * 
	 * @param site
	 *        The site to figure the authorization group templates for.
	 * @return the authorization group template for a group of this site, based on type and if it's a user site.
	 */
	protected String groupAzgTemplate(Site site)
	{
		String azgTemplate = null;
		if (isUserSite(site.getId()))
		{
			azgTemplate = "!group.user";
		}
		else
		{
			// use the type's template, if defined
			azgTemplate = "!group.template";
			String type = site.getType();
			if (type != null)
			{
				azgTemplate = azgTemplate + "." + type;
			}
		}

		return azgTemplate;
	}

	/**
	 * Setup the realm for an active site.
	 * 
	 * @param ref
	 *        The reference for which the realm will be created (site, user).
	 * @param templateId
	 *        The realm id of a template to use for the new realm.
	 * @param userId
	 *        The user to get maintain in this realm.
	 */
	protected void enableAuthorizationGroup(String ref, String templateId, String userId, String fallbackTemplate)
	{
		// see if it exists already
		try
		{
			AuthzGroup realm = authzGroupService.getAuthzGroup(ref);
		}
		catch (GroupNotDefinedException un)
		{
			// see if there's a new site AuthzGroup template
			AuthzGroup template = null;
			try
			{
				template = authzGroupService.getAuthzGroup(templateId);
			}
			catch (Exception e)
			{
				try
				{
					// if the template is not defined, try the fall back template
					template = authzGroupService.getAuthzGroup(fallbackTemplate);
				}
				catch (Exception ee)
				{
				}
			}

			// add the realm
			try
			{
				AuthzGroup realm = null;

				if (template == null)
				{
					realm = authzGroupService.addAuthzGroup(ref);
				}
				else
				{
					realm = authzGroupService.addAuthzGroup(ref, template, userId);
				}
			}
			catch (Exception e)
			{
				log.warn(".enableRealm: AuthzGroup exception: " + e);
			}
		}
	}

	/**
	 * Remove a site's realm.
	 * 
	 * @param ref
	 *        The site.
	 */
	protected void disableAuthorizationGroup(String ref)
	{
		try
		{
			authzGroupService.removeAuthzGroup(ref);
		}
		catch (Exception e)
		{
			log.warn(".removeSite: AuthzGroup exception: " + e);
		}
	}

	public void activateRoleViewOnSite(String siteReference, String role) throws SakaiException {
		if (!unlockCheck(SiteService.SITE_ROLE_SWAP, siteReference)) {
			//throw new SakaiException("Can't activate roleview mode on site [{}] and role [{}]", siteReference, role);
			throw new SakaiException("Can't activate roleview mode on site [" + siteReference + "] and role [" + role + "]");
		}
		User newUser = getMockUserInSite(siteReference, role);
		usageSessionService.impersonateUser(newUser.getId());
		securityService.setUserEffectiveRole(siteReference, role);
	}

	public User getMockUserInSite(String siteReference, String role) throws SakaiException {
		String eid = siteId(siteReference) + "+" + role;
		User mockUser;
		try {
			mockUser = userDirectoryService.getUserByEid(eid);
			if (authzGroupService.getUserRole(mockUser.getId(), siteReference) == null) {
				mockUser = addMockUserInSite(mockUser, siteReference, eid, role);
			}
		} catch (UserNotDefinedException e) {
			mockUser = addMockUserInSite(null, siteReference, eid, role);
		}

		addMockUserToCurrentUserGroups(mockUser, siteReference);

		return mockUser;
	}

    private User addMockUserInSite(User user, String siteReference, String eid, String role) throws SakaiException {

        User newUser = null;
        if (StringUtils.isNoneBlank(siteReference, eid, role)) {
            try {
                AuthzGroup realm = authzGroupService.getAuthzGroup(siteReference);
                if (realm != null) {
                    // Allocate the ID before addUser so the advisor can match its exact user reference.
                    String mockUserId = user == null ? idManager.createUuid() : user.getId();
                    String mockUserReference = userDirectoryService.userReference(mockUserId);
                    SecurityAdvisor sa = (userId, function, reference) -> {
                        if ((user == null && UserDirectoryService.SECURE_ADD_USER.equals(function) && mockUserReference.equals(reference))
                                || (AuthzGroupService.SECURE_UPDATE_AUTHZ_GROUP.equals(function) && realm.getReference().equals(reference))) {
                            return SecurityAdvisor.SecurityAdvice.ALLOWED;
                        }
                        return SecurityAdvisor.SecurityAdvice.PASS;
                    };
                    try {
                        securityService.pushAdvisor(sa);
                        if (user == null) {
                            String mockUserEmail = eid + "@" + serverConfigurationService.getServerName();
                            newUser = userDirectoryService.addUser(mockUserId, eid, role, role, mockUserEmail, null, UserDirectoryService.ROLEVIEW_USER_TYPE, null);
                        } else {
                            newUser = user;
                        }
                        realm.addMember(newUser.getId(), role, true, false);
                        authzGroupService.save(realm);
                    } finally {
                        securityService.popAdvisor(sa);
                    }
                } else {
                    throw new SakaiException("Can't activate roleview mode on site [" + siteReference + "] and role [" + role + "]");
                }
            } catch (Exception e) {
                log.warn("Could not add a mock user [{}] with role [{}] in site [{}], {}", eid, role, siteReference, e.toString());
                throw new SakaiException(e);
            }
        }
        return newUser;
    }

    /**
     * Synchronizes the mock user's group membership to match the current user who is activating the role view.
     * This ensures that the role view reflects the group membership context of the actual user each time it's activated.
     *
     * @param mockUser The mock user to synchronize
     * @param siteReference The site reference
     */
    private void addMockUserToCurrentUserGroups(User mockUser, String siteReference) {
        try {
            String currentUserId = sessionManager.getCurrentSessionUserId();
            if (currentUserId == null) {
                log.debug("No current user found, skipping group membership synchronization for mock user");
                return;
            }

            String siteId = siteId(siteReference);
            Site site = getSite(siteId);

            // Get all groups where the current user is a member
            Collection<Group> currentUserGroups = site.getGroupsWithMember(currentUserId);

            // Get all groups where the mock user is currently a member
            Collection<Group> mockUserGroups = site.getGroupsWithMember(mockUser.getId());

            // Get the role of the mock user in the site
            Member mockUserSiteMember = site.getMember(mockUser.getId());
            String mockUserRole = mockUserSiteMember != null ? mockUserSiteMember.getRole().getId() : null;

            if (mockUserRole == null) {
                log.warn("Mock user [{}] has no role in site [{}], skipping group synchronization", mockUser.getEid(), siteId);
                return;
            }

            Set<String> currentUserGroupIds = new HashSet<>();
            if (currentUserGroups != null) {
                for (Group group : currentUserGroups) {
                    currentUserGroupIds.add(group.getId());
                }
            }

            Set<String> mockUserGroupIds = new HashSet<>();
            if (mockUserGroups != null) {
                for (Group group : mockUserGroups) {
                    mockUserGroupIds.add(group.getId());
                }
            }

            // Remove mock user from groups where current user is no longer a member
            if (mockUserGroups != null) {
                for (Group group : mockUserGroups) {
                    if (!currentUserGroupIds.contains(group.getId())) {
                        try {
                            AuthzGroup groupRealm = authzGroupService.getAuthzGroup(group.getReference());
                            if (groupRealm != null && groupRealm.getMember(mockUser.getId()) != null) {
                                groupRealm.removeMember(mockUser.getId());
                                authzGroupService.save(groupRealm);
                                log.debug("Removed mock user [{}] from group [{}]", mockUser.getEid(), group.getId());
                            }
                        } catch (Exception e) {
                            log.warn("Could not remove mock user [{}] from group [{}]: {}", mockUser.getEid(), group.getId(), e.getMessage());
                        }
                    }
                }
            }

            // Add mock user to groups where current user is a member but mock user is not
            if (currentUserGroups != null) {
                for (Group group : currentUserGroups) {
                    if (!mockUserGroupIds.contains(group.getId())) {
                        try {
                            AuthzGroup groupRealm = authzGroupService.getAuthzGroup(group.getReference());
                            if (groupRealm != null) {
                                groupRealm.addMember(mockUser.getId(), mockUserRole, true, false);
                                authzGroupService.save(groupRealm);
                                log.debug("Added mock user [{}] to group [{}] with role [{}]", mockUser.getEid(), group.getId(), mockUserRole);
                            }
                        } catch (Exception e) {
                            log.warn("Could not add mock user [{}] to group [{}]: {}", mockUser.getEid(), group.getId(), e.getMessage());
                        }
                    }
                }
            }

            log.debug("Group synchronization completed for mock user [{}] in site [{}]", mockUser.getEid(), siteId);

        } catch (Exception e) {
            log.warn("Error synchronizing mock user [{}] groups in site [{}]: {}", 
                    mockUser.getEid(), siteReference, e.getMessage());
        }
    }

	/**********************************************************************************************************************************************************************************************************************************************************
	 * Storage
	 *********************************************************************************************************************************************************************************************************************************************************/

	protected interface Storage
	{
		List<Site> getUserSitesByIds(Set<String> siteIds);

		/**
		 * Open and be ready to read / write.
		 */
		public void open();

		/**
		 * Close.
		 */
		public void close();

		/**
		 * Does the site with this id exist?
		 * 
		 * @param id
		 *        The site id.
		 * @return true if the site with this id exists, false if not.
		 */
		public boolean check(String id);

		/**
		 * Get the site with this id, or null if not found.
		 * 
		 * @param id
		 *        The site id.
		 * @return The site with this id, or null if not found.
		 */
		public Site get(String id);

		/**
		 * Get all sites.
		 * 
		 * @return The list of all sites.
		 */
		public List getAll();

		/**
		 * Add a new site with this id.
		 * 
		 * @param id
		 *        The site id.
		 * @return The site with this id, or null if in use.
		 */
		public Site put(String id);

		/**
		 * Save the changes.
		 * 
		 * @param site
		 *        The site to commit.
		 */
		public void save(Site site);

		/**
		 * Save the changes to the two info fields (description and infoUrl) only.
		 * 
		 * @param siteId
		 *        The site to commit.
		 * @param description
		 *        The new site description.
		 * @param infoUrl
		 *        The new site infoUrl.
		 */
		public void saveInfo(String siteId, String description, String infoUrl);

		/**
		 * Unpublish the sites by simply unsetting the PUBLISHED flag
		 * @param siteIds
		 *        The site to unpublish
		 * @param modifiedBy
		 *        User who is unpublishing the site (as a userID)
		 * @param modifiedOn
		 *        Time that the site is unpublished
		 */
		public void unpublish(List<String> siteIds, String modifiedBy, Instant modifiedOn);

		/**
		 * Writes site properties
		 */
		public void writeProperties(Entity r, ResourceProperties props);

		/**
		 * Saves a site property for the sites with the specified IDs using the specified name-value pair in a single transaction.
		 * NB: inserts only; doesn't do any duplicate checking. Vulnerable to unique constraint violations
		 * Use this only when making very minimal changes in performance critical tasks.
		 */
		public void writeProperty(String propertyName, String propertyValue, String... siteId);

		/**
		 * Remove this site.
		 * 
		 * @param site
		 *        The site to remove.
		 */
		public void remove(Site site);

		/**
		 * Count all the sites.
		 * 
		 * @return The count of all sites.
		 */
		public int count();

		/**
		 * Access a unique list of String site types for any site type defined for any site, sorted by type.
		 * 
		 * @return A list (String) of all used site types.
		 */
		public List getSiteTypes();

		/**
		 * Access a list of Site objects that meet specified criteria.
		 * 
		 * @param type
		 *        The SelectionType specifying what sort of selection is intended.
		 * @param ofType
		 *        Site type criteria: null for any type; a String to match a single type; A String[], List or Set to match any type in the collection.
		 * @param criteria
		 *        Additional selection criteria: sits returned will match this string somewhere in their id, title, description, or skin.
		 * @param propertyCriteria
		 *        Additional selection criteria: sites returned will have a property named to match each key in the map, whose values match (somewhere in their value) the value in the map (may be null or empty).
		 * @param sort
		 *        A SortType indicating the desired sort. For no sort, set to SortType.NONE.
		 * @param page
		 *        The PagePosition subset of items to return.
		 * @return The List (Site) of Site objects that meet specified criteria.
		 */
		public List getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, SortType sort,
				PagingPosition page);

		/**
		 * Access a list of Site objects that meet specified criteria, with control over description retrieval.
		 * Note that this signature is primarily provided to help with performance when retrieving lists of
		 * sites not for full display, specifically for the list of a user's sites for navigation. Note that
		 * any sites that have their descriptions, pages, or tools cached will be returned completely, so some
		 * or all full descriptions may be present even when requireDescription is passed as false.
		 *
		 * If a fully populated Site is desired from a potentially partially populated Site, call
		 * {@link #getSite(String id) getSite} or {@link Site#loadAll()}. Either method will load and cache
		 * whatever additional data is not yet cached.
		 *
		 * @param type
		 *        The SelectionType specifying what sort of selection is intended.
		 * @param ofType
		 *        Site type criteria: null for any type; a String to match a single type; A String[], List or Set to match any type in the collection.
		 * @param criteria
		 *        Additional selection criteria: sits returned will match this string somewhere in their id, title, description, or skin.
		 * @param propertyCriteria
		 *        Additional selection criteria: sites returned will have a property named to match each key in the map, whose values match (somewhere in their value) the value in the map (may be null or empty).
		 * @param sort
		 *        A SortType indicating the desired sort. For no sort, set to SortType.NONE.
		 * @param page
		 *        The PagePosition subset of items to return.
		 * @param requireDescription
		 *        When true, force a full retrieval of each description; when false, return any uncached descriptions as the empty string
		 * @return The List of Site objects that meet specified criteria.
		 */
		public List<Site> getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, SortType sort,
				PagingPosition page, boolean requireDescription);
		
		/**
		 * Access a list of Site objects that meet specified criteria, with control over description retrieval.
		 * Note that this signature is primarily provided to help with performance when retrieving lists of
		 * sites not for full display, specifically for the list of a user's sites for navigation. Note that
		 * any sites that have their descriptions, pages, or tools cached will be returned completely, so some
		 * or all full descriptions may be present even when requireDescription is passed as false.
		 *
		 * If a fully populated Site is desired from a potentially partially populated Site, call
		 * {@link #getSite(String id) getSite} or {@link Site#loadAll()}. Either method will load and cache
		 * whatever additional data is not yet cached.
		 *
		 * @param type
		 *        The SelectionType specifying what sort of selection is intended.
		 * @param ofType
		 *        Site type criteria: null for any type; a String to match a single type; A String[], List or Set to match any type in the collection.
		 * @param criteria
		 *        Additional selection criteria: sits returned will match this string somewhere in their id, title, description, or skin.
		 * @param propertyCriteria
		 *        Additional selection criteria: sites returned will have a property named to match each key in the map, whose values match (somewhere in their value) the value in the map (may be null or empty).
		 * @param excludedSites 
		 *        List with siteIDs to be excluded from being loaded. If no exclusions are required, set to NULL or empty list.
		 * @param sort
		 *        A SortType indicating the desired sort. For no sort, set to SortType.NONE.
		 * @param page
		 *        The PagePosition subset of items to return.
		 * @param requireDescription
		 *        When true, force a full retrieval of each description; when false, return any uncached descriptions as the empty string
		 * @return The List of Site objects that meet specified criteria.
		 */
		public List<Site> getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, List excludedSites, SortType sort,
				PagingPosition page, boolean requireDescription);

		/**
		 * Access a list of Site objects that meet specified criteria, with control over description retrieval.
		 * Note that this signature is primarily provided to help with performance when retrieving lists of
		 * sites not for full display, specifically for the list of a user's sites for navigation. Note that
		 * any sites that have their descriptions, pages, or tools cached will be returned completely, so some
		 * or all full descriptions may be present even when requireDescription is passed as false.
		 *
		 * If a fully populated Site is desired from a potentially partially populated Site, call
		 * {@link #getSite(String id) getSite} or {@link Site#loadAll()}. Either method will load and cache
		 * whatever additional data is not yet cached.
		 *
		 * @param type
		 *        The SelectionType specifying what sort of selection is intended.
		 * @param ofType
		 *        Site type criteria: null for any type; a String to match a single type; A String[], List or Set to match any type in the collection.
		 * @param criteria
		 *        Additional selection criteria: sits returned will match this string somewhere in their id, title, description, or skin.
		 * @param propertyCriteria
		 *        Additional selection criteria: sites returned will have a property named to match each key in the map, whose values match (somewhere in their value) the value in the map (may be null or empty).
		 * @param sort
		 *        A SortType indicating the desired sort. For no sort, set to SortType.NONE.
		 * @param page
		 *        The PagePosition subset of items to return.
		 * @param requireDescription
		 *        When true, force a full retrieval of each description; when false, return any uncached descriptions as the empty string
		 * @param userId
		 *        The returned sites will be those which can be accessed by the user with this internal ID
		 * @return The List of Site objects that meet specified criteria.
		 */
		public List<Site> getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, SortType sort, PagingPosition page, boolean requireDescription, String userId);
		
		/**
		 * Access a list of Site objects that meet specified criteria, with control over description retrieval.
		 * Note that this signature is primarily provided to help with performance when retrieving lists of
		 * sites not for full display, specifically for the list of a user's sites for navigation. Note that
		 * any sites that have their descriptions, pages, or tools cached will be returned completely, so some
		 * or all full descriptions may be present even when requireDescription is passed as false.
		 *
		 * If a fully populated Site is desired from a potentially partially populated Site, call
		 * {@link #getSite(String id) getSite} or {@link Site#loadAll()}. Either method will load and cache
		 * whatever additional data is not yet cached.
		 *
		 * @param type
		 *        The SelectionType specifying what sort of selection is intended.
		 * @param ofType
		 *        Site type criteria: null for any type; a String to match a single type; A String[], List or Set to match any type in the collection.
		 * @param criteria
		 *        Additional selection criteria: sits returned will match this string somewhere in their id, title, description, or skin.
		 * @param propertyCriteria
		 *        Additional selection criteria: sites returned will have a property named to match each key in the map, whose values match (somewhere in their value) the value in the map (may be null or empty).
		 * @param excludedSites 
		 *        List with siteIDs to be excluded from being loaded. If no exclusions are required, set to NULL or empty list.
		 * @param sort
		 *        A SortType indicating the desired sort. For no sort, set to SortType.NONE.
		 * @param page
		 *        The PagePosition subset of items to return.
		 * @param requireDescription
		 *        When true, force a full retrieval of each description; when false, return any uncached descriptions as the empty string
		 * @param userId
		 *        The returned sites will be those which can be accessed by the user with this internal ID
		 * @return The List of Site objects that meet specified criteria.
		 */
		public List<Site> getSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria, List excludedSites, SortType sort, PagingPosition page, boolean requireDescription, String userId);

		/**
		 * Get the Site IDs for all sites matching criteria.
		 * This is useful when you only need the listing of site ids (for other operations) and do not need the actual Site objects.
		 *
		 * All parameters are the same as {@link #getSites(org.sakaiproject.site.api.SiteService.SelectionType, Object, String, Map, org.sakaiproject.site.api.SiteService.SortType, PagingPosition)}
		 * 
		 * @param type
		 *        The SelectionType specifying what sort of selection is intended.
		 * @param ofType
		 *        Site type criteria: null for any type; a String to match a single type; A String[], List or Set to match any type in the collection.
		 * @param criteria
		 *        Additional selection criteria: sites returned will match this string somewhere in their id, title, description, or skin.
		 * @param propertyCriteria
		 *        Additional selection criteria: sites returned will have a property named to match each key in the map, whose values match (somewhere in their value) the value in the map (may be null or empty).
		 * @param sort
		 *        A SortType indicating the desired sort. For no sort, set to SortType.NONE.
		 * @param page
		 *        The PagePosition subset of items to return.
		 * @return a List of the Site IDs for the sites matching the criteria.
		 */
		List<String> getSiteIds(SelectionType type, Object ofType, String criteria, Map<String, String> propertyCriteria, SortType sort, PagingPosition page);

		/**
		 * Get the Site IDs for all sites matching criteria.
		 * This is useful when you only need the listing of site ids (for other operations) and do not need the actual Site objects.
		 *
		 * All parameters are the same as {@link #getSites(org.sakaiproject.site.api.SiteService.SelectionType, Object, String, Map, org.sakaiproject.site.api.SiteService.SortType, PagingPosition)}
		 *
		 * @param type
		 *        The SelectionType specifying what sort of selection is intended.
		 * @param ofType
		 *        Site type criteria: null for any type; a String to match a single type; A String[], List or Set to match any type in the collection.
		 * @param criteria
		 *        Additional selection criteria: sites returned will match this string somewhere in their id, title, description, or skin.
		 * @param propertyCriteria
		 *        Additional selection criteria: sites returned will have a property named to match each key in the map, whose values match (somewhere in their value) the value in the map (may be null or empty).
		 * @param propertyRestrictions
		 *        Similar to propertyCriteria, except matches will be excluded
		 * @param excludedSites
		 *        siteIds to be excluded from the results
		 * @param sort
		 *        A SortType indicating the desired sort. For no sort, set to SortType.NONE.
		 * @param page
		 *        The PagePosition subset of items to return.
		 * @param userId
		 *        The returned sites will be those which can be accessed by the user with this internal ID
		 * @return a List of the Site IDs for the sites matching the criteria.
		 */
		List<String> getSiteIds(SelectionType type, Object ofType, String criteria, Map<String, String> propertyCriteria, Map<String, String> propertyRestrictions, List<String> excludedSites, SortType sort, PagingPosition page, String userId);

		/**
		 * Count the Site objets that meet specified criteria.
		 * 
		 * @param type
		 *        The SelectionType specifying what sort of selection is intended.
		 * @param ofType
		 *        Site type criteria: null for any type; a String to match a single type; A String[], List or Set to match any type in the collection.
		 * @param criteria
		 *        Additional selection criteria: sits returned will match this string somewhere in their id, title, description, or skin.
		 * @param propertyCriteria
		 *        Additional selection criteria: sites returned will have a property named to match each key in the map, whose values match (somewhere in their value) the value in the map (may be null or empty).
		 * @return The count of Site objets that meet specified criteria.
		 */
		public int countSites(SelectionType type, Object ofType, String criteria, Map propertyCriteria);

		/**
		 * Access the ToolConfiguration that has this id, if one is defined, else return null. The tool may be on any SitePage in any site.
		 * 
		 * @param id
		 *        The id of the tool.
		 * @return The ToolConfiguration that has this id, if one is defined, else return null.
		 */
		public ToolConfiguration findTool(String id);

		/**
		 * Access the Site id for the tool with this id.
		 * 
		 * @param id
		 *        The id of the tool.
		 * @return The Site id for the tool with this id, if the tool is found, else null.
		 */
		public String findToolSiteId(String id);

		/**
		 * Access the Page that has this id, if one is defined, else return null. The page may be on any Site.
		 * 
		 * @param id
		 *        The id of the page.
		 * @return The SitePage that has this id, if one is defined, else return null.
		 */
		public SitePage findPage(String id);

		/**
		 * Access the Site id for the page with this id.
		 * 
		 * @param id
		 *        The id of the page.
		 * @return The Site id for the page with this id, if the page is found, else null.
		 */
		public String findPageSiteId(String id);

		/**
		 * Read site properties from storage into the site's properties.
		 * 
		 * @param site
		 *        The site for which properties are desired.
		 */
		public void readSiteProperties(Site site, ResourcePropertiesEdit props);

		/**
		 * Read properties for all pages in the site
		 * 
		 * @param site
		 *        The site to read properties for.
		 */
		public void readSitePageProperties(Site site);

		/**
		 * Read site properties and all page and tool properties for the site from storage.
		 * 
		 * @param site
		 *        The site for which properties are desired.
		 */
		public void readAllSiteProperties(Site site);

		/**
		 * Read page properties from storage into the page's properties.
		 * 
		 * @param page
		 *        The page for which properties are desired.
		 */
		public void readPageProperties(SitePage page, ResourcePropertiesEdit props);

		/**
		 * Read tool configuration from storage into the tool's configuration properties.
		 * 
		 * @param tool
		 *        The tool for which properties are desired.
		 */
		public void readToolProperties(ToolConfiguration tool, Properties props);

		/**
		 * Read group properties from storage into the group's properties.
		 * 
		 * @param groupId
		 *        The groupId for which properties are desired.
		 */
		public void readGroupProperties(Group groupId, Properties props);

		/**
		 * Read site pages from storage into the site's pages.
		 * 
		 * @param site
		 *        The site for which pages are desired.
		 */
		public void readSitePages(Site site, List<SitePage> pages);

		/**
		 * Read site page tools from storage into the page's tools.
		 * 
		 * @param page
		 *        The page for which tools are desired.
		 */
		public void readPageTools(SitePage page, List<ToolConfiguration> tools);

		/**
		 * Read tools for all pages from storage into the site's page's tools.
		 * 
		 * @param site
		 *        The site for which tools are desired.
		 */
		public void readSiteTools(Site site);

		/**
		 * Return the skin for this site
		 * 
		 * @param siteId
		 *        The site id.
		 * @return the skin for this site.
		 */
		public String getSiteSkin(String siteId);

		/**
		 * Establish the internal security for this site. Previous security settings are replaced for this site. Assigning a user with update implies the two reads; assigning a user with unp read implies the other read.
		 * 
		 * @param siteId
		 *        The id of the site.
		 * @param updateUsers
		 *        The set of String User Ids who have update access.
		 * @param visitUnpUsers
		 *        The set of String User Ids who have visit unpublished access.
		 * @param visitUsers
		 *        The set of String User Ids who have visit access.
		 */
		public void setSiteSecurity(String siteId, Set updateUsers, Set visitUnpUsers, Set visitUsers);

		/**
		 * Establish the internal security for user for all sites. Previous security settings are replaced for this user. Assigning a user with update implies the two reads; assigning a user with unp read implies the other read.
		 * 
		 * @param userId
		 *        The id of the user.
		 * @param updateSites
		 *        The set of String site ids where the user has update access.
		 * @param visitUnpSites
		 *        The set of String site ids where the user has visit unpublished access.
		 * @param visitSites
		 *        The set of String site ids where the user has visit access.
		 */
		public void setUserSecurity(String userId, Set updateSites, Set visitUnpSites, Set visitSites);

		/**
		 * Write an updated tool configuration to the database.
		 * 
		 * @param tool
		 *        TooConfiguration to commit.
		 */
		public void saveToolConfig(ToolConfiguration tool);

		/**
		 * Access the Site id for the group with this id.
		 * 
		 * @param id
		 *        The id of the group.
		 * @return The Site id for the group with this id, if the group is found, else null.
		 */
		public String findGroupSiteId(String id);

		/**
		 * Read site groups from storage into the site's groups.
		 * 
		 * @param site
		 *        The site for which groups are desired.
		 * @param groups
		 *        The Collection to fill in.
		 */
		public void readSiteGroups(Site site, Collection groups);
		
		/**
		 * Get all sites that have been softly deleted
		 * 
		 * @return List of Sites or empty list if none.
		 */
		public List<Site> getSoftlyDeletedSites();
	}

	/**
	 * Adjust a skin value to be just a (folder) name, with no extension, and if missing, be null.
	 * 
	 * @param skin
	 *        The skin value to adjust.
	 * @return A defaulted and adjusted skin value.
	 */
	protected String adjustSkin(String skin, boolean published)
	{
		// return the skin as just a name, no ".css", and not dependent on the published status, or a null if not defined
		if (StringUtils.isEmpty(skin)) {
			skin = serverConfigurationService.getString("skin.default");
		}

		if (!skin.endsWith(".css")) return skin;

		return skin.substring(0, skin.lastIndexOf(".css"));
	}

	/**
	 * @inheritDoc
	 */
	public String merge(String siteId, Element el, String creatorId)
	{
		StringBuilder msg = new StringBuilder();

		try
		{
			// if the target site already exists, don't change the site attributes
			Site s = getSite(siteId);
		}
		catch (IdUnusedException e)
		{
			try
			{
				// reserve a site with this id from the info store - if it's in use, this will return null
				// check security (throws if not permitted)
				// TODO: why security on add_user_site? -ggolden
				unlock(SECURE_ADD_USER_SITE, siteReference(siteId));

				// reserve a site with this id from the info store - if it's in use, this will return null
				BaseSite site = (BaseSite) m_storage.put(siteId);
				if (site == null)
				{
					msg.append(this + "cannot find site: " + siteId);
				}
				else
				{		
					site.setEvent(SECURE_ADD_SITE);


					if (creatorId != null)
					{
						el.setAttribute("created-id", creatorId);
					}

					// assign source site's attributes to the target site
					site.set(new BaseSite(this, el, timeService), false);

					try
					{
						save(site);
					}
					catch (Exception t)
					{
						log.warn(".merge: " + t);
					}
				}
			}
			catch (PermissionException ignore)
			{
			}
		}

		// Add any pages not already in the site - this is needed
		// when we are importing into an existing site.  When
		// we are creating a new site (above) all the pages and tools
		// are added by the "new BaseSite()" with the el parameter.
		// For sites that were created and then the import happened
		// the code below makes sure the pages exist and do not get
		// added twice.
		try
		{
			Site site = getSite(siteId);
			boolean changed = false;
			List<SitePage> pages = site.getOrderedPages();
			Set<String> pageNames = pages.stream().map(SitePage::getTitle).collect(Collectors.toCollection(LinkedHashSet::new));

			NodeList pageNodes = el.getElementsByTagName("page");
			for (int i = 0; i < pageNodes.getLength(); ++i) {
				Element pageEl = (Element) pageNodes.item(i);
				String pageTitle = pageEl.getAttribute("title");
				if ( pageTitle == null ) continue;
				if ( pageNames.contains(pageTitle) ) continue;

				// addPage
				BaseSitePage page = new BaseSitePage(this, pageEl, site);
				page.regenerateIds();
				site.getPages().add(page);
				changed = true;
			}

			if ( changed ) {
				save(site);
			}
		}
		catch (IdUnusedException e)
		{
			msg.append(this + "cannot find site to add pages: " + siteId);
		}
		catch (PermissionException e)
		{
			msg.append(this + "permission exception while adding pages to: " + siteId);
		}

		return msg.toString();
	}

    @Override
    public Group copyGroup(Group source, Site destination) {
        Group copy = destination.addGroup();
        copy.setTitle(source.getTitle());
        copy.setDescription(source.getDescription());
        copy.getProperties().addAll(source.getProperties());
        copy.getProperties().removeProperty("lessonbuilder_ref");
        copy.getProperties().removeProperty("sections_eid");
        copy.getProperties().removeProperty(Group.GROUP_PROP_FILTERED_BY);
        copy.getProperties().removeProperty("group_prop_role_providerid");
        copy.getProperties().addProperty(Group.GROUP_PROP_WSETUP_CREATED, Boolean.TRUE.toString());
        return copy;
    }

	/**
	 * @inheritDoc
	 */
	public Group findGroup(String refOrId)
	{
		if (refOrId == null)
			return null;
		
		Group rv = null;

		// parse the reference or id
		Reference ref = entityManager.newReference(refOrId);

		// for ref, get the site from the cache, or cache it and get the group from the site
		if (APPLICATION_ID.equals(ref.getType()))
		{
			try
			{
				// here we return the group from the site, so the group's containing site is really the site that contains it.
				Site site = getDefinedSite(ref.getContainer());
				rv = site.getGroup(ref.getId());
			}
			// we can ignore a site not found exception, just returning a null Group
			catch (IdUnusedException e)
			{
			}
		}

		// for id, check the cache or get the site from storage, then get the group from the site
		else
		{
			// check the site cache
			if (m_siteCache != null)
			{
				// this lets us find the group from an alredy cached site directly, by group id
				Group group = m_siteCache.getGroup(refOrId);
				if (group != null)
				{
					// Here we need to make a copy of the site, and pull the group from there,
					// so that the group's containing site really contains the group we return.
					// The group we get from the siteCache is a group from the actual cached site, so it's containing site is the actual cached site.

					// get a copy of the site from the cache
					Site site = new BaseSite(this,group.getContainingSite(), true);

					// get the group from there
					rv = site.getGroup(refOrId);
				}
			}

			// if we don't have it yet, get the group's site, and the group from there
			if (rv == null)
			{
				String siteId = m_storage.findGroupSiteId(refOrId);
				if (siteId != null)
				{
					try
					{
						// read (and cache if enabled) the full site
						Site site = getDefinedSite(siteId);

						// here we return the group from the site, so the group's containing site is really the site that contains it.
						rv = site.getGroup(refOrId);
					}
					// we can ignore a site not found exception, just returning a null Group
					catch (IdUnusedException e)
					{
					}
				}
			}
		}

		return rv;
	}

	/**
	 * Adjust any site groups for this site so that the group membership is a subset of the site's membership.
	 * 
	 * @param siteId
	 *        The site to adjust.
	 */
	protected void enforceGroupSubMembership(String siteId)
	{
		// just being paranoid, but lets make sure we don't get stuck in a loop here -ggolden
		if (threadLocalManager.get("enforceGroupSubMembership") != null)
		{
			log.warn(".enforceGroupSubMembership: recursion avoided!: " + siteId);
			return;
		}
		threadLocalManager.set("enforceGroupSubMembership", siteId);

		try
		{
			Site site = getDefinedSite(siteId);
			for (Iterator i = site.getGroups().iterator(); i.hasNext();)
			{
				Group group = (Group) i.next();
				group.keepIntersection(site);
			}

			try
			{
				// save any changed group azg
				enableAzgSecurityAdvisor();
				saveGroupAzgs(site);
			}
			finally
			{
				disableAzgSecurityAdvisor();
			}
		}
		catch (IdUnusedException e)
		{
			// site not found - will happen with site delete, no problem
		}

		threadLocalManager.set("enforceGroupSubMembership", null);
	}

	
	/**
	 * @inheritDoc
	 */
	public void addSiteAdvisor(SiteAdvisor siteAdvisor)
	{
		siteAdvisors.add(siteAdvisor);
	}

	/**
	 * @inheritDoc
	 */
	public List<SiteAdvisor> getSiteAdvisors()
	{
		return Collections.unmodifiableList(siteAdvisors);
	}

	/**
	 * @inheritDoc
	 */
	public boolean removeSiteAdvisor(SiteAdvisor siteAdvisor)
	{
		return siteAdvisors.remove(siteAdvisor);
	}

	/**
	 * @inheritDoc
	 */
	public void addSiteRemovalAdvisor(SiteRemovalAdvisor siteRemovalAdvisor)
	{
		siteRemovalAdvisors.add(siteRemovalAdvisor);
	}

	/**
	 * @inheritDoc
	 */
	public boolean removeSiteRemovalAdvisor(SiteRemovalAdvisor siteRemovalAdvisor)
	{
		return siteRemovalAdvisors.remove(siteRemovalAdvisor);
	}

	/**
	 * Process site update events (from EventTrackingService)
	 *
	 * The only events processed now are "site.usersite.invalidate" and "site.visit.denied",
	 * which were added to encapsulate the peculiarities of real-world events (users being
	 * added and removed from sites) versus the posted site and authz group events. The
	 * interesting actions where we can expect a user's view of membership to update
	 * immediately (add, join, unjoin) flow through setSiteSecurity with some variety of
	 * other events being posted. The invalidate event gets posted at the conclusion of that
	 * method to be picked up here, across the cluster. The visit denied event gets posted
	 * when a known user visits a known site and is denied. This is considered a signal to
	 * regenerate that user's cache since the assumption is generally that the user would have
	 * clicked a site link presented to them before their access was revoked.
	 *
	 * @param o The Observable, which is effectively nothing with ETS
	 * @param eventObj The event from ETS; will be checked and no-op if null or not an Event
	 */
	public void update(Observable o, Object eventObj) {
		if (eventObj == null || !(eventObj instanceof Event))
		{
			return;
		}

		// TODO: Update this dispatching once ETS can register listeners for specific events
		Event event = (Event) eventObj;

		// When membership updates come in, we purge the user-site cache for all members.
		// This could be optimized by integrating the site and user-site caches more closely, but
		// it is a reasonable cost since the user-site cache will be regenerated for each user on
		// on their first portal hit. Membership updates are much more rare than visits, so this
		// allows the cache to have a reasonably high TTL across the cluster. The site will be
		// cached on every server, so it will not force each user to retrieve it, just recalculate
		// based on the cache and any other uncached sites on the next portal hit.
		//
		// We are catching adds and role updates with the invalidate event. The denied visit event
		// captures the case where someone visits a site from which they were removed. Drops are
		// harder to catch (because EVENT_USER_SITE_MEMBERSHIP_REMOVE is not fired consistently),
		// but this approach is generally acceptable. A user may need to be added to a site and
		// may communicate with someone who can do so and is logged in on a different server. This
		// will invalidate immediately. Drops are not typically communicated. The user will not
		// retain the privilege to view the site and the denied visit will remove the inaccessible
		// site from the user cache, so having his/her cache persist for the TTL is not problematic.

		String eventType = event.getEvent();

        if (eventType != null) {
            switch (eventType) {
                case SiteService.SECURE_UPDATE_SITE_MEMBERSHIP:
                case SiteService.SECURE_UPDATE_GROUP_MEMBERSHIP:
                case SiteService.SECURE_UPDATE_SITE:
                    notifySiteParticipant("/gradebook/" + event.getContext() + "/");
                    break;
                case EVENT_SITE_USER_INVALIDATE:
                    try {
                        Site site = getSite(event.getResource());
                        clearUserCacheForSite(site);
                    } catch (IdUnusedException iue) {
                        log.warn("Site not found when handling event ({})", event);
                    }
                case AuthzGroupService.SECURE_UNJOIN_AUTHZ_GROUP:
                case EVENT_SITE_VISIT_DENIED:
                case PreferencesService.SECURE_EDIT_PREFS:
                    // always clear the cache for the user as the Site below may have been deleted
                    clearUserCacheForUser(event.getUserId());
                    break;
				case UsageSessionService.EVENT_ROLEVIEW_EXIT:
					try {
						usageSessionService.restoreUser();
					} catch (SakaiException e) {
						log.error("Could not restore session while handling event [{}], for user [{}}, {}", event.getEvent(), event.getResource(), e.toString());
					}
				default:
                    // do nothing for all other events
            }
        }
	}

	protected Storage storage() {
		return m_storage;
	}
	
	/**
	 * @inheritDoc
	 */
	@Override
	public List<Site> getSubSites(String siteId) {
				
		if (StringUtils.isBlank(siteId)) {
			return new ArrayList<Site>();
		}
		Map<String, String> propMap = new HashMap<String, String>();
		propMap.put(PROP_PARENT_ID, siteId);
		
		return this.getSites(SelectionType.ACCESS, null, null, propMap, SiteService.SortType.TITLE_ASC, null);
	}
	
	/**
	 * @inheritDoc
	 */
	@Override
	public String getParentSite(String siteId) {
		
		if (StringUtils.isBlank(siteId)) {
			return null;
		}
		
		String parentId = null;
		try {
			Site s = this.getSite(siteId);
			ResourceProperties rp = s.getProperties();
			parentId = rp.getProperty(PROP_PARENT_ID);
		} catch (IdUnusedException e) {
			log.error("getParentSite failed for " + siteId + ": " + e.getClass() + " : " + e.getMessage());
			return null;
		}
		return parentId;
	}

	/**
	 * {@inheritDoc}
	 */
	public String getUserSpecificSiteTitle(Site site, String userID)
	{
		return getUserSpecificSiteTitle(site, userID, null);
	}

	@Override
	public String getUserSpecificSiteTitle(Site site, String userID, List<String> siteProviders) {
		SiteTitleAdvisor siteTitleAdvisor = ComponentManager.get(SiteTitleAdvisor.class);
		if (siteTitleAdvisor != null) {
			return siteTitleAdvisor.getUserSpecificSiteTitle(site, userID, siteProviders);
		} else {
			return site.getTitle();
		}
	}
	
	public void notifySiteParticipant(String filter) {		
		List<Notification> notifications = notificationService.findNotifications(
				"gradebook.updateItemScore", 
				filter);
		
		for (Notification notification : notifications) {
			String eventDataString = notification.getProperties().getProperty("SAKAI:conditionEventState");
			
			Event event = eventTrackingService.newEvent(
					"cond+" + notification.getFunction(), 
					notification.getResourceFilter() + eventDataString, 
					false);
			
			NotificationAction action = notification.getAction();
			action.notify(notification, event);
		}
	}

	/**
	 * {@inheritDoc}
	 */
	public SiteTitleValidationStatus validateSiteTitle(String orig, String stripped) {
		orig = StringUtils.trimToEmpty(orig);
		stripped = StringUtils.trimToEmpty(stripped);

		if (!orig.equals(stripped) && StringUtils.isBlank(stripped)) {
			return SiteTitleValidationStatus.STRIPPED_TO_EMPTY;
		} else if (StringUtils.isBlank(stripped)) {
			return SiteTitleValidationStatus.EMPTY;
		} else if (stripped.length() > SITE_TITLE_MAX_LENGTH) {
			return SiteTitleValidationStatus.TOO_LONG;
		} else {
			return SiteTitleValidationStatus.OK;
		}
	}

	/**
	 * {@inheritDoc}
	 */
	public boolean isStealthedToolPresent(Site site, String toolID) {
		List<SitePage> pages = site.getOrderedPages();
		for (SitePage page : pages) {
			List<ToolConfiguration> toolConfigs = page.getTools();
			for (ToolConfiguration toolConfig : toolConfigs) {
				if (toolConfig.getToolId().equals(toolID)) {
					return true;
				}
			}
		}

		return false;
	}

	public Optional<Locale> getSiteLocale(String siteId) {
		try {
			return getSiteLocale(getSite(siteId));
		} catch (IdUnusedException e) {
			log.error("Could not find site with id [{}], returning empty optional: {}",
					siteId, e.toString());
			return Optional.empty();
		}
	}

	public Optional<Locale> getSiteLocale(Site site) {
		if (site != null) {
			String localeString = site.getProperties().getProperty(Site.PROP_SITE_LOCALE);
			if (localeString != null) {
				Locale locale = serverConfigurationService.getLocaleFromString(localeString);
				return Optional.of(locale);
			}
			// No locale specified in site properties, that's okay
		} else {
			log.error("Site is null, returning empty optional: {}");
		}

		return Optional.empty();
	}
}
