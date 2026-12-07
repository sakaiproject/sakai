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

package org.sakaiproject.search.tool.api;

import java.util.List;
import java.util.Set;

import org.sakaiproject.search.tool.model.AdminOption;

/**
 * A backing bean for the search admin page. The implementation of this bean
 * should enfoce any authz that is required.
 * 
 * @author ieb
 */
public interface SearchAdminBean
{

	/**
	 * Get the Title of the index
	 * 
	 * @return
	 */
	String getTitle();

    /**
     * @return all of the names of the different index builders
     */
    Set<String> getIndexBuilderNames();

	/**
	 * @return get a list of options for the admin user that only apply
     * to the default index or to all index builders
	 */
	List<AdminOption> getDefaultOptions();

	/**
	 * @return get a list of options for the admin user that only apply
     * to the one index builder at a time (requires selecting which
     * index builder to use)
	 */
	List<AdminOption> getIndexSpecificOptions();

	/**
	 * @return
	 */
	boolean isRedirectRequired();

	/**
	 * returns true if search isEnabled
	 * @return
	 */
	boolean isEnabled();
}
