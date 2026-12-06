/**********************************************************************************
 * $URL$
 * $Id$
 ***********************************************************************************
 *
 * Copyright (c) 2003, 2004, 2005, 2006, 2007, 2008 The Sakai Foundation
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

package org.sakaiproject.search.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.PermissionException;
import org.sakaiproject.search.api.SearchService;
import org.sakaiproject.search.tool.api.SearchAdminBean;
import org.sakaiproject.search.tool.model.AdminOption;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.tool.api.ToolManager;

/**
 * @author ieb
 */
public class SearchAdminBeanImpl implements SearchAdminBean
{

	private static final String COMMAND = "command";

	private static final String INDEX_BUILDER_NAME = "indexbuildername";

	private static final String REBUILDSITE = "rebuildsite";

	private static final String COMMAND_REBUILDSITE = "?" + COMMAND + "="
			+ REBUILDSITE;

	private static final String REFRESHSITE = "refreshsite";


	private static final String REBUILDINSTANCE = "rebuildinstance";


	private static final String REFRESHINSTANCE = "refreshinstance";




	private static final String REMOVELOCK = "removelock";


	private static final String RELOADINDEX = "reloadindex";


	private static final String DISABLEDIAGNOSTICS = "disablediag";
	

	private static final String ENABLEDIAGNOSTICS = "enablediag";
	

	
	
	private ServerConfigurationService serverConfigurationService;
	
	private SearchService searchService = null;

	private String internCommand = null;

	private String siteId;

	private boolean superUser = false;
	
	private String userName = null;

	private String siteCheck = null;

	private boolean redirect = false;

	/**
	 * Construct a SearchAdminBean, checking permissions first
	 * 
	 * @param request
	 * @param searchService
	 * @param siteService
	 * @param toolManager
	 * @param sessionManager
	 * @param securityService
	 * @param serverConfigurationService
	 * @throws IdUnusedException
	 * @throws PermissionException
	 */
	public SearchAdminBeanImpl(HttpServletRequest request,
			SearchService searchService, SiteService siteService,
			ToolManager toolManager, SessionManager sessionManager, SecurityService securityService, ServerConfigurationService serverConfigurationService)
			throws IdUnusedException, PermissionException
	{
		this.serverConfigurationService = serverConfigurationService;
		siteId = toolManager.getCurrentPlacement().getContext();
		Site currentSite = siteService.getSite(siteId);
		siteCheck = currentSite.getReference();
		userName = sessionManager.getCurrentSessionUserId();
		superUser = securityService.isSuperUser();
		boolean allow = ( superUser ) || ( "true".equals(serverConfigurationService.getString("search.allow.maintain.admin","false")) &&
						siteService.allowUpdateSite(siteId));
		if ( !allow )
		{
			throw new PermissionException(userName, "site.update", siteCheck);
		}
		this.searchService = searchService;

		// process any commands
		String command = request.getParameter(COMMAND);
		if (command != null)
		{
			internCommand = command.intern();
		}
		String indexBuilderName = request.getParameter(INDEX_BUILDER_NAME);
		doCommand(indexBuilderName);
		internCommand = null;
	}
	
	

	private void doCommand(String indexBuilderName) throws PermissionException
	{
		if (internCommand == null) return;
		if (internCommand == REBUILDSITE)
		{
			doRebuildSite();
			redirect = true;
		}
		else if (internCommand == REFRESHSITE)
		{
			doRefreshSite();
			redirect = true;
		}
		else if (internCommand == REBUILDINSTANCE)
		{
			doRebuildInstance(indexBuilderName);
			redirect = true;
		}
		else if (internCommand == REFRESHINSTANCE)
		{
			doRefreshInstance(indexBuilderName);
			redirect = true;
		}
		else if (internCommand == REMOVELOCK)
		{
			doRemoveLock();
			redirect = true;

		}
		else if ( internCommand == RELOADINDEX ) {
			doReloadIndex();
			redirect = true;
		} else if ( internCommand == DISABLEDIAGNOSTICS ) {
			searchService.disableDiagnostics();
			redirect = true;
		} else if ( internCommand == ENABLEDIAGNOSTICS ) {
			searchService.enableDiagnostics();
			redirect = true;
		}
		
		internCommand = null;

	}

	private void doReloadIndex()
	{
		searchService.forceReload();
		searchService.reload();
	}



	private void doRemoveLock()
	{
		searchService.removeWorkerLock();
	}

	/**
	 * Refresh all the documents in the index
	 * @throws PermissionException 
	 */
	private void doRefreshInstance(String indexBuilderName) throws PermissionException
	{
		if (!superUser)
		{
			throw new PermissionException(userName, "site.update", siteCheck);
		}
		searchService.refreshIndex(indexBuilderName);

	}

	/**
	 * Rebuild the index from scratch, this dumps the existing index and reloads
	 * all entities from the EntityContentProviders
	 * @throws PermissionException 
	 */
	private void doRebuildInstance(String indexBuilderName) throws PermissionException
	{
		if (!superUser)
		{
			throw new PermissionException(userName, "site.update", siteCheck);
		}
		searchService.rebuildIndex(indexBuilderName);

	}

	/**
	 * Refresh just this suite
	 */
	private void doRefreshSite()
	{
		searchService.refreshSite(siteId);

	}

	/**
	 * rebuild just this site
	 */
	private void doRebuildSite()
	{
		searchService.rebuildSite(siteId);

	}

	/**
	 * {@inheritDoc}
	 */
	public String getTitle()
	{
		return Messages.getString("searchadmin_title");
	}

    @Override
    public Set<String> getIndexBuilderNames() {
        return searchService.getIndexBuilderNames();
    }

    @Override
    public List<AdminOption> getDefaultOptions() {
		List<AdminOption> o  = new ArrayList<AdminOption>();
		o.add(new AdminOptionImpl(COMMAND_REBUILDSITE, Messages.getString("searchadmin_cmd_rebuildsiteind"),"" ));
		return o;
	}

    @Override
    public List<AdminOption> getIndexSpecificOptions() {
		List<AdminOption> o  = new ArrayList<AdminOption>();
		if (superUser) {
			o.add(new AdminOptionImpl(REBUILDINSTANCE, Messages.getString("searchadmin_cmd_rebuildind"),"" ));
		}
		return o;
    }


	public class AdminOptionImpl implements AdminOption {

		private String attributes;
		private String name;
		private String url;
		
		public AdminOptionImpl(String uri, String name, String attributes) {
			this.attributes = attributes;
			this.name = name;
			this.url = uri;
			
		}

		/* (non-Javadoc)
		 * @see org.sakaiproject.search.tool.AdminOption#getAttributes()
		 */
		public String getAttributes()
		{
			return attributes;
		}

		/* (non-Javadoc)
		 * @see org.sakaiproject.search.tool.AdminOption#getName()
		 */
		public String getName()
		{
			return name;
		}

		/* (non-Javadoc)
		 * @see org.sakaiproject.search.tool.AdminOption#getUrl()
		 */
		public String getUrl()
		{
			return url;
		}
		
	}




	/**
	 * @return the redirect
	 */
	public boolean isRedirectRequired()
	{
		return redirect;
	}

	public boolean isEnabled()
	{
		return ("true".equals(serverConfigurationService.getString("search.enable",
				"false")));

	}
}
