/**
 * Copyright (c) 2005-2016 The Apereo Foundation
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
package org.sakaiproject.tool.assessment.services.assessment;

import org.sakaiproject.util.Xml;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.Set;
import java.util.Stack;
import java.util.TreeSet;
import java.util.stream.Collectors;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.Jsoup;
import org.jsoup.select.Elements;

import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.component.cover.ComponentManager;
import org.sakaiproject.grading.api.GradingService;
import org.sakaiproject.content.api.ContentHostingService;
import org.sakaiproject.content.api.ContentResource;
import org.sakaiproject.entity.api.Entity;
import org.sakaiproject.entity.api.EntityProducer;
import org.sakaiproject.entity.api.EntityTransferrer;
import org.sakaiproject.entity.api.Reference;
import org.sakaiproject.entity.api.EntityManager;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.PermissionException;
import org.sakaiproject.exception.TypeException;
import org.sakaiproject.samigo.api.SamigoReferenceReckoner;
import org.sakaiproject.samigo.util.SamigoConstants;
import org.sakaiproject.lti.api.LTIService;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AnswerIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentMetaDataIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.EvaluationModelIfc;
import org.sakaiproject.tool.assessment.util.GradebookAssociationHelper;
import org.sakaiproject.tool.assessment.data.ifc.assessment.ItemFeedbackIfc;
import org.sakaiproject.tool.assessment.data.ifc.questionpool.QuestionPoolDataIfc;
import org.sakaiproject.tool.assessment.data.dao.assessment.*;
import org.sakaiproject.tool.assessment.data.dao.questionpool.QuestionPoolItemData;
import org.sakaiproject.tool.assessment.data.ifc.assessment.ItemTextIfc;
import org.sakaiproject.tool.assessment.facade.AssessmentFacade;
import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacade;
import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacadeQueriesAPI;
import org.sakaiproject.tool.assessment.facade.SectionFacade;
import org.sakaiproject.tool.assessment.shared.api.questionpool.QuestionPoolServiceAPI;
import org.sakaiproject.util.api.LinkMigrationHelper;
import org.sakaiproject.util.MergeConfig;
import org.sakaiproject.util.Zip;
import org.sakaiproject.tool.assessment.shared.api.qti.QTIServiceAPI;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class AssessmentEntityProducer implements EntityTransferrer, EntityProducer {

    private static final int QTI_VERSION = 1;
    private static final String ARCHIVED_ELEMENT = "assessment";
    public static final String REFERENCE_ROOT = Entity.SEPARATOR + "samigo";
    private QTIServiceAPI qtiService;
    
    @Getter @Setter protected EntityManager entityManager;
    @Getter @Setter protected ServerConfigurationService serverConfigService;
    @Getter @Setter protected ContentHostingService contentHostingService;
    @Getter @Setter protected QuestionPoolServiceAPI questionPoolService;
    @Setter protected SecurityService securityService;
    @Getter @Setter protected SiteService siteService;
    @Getter @Setter protected UserDirectoryService userDirectoryService;
    @Getter @Setter protected PublishedAssessmentFacadeQueriesAPI publishedAssessmentFacadeQueries;
    @Setter protected LinkMigrationHelper linkMigrationHelper;
    @Setter protected LTIService ltiService;

	public void init() {
		log.info("init()");
		try {
			entityManager.registerEntityProducer(this, REFERENCE_ROOT);
		} catch (Exception e) {
			log.warn("Error registering Samigo Entity Producer", e.toString());
		}
	}

    public void setQtiService(QTIServiceAPI qtiService)  {
        this.qtiService = qtiService;
    }

    @Override
    public String[] myToolIds() {
        return new String[]{ "sakai.samigo" };
	}

    @Override
    public Entity getEntity(Reference reference) {

        String ref = reference.getReference();

        if (!ref.startsWith(SamigoConstants.REFERENCE_ROOT)) Optional.empty();

        SamigoReferenceReckoner.SamigoReference samigoReference
            = SamigoReferenceReckoner.reckoner().reference(ref).reckon();

        switch (samigoReference.getSubtype()) {
            case "p":
	            PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
                return publishedAssessmentService.getPublishedAssessment(samigoReference.getId());
            default:
                log.warn("Unknown subtype {}", samigoReference.getSubtype());
                return null;
        }
    }

	@Override
	public List<Map<String, String>> getEntityMap(String fromContext) {

        AssessmentService assessmentService = new AssessmentService();
        return assessmentService.getAllActiveAssessmentsbyAgent(fromContext).stream()
			.map(ass -> Map.of("id", ass.getAssessmentId().toString(), "title", ass.getTitle())).collect(Collectors.toList());
	}

    @Override
    public String getToolPermissionsPrefix() {
        return SamigoConstants.AUTHZ_PERMISSION_PREFIX;
    }

	@Override
    public Map<String, String> transferCopyEntities(String fromContext, String toContext, List<String> ids, List<String> transferOptions) {
		AssessmentService service = new AssessmentService();
		Map<String, String> transversalMap = new HashMap<>();
		service.copyAllAssessments(fromContext, toContext, ids, transversalMap);
		
		// At a minimum, we need to remap all the attachment URLs to point to the new site
		transversalMap.put("/content/attachment/" + fromContext + "/", "/content/attachment/" + toContext + "/");
		return transversalMap;
	}

    /*
     * Archive draft and published assessments and question pools referenced by assessments
     * @return Details of what was archived
     */
    @Override
    public String archive(String siteId, Document doc, Stack<Element> stack, String archivePath, List<Reference> attachments) {

        StringBuilder results = new StringBuilder();
        results.append("archiving ").append(getLabel()).append("\n");

        String qtiPath = archivePath + File.separator + "qti";
        File qtiDir = new File(qtiPath);
        if (!qtiDir.isDirectory() && !qtiDir.mkdir()) {
            log.error("Could not create directory " + qtiPath);
            results.append("Could not create " + qtiPath + "\n");
            return  results.toString();
        }

        Element element = doc.createElement(this.getClass().getName());
        ((Element) stack.peek()).appendChild(element);
        stack.push(element);
        AssessmentService assessmentService = new AssessmentService();

        // Question pools referenced in draft and published assessments
        Set<String> poolIds = new TreeSet<String>();

        // Attachments and inline resources referenced in draft and published assssments
        Set<String> resourceIds = new TreeSet<String>();

        Set<String> assessmentTitles = new TreeSet<String>();

        // Draft assessments
        List<AssessmentData> assessmentList 
                = (List<AssessmentData>) assessmentService.getAllActiveAssessmentsbyAgent(siteId);
        for (AssessmentData data : assessmentList) {

            Element assessmentXml = doc.createElement(ARCHIVED_ELEMENT);
            String id = data.getAssessmentId().toString();
            assessmentXml.setAttribute("id", id);
            assessmentTitles.add(data.getTitle());

	    // QTI representation
	    String assessmentQti = qtiService.getExportedAssessmentAsString(id, QTI_VERSION);
	    Document assessment = qtiService.getExportedAssessment(id, QTI_VERSION);

	    // Write it out
            FileWriter writer = null;
            try {
                File assessmentFile = new File(qtiPath + File.separator + ARCHIVED_ELEMENT + id + ".xml");
                writer = new FileWriter(assessmentFile);
                writer.write(assessmentQti);
            } catch (IOException e) {
                results.append(e.getMessage() + "\n");
                log.error(e.getMessage(), e);
            } finally {
                if (writer != null) {
                    try {
                        writer.close();
                    } catch (Throwable t) {
                        log.error(t.getMessage(), t);
                    }
                } 
            }
            element.appendChild(assessmentXml);

	    // Question pool IDs for random draw (if used)
	    poolIds.addAll(assessmentService.getQuestionPoolIdsForAssessment(data.getAssessmentId(), false));

	    // Attachments and inline references
	    resourceIds.addAll(getAttachmentResourceIds(assessment.getElementsByTagName("qtimetadatafield")));
	    resourceIds.addAll(getInlineResourceIds(siteId, assessment.getElementsByTagName("mattext")));

		log.debug("siteId: {}", siteId);
		log.debug("resourceIds: {}", resourceIds);
		for (String resourceId : resourceIds) {
			// In Sakai Content:   /attachment/1ee5eb6d-b14e-417a-9958-ba43b99f75de/Tests & Quizzes/b9ed28c8-cf15-4c8e-ac58-ea08e53729dc/ietf-jon-postel-10.png
			// In the QTI Export:  /attachment/1ee5eb6d-b14e-417a-9958-ba43b99f75de/Tests _ Quizzes/b9ed28c8-cf15-4c8e-ac58-ea08e53729dc/ietf-jon-postel-10.png
			// In content.xml and attachment.xml /attachment/1ee5eb6d-b14e-417a-9958-ba43b99f75de/Tests & Quizzes/b9ed28c8-cf15-4c8e-ac58-ea08e53729dc/ietf-jon-postel-10.png
			resourceId = resourceId.replace("_", "&");
			attachments.add(entityManager.newReference(resourceId));
		}
		log.debug("attachments: {}", attachments);

        } // draft

	// Published assessments - only include a draft in the archive if a corresponding draft was not included
	// as assessments are always imported as draft. We only add a published assessment if a teacher has deleted
	// the draft for the published assessment
	PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
	List<PublishedAssessmentData> publishedAssessmentList = publishedAssessmentService.getAllPublishedAssessmentsForSite(siteId);
	for (PublishedAssessmentData data : publishedAssessmentList) {

		Element assessmentXml = doc.createElement(ARCHIVED_ELEMENT);
		String publishedAssessmentId = data.getPublishedAssessmentId().toString();
		String title = data.getTitle();
		if ( assessmentTitles.contains(title)) {
			log.debug("Not including published assessment because draft is already included {}", title);
			continue;
		}

		String assessmentQti = qtiService.getExportedPublishedAssessmentAsString(publishedAssessmentId, QTI_VERSION);
		Document assessment = qtiService.getExportedPublishedAssessment(publishedAssessmentId, QTI_VERSION);

		assessmentXml.setAttribute("id", String.format("pub%s", publishedAssessmentId));
		assessmentXml.setAttribute("published", "true");
		assessmentXml.setAttribute("baseId", data.getAssessmentBaseId().toString());

		FileWriter writer = null;
		try {
			File assessmentFile = new File(qtiPath + File.separator + ARCHIVED_ELEMENT + String.format("pub%s", publishedAssessmentId) + ".xml");
			writer = new FileWriter(assessmentFile);
			writer.write(assessmentQti);
		} catch (IOException e) {
			results.append(e.getMessage() + "\n");
			log.error(e.getMessage(), e);
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (Throwable t) {
					log.error(t.getMessage(), t);
				}
			}
		}
		element.appendChild(assessmentXml);

		// Question pool IDs for random draw (if used)
		poolIds.addAll(assessmentService.getQuestionPoolIdsForAssessment(data.getPublishedAssessmentId(), true));

		// Attachments and inline references
		resourceIds.addAll(getAttachmentResourceIds(assessment.getElementsByTagName("qtimetadatafield")));
		resourceIds.addAll(getInlineResourceIds(siteId, assessment.getElementsByTagName("mattext")));

	} // published

	// Question Pools
        results.append(exportQuestionPools(siteId, archivePath, poolIds, resourceIds));

	// Add the attachment references
	for (String resourceId : resourceIds) {
		ContentResource resource = null;
		try {
			resource = contentHostingService.getResource(resourceId);
		} catch (PermissionException e) {
			log.warn("Permission error fetching attachment: {}", resourceId);
			continue;
		} catch (TypeException e) {
			log.warn("TypeException error fetching attachment: {}", resourceId);
			continue;
		} catch (IdUnusedException e) {
			log.warn("IdUnusedException error fetching attachment: {}", resourceId);
			continue;
		}
		attachments.add(entityManager.newReference(resource.getReference()));
	}

	// Done
        stack.pop();

	return results.toString();
	}

	public String getEntityUrl(Reference ref) {
		if (StringUtils.isNotBlank(ref.getId())) {
			Long id = Long.parseLong(ref.getId());
			PublishedAssessmentFacade paf = publishedAssessmentFacadeQueries.getPublishedAssessment(id);
			if (paf != null) {
				String alias = paf.getAssessmentMetaDataByLabel(AssessmentMetaDataIfc.ALIAS);
				return serverConfigService.getServerUrl() + "/samigo-app/servlet/Login?id=" + alias;
			}
		} 
		return null;
	}

	public Optional<String> getEntityUrl(Reference ref, Entity.UrlType urlType) {

        SamigoReferenceReckoner.SamigoReference samigoRef
            = SamigoReferenceReckoner.reckoner().reference(ref.getReference()).reckon();
        try {
            Long id = Long.parseLong(samigoRef.getId());
            Site site = siteService.getSite(samigoRef.getSite());
            ToolConfiguration tc = site.getToolForCommonId(SamigoConstants.TOOL_ID);
            if (tc != null) {
                String toolUrl = "/portal/site/" + samigoRef.getSite() + "/tool/" + tc.getId();
                if (securityService.unlock(SamigoConstants.AUTHZ_GRADE_ASSESSMENT_ANY, site.getReference())
                        || securityService.unlock(SamigoConstants.AUTHZ_GRADE_ASSESSMENT_OWN, site.getReference())) {
                    return Optional.of(toolUrl + "/jsf/evaluation/totalScores?publishedId=" + id);
                }
                return Optional.of(toolUrl);
            }
        } catch (NumberFormatException nfe) {
            log.error("{} is not a valid Samigo id", samigoRef.getId());
        } catch (IdUnusedException idue) {
            log.error("No site for id {}", samigoRef.getSite());
        }
		return Optional.empty();
	}

	public String getLabel() {
		return "samigo";
	}

	@Override
	public String merge(String siteId, Element root, String archivePath, String fromSiteId, MergeConfig mcx) {

	if (log.isDebugEnabled()) log.debug("merging " + getLabel());
        StringBuilder results = new StringBuilder();
        String qtiPath = (new File(archivePath)).getParent() 
                         + File.separator + "qti" + File.separator;
        //TODO: replaced by getChildren when we make sure we have the
        NodeList assessments = root.getElementsByTagName(ARCHIVED_ELEMENT);

        DocumentBuilder dbuilder = null;
        try {
            dbuilder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        } catch (Throwable t) {
            log.error(t.getMessage(), t);
            return getLabel() + " Error: " + t.getMessage();
        }

        for (int i=0; i<assessments.getLength(); ++i) {
            Element element = (Element) assessments.item(i);
            String id = element.getAttribute("id");
            try {
                String path = Zip.resolveContainedPath(Path.of(qtiPath).getParent(), Path.of(qtiPath), ARCHIVED_ELEMENT + id + ".xml").toString();
                AssessmentIfc assessment = qtiService.createImportedAssessment(path, QTI_VERSION,  siteId, mcx);
                results.append(getLabel() + " imported assessment '" + assessment.getTitle() + "'\n");            
            } catch (Throwable t) {
                log.error(t.getMessage(), t);
                results.append(getLabel() + " error with assessment "  
                               + id + ": " + t.getMessage() + "\n");
            }
        }

        // Update the RTE text areas
        Map<String, String> transversalMap = new HashMap<> ();
        updateEntityReferencesInternal(siteId, transversalMap, mcx);
        return results.toString();
    }

	public boolean parseEntityReference(String reference, Reference ref) {
		if (StringUtils.startsWith(reference, REFERENCE_ROOT)) {
			String[] parts = StringUtils.splitPreserveAllTokens(reference, Entity.SEPARATOR);
			if (parts.length >= 3) {
				ref.set("sakai:samigo", ARCHIVED_ELEMENT, parts[3], parts[2], parts[2]);	
			}
			return true;
		}
		return false;
	}

	public boolean willArchiveMerge() {
		return true;
	}

    @Override
    public Map<String, String> transferCopyEntities(String fromContext, String toContext, List<String> ids, List<String> options, boolean cleanup) {

		try {
			if (cleanup) {
				log.debug("deleting assessments from {}", toContext);
				// Delete all draft assessments
				AssessmentService service = new AssessmentService();
				List<AssessmentData> assessmentList = service.getAllActiveAssessmentsbyAgent(toContext);
                log.debug("found {} draft assessments in site: {}", assessmentList.size(), toContext);
                for (AssessmentData oneassessment : assessmentList) {
                    log.debug("removing draft assessment id = {}", oneassessment.getAssessmentId());
                    service.removeAssessment(oneassessment.getAssessmentId().toString());
                }
                
                // Delete all published assessments
                PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
                List<PublishedAssessmentData> publishedAssessmentList = publishedAssessmentService.getAllPublishedAssessmentsForSite(toContext);
                log.debug("found {} published assessments in site: {}", publishedAssessmentList.size(), toContext);
                for (PublishedAssessmentData publishedAssessment : publishedAssessmentList) {
                    log.debug("removing published assessment id = {}", publishedAssessment.getPublishedAssessmentId());
                    publishedAssessmentService.removeAssessmentAndExternalGradebookItem(
                            publishedAssessment.getPublishedAssessmentId().toString(), toContext);
                }
			}
		} catch (Exception e) {
			log.error("attempting to remove assessment data", e);
		}
		
		return transferCopyEntities(fromContext, toContext, ids, null);
	}

	@Override
	public void updateEntityReferences(String toContext, Map<String, String> transversalMap){
		MergeConfig mcx = null;
		updateEntityReferencesInternal(toContext, transversalMap, mcx);
	}

	/**
	 * Remap TO_SELECTED_GRADEBOOK item ids using {@code gb/oldId → gb/newId} from the shared transversal map.
	 * Existing target-site ids are preserved, including assessments outside this transfer. Any id
	 * confirmed absent in the target site is dropped; if none remain, reset to
	 * NOT_TO_GRADEBOOK.
	 */
	void remapGradebookAssociations(String toContext, Map<String, String> transversalMap) {
		AssessmentService service = new AssessmentService();
		List<AssessmentData> assessmentList = service.getAllActiveAssessmentsbyAgent(toContext);
		GradingService gradingService = ComponentManager.get(GradingService.class);

		for (AssessmentData assessment : assessmentList) {
			AssessmentFacade assessmentFacade = service.getAssessment(assessment.getAssessmentId().toString());
			if (assessmentFacade == null || assessmentFacade.getEvaluationModel() == null) {
				continue;
			}
			EvaluationModelIfc evaluation = assessmentFacade.getEvaluationModel();
			if (!EvaluationModelIfc.TO_SELECTED_GRADEBOOK.toString().equals(evaluation.getToGradeBook())) {
				continue;
			}

			String originalIds = assessmentFacade.getAssessmentToGradebookNameMetaData();
			String remappedIds = GradebookAssociationHelper.remapItemIds(originalIds, transversalMap, toContext, gradingService);
			if (remappedIds.equals(StringUtils.defaultString(originalIds))) {
				continue;
			}
			if (StringUtils.isBlank(remappedIds) && StringUtils.isNotBlank(originalIds)) {
				evaluation.setToGradeBook(EvaluationModelIfc.NOT_TO_GRADEBOOK.toString());
			}
			assessmentFacade.updateAssessmentToGradebookNameMetaData(remappedIds);
			service.saveAssessment(assessmentFacade);
			log.debug("Updated TO_SELECTED gradebook ids for assessment {} in site {} from [{}] to [{}]",
					assessmentFacade.getAssessmentId(), toContext, originalIds, remappedIds);
		}
	}

	// Internal, usable in either transferCopyEntities or merge()
	public void updateEntityReferencesInternal(String toContext, Map<String, String> transversalMap, MergeConfig mcx){
		remapGradebookAssociations(toContext, transversalMap);

		if (mcx != null || (transversalMap != null && !transversalMap.isEmpty()) ) {
			Set<Entry<String, String>> entrySet = transversalMap.entrySet();
			// Description attachments are rewritten by the copy operation after a successful copy.
			Set<Entry<String, String>> descriptionLinks = entrySet.stream()
					.filter(entry -> !entry.getKey().matches("/content/attachment/[^/]+/"))
					.collect(Collectors.toCollection(LinkedHashSet::new));

			AssessmentService service = new AssessmentService();
		
			List<AssessmentData> assessmentList = service.getAllActiveAssessmentsbyAgent(toContext);			

			Set<Long> assessmentIds = assessmentList.stream()
					.map(AssessmentData::getAssessmentBaseId)
					.filter(Objects::nonNull)
					.collect(Collectors.toSet());

			Set<String> duplicateHashes = service.getDuplicateItemHashesForAssessmentIds(assessmentIds);

			Map<String, Boolean> needToUpdateCache = new HashMap<>();
			Map<String, String> itemContentCache = new HashMap<>();

			for (AssessmentData assessment : assessmentList) {
				//get initialized assessment
				AssessmentFacade assessmentFacade = (AssessmentFacade) service.getAssessment(assessment.getAssessmentId());
				if (assessmentFacade == null) {
					continue;
				}
				boolean needToUpdate = false;

				String assessmentDesc = assessment.getDescription();
				if(StringUtils.isNotBlank(assessmentDesc)){
					log.debug("before migrate assessmentDesc: {}", assessmentDesc);
					String migratedText = service.copyDescriptionAttachments(assessmentDesc, toContext);
					assessmentDesc = linkMigrationHelper.migrateAllLinks(descriptionLinks, migratedText);
					log.debug("after migrate assessmentDesc: {}", assessmentDesc);
					if(!assessmentDesc.equals(assessment.getDescription())){
						//need to save since a ref has been updated:
						needToUpdate = true;
						assessmentFacade.setDescription(assessmentDesc);
					}
				}

				for (Object sectionEntry : assessmentFacade.getSectionArray()) {
					SectionFacade section = (SectionFacade) sectionEntry;
					String sectionDesc = section.getDescription();
					if (StringUtils.isNotBlank(sectionDesc)) {
						log.debug("before migrate sectionDesc: {}", sectionDesc);
						String copiedText = service.copyDescriptionAttachments(sectionDesc, toContext);
						String migratedText = linkMigrationHelper.migrateAllLinks(descriptionLinks, copiedText);
						log.debug("after migrate sectionDesc: {}", migratedText);
						if (!migratedText.equals(sectionDesc)) {
							section.setDescription(migratedText);
							needToUpdate = true;
						}
					}

					List<ItemData> itemList = section.getItemArray();
					for (ItemData item : itemList) {
						String itemHash = item.getHash();
						boolean hasDuplicates = StringUtils.isNotEmpty(itemHash) && duplicateHashes.contains(itemHash);
						boolean hasCaches = hasDuplicates && needToUpdateCache.containsKey(itemHash);

						// If no update is required so far and we cached that an item does not need an update, we can skip the item
						if (hasCaches && !needToUpdateCache.get(itemHash)) {
							continue;
						}

						boolean instructionChanged = migrateText(service, toContext, item, itemHash, hasCaches, hasDuplicates,
								"inst", itemContentCache, entrySet, transversalMap, mcx, ItemData::getInstruction, ItemData::setInstruction);

						boolean descriptionChanged = migrateText(service, toContext, item, itemHash, hasCaches, hasDuplicates,
								"desc", itemContentCache, entrySet, transversalMap, mcx, ItemData::getDescription, ItemData::setDescription);

						boolean itemTextsChanged = false;
						List<ItemTextIfc> itemTexts = item.getItemTextArray();
						if (itemTexts != null) {
							for (ItemTextIfc itemText : itemTexts) {
								boolean itemTextChanged = migrateText(service, toContext, itemText, itemHash, hasCaches, hasDuplicates,
										"it-" + itemText.getSequence(), itemContentCache, entrySet, transversalMap,
										mcx, ItemTextIfc::getText, ItemTextIfc::setText);

								boolean answersChanged = false;
								List<AnswerIfc> answers =  itemText.getAnswerArray();
								if (answers != null) {
									for (AnswerIfc answer : answers) {
										boolean answerChanged = migrateText(service, toContext, answer, itemHash, hasCaches, hasDuplicates,
												"at-" + itemText.getSequence() + "-"+ answer.getSequence() , itemContentCache, entrySet, transversalMap,
												mcx, AnswerIfc::getText, AnswerIfc::setText);

										answersChanged = answersChanged || answerChanged;
									}
								}

								itemTextsChanged = itemTextsChanged || itemTextChanged || answersChanged;
							}
						}

						boolean itemFeedbacksChanged = false;
						if ( item.getItemFeedbackSet() != null && !item.getItemFeedbackSet().isEmpty() ) {
							for (ItemFeedbackIfc itemFeedback : item.getItemFeedbackSet()) {
								boolean itemFeedbackCHanged = migrateText(service, toContext, itemFeedback, itemHash, hasCaches, hasDuplicates,
										"feedback" + itemFeedback.getTypeId(), itemContentCache, entrySet, transversalMap,
										mcx, ItemFeedbackIfc::getText, ItemFeedbackIfc::setText);

								itemFeedbacksChanged = itemFeedbacksChanged || itemFeedbackCHanged;
							}
						}

						boolean needToUpdateItem = instructionChanged
								|| descriptionChanged
								|| itemTextsChanged
								|| itemFeedbacksChanged;
						needToUpdateCache.put(itemHash, needToUpdateItem);

						needToUpdate = needToUpdate || needToUpdateItem;
					}
				}

				if(needToUpdate){
					//since the text changes were direct manipulations (no iterators),
					//hibernate will take care of saving everything that changed:
					service.saveAssessment(assessmentFacade);
				}
			}
		}
	}

	private String exportQuestionPools(String siteId, String archivePath, Set<String> questionPoolIds, Set<String> resourceIds) {

		String xmlPath = archivePath + File.separator + "samigo_question_pools.xml";

		int pools_exported = 0;
		int archive_warnings = 0;

		StringBuilder warnings = new StringBuilder();

		try {
			Site site = siteService.getSite(siteId);

			if (site.getToolForCommonId("sakai.samigo") == null) {
				return "T&Q not used in this site: skipping Question Pool archive\n";
			}

			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			DocumentBuilder builder = factory.newDocumentBuilder();
			Document doc = builder.newDocument();
			Element questionPools = doc.createElement("QuestionPools");

			List targetPools = new ArrayList<>();

			// Pools used in assessments in the site
			log.info("Exporting question pools used in site {}", siteId);
			for (String poolId : questionPoolIds) {
				targetPools.add(questionPoolService.getPool(Long.valueOf(poolId), null));
			}

			// Export each pool
			for (Object poolObj : targetPools) {

				// Attachments and inline references
				Set<String> poolResourceIds = new TreeSet<String>();

				Element questionPool = doc.createElement("QuestionPool");
				QuestionPoolDataIfc pool = (QuestionPoolDataIfc)poolObj;

				if (pool == null) {
					log.warn("Question pool not found");
					continue;
				}

				questionPool.setAttribute("id", String.valueOf(pool.getQuestionPoolId()));
				questionPool.setAttribute("title", pool.getTitle());
				questionPool.setAttribute("ownerId", pool.getOwnerId());

				log.info("Exporting question pool id {} title '{}' owner {}",
					pool.getQuestionPoolId(), pool.getTitle(), pool.getOwnerId());

				if (pool.getParentPoolId() != null && pool.getParentPoolId() != 0L) {
					questionPool.setAttribute("parentId", String.valueOf(pool.getParentPoolId()));
				}

				questionPool.setAttribute("sourcebank_ref", String.format("%d::%s", pool.getQuestionPoolId(), pool.getTitle()));

				for (Object itemObj : pool.getQuestionPoolItems()) {
				    try {
					QuestionPoolItemData item = (QuestionPoolItemData)itemObj;
					Document qpItem = qtiService.getExportedItem(String.valueOf(item.getItemId()), QTI_VERSION);
					NodeList nodes = qpItem.getChildNodes();

					for (int i=0; i<nodes.getLength(); ++i) {
						Element node = (Element) nodes.item(i);
						questionPool.appendChild(doc.adoptNode(node));
					}

				    } catch (Exception e) {
					String poolError = String.format("Caught an exception while exporting question pool (id=%s; title=%s) for owner %s: %s",
						pool.getQuestionPoolId(), pool.getTitle(), pool.getOwnerId(), e.getMessage());
					log.error(poolError, e);
					throw new RuntimeException(poolError);
				    }
				}

				// Attachments and inline references
				poolResourceIds.addAll(getInlineResourceIds(siteId, questionPool.getElementsByTagName("mattext")));
				poolResourceIds.addAll(getAttachmentResourceIds(questionPool.getElementsByTagName("qtimetadatafield")));

				for (String resourceId : poolResourceIds) {
					ContentResource resource = null;
					try {
						resource = contentHostingService.getResource(resourceId);
					} catch (PermissionException e) {
						log.warn("Permission error fetching attachment: {}", resourceId);
					} catch (TypeException e) {
						log.warn("TypeException error fetching attachment: {}", resourceId);
					} catch (IdUnusedException e) {
						log.warn("IdUnusedException error fetching attachment: {}", resourceId);
					}
					if (resource != null) {
						resourceIds.add(resourceId);
					} else {
						log.warn("Unable to archive attachment for resource {} in question pool (id={}; title={}) for owner {}",
							resourceId, pool.getQuestionPoolId(), pool.getTitle(), pool.getOwnerId());
					}
				}

				questionPools.appendChild(questionPool);
				pools_exported++;

			} // for

			doc.appendChild(questionPools);

			FileWriter writer = null;
			try {
				File file = new File(xmlPath);
				writer = new FileWriter(file);

				TransformerFactory tFactory = Xml.createSecureTransformerFactory();
				Transformer transformer = tFactory.newTransformer();

				DOMSource source = new DOMSource(doc);
				StreamResult result = new StreamResult(writer);
				transformer.transform(source, result);
			} catch (IOException | TransformerException e) {
				log.error("Unable to write XML to {}: {}", xmlPath, e.getMessage());
			} finally {
				if (writer != null) {
					try {
						writer.close();
					} catch (Throwable t) {
					}
				}
			}
		} catch (ParserConfigurationException | IdUnusedException e) {
			log.error("Unable to export question pools for site {}: {}", siteId, e.getMessage());
		}

		return String.format("archived %d question pool(s) with %d warning(s)\n%s", pools_exported, archive_warnings, warnings.toString());
	}

    /*
     * Parse a qtimetadatafield/fieldentry plain text list of attachment references, formatted like:
     *   /attachment/SITEID/Tests_Quizzes/UID/filenamewithoutspaces.ext|filename with spaces.ext|content/type
     */
    private List<String> parseAttachmentResourceIds(Element e) {

	if (!"ATTACHMENT".equals(getChildElementValue(e, "fieldlabel"))) {
		return Collections.emptyList();
	}

	String qText = getChildElementValue(e, "fieldentry");

	if (StringUtils.isEmpty(qText) || !qText.contains("/attachment")) {
		return Collections.emptyList();
	}

        List<String> result = new ArrayList<>();

	String[] attachmentRefs = qText.split("\n");
	for (String attachmentRef : attachmentRefs) {

		// Restore the spaces in the attachment path that the QTI code removes
		String[] attachmentParts = attachmentRef.split("\\|");
		String realName = attachmentParts[1];
		String attachmentId = attachmentParts[0].replace("/Tests_Quizzes/","/Tests _ Quizzes/").replace(realName.replace(" ",""), realName);

		result.add(attachmentId);
		log.info("Found attachment: {}", attachmentId);
	}

	return result;
    }

	private List<String[]> parseImportAttachmentResourceIds(String qText) {

		List<String[]> result = new ArrayList<>();

		String[] attachmentRefs = qText.split("\n");
		for (String attachmentRef : attachmentRefs) {
			String[] attachmentParts = attachmentRef.split("\\|");
			if ( attachmentParts.length != 3 ) {
				log.debug("Invalid attachment reference: {}", attachmentRef);
				continue;
			}
			result.add(attachmentParts);
		}
		return result;
	}

    /*
     * Parse an HTML text blob to extract inline URLs and turn them back into
     * Sakai references. Similar to
     * https://github.com/cilt-uct/sakai/blob/21.x/lessonbuilder/tool/src/java/org/sakaiproject/lessonbuildertool/service/LessonBuilderEntityProducer.java#L470
     */
    private List<String> parseInlineResourceRefs(String siteId, String qText) {

	if (StringUtils.isEmpty(qText) || !qText.contains("<") || qText.equals("<![CDATA[]]>")) {
		return Collections.emptyList();
	}

	if (qText.contains("CDATA")) {
		qText = qText.replace("<![CDATA[", "").replace("]]>", "");
	}

        List<String> result = new ArrayList<>();
	org.jsoup.nodes.Document htmlDoc = Jsoup.parse(qText);

        // Typically audio/video <source>, <img src>, or <a href> to content
	Elements media = htmlDoc.select("[src], a[href]");

	String attachmentPath = "/access/content/attachment/";
	for (org.jsoup.nodes.Element el : media) {
		String link = el.hasAttr("src") ? el.attr("abs:src") : el.attr("href");
		if (StringUtils.isBlank(link)) {
			continue;
		}

		String path = StringUtils.substringBefore(StringUtils.substringBefore(link, "?"), "#");
		// URLs below may include spaces, so URLDecode to turn back into a Sakai content ID
		try {
			// embedded fckeditor attachments
			if (path.contains(attachmentPath)) {
				String linkRef = "/attachment/" + StringUtils.substringAfter(path, attachmentPath);
				linkRef = URLDecoder.decode(linkRef, "UTF-8");
				result.add(linkRef);
				log.info("Found inline attachment asset: {} adding to attachment list as: {}", link, linkRef);
				continue;
			}

			// cross-site references
			if (path.contains("/access/content/group/") && !path.contains(siteId)) {
				String linkRef = URLDecoder.decode("/group/" + StringUtils.substringAfter(path, "/access/content/group/"), "UTF-8");
				result.add(linkRef);
				log.info("Found inline cross-site asset: {} adding to attachment list as: {}", link, linkRef);
			}

			// references to user workspace files: map the user eid in the path to id
			if (path.contains("/access/content/user/")) {
				String linkRef = URLDecoder.decode("/user/" + StringUtils.substringAfter(path, "/access/content/user/"), "UTF-8");
				String[] linkParts = linkRef.split("/", 4);
				if (linkParts.length < 4 || StringUtils.isBlank(linkParts[2]) || StringUtils.isBlank(linkParts[3])) {
					continue;
				}
				String userId = userDirectoryService.getUserId(linkParts[2]);
				linkRef = "/user/" + userId + "/" + linkParts[3];
				result.add(linkRef);
				log.info("Found inline user workspace asset: {} adding to attachment list as: {}", link, linkRef);
			}

			// references to public files
			if (path.contains("/access/content/public/")) {
				String linkRef = URLDecoder.decode("/public/" + StringUtils.substringAfter(path, "/access/content/public/"), "UTF-8");
				result.add(linkRef);
				log.info("Found inline public asset: {} adding to attachment list as: {}", link, linkRef);
			}

		} catch (UnsupportedEncodingException | UserNotDefinedException | IllegalArgumentException e) {
			log.warn("Unable to add link {} to attachment list: {}", link, e.getMessage());
		}

	}

	return result;
    }

    /*
     * Fetch references from inline URLs contained in mattext elements
     * @return List of resource references
     */
    private List<String> getInlineResourceIds(String siteId, NodeList list) {
        List<String> result = new ArrayList<>();
	for (int i = 0; i < list.getLength(); i++) {
		Element e = (Element) list.item(i);
		result.addAll(parseInlineResourceRefs(siteId, e.getTextContent()));
	}
        return result;
    }

    /*
     * Fetch text value of a child element
     * @return Text content of the first child element matching the tag name,
     * 	otherwise null if there is no matching element
     */
    private String getChildElementValue(Element e, String childName) {
        NodeList list = e.getElementsByTagName(childName);
	if (list.getLength() > 0) {
                Element c = (Element) list.item(0);
		return c.getTextContent();
	}

	return null;
    }

    /*
     * Fetch references from attachment URLs contained in qtimetadatafield elements
     * @return List of resource references
     */
    private List<String> getAttachmentResourceIds(NodeList list) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < list.getLength(); i++) {
                Element e = (Element) list.item(i);
		result.addAll(parseAttachmentResourceIds(e));
        }
        return result;
    }
	
	private <T> boolean migrateText(AssessmentService assessmentService, String toContext, T item, String itemHash,
			boolean hasCaches,boolean hasDuplicates, String cacheCode, Map<String, String> textCache,
			Set<Entry<String, String>> entrySet, Map<String, String> transversalMap, MergeConfig mcx,
			Function<T, String> getter, BiConsumer<T, String> setter) {

		log.debug("migrateText: {}", itemHash);
		String cacheKey = itemHash + "-" + cacheCode;

		if (hasCaches && textCache.containsKey(cacheKey)) {
			// Item instruction has been cached, lets get it from the cache
			setter.accept(item, textCache.get(cacheKey));
			return true;
		} else {
			// Item instruction has not been cached, lets try migrating
			String itemText = StringUtils.trimToEmpty(getter.apply(item));
			String migratedText;
			log.debug("itemText before {}", itemText);
			if ( mcx != null ) {
				migratedText = ltiService.fixLtiLaunchUrls(itemText, toContext, mcx);
				migratedText = linkMigrationHelper.migrateLinksInMergedRTE(toContext, mcx, migratedText);
			} else {
				migratedText = assessmentService.copyContentHostingAttachments(itemText, toContext);
				migratedText = linkMigrationHelper.migrateAllLinks(entrySet, migratedText);
				migratedText = ltiService.fixLtiLaunchUrls(migratedText, null, toContext, transversalMap);
			}
			log.debug("migratedText after {}", migratedText);

			// Check if there has been a change
			if (!StringUtils.equals(itemText, migratedText)) {
				setter.accept(item, migratedText);
				if (hasDuplicates) {
					textCache.put(cacheKey, migratedText);
				}
				return true;
			}
		}

		return false;
	}

}
