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
package org.sakaiproject.component.impl;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.*;

import lombok.extern.slf4j.Slf4j;

import org.apache.commons.lang3.StringUtils;

import org.springframework.core.io.Resource;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import org.sakaiproject.util.Xml;

/**
 * This class manages the configuration for the tools.
 */
@Slf4j
public class ToolConfigurationService {
    /**
     * File name within sakai.home for the tool order file.
     */
    private String toolOrderFile = null;
    private Resource defaultToolOrderResource;
    /**
     * loaded tool orders - map keyed by category of List of tool id strings.
     */
    private Map<String, List<String>> m_toolOrders = new HashMap<>();
    /**
     * Required tools - map keyed by category to List of tool id strings.
     */
    private Map<String, List<String>> m_toolsRequired = new HashMap<>();
    /**
     * default tools - map keyed by category to List of tool id strings.
     */
    private Map<String, List<String>> m_defaultTools = new HashMap<>();
    /**
     * default tool categories in order mapped by site type
     */
    private Map<String, List<String>> m_toolCategoriesList = new HashMap<>();
    /**
     * default tool categories to tool id maps mapped by site type
     */
    private Map<String, Map<String, List<String>>> m_toolCategoriesMap = new HashMap<>();
    /**
     * default tool id to tool category maps mapped by site type
     */
    private Map<String, Map<String, String>> m_toolToToolCategoriesMap = new HashMap<>();

    public ToolConfigurationService() {
    }

    void setToolOrderFile(String toolOrderFile) {
        this.toolOrderFile = toolOrderFile;
    }

    void setDefaultToolOrderResource(Resource defaultToolOrderResource) {
        this.defaultToolOrderResource = defaultToolOrderResource;
    }

