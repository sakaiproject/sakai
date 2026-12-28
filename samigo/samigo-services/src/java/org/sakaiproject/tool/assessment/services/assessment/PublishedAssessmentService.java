/*
 * Copyright (c) 2016, The Apereo Foundation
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
 *
 */

package org.sakaiproject.tool.assessment.services.assessment;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.text.StringEscapeUtils;
import org.sakaiproject.component.cover.ComponentManager;
import org.sakaiproject.grading.api.CategoryDefinition;
import org.sakaiproject.grading.api.InvalidCategoryException;
import org.sakaiproject.grading.api.Assignment;
import org.sakaiproject.grading.api.ConflictingAssignmentNameException;
import org.sakaiproject.grading.api.GradeItemNameTooLongException;
import org.sakaiproject.grading.api.model.Gradebook;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.samigo.api.SamigoReferenceReckoner;
import org.sakaiproject.samigo.util.SamigoConstants;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.cover.SiteService;
import org.sakaiproject.tool.assessment.data.dao.assessment.AssessmentAccessControl;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedAssessmentData;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedAttachmentData;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedEvaluationModel;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedFeedback;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedItemData;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedItemText;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedMetaData;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedSectionData;
import org.sakaiproject.tool.assessment.data.dao.grading.AssessmentGradingData;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AnswerIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentAccessControlIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentFeedbackIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentAttachmentIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentMetaDataIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.EvaluationModelIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.ItemDataIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.ItemTextIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.PublishedAssessmentIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.SectionAttachmentIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.SectionDataIfc;
import org.sakaiproject.tool.assessment.data.ifc.shared.TypeIfc;
import org.sakaiproject.tool.assessment.facade.AgentFacade;
import org.sakaiproject.tool.assessment.facade.AssessmentFacade;
import org.sakaiproject.tool.assessment.facade.GradebookFacade;
import org.sakaiproject.tool.assessment.facade.ItemFacade;
import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacade;
import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacadeQueriesAPI;
import org.sakaiproject.tool.assessment.facade.PublishedSectionFacade;
import org.sakaiproject.tool.assessment.facade.SectionFacade;
import org.sakaiproject.tool.assessment.integration.helper.ifc.GradebookServiceHelper;
import org.sakaiproject.tool.assessment.services.GradingService;
import org.sakaiproject.tool.assessment.services.ItemService;
import org.sakaiproject.tool.assessment.services.PersistenceService;
import org.sakaiproject.tool.assessment.services.PublishedItemService;
import org.sakaiproject.tool.assessment.util.ExtendedTimeDeliveryService;
import org.sakaiproject.tool.assessment.util.TextFormat;
import org.sakaiproject.tool.assessment.util.ItemCancellationUtil;
import org.sakaiproject.tool.cover.ToolManager;

/**
 * The QuestionPoolService calls the service locator to reach the
 * manager on the back end.
 * @author Rachel Gollub <rgollub@stanford.edu>
 */
@Slf4j
public class PublishedAssessmentService extends AssessmentService{

  /**
   * Creates a new QuestionPoolService object.
   */
  public PublishedAssessmentService() {
  }

  /**
   * rachelgollub: So takeable is that you have *not* reached the number of
   * submissions and you're either before the due date or (you're after the due
   * date, you haven't submitted yet, and late handling is enabled).
   * - quoted from IM on 1/31/05
   * Marc said some of teh assessment do not have any due date, e.g. survey
   */
  public List<PublishedAssessmentFacade> getBasicInfoOfAllPublishedAssessments(String agentId, String orderBy, boolean ascending, String siteId) {

    // 2. get all takeable assessment available
    return PersistenceService.getInstance().
        getPublishedAssessmentFacadeQueries().
        getBasicInfoOfAllPublishedAssessments(orderBy, ascending, siteId);
  }
  
  /** Author metadata, including accommodation identities, is only available to assessment editors. */
  public List<PublishedAssessmentFacade> getPublishedAssessmentsForAuthor(String siteId) {
    String userId = AgentFacade.getAgentString();
    boolean canEditAny = PersistenceService.getInstance().getAuthzQueriesFacade()
        .hasPrivilege(SamigoConstants.AUTHZ_EDIT_ASSESSMENT_ANY, siteId);
    if (StringUtils.isBlank(userId)
        || !(canEditAny
            || PersistenceService.getInstance().getAuthzQueriesFacade().hasPrivilege(SamigoConstants.AUTHZ_EDIT_ASSESSMENT_OWN, siteId))) {
      throw new SecurityException("Assessment editing permission required");
    }
    Map<Long, String> authors = PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
        .getPublishedAssessmentAuthors(siteId);
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
        .getBasicInfoOfPublishedAssessmentsForAuthor(siteId).stream()
        .filter(assessment -> authors.containsKey(assessment.getPublishedAssessmentId())
            && (canEditAny || userId.equals(authors.get(assessment.getPublishedAssessmentId()))))
        .collect(Collectors.toList());
  }

  public boolean canEditPublishedAssessment(String siteId, PublishedAssessmentFacade assessment) {
    String userId = AgentFacade.getAgentString();
    if (assessment == null || StringUtils.isBlank(userId)) {
      return false;
    }
    return StringUtils.isNotBlank(siteId) && siteId.equals(assessment.getOwnerSiteId())
        && PersistenceService.getInstance().getAuthzQueriesFacade()
        .hasPrivilege(SamigoConstants.AUTHZ_EDIT_ASSESSMENT_ANY, siteId);
  }

  public List<PublishedAssessmentFacade> getBasicInfoOfAllPublishedAssessments2(String orderBy, boolean ascending, String siteId) {

	  // 2. get all takeable assessment available
	  return PersistenceService.getInstance().
	  getPublishedAssessmentFacadeQueries().
	  getBasicInfoOfAllPublishedAssessments2(orderBy, ascending, siteId);
  }

  public Map<Long, String> getSecureDeliveryModuleIdsForPublishedAssessments(String siteId) {
	  return PersistenceService.getInstance().
	  getPublishedAssessmentFacadeQueries().
	  getSecureDeliveryModuleIdsForPublishedAssessments(siteId);
  }

  public List getAllActivePublishedAssessments(String orderBy) {
      return getAllPublishedAssessments(orderBy, PublishedAssessmentFacade.ACTIVE_STATUS);
  }

  public List getAllActivePublishedAssessments(int pageSize, int pageNumber, String orderBy) {
      return getAllPublishedAssessments(pageSize, pageNumber, orderBy, PublishedAssessmentFacade.ACTIVE_STATUS);
  }

  public List getAllInActivePublishedAssessments(String orderBy) {
      return getAllPublishedAssessments(orderBy, PublishedAssessmentFacade.INACTIVE_STATUS);
  }

  public List getAllInActivePublishedAssessments(int pageSize, int pageNumber, String orderBy) {
      return getAllPublishedAssessments(pageSize, pageNumber, orderBy, PublishedAssessmentFacade.INACTIVE_STATUS);
  }

  public List getAllPublishedAssessments(String orderBy, Integer status) {
      return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().getAllPublishedAssessments(orderBy, status); // signalling all & no paging
  }

  public List getAllPublishedAssessments(
      int pageSize, int pageNumber, String orderBy, Integer status) {
    try {
      if (pageSize > 0 && pageNumber > 0) {
        return PersistenceService.getInstance().
            getPublishedAssessmentFacadeQueries().
            getAllPublishedAssessments(pageSize, pageNumber, orderBy, status);
      }
      else {
        return PersistenceService.getInstance().
            getPublishedAssessmentFacadeQueries().
            getAllPublishedAssessments(orderBy, status);
      }
    }
    catch (Exception e) {
      log.error(e.getMessage(), e);
      throw new RuntimeException(e);
    }
  }

