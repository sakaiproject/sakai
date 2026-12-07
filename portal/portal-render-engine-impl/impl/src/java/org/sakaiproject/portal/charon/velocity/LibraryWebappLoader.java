/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package org.sakaiproject.portal.charon.velocity;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;

import jakarta.servlet.ServletContext;

import org.apache.velocity.exception.ResourceNotFoundException;
import org.apache.velocity.runtime.resource.Resource;
import org.apache.velocity.runtime.resource.loader.ResourceLoader;
import org.apache.velocity.util.ExtProperties;

/** Looks for portal template overrides in the library webapp's default skin directory. */
public class LibraryWebappLoader extends ResourceLoader {

    static final String SKIN_ATTRIBUTE = LibraryWebappLoader.class.getName() + ".skin";

    private ServletContext portalContext;
    private String skin;

    @Override
    public void init(ExtProperties configuration) {
        portalContext = (ServletContext) rsvc.getApplicationAttribute(ServletContext.class.getName());
        skin = (String) rsvc.getApplicationAttribute(SKIN_ATTRIBUTE);
    }

    @Override
    public Reader getResourceReader(String name, String encoding) {
        String filename = name.substring(name.lastIndexOf('/') + 1);
        ServletContext library = portalContext.getContext("/library");
        if (library == null || !filename.endsWith(".vm")) {
            throw new ResourceNotFoundException("Library template not found: " + name);
        }

        InputStream stream = library.getResourceAsStream("/skin/" + skin + "/" + filename);
        if (stream == null) {
            throw new ResourceNotFoundException("Library template not found: " + name);
        }
        try {
            return buildReader(stream, encoding);
        } catch (IOException e) {
            throw new ResourceNotFoundException("Unable to read library template: " + name, e);
        }
    }

    @Override
    public boolean isSourceModified(Resource resource) {
        return true;
    }

    @Override
    public long getLastModified(Resource resource) {
        return 0;
    }
}