    public void init() {
        // load in the tool order, if specified, from the sakai home area
        if (toolOrderFile != null) {
            File f = new File(toolOrderFile);
            if (f.exists()) {
                try (InputStream stream = new FileInputStream(f)) {
                    loadToolOrder(stream);
                } catch (Exception e) {
                    log.warn("Trouble loading tool order from {}", toolOrderFile, e);
                }
            } else {
                // Start with the distributed defaults from the classpath.
                try (InputStream stream = defaultToolOrderResource.getInputStream()) {
                    loadToolOrder(stream);
                } catch (Exception e) {
                    log.warn("Trouble loading tool order from default toolOrder.xml", e);
                }
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    public List<String> getToolOrder(String category) {
        if (category != null) {
            List<String> order = m_toolOrders.get(category);
            if (order != null) {
                return order;
            }
        }

        return new Vector<>();
    }

    /**
     * {@inheritDoc}
     */
    public List<String> getToolsRequired(String category) {
        if (category != null) {
            List<String> order = m_toolsRequired.get(category);
            if (order != null) {
                return order;
            }
        }

        return new Vector<>();
    }

    /**
     * {@inheritDoc}
     */
    public List<String> getDefaultTools(String category) {
        if (category != null) {
            List<String> order = m_defaultTools.get(category);
            if (order != null) {
                return order;
            }
        }

        return new Vector<>();
    }

    /**
     * {@inheritDoc}
     */
    public List<String> getToolCategories(String category) {
        if (category != null) {
            List<String> categories = m_toolCategoriesList.get(category);
            if (categories != null) {
                return categories;
            }
        }

        return new Vector<>();
    }

    /**
     * {@inheritDoc}
     */
    public Map<String, List<String>> getToolCategoriesAsMap(String category) {
        if (category != null) {
            Map<String, List<String>> categories = m_toolCategoriesMap.get(category);
            if (categories != null) {
                return categories;
            }
        }

        return new HashMap<>();
    }

    /**
     * {@inheritDoc}
     */
    public Map<String, String> getToolToCategoryMap(String category) {
        if (category != null) {
            Map<String, String> categories = m_toolToToolCategoriesMap.get(category);
            if (categories != null) {
                return categories;
            }
        }

        return new HashMap<>();
    }

    /**
     * Load this single file as a registration file, loading tools and locks.
     *
     * @param in The Stream to load
     */
    void loadToolOrder(InputStream in) {
        Document doc = Xml.readDocumentFromStream(in);
        Element root = doc.getDocumentElement();
        if (!root.getTagName().equals("toolOrder")) {
            log.info("loadToolOrder: invalid root element (expecting \"toolOrder\"): " + root.getTagName());
            return;
        }

        // read the children nodes
        NodeList rootNodes = root.getChildNodes();
        final int rootNodesLength = rootNodes.getLength();
        for (int i = 0; i < rootNodesLength; i++) {
            Node rootNode = rootNodes.item(i);
            if (rootNode.getNodeType() != Node.ELEMENT_NODE) continue;
            Element rootElement = (Element) rootNode;

            // look for "category" elements
            if (rootElement.getTagName().equals("category")) {
                String name = StringUtils.trimToNull(rootElement.getAttribute("name"));
                if (name != null) {
                    // form a list for this category
                    List<String> order = m_toolOrders.get(name);
                    if (order == null) {
                        order = new Vector<>();
                        m_toolOrders.put(name, order);

                        List<String> required = new Vector<>();
                        m_toolsRequired.put(name, required);
                        List<String> defaultTools = new Vector<>();
                        m_defaultTools.put(name, defaultTools);

                        List<String> toolCategories = new Vector<>();
                        m_toolCategoriesList.put(name, toolCategories);

                        Map<String, List<String>> toolCategoryMappings = new HashMap<>();
                        m_toolCategoriesMap.put(name, toolCategoryMappings);

                        Map<String, String> toolToCategoryMap = new HashMap<>();
                        m_toolToToolCategoriesMap.put(name, toolToCategoryMap);

                        // get the kids
                        NodeList nodes = rootElement.getChildNodes();
                        final int nodesLength = nodes.getLength();
                        for (int c = 0; c < nodesLength; c++) {
                            Node node = nodes.item(c);
                            if (node.getNodeType() != Node.ELEMENT_NODE) continue;
                            Element element = (Element) node;

                            if (element.getTagName().equals("tool")) {
                                processTool(element, order, required, defaultTools);
                            } else if (element.getTagName().equals("toolCategory")) {
                                processCategory(element, order, required, defaultTools,
                                        toolCategories, toolCategoryMappings, toolToCategoryMap);
                            }
                        }
                    }
                }
            }
        }
    }

    void processCategory(Element element, List<String> order, List<String> required,
                         List<String> defaultTools, List<String> toolCategories,
                         Map<String, List<String>> toolCategoryMappings,
                         Map<String, String> toolToCategoryMap) {
        String name = element.getAttribute("id");
        NodeList nameList = element.getElementsByTagName("name");

        if (nameList.getLength() > 0) {
            Element nameElement = (Element) nameList.item(0);
            name = nameElement.getTextContent();
        }

        toolCategories.add(name);
        List<String> toolCategoryTools = new Vector<>();
        toolCategoryMappings.put(name, toolCategoryTools);

        NodeList nodes = element.getChildNodes();
        final int nodesLength = nodes.getLength();
        for (int c = 0; c < nodesLength; c++) {
            Node node = nodes.item(c);
            if (node.getNodeType() != Node.ELEMENT_NODE) continue;
            Element toolElement = (Element) node;

            if (toolElement.getTagName().equals("tool")) {
                String id = processTool(toolElement, order, required, defaultTools);
                toolCategoryTools.add(id);
                toolToCategoryMap.put(id, name);
            }
        }
    }

    String processTool(Element element, List<String> order, List<String> required, List<String> defaultTools) {
        String id = StringUtils.trimToNull(element.getAttribute("id"));
        if (id != null) {
            order.add(id);
        }

        String req = StringUtils.trimToNull(element.getAttribute("required"));
        if ((req != null) && (Boolean.TRUE.toString().equalsIgnoreCase(req))) {
            required.add(id);
        }

        String sel = StringUtils.trimToNull(element.getAttribute("selected"));
        if ((sel != null) && (Boolean.TRUE.toString().equalsIgnoreCase(sel))) {
            defaultTools.add(id);
        }
        return id;
    }
}