  public PublishedAssessmentFacade getPublishedAssessment(String assessmentId) {
    //SAM-1995 if an empty or null id is passed throw and exception
    if (StringUtils.isBlank(assessmentId)) {
      throw new IllegalArgumentException("AssesmentId must be specified");
    }
    try {
      return PersistenceService.getInstance().
          getPublishedAssessmentFacadeQueries().
          getPublishedAssessment(Long.valueOf(assessmentId));
    }
    catch (Exception e) {
      log.error(e.getMessage(), e);
      throw new RuntimeException(e);
    }
	}

  public enum StatisticsAccess { NONE, SUMMARY, ANSWERS }

  public StatisticsAccess getStatisticsAccess(Long publishedId, String studentId, String siteId) {
    PersistenceService persistence = PersistenceService.getInstance();
    PublishedAssessmentFacadeQueriesAPI queries = persistence.getPublishedAssessmentFacadeQueries();
    PublishedAssessmentData assessment = queries.loadPublishedAssessment(publishedId);
    if (assessment == null || PublishedAssessmentIfc.DEAD_STATUS.equals(assessment.getStatus())
        || AssessmentIfc.RETRACT_FOR_EDIT_STATUS.equals(assessment.getStatus())
        || !queries.isReleasedToAgent(publishedId, studentId, siteId)) {
      return StatisticsAccess.NONE;
    }
    AssessmentFeedbackIfc feedback = assessment.getAssessmentFeedback();
    if (feedback == null || !AssessmentFeedbackIfc.SELECT_COMPONENTS.equals(feedback.getFeedbackComponentOption())
        || !Boolean.TRUE.equals(feedback.getShowStatistics())) {
      return StatisticsAccess.NONE;
    }
    Integer delivery = feedback.getFeedbackDelivery();
    boolean dated = AssessmentFeedbackIfc.FEEDBACK_BY_DATE.equals(delivery);
    if (dated) {
      AssessmentAccessControlIfc access = assessment.getAssessmentAccessControl();
      Instant now = Instant.now();
      if (access == null || access.getFeedbackDate() == null || !now.isAfter(access.getFeedbackDate().toInstant())
          || (access.getFeedbackEndDate() != null && !now.isBefore(access.getFeedbackEndDate().toInstant()))) {
        return StatisticsAccess.NONE;
      }
    } else if (!AssessmentFeedbackIfc.IMMEDIATE_FEEDBACK.equals(delivery)
        && !AssessmentFeedbackIfc.FEEDBACK_ON_SUBMISSION.equals(delivery)) {
      return StatisticsAccess.NONE;
    }

    List<AssessmentGradingData> submissions = persistence.getAssessmentGradingFacadeQueries()
        .getAllAssessmentGradingByAgentId(publishedId, studentId);
    if (submissions.isEmpty()) {
      return StatisticsAccess.NONE;
    }
    if (dated && assessment.getAssessmentAccessControl().getFeedbackScoreThreshold() != null) {
      // Submissions are newest first. Submitted Assessments uses the highest row for average scoring too.
      Double score = EvaluationModelIfc.LAST_SCORE.equals(assessment.getEvaluationModel().getScoringType())
          ? submissions.get(0).getFinalScore()
          : submissions.stream().map(AssessmentGradingData::getFinalScore).filter(Objects::nonNull).max(Double::compare).orElse(null);
      if (!isBelowFeedbackThreshold(assessment, score)) {
        return StatisticsAccess.NONE;
      }
    }
    return Boolean.TRUE.equals(feedback.getShowCorrectResponse()) && Boolean.TRUE.equals(feedback.getShowCorrection())
        ? StatisticsAccess.ANSWERS : StatisticsAccess.SUMMARY;
  }

  public static boolean isBelowFeedbackThreshold(PublishedAssessmentIfc assessment, Double score) {
    Double threshold = assessment.getAssessmentAccessControl().getFeedbackScoreThreshold();
    if (threshold == null) {
      return true;
    }
    if (score == null) {
      return false;
    }
    Double total = assessment.getTotalScore();
    double percent = total == null || total == 0 ? 0 : score * 100 / total;
    return percent < threshold;
  }

  public boolean isRetakeWindowOpen(Long publishedAssessmentId, String studentId) {
    PublishedAssessmentFacade assessment = getPublishedAssessment(publishedAssessmentId.toString());
    ExtendedTimeDeliveryService delivery = new ExtendedTimeDeliveryService(assessment, studentId);
    AssessmentAccessControlIfc accessControl = assessment.getAssessmentAccessControl();
    Date startDate = delivery.getStartDate();
    Date deadline = delivery.getDueDate();
    if (delivery.hasExtendedTime() && delivery.getRetractDate() != null) {
      deadline = delivery.getRetractDate();
    } else if (AssessmentAccessControlIfc.ACCEPT_LATE_SUBMISSION.equals(accessControl.getLateHandling())
        && accessControl.getRetractDate() != null) {
      deadline = accessControl.getRetractDate();
    }

    Instant now = Instant.now();
    return (startDate == null || !now.isBefore(startDate.toInstant()))
        && (deadline == null || now.isBefore(deadline.toInstant()));
  }

	public PublishedAssessmentFacade getPublishedAssessmentQuick(String assessmentId) {
		// SAM-1995 if an empty or null id is passed throw and exception
		if (assessmentId == null || "".equals(assessmentId)) {
			throw new IllegalArgumentException("AssesmentId must be specified");
		}
		try {
			return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
					.getPublishedAssessmentQuick(Long.valueOf(assessmentId));
		} catch (Exception e) {
			log.error(e.getMessage(), e);
			throw new RuntimeException(e);
		}
	}

	/**
	 * Returns the date the published assessment opens by default: its start date, or the date it was
	 * published if it has no start date. Exceptions for individual users or groups are not applied.
	 */
	public Instant getDefaultOpenDate(String publishedAssessmentId) {
		PublishedAssessmentFacade assessment = getPublishedAssessmentQuick(publishedAssessmentId);
		// Without a start date an assessment has no start limit, so the earliest it can open is when it was published
		Date openDate = assessment.getStartDate() != null ? assessment.getStartDate() : assessment.getCreatedDate();
		return openDate != null ? openDate.toInstant() : null;
	}

	public Map<Long, String> getAssessmentMetaDataEntriesByLabel(List<Long> publishedAssessmentIds, String label) {
		if (publishedAssessmentIds == null || publishedAssessmentIds.isEmpty() || StringUtils.isBlank(label)) {
			return Collections.emptyMap();
		}
		try {
			return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
					.getAssessmentMetaDataEntriesByLabel(publishedAssessmentIds, label);
		} catch (Exception e) {
			log.error(e.getMessage(), e);
			throw new RuntimeException(e);
		}
	}

  public PublishedAssessmentFacade getPublishedAssessment(String assessmentId, boolean withGroupsInfo) {
	    try {
	      return PersistenceService.getInstance().
	          getPublishedAssessmentFacadeQueries().
	          getPublishedAssessment(Long.valueOf(assessmentId), withGroupsInfo);
	    }
	    catch (Exception e) {
	      log.error(e.getMessage(), e);
	      throw new RuntimeException(e);
	    }
  }
  
  public AssessmentIfc getAssessment(Long assessmentId) {
		try {
			return PersistenceService.getInstance()
					.getPublishedAssessmentFacadeQueries().getPublishedAssessment(assessmentId);
		} catch (Exception e) {
			log.error(e.getMessage(), e);
			throw new RuntimeException(e);
		}
  }
  
  public Long getPublishedAssessmentId(String assessmentId) {
    try {
      return PersistenceService.getInstance().
          getPublishedAssessmentFacadeQueries().
          getPublishedAssessmentId(Long.valueOf(assessmentId));
    }
    catch (Exception e) {
      log.error(e.getMessage(), e);
      throw new RuntimeException(e);
    }
  }

  public PublishedAssessmentFacade publishAssessment(AssessmentFacade
      assessment) throws Exception {
      return PersistenceService.getInstance().
          getPublishedAssessmentFacadeQueries().
          publishAssessment(assessment);
  }

  public PublishedAssessmentFacade publishPreviewAssessment(AssessmentFacade
      assessment) {
    try {
      return PersistenceService.getInstance().
          getPublishedAssessmentFacadeQueries().
          publishPreviewAssessment(assessment);
    }
    catch (Exception e) {
      log.error(e.getMessage(), e);
      throw new RuntimeException(e);
    }
  }
  
  public void deleteAllSecuredIP(PublishedAssessmentIfc assessment) {
		PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
				.deleteAllSecuredIP(assessment);
	}

  public void saveAssessment(PublishedAssessmentFacade assessment) {
    try{
        PublishedAssessmentData savedData = PersistenceService.getInstance()
                .getPublishedAssessmentFacadeQueries()
                .saveOrUpdate(assessment);

        assessment.setData(savedData);
    }
    catch (Exception e) {
      log.error(e.getMessage(), e);
    }
  }

  public void removeAssessment(String assessmentId) {
	  this.removeAssessment(assessmentId, null);
  }

  public void removeAssessment(String assessmentId, String action) {
	    PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
	        removeAssessment(Long.valueOf(assessmentId), action);
  }

  /**
   * Move a published assessment to Trash and remove its externally maintained Gradebook item.
   * Gradebook cleanup is best effort so an unavailable Gradebook does not prevent the assessment
   * from being removed.
   *
   * @param assessmentId the published assessment id
   * @param gradebookUid the root Gradebook uid for the assessment's site
   */
  public void removeAssessmentAndExternalGradebookItem(String assessmentId, String gradebookUid) {
    removeAssessment(assessmentId, "remove");

    try {
      org.sakaiproject.grading.api.GradingService gradingService
          = ComponentManager.get(org.sakaiproject.grading.api.GradingService.class);
      GradebookServiceHelper gradebookServiceHelper = (GradebookServiceHelper) ComponentManager.get("gradebookServiceHelper");

      if (!gradebookServiceHelper.removeExternalAssessment(gradebookUid, assessmentId, gradingService)) {
        log.debug("Published assessment {} was not linked to gradebook {}, nothing to remove",
            assessmentId, gradebookUid);
      }
    } catch (Exception e) {
      log.warn("Failed to remove gradebook item for published assessment {} from gradebook {}",
          assessmentId, gradebookUid, e);
    }
  }
  
  public List<PublishedAssessmentFacade> getBasicInfoOfAllActivePublishedAssessments(String orderBy,boolean ascending) {
    String siteAgentId = AgentFacade.getCurrentSiteId();
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
        getBasicInfoOfAllActivePublishedAssessments(orderBy, siteAgentId, ascending); // signalling all & no paging
  }

  public List getBasicInfoOfAllActivePublishedAssessmentsByAgentId(String orderBy,boolean ascending,String siteAgentId ) {
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
            getBasicInfoOfAllActivePublishedAssessments(orderBy, siteAgentId, ascending); // signalling all & no paging
  }

  public List getBasicInfoOfAllInActivePublishedAssessments(String orderBy,boolean ascending) {
    String siteAgentId = AgentFacade.getCurrentSiteId();
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
        getBasicInfoOfAllInActivePublishedAssessments(orderBy, siteAgentId, ascending); // signalling all & no paging
  }

  public List getBasicInfoOfAllInActivePublishedAssessmentsByAgentId(String orderBy,boolean ascending, String siteAgentId) {
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
            getBasicInfoOfAllInActivePublishedAssessments(orderBy, siteAgentId, ascending); // signalling all & no paging
  }

  public PublishedAssessmentFacade getSettingsOfPublishedAssessment(String
      assessmentId) {
    try {
      return PersistenceService.getInstance().
          getPublishedAssessmentFacadeQueries().
          getSettingsOfPublishedAssessment(Long.valueOf(assessmentId));
    }
    catch (Exception e) {
      log.error(e.getMessage(), e);
      throw new RuntimeException(e);
    }
  }

  public PublishedItemData loadPublishedItem(String itemId) {
    try {
      return PersistenceService.getInstance().
          getPublishedAssessmentFacadeQueries().
          loadPublishedItem(Long.valueOf(itemId));
    }
    catch (Exception e) {
      log.error(e.getMessage(), e);
      throw new RuntimeException(e);
    }
  }

  public PublishedItemText loadPublishedItemText(String itemTextId) {
    try {
      return PersistenceService.getInstance().
          getPublishedAssessmentFacadeQueries().
          loadPublishedItemText(Long.valueOf(itemTextId));
    }
    catch (Exception e) {
      log.error(e.getMessage(), e);
      throw new RuntimeException(e);
    }
  }

  /**
   * return an array list of the last AssessmentGradingFacade per assessment that
   * a user has submitted for grade.
   * @param agentId
   * @param orderBy
   * @param ascending
   * @return
   */
  public List<AssessmentGradingData> getBasicInfoOfLastSubmittedAssessments(String agentId,
                                                                            String orderBy, boolean ascending) {
    return PersistenceService.getInstance().
        getPublishedAssessmentFacadeQueries().
         getBasicInfoOfLastSubmittedAssessments(agentId, orderBy, ascending);
  }

  /** total submitted for grade
   * returns HashMap (Long publishedAssessmentId, Integer totalSubmittedForGrade);
   */
  public Map<Long, Integer> getTotalSubmissionPerAssessment(String agentId) {
    return PersistenceService.getInstance().
        getPublishedAssessmentFacadeQueries().
        getTotalSubmissionPerAssessment(agentId);
  }

    public Map<Long, Integer> getTotalSubmissionPerAssessment(String agentId, String siteId) {
    return PersistenceService.getInstance().
        getPublishedAssessmentFacadeQueries().
        getTotalSubmissionPerAssessment(agentId, siteId);
  }

  public Integer getTotalSubmission(String agentId, String publishedAssessmentId) {
    return PersistenceService.getInstance().
        getPublishedAssessmentFacadeQueries().
        getTotalSubmission(agentId, Long.valueOf(publishedAssessmentId));
  }

  /**
   * @param publishedAssessmentId
   * @return number of submissions
   */
  public Integer getTotalSubmissionForEachAssessment(String publishedAssessmentId){
    return PersistenceService.getInstance().
        getPublishedAssessmentFacadeQueries().
        getTotalSubmissionForEachAssessment(Long.valueOf(publishedAssessmentId));
  }

  public PublishedAssessmentFacade getPublishedAssessmentIdByAlias(String alias) {
    return PersistenceService.getInstance().
        getPublishedAssessmentFacadeQueries().
        getPublishedAssessmentIdByAlias(alias);
  }

  public void saveOrUpdateMetaData(PublishedMetaData meta) {
   PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
        saveOrUpdateMetaData(meta);
  }

  public Map<Long, PublishedFeedback> getFeedbackHash(String siteId){
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().getFeedbackHash(siteId);
  }
  public Map<Long, PublishedAssessmentFacade> getAllAssessmentsReleasedToAuthenticatedUsers(){
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
         getAllAssessmentsReleasedToAuthenticatedUsers();
  }

  public String getPublishedAssessmentOwner(Long publishedAssessmentId){
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
         getPublishedAssessmentOwner(publishedAssessmentId.toString());
  }

 public boolean publishedAssessmentTitleIsUnique(String assessmentBaseId, String title) {
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
           publishedAssessmentTitleIsUnique(Long.valueOf(assessmentBaseId), title);
  }

  public boolean hasRandomPart(String publishedAssessmentId){
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
	  hasRandomPart(Long.valueOf(publishedAssessmentId));
  }
  
  public List getContainRandomPartAssessmentIds(final Collection assessmentIds){
	    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
	    getContainRandomPartAssessmentIds(assessmentIds);
  }

  public PublishedItemData getFirstPublishedItem(String publishedAssessmentId){
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
      getFirstPublishedItem(Long.valueOf(publishedAssessmentId));
  }

  public List getPublishedItemIds(String publishedAssessmentId){
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
      getPublishedItemIds(Long.valueOf(publishedAssessmentId));
  }
  
  public Set<PublishedItemData> getPublishedItemSet(Long publishedAssessmentId, Long sectionId){
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
    getPublishedItemSet(publishedAssessmentId, sectionId);
  }

  public Long getItemType(String publishedItemId){
    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
      getItemType(Long.valueOf(publishedItemId));
  }

  public Map<Long, ItemTextIfc> preparePublishedItemTextHash(PublishedAssessmentIfc publishedAssessment){
    HashMap<Long, ItemTextIfc> map = new HashMap<>();
    List<SectionDataIfc> sectionArray = publishedAssessment.getSectionArray();
    for (int i=0;i<sectionArray.size(); i++){
      SectionDataIfc section = sectionArray.get(i);
      List<ItemDataIfc> itemArray = section.getItemArray();
      for (int j=0;j<itemArray.size(); j++){
        ItemDataIfc item = itemArray.get(j);
        List<ItemTextIfc> itemTextArray = item.getItemTextArray();
        for (int k=0;k<itemTextArray.size(); k++){
          ItemTextIfc itemText = itemTextArray.get(k);
          map.put(itemText.getId(), itemText);
        }
      }
    }
    return map;
  }

  public Map<Long, ItemDataIfc> preparePublishedItemHash(PublishedAssessmentIfc publishedAssessment){
    Map<Long, ItemDataIfc> map = new HashMap<>();
    List<SectionDataIfc> sectionArray = publishedAssessment.getSectionArray();
    for (int i=0;i<sectionArray.size(); i++){
      SectionDataIfc section = sectionArray.get(i);
      List<ItemDataIfc> itemArray = section.getItemArray();
      for (int j=0;j<itemArray.size(); j++){
        ItemDataIfc item = itemArray.get(j);
        map.put(item.getItemId(), item);
      }
    }
    return map;
  }

  public Map<Long, AnswerIfc> preparePublishedAnswerHash(PublishedAssessmentIfc publishedAssessment){
    Map<Long, AnswerIfc> map = new HashMap<>();
    ArrayList<SectionDataIfc> sectionArray = publishedAssessment.getSectionArray();
    for (int i=0;i<sectionArray.size(); i++){
     SectionDataIfc section = sectionArray.get(i);
      List<ItemDataIfc> itemArray = section.getItemArray();
      for (int j=0;j<itemArray.size(); j++){
        ItemDataIfc item = itemArray.get(j);
        List<ItemTextIfc> itemTextArray = item.getItemTextArray();
        for (int k=0;k<itemTextArray.size(); k++){
          ItemTextIfc itemText = itemTextArray.get(k);
          List answerArray = itemText.getAnswerArraySorted();
          for (int m=0;m<answerArray.size(); m++){
            AnswerIfc answer = (AnswerIfc)answerArray.get(m);
            // SAK-14820: Sync with the scores from item. 
            if (answer != null) {
            	// added following condition as this doesn't make sense for EMI questions
            	if (!item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS)) {
                	answer.setScore(item.getScore());
                	answer.setDiscount(item.getDiscount());
            	}
            	map.put(answer.getId(), answer);
            }
            
	  }  
        }
      }
    }
    return map;
  }

  public Map<Long, ItemDataIfc> prepareFIBItemHash(PublishedAssessmentIfc publishedAssessment){
    HashMap<Long, ItemDataIfc> map = new HashMap<>();
    ArrayList<SectionDataIfc> sectionArray = publishedAssessment.getSectionArray();
    for (int i=0;i<sectionArray.size(); i++){
      SectionDataIfc section = sectionArray.get(i);
      List<ItemDataIfc> itemArray = section.getItemArray();
      for (int j=0;j<itemArray.size(); j++){
        ItemDataIfc item = itemArray.get(j);
        if (item.getTypeId().equals( Long.valueOf(8))) // FIB question
          map.put(item.getItemId(), item);
      }
    }
    return map;
  }

  public Map<Long, ItemDataIfc> prepareFINItemHash(PublishedAssessmentIfc publishedAssessment){
	    Map<Long, ItemDataIfc> map = new HashMap<>();
	    ArrayList<SectionDataIfc> sectionArray = publishedAssessment.getSectionArray();
	    for (int i=0;i<sectionArray.size(); i++){
	      SectionDataIfc section = sectionArray.get(i);
	      List<ItemDataIfc> itemArray = section.getItemArray();
	      for (int j=0;j<itemArray.size(); j++){
	        ItemDataIfc item = itemArray.get(j);
	        if (item.getTypeId().equals( Long.valueOf(11))) // FIN question
	          map.put(item.getItemId(), item);
	      }
	    }
	    return map;
  }

  /**
   * CALCULATED_QUESTION
   * @param publishedAssessment
   * @return the map of item id -> item for calc questions in this map
   */
  public Map<Long, ItemDataIfc> prepareCalcQuestionItemHash(PublishedAssessmentIfc publishedAssessment){
      // CALCULATED_QUESTION
      Map<Long, ItemDataIfc> map = new HashMap<>();
      List<SectionDataIfc> sectionArray = publishedAssessment.getSectionArray();
      for (int i=0;i<sectionArray.size(); i++) {
          SectionDataIfc section = sectionArray.get(i);
          List<ItemDataIfc> itemArray = section.getItemArray();
          for (int j=0;j<itemArray.size(); j++) {
              ItemDataIfc item = itemArray.get(j);
              if (item.getTypeId().equals(TypeIfc.CALCULATED_QUESTION)) { // CALCULATED_QUESTION
                  map.put(item.getItemId(), item);
              }
          }
      }
      return map;
  }
  
  /**
   * IMAGEMAP_QUESTION
   * @param publishedAssessment
   * @return the map of item id -> item for image map questions in this map
   */
  public Map<Long, ItemDataIfc> prepareImagQuestionItemHash(PublishedAssessmentIfc publishedAssessment){
      // CALCULATED_QUESTION
      Map<Long, ItemDataIfc> map = new HashMap<>();
      List<SectionDataIfc> sectionArray = publishedAssessment.getSectionArray();
      for (int i=0;i<sectionArray.size(); i++) {
          SectionDataIfc section = sectionArray.get(i);
          List<ItemDataIfc> itemArray = section.getItemArray();
          for (int j=0;j<itemArray.size(); j++) {
              ItemDataIfc item = itemArray.get(j);
              if (item.getTypeId().equals(TypeIfc.IMAGEMAP_QUESTION)) { // IMAGEMAP_QUESTION
                  map.put(item.getItemId(), item);
              }
          }
      }
      return map;
  }
  
  
  public Map<Long, ItemDataIfc> prepareMCMRItemHash(PublishedAssessmentIfc publishedAssessment){
    Map<Long, ItemDataIfc> map = new HashMap<>();
    ArrayList<SectionDataIfc> sectionArray = publishedAssessment.getSectionArray();
    for (int i=0;i<sectionArray.size(); i++){
      SectionDataIfc section = sectionArray.get(i);
      List<ItemDataIfc> itemArray = section.getItemArray();
      for (int j=0;j<itemArray.size(); j++){
        ItemDataIfc item = itemArray.get(j);
        if (item.getTypeId().equals( Long.valueOf(2))) // MCMR question
          map.put(item.getItemId(), item);
      }
    }
    return map;
  }
  
  public Map<Long, ItemDataIfc> prepareEMIItemHash(PublishedAssessmentIfc publishedAssessment){
	    Map<Long, ItemDataIfc> map = new HashMap<>();
	    List<? extends SectionDataIfc> sectionArray = publishedAssessment.getSectionArray();
	    for (int i=0;i<sectionArray.size(); i++){
	      SectionDataIfc section = sectionArray.get(i);
	      List<ItemDataIfc> itemArray = section.getItemArray();
	      for (int j=0;j<itemArray.size(); j++){
	        ItemDataIfc item = itemArray.get(j);
	        if (item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS)) // EMI question
	          map.put(item.getItemId(), item);
	      }
	    }
	    return map;
  }

  /** Raised when reduction cannot safely be exported; late preparation failures may follow a flag save. */
  public static class TotalScoreCancellationException extends IllegalStateException {
    private final boolean categoryRestricted;
    private boolean changesMayHaveBeenMade;

    public TotalScoreCancellationException(boolean categoryRestricted, String message, Throwable cause) {
      super(message, cause);
      this.categoryRestricted = categoryRestricted;
    }

    public boolean isChangesMayHaveBeenMade() {
      return changesMayHaveBeenMade;
    }

    public boolean isCategoryRestricted() {
      return categoryRestricted;
    }
  }

  private String cancellationOwnerSite(PublishedAssessmentIfc assessment) {
    String ownerSiteId = getPublishedAssessmentOwner(assessment.getPublishedAssessmentId());
    if (StringUtils.isBlank(ownerSiteId) || ToolManager.getCurrentPlacement() == null
        || !ownerSiteId.equals(ToolManager.getCurrentPlacement().getContext())) {
      throw new TotalScoreCancellationException(false, "The assessment does not belong to the current tool site", null);
    }
    return ownerSiteId;
  }

  private Map<String, String> defaultExportTargets(PublishedAssessmentIfc assessment, String siteId,
      List<String> gradebookUids, boolean groupGradebook, org.sakaiproject.grading.api.GradingService gradebookService) {
    if (!groupGradebook) {
      return Collections.singletonMap(siteId, Objects.toString(assessment.getCategoryId(), "-1"));
    }
    Object categories = assessment.getAssessmentMetaDataMap().get(AssessmentMetaDataIfc.CATEGORY_LIST);
    String selection = categories == null || "-1".equals(categories.toString()) ? "" : categories.toString();
    return gradebookService.buildCategoryGradebookMap(gradebookUids, selection, siteId);
  }

  /** Reads current and configured export categories without changing assessment or Gradebook state. */
  public boolean isTotalScoreCancellationAllowed(PublishedAssessmentIfc assessment) {
    String ownerSiteId = cancellationOwnerSite(assessment);
    PublishedAssessmentFacade persistedAssessment = getPublishedAssessment(assessment.getPublishedAssessmentId().toString());
    if (persistedAssessment == null) {
      throw new TotalScoreCancellationException(false, "The published assessment is unavailable", null);
    }
    PublishedAssessmentIfc persistedData = (PublishedAssessmentIfc) persistedAssessment.getData();
    EvaluationModelIfc evaluation = persistedData.getEvaluationModel();
    if (evaluation == null) {
      throw new TotalScoreCancellationException(false, "The assessment export settings are unavailable", null);
    }
    // Selected-item export changes earned scores, not the target item's possible points.
    if (!EvaluationModelIfc.TO_DEFAULT_GRADEBOOK.toString().equals(evaluation.getToGradeBook())) {
      return true;
    }
    try {
      return cancellationGradebookCategories(persistedData, persistedAssessment, ownerSiteId).stream()
          .noneMatch(category -> category.getDropKeepEnabled() && !category.getEqualWeight());
    } catch (IdUnusedException | RuntimeException e) {
      throw new TotalScoreCancellationException(false,
          "Unable to verify Gradebook categories for assessment " + assessment.getPublishedAssessmentId(), e);
    }
  }

  private List<CategoryDefinition> cancellationGradebookCategories(PublishedAssessmentIfc persistedData,
      PublishedAssessmentFacade persistedAssessment, String ownerSiteId) throws IdUnusedException {
    Site ownerSite = SiteService.getSite(ownerSiteId);
    org.sakaiproject.grading.api.GradingService gradebookService =
        ComponentManager.get(org.sakaiproject.grading.api.GradingService.class);
    String externalId = persistedData.getPublishedAssessmentId().toString();
    boolean groupGradebook = gradebookService.isGradebookGroupEnabled(ownerSiteId);
    List<String> gradebookUids = groupGradebook
        ? new ArrayList<>(persistedAssessment.getReleaseToGroups().keySet()) : Collections.singletonList(ownerSiteId);
    if (groupGradebook && (gradebookUids.isEmpty() || gradebookUids.stream().anyMatch(uid -> ownerSite.getGroup(uid) == null))) {
      throw new IllegalStateException("The assessment's group Gradebook targets are unavailable");
    }
    Map<String, String> configuredTargets = defaultExportTargets(persistedData, ownerSiteId,
        gradebookUids, groupGradebook, gradebookService);
    Object selectedCategories = groupGradebook
        ? persistedData.getAssessmentMetaDataMap().get(AssessmentMetaDataIfc.CATEGORY_LIST) : persistedData.getCategoryId();
    Set<Long> missingConfiguredCategories = new HashSet<>();
    if (selectedCategories != null && StringUtils.isNotBlank(selectedCategories.toString())) {
      missingConfiguredCategories = Arrays.stream(selectedCategories.toString().split(","))
          .map(Long::valueOf).filter(categoryId -> categoryId != -1L).collect(Collectors.toSet());
    }

    Set<String> linkedTargets = new HashSet<>(gradebookService.getGradebookUidByExternalId(externalId));
    linkedTargets.removeIf(uid -> !ownerSiteId.equals(uid) && ownerSite.getGroup(uid) == null);
    Set<String> targets = new LinkedHashSet<>(configuredTargets.keySet());
    targets.addAll(linkedTargets);
    List<CategoryDefinition> affectedCategories = new ArrayList<>();
    for (String gradebookUid : targets) {
      Set<Long> categoryIds = new HashSet<>();
      String configured = configuredTargets.get(gradebookUid);
      if (configured != null && !"-1".equals(configured)) {
        categoryIds.add(Long.valueOf(configured));
      }
      if (linkedTargets.contains(gradebookUid)
          || gradebookService.isExternalAssignmentDefined(gradebookUid, externalId)) {
        Long linkedCategory = gradebookService.getExternalAssignment(gradebookUid, externalId).getCategoryId();
        if (linkedCategory != null && linkedCategory != -1L) {
          categoryIds.add(linkedCategory);
        }
      }
      for (CategoryDefinition category : gradebookService.getCategoryDefinitions(gradebookUid, ownerSiteId)) {
        missingConfiguredCategories.remove(category.getId());
        if (categoryIds.remove(category.getId())) {
          affectedCategories.add(category);
        }
      }
      if (!categoryIds.isEmpty()) {
        throw new IllegalStateException("The expected Gradebook categories " + categoryIds + " are unavailable");
      }
    }
    if (!missingConfiguredCategories.isEmpty()) {
      throw new IllegalStateException("The configured Gradebook categories are unavailable");
    }
    return affectedCategories;
  }

  /** Reloads and validates the request before the first cancellation write. */
  public PublishedAssessmentFacade cancelPublishedItem(String assessmentId, String itemId, int cancellation) {
    if (cancellation != ItemDataIfc.ITEM_TOTAL_SCORE_TO_CANCEL
        && cancellation != ItemDataIfc.ITEM_DISTRIBUTED_TO_CANCEL) {
      throw new IllegalArgumentException("Unsupported question cancellation mode: " + cancellation);
    }
    PublishedAssessmentFacade assessment = getPublishedAssessment(assessmentId);
    if (assessment == null) {
      throw new IllegalArgumentException("Published assessment not found: " + assessmentId);
    }
    cancellationOwnerSite(assessment);
    ItemDataIfc item = preparePublishedItemHash(assessment).get(Long.valueOf(itemId));
    if (item == null) {
      throw new IllegalArgumentException("The question does not belong to assessment " + assessmentId);
    }
    if (ItemCancellationUtil.isCancelled(item)) {
      return assessment;
    }
    if (cancellation == ItemDataIfc.ITEM_TOTAL_SCORE_TO_CANCEL && !isTotalScoreCancellationAllowed(assessment)) {
      throw new TotalScoreCancellationException(true, "The Gradebook category requires equal point totals", null);
    }
    item.setCancellation(cancellation);
    new PublishedItemService().saveItem(new ItemFacade(item));
    try {
      return preparePublishedItemCancellation(getPublishedAssessment(assessmentId));
    } catch (TotalScoreCancellationException e) {
      e.changesMayHaveBeenMade = true;
      throw e;
    }
  }

  public PublishedAssessmentFacade preparePublishedItemCancellation(PublishedAssessmentIfc publishedAssessment) {
    // Get publishedItemMap and filter out EMI questions
    Map<Long, ItemDataIfc> publishedItemMap = preparePublishedItemHash(publishedAssessment).entrySet().stream()
        .filter(publishedItemEntry -> !TypeIfc.EXTENDED_MATCHING_ITEMS.equals(publishedItemEntry.getValue().getTypeId()))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

    // Items to cancel by just setting the score to 0. Other items are unaffected, Total score is reduced.
    Set<ItemDataIfc> totalScoreItemsToCancel  = publishedItemMap.entrySet().stream()
        .map(Map.Entry::getValue)
        .filter(publishedItem -> publishedItem != null)
        .filter(publishedItem -> publishedItem.getCancellation() == ItemDataIfc.ITEM_TOTAL_SCORE_TO_CANCEL)
        .filter(publishedItem -> publishedItem.getScore() != null)
        .filter(publishedItem -> publishedItem.getScore() != 0.0)
        .collect(Collectors.toSet());

    if (!totalScoreItemsToCancel.isEmpty() && !isTotalScoreCancellationAllowed(publishedAssessment)) {
      throw new TotalScoreCancellationException(true, "The Gradebook category requires equal point totals", null);
    }

    // Items to cancel by setting the score to 0 and distributing the points to the other items. Total score is unaffected.
    Set<ItemDataIfc> distributedItemsToCancel = publishedItemMap.entrySet().stream()
        .map(Map.Entry::getValue)
        .filter(publishedItem -> publishedItem != null)
        .filter(publishedItem -> publishedItem.getCancellation() == ItemDataIfc.ITEM_DISTRIBUTED_TO_CANCEL)
        .filter(publishedItem -> publishedItem.getScore() != null)
        .filter(publishedItem -> publishedItem.getScore() != 0.0)
        .collect(Collectors.toSet());

    // Total of distributed items sores
    Double distributedItemsToCancelTotal = distributedItemsToCancel.stream()
        .map(publishedItem -> publishedItem.getScore())
        .reduce(0.0, Double::sum);

    // Number of items that are cancelled already
    int cancelledItemsCount = publishedItemMap.values().stream()
        .filter(publishedItem -> ItemCancellationUtil.isCancelled(publishedItem))
        .collect(Collectors.counting()).intValue();

    // Number of items that are not cancelled or going to be cancelled
    int distributedItemsNotToCancelCount = publishedItemMap.size() - distributedItemsToCancel.size() - totalScoreItemsToCancel.size() - cancelledItemsCount;

    // Points that should be added to each not cancelled item
    Double pointsToDistribute = distributedItemsToCancelTotal > 0.0
        ? distributedItemsToCancelTotal / (double) distributedItemsNotToCancelCount
        : 0.0;

    for (ItemDataIfc publishedItem : publishedItemMap.values()) {
      int publishedItemCancellation = publishedItem.getCancellation() != null
          ? publishedItem.getCancellation()
          : ItemDataIfc.ITEM_NOT_CANCELED;

      // Define the score the item should receive, based on it's cancellation status and adjust the cancellation
      Double score;
      Double discount;
      switch (publishedItemCancellation) {
        default:
        case ItemDataIfc.ITEM_NOT_CANCELED:
          Double originalScore = publishedItem.getScore() != null ? publishedItem.getScore() : 0.0;
          score = originalScore + pointsToDistribute;
          // Adjust discount based on the weight compared to the original score
          discount = publishedItem.getDiscount() != null ? (publishedItem.getDiscount() / originalScore) * score : null;
          break;
        case ItemDataIfc.ITEM_TOTAL_SCORE_TO_CANCEL:
          publishedItem.setCancellation(ItemDataIfc.ITEM_TOTAL_SCORE_CANCELLED);
          score = 0.0;
          discount = 0.0;
          break;
        case ItemDataIfc.ITEM_DISTRIBUTED_TO_CANCEL:
          publishedItem.setCancellation(ItemDataIfc.ITEM_DISTRIBUTED_CANCELLED);
          score = 0.0;
          discount = 0.0;
          break;
        case ItemDataIfc.ITEM_TOTAL_SCORE_CANCELLED:
        case ItemDataIfc.ITEM_DISTRIBUTED_CANCELLED:
          // Item is cancelled already, we can skip it
          saveItem(publishedItem);
          continue;
      }

      // Set score and discount for item in item map
      publishedItem.setScore(score);
      publishedItem.setDiscount(discount);;

      Set<ItemTextIfc> publishedItemTextSet = publishedItem.getItemTextSet();
      publishedItemTextSet.forEach(publishedItemText -> {
        Set<AnswerIfc> answerSet = publishedItemText.getAnswerSet();
        // Set score and discount for all the answers
        answerSet.forEach(answer -> {
          answer.setScore(score);
          answer.setDiscount(discount);
        });
        publishedItemText.setAnswerSet(answerSet);
      });
      publishedItem.setItemTextSet(publishedItemTextSet);

      // Save item
      log.debug("Saving item [{}] with cancellation [{}]", publishedItem.getItemId(), publishedItem.getCancellation());
      saveItem(publishedItem);
    }

    return getPublishedAssessment(publishedAssessment.getPublishedAssessmentId().toString());
  }

  // Moved here to a separate method to enable unit testing of preparePublishedItemCancellation
  public void saveItem(ItemDataIfc item) {
    ItemService itemService = new ItemService();
    itemService.saveItem(new ItemFacade(item));
  }

  public void regradePublishedAssessment(PublishedAssessmentIfc publishedAssessment, boolean updateMostCurrentSubmission) {
    Map<Long, ItemDataIfc> publishedItemHash = preparePublishedItemHash(publishedAssessment);
    Map<Long, ItemTextIfc> publishedItemTextHash = preparePublishedItemTextHash(publishedAssessment);
    Map<Long, AnswerIfc> publishedAnswerHash = preparePublishedAnswerHash(publishedAssessment);

    GradingService gradingService = new GradingService();
    List<AssessmentGradingData> gradingDataList = gradingService.getAllAssessmentGradingData(
        publishedAssessment.getPublishedAssessmentId());

    if (updateMostCurrentSubmission) {
      // Allow student to resubmit the last submission
      publishedAssessment.setLastNeedResubmitDate(new Date());

      String currentAgent = "";

      for (AssessmentGradingData gradingData : gradingDataList) {
        if (!currentAgent.equals(gradingData.getAgentId())) {
          if (gradingData.getForGrade().booleanValue()) {
            gradingData.setForGrade(Boolean.FALSE);
            gradingData.setStatus(AssessmentGradingData.ASSESSMENT_UPDATED_NEED_RESUBMIT);
          } else {
            gradingData.setStatus(AssessmentGradingData.ASSESSMENT_UPDATED);
          }
          currentAgent = gradingData.getAgentId();
        }

        // Grade based on this data
        gradingService.storeGrades(gradingData, true, publishedAssessment, publishedItemHash,
            publishedItemTextHash, publishedAnswerHash, true);
      }
    } else {
      for (AssessmentGradingData gradingData : gradingDataList) {
        // Grade based on this data
        gradingService.storeGrades(gradingData, true, publishedAssessment, publishedItemHash,
            publishedItemTextHash, publishedAnswerHash, true);
      }
    }
  }

  public void updateGradebook(PublishedAssessmentData assessment) {
    // a. if Gradebook does not exists, do nothing
    // b. if Gradebook exists, just call removeExternal first to clean up all data. And call addExternal to create
    // a new record. At the end, populate the scores by calling updateExternalAssessmentScores
    org.sakaiproject.grading.api.GradingService gradingService = ComponentManager.get(org.sakaiproject.grading.api.GradingService.class);

    PublishedEvaluationModel evaluation = (PublishedEvaluationModel) assessment.getEvaluationModel();
    if (evaluation == null) {
      evaluation = new PublishedEvaluationModel();
      evaluation.setAssessmentBase(assessment);
    }

    GradebookServiceHelper gbsHelper = (GradebookServiceHelper) ComponentManager.get("gradebookServiceHelper");

    PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
    PublishedAssessmentFacade assessmentFacade = publishedAssessmentService.getPublishedAssessment(
      String.valueOf(assessment.getPublishedAssessmentId()));


    String toGradebook = evaluation.getToGradeBook();
    boolean isGradebookGroupEnabled = gradingService.isGradebookGroupEnabled(AgentFacade.getCurrentSiteId());

    if (toGradebook != null && !toGradebook.equals(EvaluationModelIfc.NOT_TO_GRADEBOOK.toString())) {
      if (EvaluationModelIfc.TO_SELECTED_GRADEBOOK.toString().equals(toGradebook)) {
        /* SINCE THIS IS CASE 3, THE ITEMS ASSOCIATED WITH THIS EXAM ARE GENERATED IN THE GRADEBOOK
            SO WE MUST ALWAYS DELETE ANY ITEM THAT IS ASSOCIATED WITH THE PUBLISHED EXAM ID
            THIS IS BECAUSE ITEMS CAN BE CREATED IN EXAMS, BUT ONLY IF WE ARE IN CASE 2, SO
            THESE ITEMS FROM CASE 2 WILL BE DELETED */

        try {
          gbsHelper.removeExternalAssessment(GradebookFacade.getGradebookUId(), assessment.getPublishedAssessmentId().toString(), gradingService);
        } catch (Exception e1) {
          log.warn("Failed to remove gradebook item for published assessment {}", assessment.getPublishedAssessmentId(), e1);
        }

        gbsHelper.manageScoresToNewGradebook(new GradingService(), gradingService, assessmentFacade, evaluation);
      } else if (EvaluationModelIfc.TO_DEFAULT_GRADEBOOK.toString().equals(toGradebook)) {
        String siteId = AgentFacade.getCurrentSiteId();
        List<String> gradebookUidList = isGradebookGroupEnabled
            ? new ArrayList<>(assessmentFacade.getReleaseToGroups().keySet()) : Collections.singletonList(siteId);
        Map<String, String> configuredTargets = defaultExportTargets(assessment, siteId,
            gradebookUidList, isGradebookGroupEnabled, gradingService);
        Map<String, String> updateGradebookCategoryMap = new HashMap<>();
        Map<String, String> createGradebookCategoryMap = new HashMap<>();
        for (Map.Entry<String, String> target : configuredTargets.entrySet()) {
          Map<String, String> destination = gradingService.isExternalAssignmentDefined(target.getKey(),
              assessment.getPublishedAssessmentId().toString()) ? updateGradebookCategoryMap : createGradebookCategoryMap;
          destination.put(target.getKey(), target.getValue());
        }

        if (createGradebookCategoryMap != null && createGradebookCategoryMap.size() >= 1) {
          for (Map.Entry<String, String> entry : createGradebookCategoryMap.entrySet()) {
            try {
              PublishedAssessmentData data = (PublishedAssessmentData) assessmentFacade.getData();
              Site site = SiteService.getSite(ToolManager.getCurrentPlacement().getContext());
              String ref = SamigoReferenceReckoner.reckoner().site(site.getId()).subtype("p").id(assessment.getPublishedAssessmentId().toString()).reckon().getReference();
              data.setReference(ref);

              gbsHelper.addToGradebook(entry.getKey(), data, !entry.getValue().equals("-1") ? Long.parseLong(entry.getValue()) : null, gradingService);
            } catch (InvalidCategoryException e) {
              throw e;
            } catch(Exception e){
              log.warn("oh well, must have been added already:"+e.getMessage());
            }
					}

        }

        /* WE WILL NEED TO UPDATE THE ITEMS FROM CASE 2 IF THE TITLE, SCORE, OR ANY OF THE CATEGORIES
          HAVE CHANGED (IN CASE OF MULTI GRADEBOOK) */
        if (updateGradebookCategoryMap.size() >= 1) {
          try {
            gbsHelper.updateGradebook(assessment, isGradebookGroupEnabled, gradebookUidList, updateGradebookCategoryMap, gradingService);
          } catch (ConflictingAssignmentNameException | GradeItemNameTooLongException e) {
            try {
              String externalId = assessment.getPublishedAssessmentId().toString();
              Double possiblePoints = assessment.getTotalScore();
              for (String gradebookUid : updateGradebookCategoryMap.keySet()) {
                Assignment linked = gradingService.getExternalAssignment(gradebookUid, externalId);
                if (!possiblePoints.equals(linked.getPoints())) {
                  gradingService.updateExternalAssessment(gradebookUid, externalId, null, null, linked.getName(),
                      null, possiblePoints, assessment.getAssessmentAccessControl().getDueDate(), null);
                }
              }
              gbsHelper.manageScoresToNewGradebook(new GradingService(), gradingService, assessmentFacade, evaluation);
            } catch (RuntimeException syncFailure) {
              e.addSuppressed(syncFailure);
            }
            throw e;
          } catch (InvalidCategoryException e) {
            throw e;
          } catch (Exception e) {
            evaluation.setToGradeBook("0");
            log.warn("Exception thrown in updateGB():" + e.getMessage());
          }
        }
        if (!configuredTargets.isEmpty()) {
          gbsHelper.manageScoresToNewGradebook(new GradingService(), gradingService, assessmentFacade, evaluation);
        }
      }
    } else { //remove
      try {
        gbsHelper.removeExternalAssessment(GradebookFacade.getGradebookUId(), assessment.getPublishedAssessmentId().toString(), gradingService);
      } catch(Exception e) {
        log.warn("Failed to remove gradebook item for published assessment {}", assessment.getPublishedAssessmentId(), e);
      }
    }
}

  public Set<PublishedSectionData> getSectionSetForAssessment(Long publishedAssessmentId){
	    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
	    getSectionSetForAssessment(publishedAssessmentId);
  }
  
  public Set<PublishedSectionData> getSectionSetForAssessment(PublishedAssessmentIfc assessment){
	    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
	    getSectionSetForAssessment(assessment);
}

  public boolean isRandomDrawPart(Long publishedAssessmentId, Long publishedSectionId){
	    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
	    isRandomDrawPart(publishedAssessmentId, publishedSectionId);
  }

  public boolean isFixedRandomDrawPart(Long publishedAssessmentId, Long publishedSectionId) {
	    return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().
	    isFixedRandomDrawPart(publishedAssessmentId, publishedSectionId);
  }

   public PublishedAssessmentData getBasicInfoOfPublishedAssessment(String publishedId) {
	    return PersistenceService.getInstance().
        getPublishedAssessmentFacadeQueries().
        getBasicInfoOfPublishedAssessment(Long.valueOf(publishedId));
   }

   public String getPublishedAssessmentSiteId(String publishedAssessmentId) {
	    return PersistenceService.getInstance().
       getPublishedAssessmentFacadeQueries().
       getPublishedAssessmentSiteId(publishedAssessmentId);
  }

   public Integer getPublishedItemCount(Long publishedAssessmentId) {
	    return PersistenceService.getInstance().
      getPublishedAssessmentFacadeQueries().
      getPublishedItemCount(publishedAssessmentId);
   }
   
	public Integer getPublishedSectionCount(final Long publishedAssessmentId) {
	    return PersistenceService.getInstance().
	      getPublishedAssessmentFacadeQueries().
	      getPublishedSectionCount(publishedAssessmentId);
	}
   
   
   public PublishedAttachmentData getPublishedAttachmentData(Long attachmentId) {
	    return PersistenceService.getInstance().
     getPublishedAssessmentFacadeQueries().getPublishedAttachmentData(attachmentId);
   }
   
   public void updateAssessmentLastModifiedInfo(AssessmentIfc publishedAssessmentFacade) {
	  PersistenceService.getInstance().
      getPublishedAssessmentFacadeQueries().
      updateAssessmentLastModifiedInfo((PublishedAssessmentFacade) publishedAssessmentFacade);
   }
   
   public void saveOrUpdateSection(SectionFacade section) {
	   PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().saveOrUpdateSection(section);
	}

   public PublishedSectionFacade addSection(Long publishedAssessmentId) {
	   return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().addSection(publishedAssessmentId);
	}
   
   public PublishedSectionFacade getSection(String publishedsectionId) {
	   return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().getSection(Long.valueOf(publishedsectionId));
   }  
   
   public AssessmentAccessControlIfc loadPublishedAccessControl(Long publishedAssessmentId) {
	   return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().loadPublishedAccessControl(publishedAssessmentId);
   }
   
   public void saveOrUpdatePublishedAccessControl(AssessmentAccessControlIfc publishedAccessControl) {
	   PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().saveOrUpdatePublishedAccessControl(publishedAccessControl);
   }
   
   public boolean isReleasedToGroups(String publishedAssessmentId) {
	   if (publishedAssessmentId == null) {
		   return false;
	   }
	   // PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
	   PublishedAssessmentIfc pub = getPublishedAssessment(publishedAssessmentId);
	   if (pub == null) {
		   return false;
	   }
	   return pub.getAssessmentAccessControl().getReleaseTo().equals(AssessmentAccessControl.RELEASE_TO_SELECTED_GROUPS);
   }

   public Integer getPublishedAssessmentStatus(Long publishedAssessmentId) {
	   return PersistenceService.getInstance().
	     getPublishedAssessmentFacadeQueries().getPublishedAssessmentStatus(publishedAssessmentId);
   }
   
   public AssessmentAttachmentIfc createAssessmentAttachment(
			AssessmentIfc assessment, String resourceId, String filename,
			String protocol) {
		AssessmentAttachmentIfc attachment = null;
		try {
			PublishedAssessmentFacadeQueriesAPI queries = PersistenceService
					.getInstance().getPublishedAssessmentFacadeQueries();
			attachment = queries.createAssessmentAttachment(assessment,
					resourceId, filename, protocol);
		} catch (Exception e) {
			log.error(e.getMessage(), e);
		}
		return attachment;
   }
   
   public void removeAssessmentAttachment(String attachmentId) {
		PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
				.removeAssessmentAttachment(Long.valueOf(attachmentId));
   }
   
   public SectionAttachmentIfc createSectionAttachment(SectionDataIfc section,
		   String resourceId, String filename, String protocol) {
	   SectionAttachmentIfc attachment = null;
	   try {
		   PublishedAssessmentFacadeQueriesAPI queries = PersistenceService
		           .getInstance().getPublishedAssessmentFacadeQueries();
		   attachment = queries.createSectionAttachment(section, resourceId,
				   filename, protocol);
	   } catch (Exception e) {
		   log.error(e.getMessage(), e);
	   }
	   return attachment;
   }

   public void removeSectionAttachment(String attachmentId) {
	   PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
	   .removeSectionAttachment(Long.valueOf(attachmentId));
   }

   public void saveOrUpdateAttachments(List list) {
		PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
				.saveOrUpdateAttachments(list);
   }
   
   public Map getGroupsForSite() {
	   return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().getGroupsForSite();
   }

   public PublishedAssessmentFacade getPublishedAssessmentInfoForRemove(Long publishedAssessmentId) {
	   return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
	   .getPublishedAssessmentInfoForRemove(publishedAssessmentId);
   }
   
   public Map<Long, String> getToGradebookPublishedAssessmentSiteIdMap() {
	   return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
	   .getToGradebookPublishedAssessmentSiteIdMap();
   }
   
   public List<AssessmentGradingData> getBasicInfoOfLastOrHighestOrAverageSubmittedAssessmentsByScoringOption(String agentId, String siteId,boolean allAssessments ){
	   return PersistenceService.getInstance().
	   getPublishedAssessmentFacadeQueries().
	   getBasicInfoOfLastOrHighestOrAverageSubmittedAssessmentsByScoringOption(agentId, siteId, allAssessments);
   }

	public List<AssessmentGradingData> getAllAssessmentsGradingDataByAgentAndSiteId(String agentId, String siteId) {
		return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
				.getAllAssessmentsGradingDataByAgentAndSiteId(agentId, siteId);
	}

	public List getQuestionsIdList(long publishedAssessmentId) {
		return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries()
				.getQuestionsIdList(publishedAssessmentId);
	}

	public List<PublishedAssessmentData> getPublishedDeletedAssessments(String siteId) {
		return PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().getPublishedDeletedAssessments(siteId);
	}

	public void restorePublishedAssessment(Long publishedAssessmentId) {
		PersistenceService.getInstance().getPublishedAssessmentFacadeQueries().restorePublishedAssessment(publishedAssessmentId);
	}

  /**
    * Get the list of updated assessments for a given agent and site.
    * @param agentId the agent id
    * @param siteId the site id
    * @return a map contains two sets:
      * The first set is the list of assessment that are updated and need resubmit
      * The second set is the list of assessment that are updated but do not need resubmit.
  */
  public Map<String, Set<Long>> getUpdatedAssessmentLists(String agentId, String siteId) {
        GradingService gradingService = new GradingService();
        // It contains two lists:
        // The first one is the list of assessment that are updated and need resubmit
        // The second one is the list of assessment that are updated but do not need resubmit
        List<Set<Long>> updatedAssessmentList = gradingService.getUpdatedAssessmentList(agentId, siteId);

        Set<Long> needResubmit = new LinkedHashSet<>();
        Set<Long> updated = new LinkedHashSet<>();
        if (updatedAssessmentList != null && updatedAssessmentList.size() == 2) {
            needResubmit = updatedAssessmentList.get(0);
            updated = updatedAssessmentList.get(1);
        }

        // Return the two sets in a map
        Map<String, Set<Long>> map = new HashMap<>();
        map.put("needResubmit", needResubmit);
        map.put("updated", updated);
        return map;
  }

}
