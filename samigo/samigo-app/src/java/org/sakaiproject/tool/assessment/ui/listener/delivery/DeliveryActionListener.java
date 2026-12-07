/**********************************************************************************
 * $URL$
 * $Id$
 ***********************************************************************************
 *
 * Copyright (c) 2004, 2005, 2006, 2007, 2008, 2009 The Sakai Foundation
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

package org.sakaiproject.tool.assessment.ui.listener.delivery;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

import jakarta.faces.component.UIComponent;
import jakarta.faces.context.FacesContext;
import jakarta.faces.event.AbortProcessingException;
import jakarta.faces.event.ActionEvent;
import jakarta.faces.event.ActionListener;
import jakarta.faces.model.SelectItem;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringEscapeUtils;
import org.apache.commons.lang3.StringUtils;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.math3.util.Precision;
import org.sakaiproject.event.api.Event;
import org.sakaiproject.event.api.EventTrackingService;
import org.sakaiproject.event.cover.NotificationService;
import org.sakaiproject.samigo.util.SamigoConstants;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.tool.assessment.data.dao.assessment.AssessmentAccessControl;
import org.sakaiproject.tool.assessment.data.dao.assessment.EventLogData;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedItemData;
import org.sakaiproject.tool.assessment.data.dao.grading.AssessmentGradingData;
import org.sakaiproject.tool.assessment.data.dao.grading.ItemGradingAttachment;
import org.sakaiproject.tool.assessment.data.dao.grading.ItemGradingData;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AnswerIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentAccessControlIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentFeedbackIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.EvaluationModelIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.ItemDataIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.ItemMetaDataIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.ItemTextIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.PublishedAssessmentIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.SectionDataIfc;
import org.sakaiproject.tool.assessment.data.ifc.shared.TypeIfc;
import org.sakaiproject.tool.assessment.facade.AgentFacade;
import org.sakaiproject.tool.assessment.facade.EventLogFacade;
import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacade;
import org.sakaiproject.tool.assessment.services.GradingService;
import org.sakaiproject.tool.assessment.services.assessment.PublishedAssessmentService;
import org.sakaiproject.tool.assessment.services.assessment.SecureDeliverySeb;
import org.sakaiproject.tool.assessment.shared.api.assessment.SecureDeliveryServiceAPI;
import org.sakaiproject.tool.assessment.shared.api.assessment.SecureDeliveryServiceAPI.Phase;
import org.sakaiproject.tool.assessment.shared.api.assessment.SecureDeliveryServiceAPI.PhaseStatus;
import org.sakaiproject.tool.assessment.services.assessment.EventLogService;
import org.sakaiproject.tool.assessment.ui.bean.delivery.ContentsDeliveryBean;
import org.sakaiproject.tool.assessment.ui.bean.delivery.DeliveryBean;
import org.sakaiproject.tool.assessment.ui.bean.delivery.FeedbackComponent;
import org.sakaiproject.tool.assessment.ui.bean.delivery.FibBean;
import org.sakaiproject.tool.assessment.ui.bean.delivery.FinBean;
import org.sakaiproject.tool.assessment.ui.bean.delivery.ImageMapQuestionBean;
import org.sakaiproject.tool.assessment.ui.bean.delivery.ItemContentsBean;
import org.sakaiproject.tool.assessment.ui.bean.delivery.MatchingBean;
import org.sakaiproject.tool.assessment.ui.bean.delivery.MatchingEntry;
import org.sakaiproject.tool.assessment.ui.bean.delivery.MatrixSurveyBean;
import org.sakaiproject.tool.assessment.ui.bean.delivery.SectionContentsBean;
import org.sakaiproject.tool.assessment.ui.bean.delivery.SelectionBean;
import org.sakaiproject.tool.assessment.ui.bean.evaluation.StudentScoresBean;
import org.sakaiproject.tool.assessment.ui.bean.shared.PersonBean;
import org.sakaiproject.tool.assessment.ui.listener.util.ContextUtil;
import org.sakaiproject.tool.assessment.ui.model.delivery.TimedAssessmentGradingModel;
import org.sakaiproject.tool.assessment.ui.queue.delivery.TimedAssessmentQueue;
import org.sakaiproject.tool.assessment.ui.web.session.SessionUtil;
import org.sakaiproject.tool.assessment.util.ExtendedTimeDeliveryService;
import org.sakaiproject.tool.assessment.util.FormatException;
import org.sakaiproject.tool.assessment.util.SamigoLRSStatements;
import org.sakaiproject.tool.assessment.util.SamigoExpressionError;
import org.sakaiproject.util.ResourceLoader;
import org.sakaiproject.util.api.FormattedText;
import org.sakaiproject.util.api.EncryptionUtilityService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.context.support.SpringBeanAutowiringSupport;

/**
 * Handles delivery actions for published assessments including taking, reviewing, previewing, and grading.
 *
 * <p>This listener manages the assessment delivery workflow by:</p>
 * <ul>
 *   <li>Processing assessment submission and navigation actions</li>
 *   <li>Handling timing controls and session management</li>
 *   <li>Managing feedback display based on assessment settings</li>
 *   <li>Supporting multiple assessment formats (by question, part, or full assessment)</li>
 *   <li>Enforcing secure delivery and access control requirements</li>
 * </ul>
 *
 * <p>The listener supports four main action modes:</p>
 * <ul>
 *   <li>{@link DeliveryBean#TAKE_ASSESSMENT} - Student taking assessment</li>
 *   <li>{@link DeliveryBean#PREVIEW_ASSESSMENT} - Instructor previewing assessment</li>
 *   <li>{@link DeliveryBean#REVIEW_ASSESSMENT} - Student reviewing submitted assessment</li>
 *   <li>{@link DeliveryBean#GRADE_ASSESSMENT} - Instructor grading assessment</li>
 * </ul>
 *
 * @author Ed Smiley
 * @see DeliveryBean
 * @see PublishedAssessmentFacade
 * @see BeginDeliveryActionListener
 */
@Slf4j
public class DeliveryActionListener extends SpringBeanAutowiringSupport implements ActionListener {

  @Autowired
  @Qualifier("org.sakaiproject.util.api.FormattedText")
  protected FormattedText formattedText;

  @Autowired
  @Qualifier("SecureDeliveryServiceAPI")
  protected SecureDeliveryServiceAPI secureDeliveryService;

  private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

  @Autowired
  @Qualifier("org.sakaiproject.util.api.EncryptionUtilityService")
  private EncryptionUtilityService encryptionUtilityService;
  @Autowired
  @Qualifier("org.sakaiproject.event.api.EventTrackingService")
  protected EventTrackingService eventTrackingService;
  private final GradingService gradingService;
  private final ResourceLoader ra;
  private final ResourceLoader rb;
  @Autowired
  @Qualifier("org.sakaiproject.tool.api.SessionManager")
  private SessionManager sessionManager;

  private boolean resetPageContents = true;

    public DeliveryActionListener() {
        gradingService = new GradingService();
        ra = new ResourceLoader("org.sakaiproject.tool.assessment.bundle.AuthorMessages");
        rb = new ResourceLoader("org.sakaiproject.tool.assessment.bundle.DeliveryMessages");
    }

    public DeliveryActionListener(
            EncryptionUtilityService encryptionUtilityService,
            EventTrackingService eventTrackingService,
            GradingService gradingService,
            ResourceLoader ra,
            ResourceLoader rb,
            SessionManager sessionManager) {
        this.encryptionUtilityService = encryptionUtilityService;
        this.eventTrackingService = eventTrackingService;
        this.gradingService = gradingService;
        this.ra = ra;
        this.rb = rb;
        this.sessionManager = sessionManager;
    }

  public void processAction(ActionEvent ae) throws AbortProcessingException {
    log.debug("DeliveryActionListener.processAction() ");

    try
    {
      PersonBean person = (PersonBean) ContextUtil.lookupBean("person");
      // 1. get managed bean
      DeliveryBean delivery = (DeliveryBean) ContextUtil.lookupBean("delivery");
      
      // set publishedId, note that id can be changed by isPreviewingMode()
      String id = getPublishedAssessmentId(delivery);
      String agent = getAgentString();
      String actionString = Optional.ofNullable(ae).map(ActionEvent::getComponent).map(UIComponent::getId).orElse(null);

      // 2. get assessment from deliveryBean if id matches. otherwise, this is the 1st time
      // that DeliveryActionListener is called, so pull it from DB
      PublishedAssessmentFacade publishedAssessment = getPublishedAssessment(delivery, id);
      int action = delivery.getActionMode();
      if (DeliveryBean.REVIEW_ASSESSMENT == action && AssessmentIfc.RETRACT_FOR_EDIT_STATUS.equals(publishedAssessment.getStatus())) {
      	// Bug 1547: If this is during review and the assessment is retracted for edit now, 
    	// there is no action needed (the outcome is set in BeginDeliveryActionListener).
      	return;
      }

      if (!delivery.isAvailable() && (DeliveryBean.TAKE_ASSESSMENT == action || DeliveryBean.TAKE_ASSESSMENT_VIA_URL == action)) {
          log.debug("processAction returning because the assessment is not yet available");
          return;
      }

      if (delivery.pastDueDate() && (DeliveryBean.TAKE_ASSESSMENT == action || DeliveryBean.TAKE_ASSESSMENT_VIA_URL == action)) {
        if (delivery.isAcceptLateSubmission()) {
          if(delivery.getTotalSubmissions() > 0 && delivery.getActualNumberRetake() > delivery.getNumberRetake()) {// Not during a Retake
            log.debug("processAction returning because no retakes left for this overdue, late submission");
            return;
          }
        }
        if(delivery.isRetracted(false)){
            log.debug("processAction returning because assessment is retracted");
            return;
        }
      }
      // Clear elapsed time, set not timed out
      clearElapsedTime(delivery);

      // set show student score
      setShowStudentScore(delivery, publishedAssessment);
      setShowStudentQuestionScore(delivery, publishedAssessment);
      setDeliverySettings(delivery, publishedAssessment);
    
      // 3. there 3 types of navigation: by question (question will be displayed one at a time), 
      // by part (questions in a part will be displayed together) or by assessment (i.e. 
      // all questions will be displayed on one page). When navigating from TOC, a part number
      // signal that the navigation is either by question or by part. We then must set the 
      // delivery bean to the right place.
      // However, it comes from Begin Assessment button clicks, we need to reset the indexes to 0
      // Otherwise, the first question of the first part will not be displayed 
      if (ae != null && ae.getComponent().getId().startsWith("beginAssessment")) {
    	  if (!delivery.getNavigation().equals("1")) {
    		  // If it comes from Begin Assessment button clicks (in Random assessment), reset the indexes to 0
    		  log.debug("From Begin Assessment button clicks");
    		  delivery.setPartIndex(0);
    		  delivery.setQuestionIndex(0);
    	  }
    	  
    	  // If it comes from Begin Assessment button clicks, reset isNoQuestion to false
    	  // because we want to always display the first page
    	  // Otherwise, if isNoQuestion set to true in the last delivery and 
    	  // if the first part has no question, it will not be rendered
    	  // See getPageContentsByQuestion() for more details
    	  // Of course it is better to do this inside getPageContentsByQuestion()
    	  // However, ae is not passed in getPageContentsByQuestion()
    	  // and there are multiple places to modify if I want to get ae inside getPageContentsByQuestion()
       	  delivery.setNoQuestions(false);
      } else {
    	  // If from table of contents page, there is no parameters like partnumber or questionnumber
    	  if (!delivery.isFromTableOfContents()) {
    		  // If comes from TOC, set the indexes from request parameters
        	  goToRightQuestionFromTOC(delivery);
        	  
          } else {
        	  delivery.setFromTableOfContents(false);
          }
      }
      
      // 4. this purpose of this listener is to integrated itemGradingData and 
      //    assessmentGradingData to the publishedAssessment during these 3 processes:
      //    taking assessment, reviewing assessment and grading assessment by question. 
      //    When taking or reviewing an assessment, BeginDeliveryActionListener is called
      //    by an event in the jsf page to retrieve the publishedAssessment. When grading
      //    assessment, StudentScoreListener is called to retrieve the published Assessment.
      
      // itemGradingHash will end up with 
      // (Long publishedItemId, ArrayList itemGradingDatas) and
      // (String "sequence"+itemId, Integer sequence) and
      // (String "items", Long itemscount)
      Map itemGradingHash = new HashMap();
      PublishedAssessmentService pubService = new PublishedAssessmentService();
      AssessmentGradingData ag = null;
      SecureDeliveryServiceAPI secureDelivery = secureDeliveryService;
      boolean isFirstTimeBegin = false;
      StringBuffer eventRef; 
      Event event;

      switch (action){
      case 2: // preview assessment
              setFeedbackMode(delivery);
              break;

      case 3: // Review assessment
              setFeedbackMode(delivery); //this determine if we should gather the itemGrading
              Integer scoringoption = publishedAssessment.getEvaluationModel().getScoringType();
              String assessmentGradingId = ContextUtil.lookupParam("assessmentGradingId");
              
              if (("true").equals(delivery.getFeedback())){
                itemGradingHash = new HashMap();
                if (delivery.getFeedbackComponent().getShowResponse() || delivery.getFeedbackComponent().getShowStudentQuestionScore() ||
                        delivery.getFeedbackComponent().getShowItemLevel())
                	itemGradingHash = gradingService.getSubmitData(id, agent, scoringoption, assessmentGradingId);
                ag = setAssessmentGradingFromItemData(delivery, itemGradingHash, false);
                delivery.setAssessmentGrading(ag);
	      }
              setDisplayByAssessment(delivery);
              //setDeliveryFeedbackOnforEvaluation(delivery);
              //setGraderComment(delivery);
              FeedbackComponent component = new FeedbackComponent();
              AssessmentFeedbackIfc info =  (AssessmentFeedbackIfc) publishedAssessment.getAssessmentFeedback();
              if ( info != null) {
            	  	component.setAssessmentFeedback(info);
              }
              delivery.setFeedbackComponent(component);
              AssessmentGradingData agData = null;
              if (EvaluationModelIfc.LAST_SCORE.equals(scoringoption)){
            	  agData = (AssessmentGradingData) gradingService.getLastSubmittedAssessmentGradingByAgentId(id, agent, assessmentGradingId);
              } else {
            	  agData = (AssessmentGradingData) gradingService.getHighestSubmittedAssessmentGrading(id, agent, assessmentGradingId);
              }
              if (agData == null) {
            	  delivery.setOutcome("reviewAssessmentError");
            	  return;
              }
              log.debug("GraderComments: getComments()" + agData.getComments());
              delivery.setGraderComment(agData.getComments());
              delivery.setAssessmentGradingAttachmentList(agData.getAssessmentGradingAttachmentList());
              delivery.setHasAssessmentGradingAttachment(
            		  agData.getAssessmentGradingAttachmentList() != null && agData.getAssessmentGradingAttachmentList().size() > 0);
              delivery.setAssessmentGradingId(agData.getAssessmentGradingId());
              delivery.setOutcome("takeAssessment");
              delivery.setSecureDeliveryHTMLFragment( "" );
              delivery.setBlockDelivery( false );
              if (secureDelivery.isSecureDeliveryAvaliable(Long.valueOf(id))) {

            	  String moduleId = publishedAssessment.getAssessmentMetaDataByLabel( SecureDeliveryServiceAPI.MODULE_KEY );
            	  if ( moduleId != null && ! SecureDeliveryServiceAPI.NONE_ID.equals( moduleId ) ) {

            		  HttpServletRequest request = (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest();
            		  PhaseStatus status = secureDelivery.validatePhase(moduleId, Phase.ASSESSMENT_REVIEW, publishedAssessment, request );
            		  delivery.setSecureDeliveryHTMLFragment( 
            				  secureDelivery.getHTMLFragment(moduleId, publishedAssessment, request, Phase.ASSESSMENT_REVIEW, status, new ResourceLoader().getLocale() ) );             		 
            		  if ( PhaseStatus.FAILURE == status )  {           			 
                    delivery.setBlockDelivery( true );
                    if (!StringUtils.equals(moduleId, SecureDeliverySeb.MODULE_NAME)) {
                      delivery.setOutcome("secureDeliveryError");
                    } else {
                      delivery.setSebSetup(true);
                    }
                  }
                } else {
                  delivery.setSebSetup(false);
                }
              }

              generateSecureTokenForAssessment(delivery);

              // post event
              eventRef = new StringBuffer("publishedAssessmentId=");
              eventRef.append(delivery.getAssessmentId());
              eventRef.append(", submissionId=");
              eventRef.append(agData.getAssessmentGradingId());
              event = eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_REVIEW, eventRef.toString(), true);
              eventTrackingService.post(event);
              break;
 
      case 4: // Grade assessment
              // If we are navigating to another students submission,
              // we need to get the according gradingId from the bean
              String gradingData = delivery.getNextAssessmentGradingId() != null
                  ? delivery.getNextAssessmentGradingId().toString()
                  : ContextUtil.lookupParam("gradingData");
              delivery.setNextAssessmentGradingId(null);
              itemGradingHash = gradingService.getStudentGradingData(gradingData);
              delivery.setAssessmentGradingId(Long.valueOf(gradingData));
              ag = setAssessmentGradingFromItemData(delivery, itemGradingHash, false);
              delivery.setAssessmentGrading(ag);
              setDisplayByAssessment(delivery);
              setFeedbackMode(delivery);
              setDeliveryFeedbackOnforEvaluation(delivery);
              setGraderComment(delivery);
              break;

      case 1: // Take assessment
      case 5: // Take assessment via url
              log.debug("**** DeliveryActionListener #0");

              if (StringUtils.startsWithAny(actionString, "beginAssessment", "continueAssessment")) {
            	  // #1. check password
            	  if (!delivery.getSettings().getPassword().equals("") && "passwordAccessError".equals(delivery.validatePassword())) {
            		return;
            	  }

            	  // #2. check IP
            	  if (delivery.getSettings().getIpAddresses() != null && !delivery.getSettings().getIpAddresses().isEmpty() && "ipAccessError".equals(delivery.validateIP())) {
            		return;
            	  }

                  // #3. secure delivery START phase
                  if (secureDelivery.isSecureDeliveryAvaliable(Long.valueOf(id))) {
                      String moduleId = publishedAssessment.getAssessmentMetaDataByLabel( SecureDeliveryServiceAPI.MODULE_KEY );
                      if ( moduleId != null && ! SecureDeliveryServiceAPI.NONE_ID.equals( moduleId ) ) {
                          HttpServletRequest request = (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest();
                          PhaseStatus status = secureDelivery.validatePhase(moduleId, Phase.ASSESSMENT_START, publishedAssessment, request );
                          delivery.setSecureDeliveryStatus(status);
                          if ( PhaseStatus.FAILURE == status && !StringUtils.equals(moduleId, SecureDeliverySeb.MODULE_NAME) ) {
                              delivery.setSecureDeliveryHTMLFragment(
                                      secureDelivery.getHTMLFragment(moduleId, publishedAssessment, request, Phase.ASSESSMENT_START, status,
                                              new ResourceLoader().getLocale()));
                              return;
                          }
                      }
                  }
              }

              // (Re)set sebSetup
              delivery.setSebSetup(false);

              populateSubmissionsRemaining(pubService, publishedAssessment, delivery);
              
              // If this is a linear access and user clicks on Show Feedback, we do not
              // get data from db. Use delivery bean instead
              if (delivery.getNavigation().equals("1") && ae != null && "showFeedback".equals(ae.getComponent().getId())) {
            	  log.debug("Do not get data from db if it is linear access and the action is show feedback but...");
            	  log.debug("except file upload and audio questions");
            	  ag = delivery.getAssessmentGrading();
            	  Set itemGradingSet = ag.getItemGradingSet();
            	  Iterator iter = itemGradingSet.iterator();
            	  while (iter.hasNext())
            	  {
            		  ItemGradingData data = (ItemGradingData) iter.next();
            		  List thisone = (List) itemGradingHash.get(data.getPublishedItemId());
            		  if (thisone == null) {
            			  thisone = new ArrayList();
            		  }
            		  thisone.add(data);
            		  itemGradingHash.put(data.getPublishedItemId(), thisone);
            	  }

                  // For file upload and audio questions, adding the corresponding itemGradingData into itemGradingHash and itemGradingSet to display correctly in delivery
                  // this hash compose (itemGradingId, array list of MediaData)
                  Map<Long, List<ItemGradingData>> mediaItemGradingHash = gradingService.getMediaItemGradingHash(ag.getAssessmentGradingId());
                  Set<Map.Entry<Long, List<ItemGradingData>>> set = mediaItemGradingHash.entrySet();
            	  for (Map.Entry<Long, List<ItemGradingData>> me : set) {
            		  Long publishedItemId = me.getKey();
            		  List<ItemGradingData> al = me.getValue();
            		  List itemGradingArray = (List) itemGradingHash.get(publishedItemId);
            		  if (itemGradingArray != null) {
            			  itemGradingArray.addAll(al);
            		  } else {
            			  itemGradingArray = new ArrayList();
            			  itemGradingArray.addAll(al);
            		  }
            		  itemGradingHash.put(publishedItemId, itemGradingArray);
            		  itemGradingSet.addAll(itemGradingArray);
            		  ag.setItemGradingSet(itemGradingSet);
            	  }
              } else {
            	  log.debug("Get data from db otherwise");
                  // this returns a HashMap with (publishedItemId, itemGrading)
                  itemGradingHash = gradingService.getLastItemGradingData(id, agent); //
                  log.debug("**** DeliveryActionListener #1");

                  if (itemGradingHash!=null && itemGradingHash.size()>0){
                	  log.debug("**** DeliveryActionListener #1a");
                	  ag = setAssessmentGradingFromItemData(delivery, itemGradingHash, true);
                	  setAttemptDateIfNull(ag);
                  } else {
                	  ag = gradingService.getLastSavedAssessmentGradingByAgentId(id, agent);
                	  if (ag == null) {
                		  ag = createAssessmentGrading(publishedAssessment);
                		  isFirstTimeBegin = true;
                	  } else {
                		  setAttemptDateIfNull(ag);
                	  }
                  }
                  delivery.setAssessmentGrading(ag);
              }
              log.debug("**** DeliveryAction, itemgrading size="+ag.getItemGradingSet().size());
              delivery.setAssessmentGradingId(delivery.getAssessmentGrading().getAssessmentGradingId());
              
              // ag can't be null beyond this point and must have persisted to DB
              // version 2.1.1 requirement
              setFeedbackMode(delivery);
              
              if (ae != null && ae.getComponent().getId().startsWith("beginAssessment")) {
            	  delivery.setSubmissionFiles(new HashMap());
            	  setTimer(delivery, publishedAssessment, true, isFirstTimeBegin);
            	  setStatus(delivery, pubService, Long.valueOf(id));
            	  
            	  EventLogService eventService = new EventLogService();
                  EventLogFacade eventLogFacade = new EventLogFacade();
                  String agentEid = AgentFacade.getEid();
                  //ONC-3500
                  if(agentEid == null || agentEid.equals("")){
                	  agentEid= "N/A";
                  }
                  //set event log data
                  EventLogData eventLogData = new EventLogData();
                  eventLogData.setAssessmentId(Long.valueOf(id));
                  eventLogData.setProcessId(delivery.getAssessmentGradingId());
                  eventLogData.setStartDate(new Date());
                  eventLogData.setTitle(formattedText.convertFormattedTextToPlaintext(publishedAssessment.getTitle()));
                  eventLogData.setUserEid(agentEid); 
                  String site_id = AgentFacade.getCurrentSiteId();
                  //take assessment via url
                  if(site_id == null) {
                      PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
                      site_id = publishedAssessmentService.getPublishedAssessmentOwner(Long.valueOf(delivery.getAssessmentId()));
                  }
                  eventLogData.setSiteId(site_id);
                  eventLogData.setErrorMsg("no_submission_user_no_submit");
                  eventLogData.setEndDate(null);
                  eventLogData.setEclipseTime(null);
                  				  
                  String thisIp = ( (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest()).getRemoteAddr();
                  eventLogData.setIpAddress(thisIp);
				  					  
                  eventLogFacade.setData(eventLogData);
                  eventService.saveOrUpdateEventLog(eventLogFacade);           	  
                  
            	  if (action == DeliveryBean.TAKE_ASSESSMENT) {
            		  eventRef = new StringBuffer("publishedAssessmentId=");
            		  eventRef.append(delivery.getAssessmentId());
            		  eventRef.append(", agentId=");
            		  eventRef.append(getAgentString());
            		  if (delivery.isTimeRunning()) {
            			  eventRef.append(", elapsed=");
            			  eventRef.append(delivery.getTimeElapse());
            			  eventRef.append(", remaining=");
            			  int timeRemaining = Integer.parseInt(delivery.getTimeLimit()) - Integer.parseInt(delivery.getTimeElapse());
            			  eventRef.append(timeRemaining);
            		  }
            		  
                      event = eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_TAKE,
                              "siteId=" + site_id + ", " + eventRef.toString(), site_id, true, 0, SamigoLRSStatements.getStatementForTakeAssessment(delivery.getAssessmentTitle(), delivery.isPastDue(), publishedAssessment.getReleaseTo(), false));
                      eventTrackingService.post(event);
            	  } else if (action == DeliveryBean.TAKE_ASSESSMENT_VIA_URL) {
            		  eventRef = new StringBuffer("publishedAssessmentId=");
            		  eventRef.append(delivery.getAssessmentId());
            		  eventRef.append(", agentId=");
            		  eventRef.append(getAgentString());
            		  if (delivery.isTimeRunning()) {
            			  eventRef.append(", elapsed=");
            			  eventRef.append(delivery.getTimeElapse());
            			  eventRef.append(", remaining=");
            			  int timeRemaining = Integer.parseInt(delivery.getTimeLimit()) - Integer.parseInt(delivery.getTimeElapse());
            			  eventRef.append(timeRemaining);
            		  }
                      event = eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_TAKE_VIAURL,
                                "siteId=" + site_id + ", " + eventRef.toString(), site_id, true, NotificationService.NOTI_REQUIRED, SamigoLRSStatements.getStatementForTakeAssessment(delivery.getAssessmentTitle(), delivery.isPastDue(), publishedAssessment.getReleaseTo(), true));
                      eventTrackingService.post(event);
            	  }
              } else {
            	  setTimer(delivery, publishedAssessment, false, false);
              }

              if (ae != null && ae.getComponent().getId().startsWith("continueAssessment")) {
                  String site_id = AgentFacade.getCurrentSiteId();
                  //take assessment via url
                  if(site_id == null) {
                      PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
                      site_id = publishedAssessmentService.getPublishedAssessmentOwner(Long.valueOf(delivery.getAssessmentId()));
                  }
            	  eventRef = new StringBuffer("publishedAssessmentId=");
            	  eventRef.append(delivery.getAssessmentId());
            	  eventRef.append(", agentId=");
            	  eventRef.append(getAgentString());
            	  if (delivery.isTimeRunning()) {
            		  eventRef.append(", elapsed=");
            		  eventRef.append(delivery.getTimeElapse());
            		  eventRef.append(", remaining=");
            		  int timeRemaining = Integer.parseInt(delivery.getTimeLimit()) - Integer.parseInt(delivery.getTimeElapse());
            		  eventRef.append(timeRemaining);
            	  }
                  event = eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_RESUME,
                                "siteId=" + site_id + ", " + eventRef.toString(), site_id, true, NotificationService.NOTI_REQUIRED);
                  eventTrackingService.post(event);
              }
              
              // extend session time out
              SessionUtil.setSessionTimeout(FacesContext.getCurrentInstance(), delivery, true);
              log.debug("****Set begin time " + delivery.getBeginTime());
              log.debug("****Set elapsed time " + delivery.getTimeElapse());

              generateSecureTokenForAssessment(delivery);

              break;

      default: break;
      }

      // overload itemGradingHash with the sequence in case renumbering is turned off.
      overloadItemData(delivery, itemGradingHash, publishedAssessment);

      // get table of contents
      Map<Long, AnswerIfc> publishedAnswerHash = pubService.preparePublishedAnswerHash(publishedAssessment);
      delivery.setTableOfContents(getContents(publishedAssessment, itemGradingHash, delivery, publishedAnswerHash));
      // get current page contents
      log.debug("**** resetPageContents="+this.resetPageContents);
      // If it comes from Show Feedback link clicks, call getShowFeedbackPageContents() to 
      // reset the partIndex and questionIndex (the last part of SAK-5750)
      if (this.resetPageContents){
        if (ae != null && ae.getComponent().getId().equals("showFeedback")) {
          delivery.setPageContents(getShowFeedbackPageContents(publishedAssessment, delivery, itemGradingHash, publishedAnswerHash));
        } else {
    	  delivery.setPageContents(getPageContents(publishedAssessment, delivery, itemGradingHash, publishedAnswerHash));
        }
      }
    } catch (RuntimeException e) {
    	DeliveryBean delivery = (DeliveryBean) ContextUtil.lookupBean("delivery");
    	String id = getPublishedAssessmentId(delivery);
    	String agentEid = AgentFacade.getEid();
    	if(agentEid == null || agentEid.equals("")) {
    		agentEid= "N/A";
    	}

    	PublishedAssessmentFacade publishedAssessment = getPublishedAssessment(delivery, id);

    	EventLogService eventService = new EventLogService();
    	EventLogFacade eventLogFacade = new EventLogFacade();
    	EventLogData eventLogData = null;

        if (delivery.getAssessmentGradingId() == null) {
                // Probably an assessment preview
                log.warn("No assessmentGradingId available for preview or delivery: this failure will not be recorded in the T&Q event log");
                throw e;
        }

    	List eventLogDataList = eventService.getEventLogData(delivery.getAssessmentGradingId());
    	if(eventLogDataList != null && eventLogDataList.size() > 0) {
    		eventLogData= (EventLogData) eventLogDataList.get(0);
    		eventLogData.setErrorMsg("error_begin");
    	} else {
    		eventLogData = new EventLogData();
    		eventLogData.setErrorMsg("error_begin");
    		eventLogData.setAssessmentId(Long.valueOf(id));
    		eventLogData.setProcessId(delivery.getAssessmentGradingId());
    		eventLogData.setStartDate(new Date());
            eventLogData.setTitle(formattedText.convertFormattedTextToPlaintext(publishedAssessment.getTitle()));
    		eventLogData.setUserEid(agentEid); 
    		String site_id =AgentFacade.getCurrentSiteId();
    		//take assessment via url
    		if(site_id == null) {
    			PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
    			site_id = publishedAssessmentService.getPublishedAssessmentOwner(Long.valueOf(delivery.getAssessmentId()));
    		}
    		eventLogData.setSiteId(site_id);
    		eventLogData.setEndDate(null);
    		eventLogData.setEclipseTime(null);
    	}
    			
    	String thisIp = ( (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest()).getRemoteAddr();
    	eventLogData.setIpAddress(thisIp);
				
        eventLogFacade.setData(eventLogData);
    	eventService.saveOrUpdateEventLog(eventLogFacade);
    	throw e;
    }

  }
  
  private void generateSecureTokenForAssessment(DeliveryBean delivery) {
    // SAK-45537 - Generate a secure token valid only for this exam, site and session.
    try {
      if (StringUtils.isBlank(delivery.getSecureToken())) {
        // Set token validity for the time limit of the exam, if there's no limit make it available for 2 hours.
        int timeRemaining = Integer.parseInt(delivery.getTimeLimit()) - Integer.parseInt(delivery.getTimeElapse());
        int tokenValiditySeconds = timeRemaining > 0 ? timeRemaining : 7200;
        log.debug("Generating secured token for attachments valid for {} seconds.....", tokenValiditySeconds);
        String localDateTime = LocalDateTime.now().plusSeconds(tokenValiditySeconds).toString();
        String sessionId = sessionManager.getCurrentSession().getId();
        String secureTokenString = sessionId+"|"+localDateTime;
        String secureToken = URLEncoder.encode(encryptionUtilityService.encrypt(secureTokenString), StandardCharsets.UTF_8.name());
        delivery.setSecureToken(secureToken);
      }
    } catch (Exception ex) {
      log.warn("Cannot generate secured token for assessment {}: {}", delivery.getAssessmentId(), ex.getMessage());
    }
  }
  
  /**
   * Look up item grading data and set assesment grading data from it or,
   * if there is none set null if setNullOK.
   * @param delivery the delivery bean
   * @param itemGradingHash the itemGradingHash hash map
   * @param setNullOK if there is none set null if true
   */
  protected AssessmentGradingData setAssessmentGradingFromItemData(DeliveryBean delivery, Map itemGradingHash, boolean setNullOK)
  {
    AssessmentGradingData agrading = null;
    Iterator keys = itemGradingHash.keySet().iterator();
    // for each publishedItem, looks like we are getting the 1st itemGradingData
    GradingService gradingService = new GradingService();
    if (keys.hasNext()) 
    {
      ItemGradingData igd = (ItemGradingData) ( (List) itemGradingHash.get(
        keys.next())).toArray()[0];
      AssessmentGradingData agd = gradingService.load(igd.getAssessmentGradingId().toString(), false);
      agd.setItemGradingSet(gradingService.getItemGradingSet(agd.getAssessmentGradingId().toString()));
      if (!agd.getForGrade().booleanValue()){
        log.debug("setAssessmentGradingFromItemData agd.getTimeElapsed(): " + agd.getTimeElapsed());
        log.debug("setAssessmentGradingFromItemData delivery.getTimeElapse(): " + delivery.getTimeElapse());
        agrading = agd;
      } else{ // if assessmentGradingData has been submitted for grade, then
    // we need to reset delivery.assessmentGrading - a problem review from fixing SAK-1781
        if (setNullOK) agrading=null;
      }
    } else {
      if (setNullOK) agrading=null;
    }
    return agrading;
  }

  /**
   * Put the setShows on.
   * @param delivery the delivery bean
   */
  private void setDeliveryFeedbackOnforEvaluation(DeliveryBean delivery)
  {
	  if (delivery.getFeedbackComponent() == null)
	  {
		  delivery.setFeedbackComponent(new FeedbackComponent());
	  }
	  delivery.getFeedbackComponent().setShowCorrectResponse(true);
	  delivery.getFeedbackComponent().setShowGraderComment(true);
	  delivery.getFeedbackComponent().setShowItemLevel(true);
	  delivery.getFeedbackComponent().setShowQuestion(true);
	  delivery.getFeedbackComponent().setShowResponse(true);
	  delivery.getFeedbackComponent().setShowSelectionLevel(true);
	  delivery.getFeedbackComponent().setShowStats(true);
	  delivery.getFeedbackComponent().setShowStudentScore(true);
	  delivery.getFeedbackComponent().setShowStudentQuestionScore(true);


  }

  /**
   * Sets the delivery bean to the right place when navigating from TOC
   * @param delivery
   * @throws java.lang.NumberFormatException
   */
  private void goToRightQuestionFromTOC(DeliveryBean delivery) throws
    NumberFormatException
  {
    if (ContextUtil.lookupParam("partnumber") != null &&
          !ContextUtil.lookupParam("partnumber").trim().equals("") && 
            !ContextUtil.lookupParam("partnumber").trim().equals("null") &&
          ContextUtil.lookupParam("questionnumber") != null &&
          !ContextUtil.lookupParam("questionnumber").trim().equals("") &&
            !ContextUtil.lookupParam("questionnumber").trim().equals("null"))
    {
        delivery.setPartIndex(Integer.valueOf
                (ContextUtil.lookupParam("partnumber")).intValue() - 1);
        delivery.setQuestionIndex(Integer.valueOf
                (ContextUtil.lookupParam("questionnumber")).intValue() - 1);
    }
  }

  /**
   * Gets a table of contents bean
   * @param publishedAssessment the published assessment
   * @return
   */
  protected ContentsDeliveryBean getContents(PublishedAssessmentFacade
                                           publishedAssessment,
                                           Map itemGradingHash,
                                           DeliveryBean delivery,
                                           Map publishedAnswerHash)
  {
    ContentsDeliveryBean contents = new ContentsDeliveryBean();
    double currentScore = 0;
    double maxScore = 0;

    // get parts
    List partSet = publishedAssessment.getSectionArraySorted();
    Iterator iter = partSet.iterator();
    List partsContents = new ArrayList();
    while (iter.hasNext())
    {
      SectionContentsBean partBean = getPartBean( (SectionDataIfc) iter.next(),
                                                 itemGradingHash, delivery,
                                                 publishedAnswerHash);
      partBean.setNumParts(Integer.toString(partSet.size()));
      currentScore += partBean.getPoints();
      maxScore += partBean.getMaxPoints();
      partsContents.add(partBean);
    }

    contents.setCurrentScore(currentScore);
    contents.setMaxScore(maxScore);
    contents.setPartsContents(partsContents);
    return contents;
  }

  /**
   * Gets a contents bean for the current page.
   * Really, just a wrapper utility to delegate to whichever
   * method handles the format being used.
   *
   * @todo these should actually take a copy of contents and filter it
   * for the page unstead of doing a recompute, which is less efficient
   * @param publishedAssessment the published assessment
   * @return
   */
  public ContentsDeliveryBean getPageContents(
    PublishedAssessmentFacade publishedAssessment,
    DeliveryBean delivery, Map itemGradingHash, Map publishedAnswerHash)
  {

    if (delivery.getSettings().isFormatByAssessment())
    {
      return getPageContentsByAssessment(publishedAssessment, itemGradingHash,
                                         delivery, publishedAnswerHash);
    }

    int itemIndex = delivery.getQuestionIndex();
    int sectionIndex = delivery.getPartIndex();

    if (delivery.getSettings().isFormatByPart())
    {
      return getPageContentsByPart(publishedAssessment, itemIndex, sectionIndex,
                                   itemGradingHash, delivery, publishedAnswerHash);
    }
    else if (delivery.getSettings().isFormatByQuestion())
    {
      return getPageContentsByQuestion(publishedAssessment, itemIndex,
                                       sectionIndex, itemGradingHash, delivery, publishedAnswerHash);
    }

    // default... ...shouldn't get here :O
    log.warn("delivery.getSettings().isFormatBy... is NOT set!");
    return getPageContentsByAssessment(publishedAssessment, itemGradingHash, 
                                       delivery, publishedAnswerHash);

  }

  void showFeedbackOnCurrentPage(DeliveryBean delivery, Map<Long, List<ItemGradingData>> answers) {
    Map publishedAnswers = delivery.getPublishedAnswerHash();
    for (SectionContentsBean part : delivery.getPageContents().getPartsContents()) {
      for (ItemContentsBean question : part.getItemContents()) {
        ItemContentsBean feedback = getQuestionBean(question.getItemData(), answers, delivery, publishedAnswers);
        question.setPoints(feedback.getExactPoints());
        question.setFeedback(feedback.getFeedback());
        question.setFeedbackValue(feedback.getFeedbackValue());
        question.setKey(feedback.getKey());
        question.setCalculatedQuestionAnswer(feedback.getCalculatedQuestionAnswer());

        // The current inputs remain bound to the editable answer records.
        copyAnswerFeedback(question.getAnswers(), feedback.getAnswers(), (current, graded) -> {
          if (current instanceof SelectionBean selection && graded instanceof SelectionBean gradedSelection) {
            selection.setFeedback(gradedSelection.getFeedback());
          } else if (current instanceof SelectItem option && graded instanceof SelectItem gradedOption) {
            option.setDescription(gradedOption.getDescription());
          }
        });
        copyAnswerFeedback(question.getFibArray(), feedback.getFibArray(),
            (current, graded) -> current.setIsCorrect(graded.getIsCorrect()));
        copyAnswerFeedback(question.getFinArray(), feedback.getFinArray(),
            (current, graded) -> current.setIsCorrect(graded.getIsCorrect()));
        copyAnswerFeedback(question.getMatchingArray(), feedback.getMatchingArray(), this::copyMatchingFeedback);
      }
    }
  }

  private <T> void copyAnswerFeedback(List<T> current, List<T> graded, BiConsumer<T, T> copyFeedback) {
    if (current != null && graded != null) {
      for (int i = 0; i < Math.min(current.size(), graded.size()); i++) {
        copyFeedback.accept(current.get(i), graded.get(i));
      }
    }
  }

  private void copyMatchingFeedback(MatchingEntry current, MatchingEntry graded) {
    if (current instanceof MatchingBean match && graded instanceof MatchingBean gradedMatch) {
      match.setFeedback(gradedMatch.getFeedback());
      if (!match.getIsDistractor()) {
        match.setIsCorrect(gradedMatch.getIsCorrect());
      }
    } else if (current instanceof ImageMapQuestionBean image && graded instanceof ImageMapQuestionBean gradedImage) {
      image.setIsCorrect(gradedImage.getIsCorrect());
    }
  }

  /**
   * Rebuild the feedback page from the first question in the current part or assessment.
   */
  public ContentsDeliveryBean getShowFeedbackPageContents(
    PublishedAssessmentFacade publishedAssessment,
    DeliveryBean delivery, Map itemGradingHash, Map publishedAnswerHash)
  {
    
    if (delivery.getSettings().isFormatByAssessment())
    { 
      delivery.setPartIndex(0);	
      delivery.setQuestionIndex(0);
      return getPageContentsByAssessment(publishedAssessment, itemGradingHash,
                                         delivery, publishedAnswerHash);
    }
    if (delivery.getSettings().isFormatByPart())
    {
      delivery.setQuestionIndex(0);
      return getPageContentsByPart(publishedAssessment, delivery.getQuestionIndex(), delivery.getPartIndex(),
                                   itemGradingHash, delivery, publishedAnswerHash);
    }
    else if (delivery.getSettings().isFormatByQuestion())
    {
      return getPageContentsByQuestion(publishedAssessment, delivery.getQuestionIndex(),
    		  delivery.getPartIndex(), itemGradingHash, delivery, publishedAnswerHash);
    }

    // default... ...shouldn't get here :O
    log.warn("delivery.getSettings().isFormatBy... is NOT set!");
    delivery.setPartIndex(0);	
    delivery.setQuestionIndex(0);
    return getPageContentsByAssessment(publishedAssessment, itemGradingHash, 
                                       delivery, publishedAnswerHash);
  }
  /**
   * Gets a contents bean for the current page if is format by assessment.
   *
   * @param publishedAssessment the published assessment
   * @return ContentsDeliveryBean for page
   */
  private ContentsDeliveryBean getPageContentsByAssessment(
    PublishedAssessmentFacade publishedAssessment, Map itemGradingHash,
    DeliveryBean delivery, Map publishedAnswerHash)
  {
    ContentsDeliveryBean contents = new ContentsDeliveryBean();
    double currentScore = 0;
    double maxScore = 0;

    // get parts
    List partSet = publishedAssessment.getSectionArraySorted();
    Iterator iter = partSet.iterator();
    List partsContents = new ArrayList();
    while (iter.hasNext())
    {
      SectionContentsBean partBean = getPartBean( (SectionDataIfc) iter.next(),
                                                 itemGradingHash, delivery,
                                                 publishedAnswerHash);
      partBean.setNumParts(Integer.toString(partSet.size()));
      if (partBean.getItemContentsSize().equals("0")) {
    	  log.debug("getPageContentsByAssessment(): no question");
    	  partBean.setNoQuestions(true);
      }
      currentScore += partBean.getPoints();
      maxScore += partBean.getMaxPoints();
      partsContents.add(partBean);
    }

    delivery.setPrevious(false);
    delivery.setContinue(false);
    contents.setCurrentScore(currentScore);
    contents.setMaxScore(maxScore);
    contents.setPartsContents(partsContents);
    contents.setShowStudentScore(delivery.isShowStudentScore());
    return contents;
  }

  /**
   * Gets a contents bean for the current page if is format by part.
   *
   * @param publishedAssessment the published assessment
   * @param itemIndex zero based item offset in part
   * @param sectionIndex zero based section offset in assessment
   * @return ContentsDeliveryBean for page
   */
  private ContentsDeliveryBean getPageContentsByPart(
    PublishedAssessmentFacade publishedAssessment,
    int itemIndex, int sectionIndex, Map itemGradingHash,
    DeliveryBean delivery, Map publishedAnswerHash)
  {
    ContentsDeliveryBean contents = new ContentsDeliveryBean();
    double currentScore = 0;
    double maxScore = 0;
    int sectionCount = 0;

    // get parts
    List partSet = publishedAssessment.getSectionArraySorted();
    Iterator iter = partSet.iterator();
    List partsContents = new ArrayList();
    while (iter.hasNext())
    {
      SectionContentsBean partBean = getPartBean( (SectionDataIfc) iter.next(),
                                                 itemGradingHash, delivery,
                                                 publishedAnswerHash);
      partBean.setNumParts(Integer.toString(partSet.size()));
      if (partBean.getItemContentsSize().equals("0")) {
    	  log.debug("getPageContentsByPart(): no question");
    	  partBean.setNoQuestions(true);
      }
      currentScore += partBean.getPoints();
      maxScore += partBean.getMaxPoints();
      if (sectionCount++ == sectionIndex) {
        partsContents.add(partBean);
        if (iter.hasNext()) {
          delivery.setContinue(true);
        } else {
          delivery.setContinue(false);
        }
        if (sectionCount > 1) {
          delivery.setPrevious(true);
        } else {
          delivery.setPrevious(false);
        }
      }
    }

    delivery.setNextEnabled(true);
    contents.setCurrentScore(currentScore);
    contents.setMaxScore(maxScore);
    contents.setPartsContents(partsContents);
    contents.setShowStudentScore(delivery.isShowStudentScore());
    return contents;
  }

  /**
   * Gets a contents bean for the current page if is format by question.
   *
   * @param publishedAssessment the published assessment
   * @param itemIndex zero based item offset in part
   * @param sectionIndex zero based section offset in assessment
   * @return ContentsDeliveryBean for page
   */
  private ContentsDeliveryBean getPageContentsByQuestion(
    PublishedAssessmentFacade publishedAssessment,
    int itemIndex, int sectionIndex, Map itemGradingHash,
    DeliveryBean delivery, Map publishedAnswerHash)
  {
    ContentsDeliveryBean contents = new ContentsDeliveryBean();
    double currentScore = 0;
    double maxScore = 0;
    int sectionCount = 0;
    int questionCount = 0; // This is to increment the part if we run
    // out of questions
    // get parts
    List partSet = publishedAssessment.getSectionArraySorted();
    Iterator iter = partSet.iterator();
    List partsContents = new ArrayList();
    if (itemIndex < 0)
    {
      sectionIndex--;
      delivery.setPartIndex(sectionIndex);
    }
    while (iter.hasNext()) // has next part
    {
      SectionDataIfc secFacade = (SectionDataIfc) iter.next();
      SectionContentsBean partBean = getPartBean(secFacade, itemGradingHash, delivery, 
                                                 publishedAnswerHash);
      partBean.setNumParts(Integer.toString(partSet.size()));
      currentScore += partBean.getPoints();
      maxScore += partBean.getMaxPoints();

      //questionCount = secFacade.getItemSet().size();
      // need to  get ItemArraySort, insteand of getItemSet, to return corr number for random draw parts
      List<ItemDataIfc> itemlist = secFacade.getItemArray();
      long seed = getSeed(secFacade, delivery, (long) AgentFacade.getAgentString().hashCode());

      // adding fixed questions
      List<ItemDataIfc> sortedlist = itemlist.stream()
          .filter(item -> ((PublishedItemData) item).getIsFixed())
          .collect(Collectors.toList());

       // removing isFixed questions from itemlist
      itemlist.removeIf(item -> ((PublishedItemData) item).getIsFixed());

      // getting all hashes from the sortedlist
      List<String> distinctHashValues = sortedlist.stream()
          .filter(item -> item instanceof PublishedItemData)
          .map(item -> ((PublishedItemData) item).getHash())
          .distinct()
          .collect(Collectors.toList());

      // removing from itemlist if there are hashes repeated -> avoid fixed questions on the random draw
      itemlist.removeIf(item -> item instanceof PublishedItemData &&
                                distinctHashValues.stream().anyMatch(hash -> hash.equals(item.getHash())));

      // adding randow draw
      sortedlist.addAll(getItemArraySortedWithRandom(secFacade, itemlist, seed));
      questionCount = sortedlist.size();

      if ((delivery.isNoQuestions() || questionCount != 0) && itemIndex > (questionCount - 1) && sectionCount == sectionIndex) {
        sectionIndex++;
        delivery.setPartIndex(sectionIndex);
        itemIndex = 0;
        delivery.setQuestionIndex(itemIndex);
        delivery.setNoQuestions(false);
      }
      if (itemIndex < 0 && sectionCount == sectionIndex) {
        itemIndex = questionCount - 1;
        delivery.setQuestionIndex(itemIndex);
      }

      if (sectionCount++ == sectionIndex) {
   		SectionContentsBean partBeanWithQuestion = 
     			this.getPartBeanWithOneQuestion(secFacade, itemIndex, itemGradingHash,
     					delivery, publishedAnswerHash);
      	partBeanWithQuestion.setNumParts(Integer.toString(partSet.size()));
      	partsContents.add(partBeanWithQuestion);
      	
      	if (questionCount == 0) {
      		partBeanWithQuestion.setNoQuestions(true);
      		delivery.setNoQuestions(true);
      	} else {
      		partBeanWithQuestion.setNoQuestions(false);
      		delivery.setNoQuestions(false);
      	}
      	
        if (iter.hasNext() || itemIndex < (questionCount - 1)) {
          delivery.setContinue(true);
        } else {
          delivery.setContinue(false);
        }
        if (itemIndex > 0 || sectionIndex > 0) {
          delivery.setPrevious(true);
        } else {
          delivery.setPrevious(false);
        }
        //linear access
        if (DeliveryBean.LINEAR_ACCESS.equals(delivery.getNavigation())) {
          delivery.setNextEnabled(partBeanWithQuestion.getEnabled() >= 0);
        } else { //non-linear access
          delivery.setNextEnabled(true);
        }
      }
    }

    contents.setCurrentScore(currentScore);
    contents.setMaxScore(maxScore);
    contents.setPartsContents(partsContents);
    contents.setShowStudentScore(delivery.isShowStudentScore());
    return contents;
  }

  /**
     * Populate a SectionContentsBean properties and populate with ItemContentsBean
   * @param part this section
   * @return
   */
  private SectionContentsBean getPartBean(SectionDataIfc part, Map itemGradingHash,
                                          DeliveryBean delivery, Map publishedAnswerHash)
  {
    double maxPoints = 0;
    double points = 0;
    int unansweredQuestions = 0;

    //SectionContentsBean sec = new SectionContentsBean();
    //sec.setSectionId(part.getSectionId().toString()); 
    // daisy change to use this existing constructor instead 11/09/05
    SectionContentsBean sec = new SectionContentsBean(part);

    List<ItemDataIfc> itemlist = part.getItemArray();

    // adding fixed questions
    List<ItemDataIfc> itemSet = itemlist.stream()
        .filter(item -> ((PublishedItemData) item).getIsFixed())
        .collect(Collectors.toList());

    // removing isFixed questions from itemlist
    itemlist.removeIf(item -> ((PublishedItemData) item).getIsFixed());

    // getting all hashes from the sortedlist
    List<String> distinctHashValues = itemSet.stream()
        .filter(item -> item instanceof PublishedItemData)
        .map(item -> ((PublishedItemData) item).getHash())
        .distinct()
        .collect(Collectors.toList());

    // removing from itemlist if there are hashes repeated -> avoid fixed questions on the random draw
    itemlist.removeIf(item -> item instanceof PublishedItemData &&
                              distinctHashValues.stream().anyMatch(hash -> hash.equals(item.getHash())));

    long seed = 0;
    if (delivery.getActionMode()==DeliveryBean.GRADE_ASSESSMENT) {
      StudentScoresBean studentscorebean = (StudentScoresBean) ContextUtil.lookupBean("studentScores");
      seed = getSeed(part, delivery, (long) studentscorebean.getStudentId().hashCode());
    } else {
      seed = getSeed(part, delivery, (long) AgentFacade.getAgentString().hashCode());
    }

    // adding randow draw
    itemSet.addAll(getItemArraySortedWithRandom(part, itemlist, seed));

    // i think this is already set by new SectionContentsBean(part) - daisyf
    sec.setQuestions(itemSet.size()); 

    if (delivery.getSettings().getItemNumbering().equals
        (AssessmentAccessControl.RESTART_NUMBERING_BY_PART.toString()))
    {
      sec.setNumbering(itemSet.size());
    } else {
      sec.setNumbering( ( (Long) itemGradingHash.get("items")).intValue());
    }

    sec.setText(part.getTitle());
    sec.setDescription(part.getDescription());

    // i think these are already set by new SectionContentsBean(part) - daisyf
    sec.setNumber("" + part.getSequence());
    sec.setMetaData(part);

    List<ItemContentsBean> itemContents = new ArrayList<>();
    int i = 0;
    for (ItemDataIfc thisItem : itemSet)
    {
      ItemContentsBean itemBean = getQuestionBean(thisItem, itemGradingHash, delivery, publishedAnswerHash);

      // Deal with numbering
      itemBean.setNumber(++i);
      if (delivery.getSettings().getItemNumbering().equals(AssessmentAccessControl.RESTART_NUMBERING_BY_PART.toString())) {
        itemBean.setSequence(Integer.toString(itemBean.getNumber()));
      } else {
        itemBean.setSequence( ( (Integer) itemGradingHash.get("sequence" + thisItem.getItemId().toString())).toString());
      }

      // scoring
      maxPoints += itemBean.getItemData().getIsExtraCredit() ? 0 : itemBean.getMaxPoints();
      points += itemBean.getExactPoints();
      itemBean.setShowStudentScore(delivery.isShowStudentScore());
      itemBean.setShowStudentQuestionScore(delivery.isShowStudentQuestionScore());

      if (itemBean.isUnanswered())
      {
        unansweredQuestions++;
      }
      itemContents.add(itemBean);
    }

    // scoring information
    sec.setMaxPoints(maxPoints);
    sec.setPoints(points);
    sec.setShowStudentQuestionScore(delivery.isShowStudentQuestionScore());
    sec.setUnansweredQuestions(unansweredQuestions);
    sec.setItemContents(itemContents);
    sec.setAttachmentList(part.getSectionAttachmentList());

    GradingService gs = new GradingService();
    sec.setSectionGradingData(gs.getSectionGradingData(delivery.getAssessmentGradingId(), Long.parseLong(sec.getSectionId()), AgentFacade.getAgentString()));

    return sec;
  }

  /**
   * Populate a SectionContentsBean properties and populate with ItemContentsBean
   * @param part this section
   * @return
   */
  private SectionContentsBean getPartBeanWithOneQuestion(
    SectionDataIfc part, int itemIndex, Map itemGradingHash,
    DeliveryBean delivery, Map publishedAnswerHash)
  {
    double maxPoints = 0;
    double points = 0;
    int unansweredQuestions = 0;
    int itemCount = 0;

    //SectionContentsBean sec = new SectionContentsBean();
    SectionContentsBean sec = new SectionContentsBean(part);
    List<ItemDataIfc> itemlist = part.getItemArray();
    long seed = getSeed(part, delivery, (long) AgentFacade.getAgentString().hashCode());

    // adding fixed questions
    List<ItemDataIfc> itemSet = itemlist.stream()
        .filter(item -> ((PublishedItemData) item).getIsFixed())
        .collect(Collectors.toList());

    // removing isFixed questions from itemlist
    itemlist.removeIf(item -> ((PublishedItemData) item).getIsFixed());

    // getting all hashes from the sortedlist
    List<String> distinctHashValues = itemSet.stream()
        .filter(item -> item instanceof PublishedItemData)
        .map(item -> ((PublishedItemData) item).getHash())
        .distinct()
        .collect(Collectors.toList());

    // removing from itemlist if there are hashes repeated -> avoid fixed questions on the random draw
    itemlist.removeIf(item -> item instanceof PublishedItemData &&
                              distinctHashValues.stream().anyMatch(hash -> hash.equals(item.getHash())));

    // adding randow draw
    itemSet.addAll(getItemArraySortedWithRandom(part, itemlist, seed));

    sec.setQuestions(itemSet.size());

    if (delivery.getSettings().getItemNumbering().equals
        (AssessmentAccessControl.RESTART_NUMBERING_BY_PART.toString()))
    {
      sec.setNumbering(itemSet.size());
    }
    else
    {
      sec.setNumbering( ( (Long) itemGradingHash.get("items")).intValue());
    }

    sec.setText(part.getTitle());
    sec.setDescription(part.getDescription());
    sec.setNumber("" + part.getSequence());

    // get items
    Iterator iter = itemSet.iterator();
    List itemContents = new ArrayList();
    int i = 0;
    while (iter.hasNext())
    {
      ItemDataIfc thisitem = (ItemDataIfc) iter.next();
      ItemContentsBean itemBean = getQuestionBean(thisitem, itemGradingHash,
                                                  delivery, publishedAnswerHash);

      // Numbering
      itemBean.setNumber(++i);
      if (delivery.getSettings().getItemNumbering().equals
          (AssessmentAccessControl.RESTART_NUMBERING_BY_PART.toString()))
      {
        itemBean.setSequence(Integer.toString(itemBean.getNumber()));
      }
      else
      {
        itemBean.setSequence( ( (Integer) itemGradingHash.get("sequence" +
          thisitem.getItemId().toString())).toString());
      }

      // scoring
      maxPoints += itemBean.getItemData().getIsExtraCredit() ? 0 : itemBean.getMaxPoints();
      points += itemBean.getExactPoints();
      itemBean.setShowStudentScore(delivery.isShowStudentScore());
      itemBean.setShowStudentQuestionScore(delivery.isShowStudentQuestionScore());

      if (itemBean.isUnanswered())
      {
        unansweredQuestions++;
      }
      if (itemCount++ == itemIndex)
      {
        itemContents.add(itemBean);
      }
    }

    // scoring information
    sec.setMaxPoints(maxPoints);
    sec.setPoints(points);
    sec.setShowStudentQuestionScore(delivery.isShowStudentQuestionScore());
    sec.setUnansweredQuestions(unansweredQuestions);
    sec.setItemContents(itemContents);

    GradingService gs = new GradingService();
    sec.setSectionGradingData(gs.getSectionGradingData(delivery.getAssessmentGradingId(), Long.parseLong(sec.getSectionId()), AgentFacade.getAgentString()));

    return sec;
  }

  /**
   * populate a single ItemContentsBean from an item for delivery
   * @param item  an Item
   * @return
   */
  private ItemContentsBean getQuestionBean(ItemDataIfc item, Map itemGradingHash,
                                           DeliveryBean delivery, Map publishedAnswerHash)
  {
    ItemContentsBean itemBean = new ItemContentsBean();
    itemBean.setItemData(item);
    itemBean.setMaxPoints(item.getScore().doubleValue());
    itemBean.setPoints( (double) 0);

    // update maxNumAttempts for audio
    if (item.getTriesAllowed() != null)
    {
      itemBean.setTriesAllowed(item.getTriesAllowed());
    }

    // save timeallowed for audio recording
    if (item.getDuration() != null)
    {
      itemBean.setDuration(item.getDuration());
    }

    itemBean.setItemGradingDataArray
      ( (List) itemGradingHash.get(item.getItemId()));

    if (itemBean.getItemGradingDataArray().size() > 0) {
    	itemBean.setItemGradingIdForFilePicker(((ItemGradingData) itemBean.getItemGradingDataArray().get(0)).getItemGradingId());
    }
    // Set comments and points
    Iterator i = itemBean.getItemGradingDataArray().iterator();
    List<ItemGradingAttachment> itemGradingAttachmentList = new ArrayList<>();
    while (i.hasNext())
    {
      ItemGradingData data = (ItemGradingData) i.next();
      // All itemgradingdata comments for the same item are identical <- u sure? daisyf
      itemBean.setGradingComment(data.getComments());
      if (data.getAutoScore() != null)
      {
        itemBean.setPoints(itemBean.getExactPoints() +
                           data.getAutoScore().doubleValue());
      }
      // set attempts remaining for audio, there is only one itemGradingData
      // per question in this case  
      if (data.getAttemptsRemaining() !=null ){
        itemBean.setAttemptsRemaining(data.getAttemptsRemaining());
      }
      
      // set the itemGradingAttachment only for Review and Grading flows because itemGradingAttachment 
      // can exist in these two flows only (grader can only enter comments for submitted assessments) 
      if (delivery.getActionMode() == 3 || delivery.getActionMode() == 4) {
          itemGradingAttachmentList.addAll(data.getItemGradingAttachmentSet());
      }
      else {
    	  itemGradingAttachmentList.addAll(new ArrayList<ItemGradingAttachment>());
      }
      //itemBean.setItemGradingAttachmentList(data.getItemGradingAttachmentList());
    }
    
    //If the value close enough to the maximum value just set it to the maximum value (precision issue)
    if (Precision.equals(itemBean.getExactPoints(),itemBean.getMaxPoints(),0.001d)) {
      itemBean.setPoints(itemBean.getMaxPoints());
    }
    
    itemBean.setItemGradingAttachmentList(itemGradingAttachmentList);

    // set question feedback.
    if (item.getTypeId().equals(TypeIfc.ESSAY_QUESTION) ||
        item.getTypeId().equals(TypeIfc.FILE_UPLOAD) ||
        item.getTypeId().equals(TypeIfc.MULTIPLE_CHOICE_SURVEY) ||
        item.getTypeId().equals(TypeIfc.AUDIO_RECORDING) ||
        item.getTypeId().equals(TypeIfc.MATRIX_CHOICES_SURVEY))

    {
      itemBean.setFeedback(item.getGeneralItemFeedback());
    }
 
    else if (itemBean.getMaxPoints()>0 && !item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT)) {
        // 
        // This is not really needed because the next Else{} will cover all other question types. 
    	// However it's much cheaper to check scores rather than looping through and check each answers. 
    	// I'm keeping it here.  In most cases, this condition will be met. 
   	
    	if (itemBean.getExactPoints() >= itemBean.getMaxPoints())
    	{
    		itemBean.setFeedback(item.getCorrectItemFeedback());
    		if (TypeIfc.CALCULATED_QUESTION.equals(item.getTypeId())) {
    			itemBean.setFeedbackValue(item.getCorrectItemFeedbackValue());
    		}
    	}
    	else
    	{
    		itemBean.setFeedback(item.getInCorrectItemFeedback());
    		if (TypeIfc.CALCULATED_QUESTION.equals(item.getTypeId())) {
    			itemBean.setFeedbackValue(item.getInCorrectItemFeedbackValue());
    		}
    	}
    }
    else {
    	// run this check if the question is worth 0 points.  see SAK-5669
    	// In this case, we can't just check the scores to determine which feedback to show.
    	// this doesn't happen very often. 
    	
    	
    	List<ItemGradingData> itemgradingList = itemBean.getItemGradingDataArray();
    	Iterator<ItemGradingData> iterAnswer = itemgradingList.iterator();
    	boolean haswronganswer =true;
    	Map fibmap = new HashMap();
    	int mcmc_match_counter = 0;
    	// if no answers yet, then display incorrect feedback. 
    	// if there are answers, then initialize haswronganswer =false;  // correct feedback
    	if (iterAnswer.hasNext()){
    		haswronganswer =false;
    	}
    	
    	//calculate total # of correct answers. 
    	int correctAnswers = 0;
    	if ((item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS)) || (item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT) )|| (item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT_SINGLE_SELECTION) )||(item.getTypeId().equals(TypeIfc.MATCHING) )){
    		Iterator itemTextIter = item.getItemTextArray().iterator();
    		while (itemTextIter.hasNext()){
    			ItemTextIfc itemText = (ItemTextIfc) itemTextIter.next();
    			List answerArray = itemText.getAnswerArray();
    			
    			if (answerArray != null){
    				for (int indexAnswer =0; indexAnswer<answerArray.size(); indexAnswer++){
    					AnswerIfc a = (AnswerIfc) answerArray.get(indexAnswer);
    					if (a.getIsCorrect().booleanValue())
    						correctAnswers++;
    				}
    			}
    		}
    	}

    	//check if there's wrong answer in the answer list, matrix survey question won't affect it, since the answer is always right, 
    	//so don't need to check the matrix survey question
    	while (iterAnswer.hasNext())
    	{
    		
    		ItemGradingData data = iterAnswer.next();
    		
    		  AnswerIfc answer = (AnswerIfc) publishedAnswerHash.get(data.getPublishedAnswerId());
    		  
    		  if (item.getTypeId().equals(TypeIfc.FILL_IN_BLANK)) {
       			  GradingService gs = new GradingService();
    			  boolean correctanswer = gs.getFIBResult( data, fibmap,  item,  publishedAnswerHash);
    			  if (!correctanswer){
    				  haswronganswer =true;
      		    	break;
    			  }
    			  
    		  }
    		  else if (item.getTypeId().equals(TypeIfc.FILL_IN_NUMERIC)) {
    			  GradingService gs = new GradingService();
    			  try {
    				  boolean correctanswer = gs.getFINResult( data,   item,  publishedAnswerHash);
    				  if (!correctanswer){
        				  haswronganswer =true;
        				  break;
    				  }
    			  }
    			  catch (FormatException e) {
    				  log.debug("should not come to here");
    			  }
    		  }
    		  else if  ((item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS)) || (item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT) )||(item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT_SINGLE_SELECTION) )||(item.getTypeId().equals(TypeIfc.MATCHING) )){
      		    if ((answer !=null) && (answer.getIsCorrect() == null || !answer.getIsCorrect().booleanValue())){
    		    	haswronganswer =true;
    		    	
    		    	break;
    		    }
      		    else if (answer !=null) {  
      		    	// for matching, if no selection has been made, answer = null.  
      		    	//we don't want to increment mcmc_match_counter if answer is null
      		    	mcmc_match_counter++;
      		    }
    		  }
    		  else {
    			  // for other question types, tf, mcsc, mcmc and matching
     		    if ((answer !=null) && (answer.getIsCorrect() == null || !answer.getIsCorrect().booleanValue())){
    		    	haswronganswer =true;
    		    	break;
    		    }
    		  }
    		   
    	}
    	if ( (item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS)) || (item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT) )|| (item.getTypeId().equals(TypeIfc.MATCHING) )){
    		if (mcmc_match_counter != correctAnswers){
    			haswronganswer=true;
    		}
    	}
    	
    	if (haswronganswer) {
    		itemBean.setFeedback(item.getInCorrectItemFeedback());
    	} else {    		
    		itemBean.setFeedback(item.getCorrectItemFeedback());
    	}
    	
    }
    
    
    // Do we randomize answer list?
    boolean randomize = false;
    i = item.getItemMetaDataSet().iterator();
    while (i.hasNext())
    {
      ItemMetaDataIfc meta = (ItemMetaDataIfc) i.next();
      if (meta.getLabel().equals(ItemMetaDataIfc.RANDOMIZE) && meta.getEntry().equals("true")) {
        randomize = true;
        break;
      }
    }

    List<AnswerIfc> myanswers = new ArrayList<>();

    // Generate the answer key
    String key = "";
    Iterator key1 = item.getItemTextArraySorted().iterator();
    int j = 0;
    while (key1.hasNext())
    {
    	j++;

      // only once for calculated question
      if (j > 1 && item.getTypeId().equals(TypeIfc.CALCULATED_QUESTION)) {
          break;
      }
      // We need to store the answers in an arraylist in case they're
      // randomized -- we assign labels here, and then step through
      // them again later, and we have to make sure the order is the
      // same each time.
      myanswers = new ArrayList(); // Start over each time so we don't
      // get duplicates.
      ItemTextIfc text = (ItemTextIfc) key1.next();
      Iterator key2 = null;

      if (item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS) && text.isEmiQuestionItemText())
      {
    	  //changes for VULA-1861 - EMI answer key format in delivery is confusing
    	  int correctAnswerCnt = 0;
    	  Iterator answersIter =  text.getAnswerArraySorted().iterator();
    	  while (answersIter.hasNext()) {
    	    AnswerIfc answer = (AnswerIfc) answersIter.next();
    	    if(answer.getIsCorrect()) {
    	    	correctAnswerCnt += 1;
    	    }
    	  }    		
    	  String required=null;    	  
    	  if (text.getRequiredOptionsCount() != null && text.getRequiredOptionsCount().intValue() < correctAnswerCnt) {
    		  required=text.getRequiredOptionsCount().toString();
        	  key += " | " + text.getSequence() + ": " + required + " " + rb.getString("of") + " ";
    	  } else {
        	  key += " | " + text.getSequence() + ": ";
    	  }
      }

      List<Long> alwaysRandomizeTypes = Arrays.asList(TypeIfc.MATCHING);
      List<Long> neverRandomizeTypes = Arrays.asList(TypeIfc.FILL_IN_BLANK,
              TypeIfc.FILL_IN_NUMERIC,
              TypeIfc.MATRIX_CHOICES_SURVEY,
              TypeIfc.CALCULATED_QUESTION,
    		  TypeIfc.IMAGEMAP_QUESTION);

      if (alwaysRandomizeTypes.contains(item.getTypeId()) ||
              (randomize && !neverRandomizeTypes.contains(item.getTypeId())))
      {
            List shuffled = new ArrayList();
            Iterator i1 = text.getAnswerArraySorted().iterator();
            while (i1.hasNext())

        {
          shuffled.add(i1.next());

          // Randomize matching the same way for each
        }

        // Show the answers in the same order that student did.
        String agentString = "";
        if (delivery.getActionMode() == DeliveryBean.GRADE_ASSESSMENT) {
            StudentScoresBean studentscorebean = (StudentScoresBean) ContextUtil.lookupBean("studentScores");
            agentString = studentscorebean.getStudentId();
        } else {
            agentString = getAgentString();
        }

        String itemText = (item.getText() == null) ? "" : item.getText();
        Collections.shuffle(shuffled, new Random( (long) itemText.hashCode() + (agentString + "_" + item.getItemId().toString()).hashCode()));
        key2 = shuffled.iterator();
      }
      else
      {
        key2 = text.getAnswerArraySorted().iterator();
      }
      int k = 0;
      while (key2.hasNext())
      {
        AnswerIfc answer = (AnswerIfc) key2.next();

        // Don't save the answer if it has no text
        if ( (answer.getText() == null || answer.getText().trim().equals(""))
            && (item.getTypeId().equals(TypeIfc.MULTIPLE_CHOICE) ||
                item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT) ||
                item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT_SINGLE_SELECTION) ||
                item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS) ||
                item.getTypeId().equals(TypeIfc.MULTIPLE_CHOICE_SURVEY) ||
                item.getTypeId().equals(TypeIfc.MATRIX_CHOICES_SURVEY)))
        {
          // Ignore, it's a null answer
        }
        else
        {
          // Set the label and key
          if ((!item.getPartialCreditFlag() && item.getTypeId().equals(TypeIfc.MULTIPLE_CHOICE)) ||
              item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT) ||
              item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT_SINGLE_SELECTION) ||
              item.getTypeId().equals(TypeIfc.MATCHING) ||
              item.getTypeId().equals(TypeIfc.IMAGEMAP_QUESTION))
          {
            answer.setLabel(Character.toString(ALPHABET.charAt(k++)));
            if (answer.getIsCorrect() != null &&
                answer.getIsCorrect().booleanValue())
            {
              String addition = "";
              if (item.getTypeId().equals(TypeIfc.MATCHING))
              {
                addition = Integer.toString(j) + ":";
              }

              if ("".equals(key))
              {
                key += addition + answer.getLabel();
              }
              else
              {
                key += ", " + addition + answer.getLabel();
              }
            }
          }
          	
          if (item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS) && text.isEmiQuestionItemText()
        		  && answer.getIsCorrect())
          {
        	  key += answer.getLabel();
          }

          //multiple choice partial credit:
          if (item.getTypeId().equals(TypeIfc.MULTIPLE_CHOICE) && item.getPartialCreditFlag()){
        	  Double pc =  Double.valueOf(answer.getPartialCredit());
        	  if (pc == null) {
        		  pc = Double.valueOf(0d);
        	  }
        	  if(pc > 0){
        		  String correct = rb.getString("alt_correct");
        		  if(("").equals(key)){
        			  key = answer.getLabel() + "&nbsp;<span style='color: green'>(" + pc + "%&nbsp;" + correct + ")</span>";
        		  }else{
        			  key += ",&nbsp;" + answer.getLabel() + "&nbsp;<span style='color: green'>(" + pc + "%&nbsp;" + correct + ")</span>";
        		  }
        	  }
          }

          if (item.getTypeId().equals(TypeIfc.TRUE_FALSE) &&
              answer.getIsCorrect() != null &&
              answer.getIsCorrect().booleanValue())
          {
        	if (answer.getText().equalsIgnoreCase("true") || answer.getText().equalsIgnoreCase(rb.getString("true_msg"))) {
        		key = rb.getString("true_msg");
        	}
        	else {
        		key = rb.getString("false_msg");
        	}
          }
          if (item.getTypeId().equals(TypeIfc.FILE_UPLOAD) ||
              item.getTypeId().equals(TypeIfc.ESSAY_QUESTION) ||
              item.getTypeId().equals(TypeIfc.AUDIO_RECORDING))
          {
            key += answer.getText();
          }
          if (item.getTypeId().equals(TypeIfc.FILL_IN_BLANK)||item.getTypeId().equals(TypeIfc.FILL_IN_NUMERIC))
          {
            if ("".equals(key))
            {
              key += answer.getText();
            }
            else
            {
              key += ", " + answer.getText();
            }
          }
          // CALCULATED_QUESTION
          // Don't recalculate this N * M times when the key doesn't change between iterations
          if (item.getTypeId().equals(TypeIfc.CALCULATED_QUESTION) && key.isEmpty()) {
            key = commaDelimitedCalcQuestionAnswers(item, delivery, itemBean);
          }
          //myanswers will get the answer even for matrix and multiple choices survey
          myanswers.add(answer);
        }
      }
    }
    
    if (item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS))
    {
  	  key += " | ";
    }

    if (item.getTypeId().equals(TypeIfc.MATCHING)) {
      StringBuilder distractorKeys = new StringBuilder();
      for (ItemTextIfc thisItemText : itemBean.getItemData().getItemTextArray()) {
        boolean hasCorrectAnswer = false;
        for (AnswerIfc thisItemAnswer : thisItemText.getAnswerArray()) {
          if (thisItemAnswer.getIsCorrect()) {
            hasCorrectAnswer = true;
          }
        }
        if (!hasCorrectAnswer) {
          distractorKeys.append(", ").append(thisItemText.getSequence()).append(":").append(Character.toString(ALPHABET.charAt(myanswers.size())));
        }
      }
      if (distractorKeys.length() > 0) {
          key = key + distractorKeys.toString();
      }
      String individualKeys[] = key.split(",");
      for (int k = 0; k < individualKeys.length; k++) {
        String thisIndividualKey = individualKeys[k].trim();
        individualKeys[k] = thisIndividualKey;
      }
      Arrays.sort(individualKeys);
      StringBuilder sortedKeysBuffer = new StringBuilder();
      for (int k = 0; k < individualKeys.length; k++) {
        if (k == individualKeys.length - 1) {
          sortedKeysBuffer.append(" ").append(individualKeys[k]);
        } else {
          sortedKeysBuffer.append(" ").append(individualKeys[k]).append(",");
        }
      }
      key = sortedKeysBuffer.toString();
    }

    itemBean.setKey(key);

    // Delete this
    itemBean.setShuffledAnswers(myanswers);

    // This creates the list of answers for an item
    List answers = new ArrayList();
    if (item.getTypeId().equals(TypeIfc.MULTIPLE_CHOICE) ||
        item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT) ||
        item.getTypeId().equals(TypeIfc.MULTIPLE_CORRECT_SINGLE_SELECTION) ||
        item.getTypeId().equals(TypeIfc.MULTIPLE_CHOICE_SURVEY) ||
        item.getTypeId().equals(TypeIfc.TRUE_FALSE) ||
        item.getTypeId().equals(TypeIfc.MATCHING))
    {
      Iterator iter = myanswers.iterator();
      SelectionBean selectionBean = null;
      
      while (iter.hasNext())
      {
        AnswerIfc answer = (AnswerIfc) iter.next();
    	selectionBean = new SelectionBean();
        selectionBean.setItemContentsBean(itemBean);
        selectionBean.setAnswer(answer);
        
        // It's saved lower case in the db -- this is a kludge
        if (item.getTypeId().equals(TypeIfc.TRUE_FALSE) && // True/False
            answer.getText().equals("true"))
        {
          answer.setText(rb.getString("true_msg"));
        }
        if (item.getTypeId().equals(TypeIfc.TRUE_FALSE) && // True/False
            answer.getText().equals("false"))
        {
          answer.setText(rb.getString("false_msg"));

        }
        String label = "";
        if (answer.getLabel() == null)
        {
          answer.setLabel("");

          // Delete this when everything works.
        }
        if (!answer.getLabel().equals(""))
        {
          label += answer.getLabel() + ". " + answer.getText();
        }
        else
        {
          label = answer.getText();

          // Set the response to true or false for each answer
        }
        selectionBean.setResponse(false); // do this for each answer of choice, why?
        Iterator iter1 = itemBean.getItemGradingDataArray().iterator();
        while (iter1.hasNext())
        {
          ItemGradingData data = (ItemGradingData) iter1.next();
          AnswerIfc pubAnswer = (AnswerIfc) publishedAnswerHash.
                                      get(data.getPublishedAnswerId()); 
          if (pubAnswer != null &&
              (pubAnswer.equals(answer) ||
               data.getPublishedAnswerId().equals(answer.getId())))
          {
            selectionBean.setItemGradingData(data);
            selectionBean.setResponse(true); //<-- is this redundant?
          }
        }

        if (delivery.getFeedbackComponent() != null &&
            delivery.getFeedback().equals("true") &&
            delivery.getFeedbackComponent().getShowSelectionLevel())
        {
          // If right answer, set feedback to correct, otherwise incorrect
          if (answer.getIsCorrect() == null)
          {
            selectionBean.setFeedback(answer.getGeneralAnswerFeedback());
          }
          else if (selectionBean.getResponse() &&
                  answer.getIsCorrect() ||
                   !selectionBean.getResponse() &&
                   !answer.getIsCorrect())
          {
            selectionBean.setFeedback(answer.getCorrectAnswerFeedback());
          }
          else
          {
            selectionBean.setFeedback(answer.getInCorrectAnswerFeedback());

          }
        }

        // Delete this
        String description = "";
        if (delivery.getFeedback().equals("true") &&
            delivery.getFeedbackComponent().getShowCorrectResponse() &&
            answer.getIsCorrect() != null)
        {
          description = answer.getIsCorrect().toString();

          // Delete this
        }
        SelectItem newItem =
          new SelectItem(answer.getId().toString(), label, description);

        if (item.getTypeId().equals(TypeIfc.TRUE_FALSE))
        {
          answers.add(newItem);
        }
        else
        {
          answers.add(selectionBean);
        }
      } //end while
    }
    // Delete this
    itemBean.setAnswers(answers);
    itemBean.setSelectionArray(answers);

    if (item.getTypeId().equals(TypeIfc.MATCHING)) // matching
    {
        // Show the answers in the same order that student did.
        String agentString = "";

        if (delivery.getActionMode() == DeliveryBean.GRADE_ASSESSMENT) {
            StudentScoresBean studentscorebean = (StudentScoresBean) ContextUtil.lookupBean("studentScores");
            agentString = studentscorebean.getStudentId();
        } else {
            agentString = getAgentString();
        }

        populateMatching(item, itemBean, publishedAnswerHash, agentString);
    }
    else if (item.getTypeId().equals(TypeIfc.EXTENDED_MATCHING_ITEMS))
    {
        populateEMI(item, itemBean, publishedAnswerHash);
    }
    else if (item.getTypeId().equals(TypeIfc.FILL_IN_BLANK)) // fill in the blank
    {
      populateFib(item, itemBean, publishedAnswerHash);
    }
    else if (item.getTypeId().equals(TypeIfc.FILL_IN_NUMERIC)) //numeric response
    {
      populateFin(item, itemBean, publishedAnswerHash);
    }
    else if (item.getTypeId().equals(TypeIfc.ESSAY_QUESTION)) 
    {
    	String responseText = itemBean.getResponseText();
    	// SAK-17021
    	// itemBean.setResponseText(FormattedText.convertFormattedTextToPlaintext(responseText));
    	itemBean.setResponseText(responseText);
    }
    else if (item.getTypeId().equals(TypeIfc.MATRIX_CHOICES_SURVEY))
    {
    	populateMatrixChoices(item, itemBean, publishedAnswerHash);
    }
    // CALCULATED_QUESTION
    else if (item.getTypeId().equals(TypeIfc.CALCULATED_QUESTION))
    {
        populateCalculatedQuestion(item, itemBean, delivery);
    }
    else if (item.getTypeId().equals(TypeIfc.IMAGEMAP_QUESTION))
    {
        populateImageMapQuestion(item, itemBean, publishedAnswerHash);
    }
    
    return itemBean;
  }

  // This method treats EMI in a similar way as multiple MCMR questions
  public void populateEMI(ItemDataIfc item, ItemContentsBean bean, Map publishedAnswerHash)
  {
    Iterator itemTextIter = item.getItemTextArraySorted().iterator();
    //int j = 1;
    List beans = new ArrayList();
    List newAnswers = null;

    // Iterate through the PublishedItemTexts
    // Each ItemText represents a sub-question question
    // and is used to populate a MatchingBean
    while (itemTextIter.hasNext())
    {
      ItemTextIfc text = (ItemTextIfc) itemTextIter.next();
      
      //Don't use the non-question item ItemTexts
      //i.e. ones which do not contain actual question-answer combos
 	  if (!text.isEmiQuestionItemText()) continue;

      MatchingBean mbean = new MatchingBean();
      newAnswers = new ArrayList();
      mbean.setText(text.getText());
      mbean.setItemSequence(text.getSequence() + "");

      mbean.setItemText(text);
      mbean.setItemContentsBean(bean);

      Iterator itemTextAnwersIter = text.getAnswerArraySorted().iterator();
     
      // Now add the user responses (ItemGrading)
      int responseCount = 0;
      List userResponseLabels = new ArrayList();
      Iterator itemGradingIter = bean.getItemGradingDataArray().iterator();
      while (itemGradingIter.hasNext())
      {
        ItemGradingData data = (ItemGradingData) itemGradingIter.next();
        if (data.getPublishedItemTextId().equals(text.getId()))
        {
            // We found an existing grading data for this itemtext (sub-question)
            // mbean.setItemGradingData(data);
            AnswerIfc pubAnswer = (AnswerIfc) publishedAnswerHash.get(data.getPublishedAnswerId()); 
            if (pubAnswer != null) {
            	userResponseLabels.add(pubAnswer.getLabel());
            	data.setPublishedAnswerId(pubAnswer.getId());
            }
        }
      }

      //Sort the user Response Labels and create the response string
      Collections.sort(userResponseLabels);
      String previousResponse = "";
      Iterator sortedLabels = userResponseLabels.iterator();
      while (sortedLabels.hasNext()) {
    	  previousResponse += sortedLabels.next().toString();
      }
      mbean.setResponse(previousResponse);
      beans.add(mbean);
    }
    
    bean.setMatchingArray(beans);
    bean.setAnswers(newAnswers); // Change the answers to just text
    bean.setIsMultipleItems(beans.size() > 1);
  }

  public void populateMatching(ItemDataIfc item, ItemContentsBean bean, Map publishedAnswerHash, String agentString)
  {
	  // used only for questions with distractors where the user has selected None of the Above
	  final Long NONE_OF_THE_ABOVE = -1l;

    Iterator iter = item.getItemTextArraySorted().iterator();
    int j = 1;
    List beans = new ArrayList();
    List newAnswers = null;
    while (iter.hasNext())
    {
      ItemTextIfc text = (ItemTextIfc) iter.next();
      MatchingBean mbean = new MatchingBean();
      newAnswers = new ArrayList();
      mbean.setText(Integer.toString(j++) + ". " + text.getText());
      mbean.setItemText(text);
      mbean.setItemContentsBean(bean);

      List choices = new ArrayList();
      List shuffled = new ArrayList();
      Iterator iter2 = text.getAnswerArraySorted().iterator();
      while (iter2.hasNext())
      {
        shuffled.add(iter2.next());

      }
      Collections.shuffle(shuffled,
                          new Random( (long) item.getText().hashCode() +
                          (agentString + "_" + item.getItemId().toString()).hashCode()));

/*
      Collections.shuffle
        (shuffled, new Random( (long) item.getText().hashCode()));
*/
      iter2 = shuffled.iterator();

      int i = 0;
      choices.add(new SelectItem("0", rb.getString("matching_select"), "")); // default value for choice
      while (iter2.hasNext())
      {
        AnswerIfc answer = (AnswerIfc) iter2.next();
        String choiceText = Character.toString(ALPHABET.charAt(i)) + ". " + answer.getText();
        newAnswers.add(choiceText);
        choices.add(new SelectItem(answer.getId().toString(),
                                   Character.toString(ALPHABET.charAt(i++)),
                                   ""));
      }
      
      GradingService gs = new GradingService();
      if (gs.hasDistractors(item)) {
        String noneOfTheAboveOption = Character.toString(ALPHABET.charAt(i++));
        String noneOfTheAboveText = noneOfTheAboveOption + ". " + ra.getString("none_above");
        newAnswers.add(noneOfTheAboveText);
        choices.add(new SelectItem(NONE_OF_THE_ABOVE.toString(), noneOfTheAboveOption, ""));
      }

      mbean.setChoices(choices); // Set the A/B/C... pulldown

      iter2 = bean.getItemGradingDataArray().iterator();
      while (iter2.hasNext())
      {

        ItemGradingData data = (ItemGradingData) iter2.next();

        if (data.getPublishedItemTextId().equals(text.getId()))
        {
          // We found an existing grading data for this itemtext
          mbean.setItemGradingData(data);
          AnswerIfc pubAnswer = (AnswerIfc) publishedAnswerHash.get(data.getPublishedAnswerId()); 
          if (pubAnswer != null)
          {
            mbean.setAnswer(pubAnswer);
            mbean.setResponse(data.getPublishedAnswerId().toString());
            if (pubAnswer.getIsCorrect() != null &&
                pubAnswer.getIsCorrect().booleanValue())
            {
              mbean.setFeedback(pubAnswer.getCorrectAnswerFeedback());
              mbean.setIsCorrect(Boolean.TRUE);
            }
            else
            {
              mbean.setFeedback(pubAnswer.getInCorrectAnswerFeedback());
              mbean.setIsCorrect(Boolean.FALSE);
            }
          } else if (NONE_OF_THE_ABOVE.equals(data.getPublishedAnswerId())) {
        	  mbean.setResponse(data.getPublishedAnswerId().toString());
          }
          break;
        }
      }

      beans.add(mbean);
    }
    bean.setMatchingArray(beans);
    bean.setAnswers(newAnswers); // Change the answers to just text
  }

  public void populateFib(ItemDataIfc item, ItemContentsBean bean, Map<Long, AnswerIfc> publishedAnswerHash)
  {
    // Only one text in FIB
    ItemTextIfc text = (ItemTextIfc) item.getItemTextArraySorted().toArray()[0];
    String markers_pair = StringEscapeUtils.unescapeHtml4(item.getItemMetaDataByLabel("MARKERS_PAIR"));
    if ((StringUtils.isEmpty(markers_pair)) || markers_pair.length() != 2) {
        markers_pair = "{}";
    }
    List fibs = new ArrayList();
    String alltext = text.getText();
    List texts = extractFIBFINTextArray(alltext, markers_pair);
    int i = 0;
    Iterator iter = text.getAnswerArraySorted().iterator();
    while (iter.hasNext())
    {
      AnswerIfc answer = (AnswerIfc) iter.next();
      FibBean fbean = new FibBean();
      fbean.setItemContentsBean(bean);
      fbean.setAnswer(answer);
      if(texts.toArray().length>i)
        fbean.setText( (String) texts.toArray()[i++]);
      else
        fbean.setText("");
      fbean.setHasInput(Boolean.TRUE);

      List<ItemGradingData> datas = bean.getItemGradingDataArray();
      if (datas == null || datas.isEmpty())
      {
        fbean.setIsCorrect(Boolean.FALSE);
      }
      else
      {
        Iterator<ItemGradingData> iter2 = datas.iterator();
        while (iter2.hasNext())
        {
          ItemGradingData data = iter2.next();
          if ((data.getPublishedAnswerId()!=null) && data.getPublishedAnswerId().equals(answer.getId()))
          {
            fbean.setItemGradingData(data);
            fbean.setResponse(data.getAnswerText());
            if (answer.getText() == null)
            {
              answer.setText("");
            }
            
            if (data.getIsCorrect() == null) {
            	GradingService gs = new GradingService();
            	HashMap<Long, Set<String>> fibmap = new HashMap<Long, Set<String>>();
            	fbean.setIsCorrect(gs.getFIBResult(data, fibmap, item, publishedAnswerHash));
            }
            else {
            	if (data.getIsCorrect().booleanValue()) {
            		fbean.setIsCorrect(Boolean.TRUE);
            	}
            	else {
            		fbean.setIsCorrect(Boolean.FALSE);
            	}
            }
          }
        }
      }
      fibs.add(fbean);
    }

    FibBean fbean = new FibBean();
    if(texts.toArray().length>i)
      fbean.setText( (String) texts.toArray()[i]);
    else
      fbean.setText("");
    fbean.setHasInput(Boolean.FALSE);
    fibs.add(fbean);

    bean.setFibArray(fibs);
  }

  private static List extractFIBFINTextArray(String alltext, String markers_pair)
  {
    ArrayList texts = new ArrayList();
    String alltextTmp=alltext;

    while (alltextTmp.indexOf(markers_pair) > -1) {
      int alltextLeftIndex = alltextTmp.indexOf(markers_pair);
      //int alltextRightIndex = alltext.indexOf("}");

      String tmp = alltextTmp.substring(0, alltextLeftIndex);
      alltextTmp = alltextTmp.substring(alltextLeftIndex + 2);
      texts.add(tmp);
      // there are no more "{}", exit loop. 
      // why do we this check? will it ever come to here?
      if (alltextLeftIndex == -1)
      {
        break;
      }
    }
    texts.add(alltextTmp);
    return texts;
  }

  public void populateFin(ItemDataIfc item, ItemContentsBean bean, Map<Long, AnswerIfc> publishedAnswerHash)
  {
    // Only one text in FIN
    ItemTextIfc text = (ItemTextIfc) item.getItemTextArraySorted().toArray()[0];
    List fins = new ArrayList();
    String alltext = text.getText();
    List texts = extractFIBFINTextArray(alltext, "{}");
    int i = 0;
    Iterator iter = text.getAnswerArraySorted().iterator();
    while (iter.hasNext())
    {
      AnswerIfc answer = (AnswerIfc) iter.next();
      FinBean fbean = new FinBean();
      fbean.setItemContentsBean(bean);
      fbean.setAnswer(answer);
      if(texts.toArray().length>i)
        fbean.setText( (String) texts.toArray()[i++]);
      else
        fbean.setText("");
      fbean.setHasInput(Boolean.TRUE);

      List<ItemGradingData> datas = bean.getItemGradingDataArray();
      if (datas == null || datas.isEmpty())
      {
        fbean.setIsCorrect(Boolean.FALSE);
      }
      else
      {
        Iterator<ItemGradingData> iter2 = datas.iterator();
        while (iter2.hasNext())
        {
          ItemGradingData data = iter2.next();
          
          
          log.debug(" " + data.getPublishedAnswerId() + " = " + answer.getId());
          
          if ((data.getPublishedAnswerId()!=null) && (data.getPublishedAnswerId().equals(answer.getId())))
          {
        	  
            fbean.setItemGradingData(data);
            fbean.setResponse(formattedText.convertFormattedTextToPlaintext(data.getAnswerText()));
            if (answer.getText() == null)
            {
              answer.setText("");
            }
            
            if (data.getIsCorrect() == null) {
            	GradingService gs = new GradingService();
            	HashMap<Long, Set<String>> fibmap = new HashMap<Long, Set<String>>();
            	fbean.setIsCorrect(gs.getFINResult(data, item, publishedAnswerHash));
            }
            else {
            	if (data.getIsCorrect().booleanValue()) {
            		fbean.setIsCorrect(Boolean.TRUE);
            	}
            	else {
            		fbean.setIsCorrect(Boolean.FALSE);
            	}
            }
          }
        }
      }
      fins.add(fbean);
    }

    FinBean fbean = new FinBean();
    if(texts.toArray().length>i)
      fbean.setText( (String) texts.toArray()[i]);
     else
      fbean.setText("");
    fbean.setHasInput(Boolean.FALSE);
    fins.add(fbean);

    bean.setFinArray(fins);
  }

  public void populateMatrixChoices(ItemDataIfc item, ItemContentsBean bean, Map publishedAnswerHash){

	  List<MatrixSurveyBean> matrixArray = new ArrayList<>();
	  List<Integer> columnIndexList = new ArrayList<>();
	  List<ItemTextIfc> itemTextArray = item.getItemTextArraySorted();
	  List<AnswerIfc> answerArray = itemTextArray.get(0).getAnswerArraySorted();
	  MatrixSurveyBean mbean = null;

	  List<String> stringList = new ArrayList<String>();

      for (AnswerIfc answerIfc : answerArray) {
          String str = answerIfc.getText();

          if (StringUtils.isNotBlank(str)) {
              stringList.add(str);
          }
      }

	  for (int k=0; k<stringList.size(); k++){
		  columnIndexList.add(Integer.valueOf(k));
	  }	

	  String [] columnChoices = stringList.toArray(new String[stringList.size()]);
	  List<ItemTextIfc> iList = new ArrayList<ItemTextIfc>();

      for (ItemTextIfc itemTextIfc : itemTextArray) {
          String str = itemTextIfc.getText();
          if (StringUtils.isNotBlank(str)) {
              iList.add(itemTextIfc);
          }
      }

	  for (ItemTextIfc text : iList) {
		  // answers must come from this filtered row, not itemTextArray at the same index: blank
		  // item texts are dropped from iList, which shifts the two out of alignment
		  List<AnswerIfc> answers = text.getAnswerArraySorted();
		  List<AnswerIfc> alist = new ArrayList<>();
		  List<String> slist = new ArrayList<>();
          for (AnswerIfc answer : answers) {
              if (answer != null) {
                  String answerText = answer.getText();
                  if (StringUtils.isNotBlank(answerText)) {
                      alist.add(answer);
                      slist.add(answer.getId().toString());
                  }
              }
          }
          AnswerIfc[] answerIfcs = alist.toArray(new AnswerIfc[0]);
		  String[] answerSid = slist.toArray(new String[0]);
		  mbean = new MatrixSurveyBean();
		  mbean.setItemText(text);
		  mbean.setItemContentsBean(bean);
		  mbean.setAnswerArray(answerIfcs);
		  mbean.setAnswerSid(answerSid);
		  List<ItemGradingData> itemGradingArray = bean.getItemGradingDataArray();
          for (ItemGradingData data : itemGradingArray) {
              if ((data.getPublishedItemTextId()).longValue() == text.getId().longValue()) {
                  mbean.setItemGradingData(data);
                  if (data.getPublishedAnswerId() != null)
                      mbean.setResponseId(data.getPublishedAnswerId().toString());
                  break;
              }
          }
		  matrixArray.add(mbean);
	  }
	  bean.setColumnArray(columnChoices);
	  bean.setColumnIndexList(columnIndexList);
	  bean.setMatrixArray(matrixArray);
	  bean.setForceRanking(Boolean.parseBoolean(item.getItemMetaDataByLabel(ItemMetaDataIfc.FORCE_RANKING)));
	  if (item.getItemMetaDataByLabel(ItemMetaDataIfc.MX_SURVEY_RELATIVE_WIDTH) != null)
	  {
		  bean.setRelativeWidth(Integer.parseInt(item.getItemMetaDataByLabel(ItemMetaDataIfc.MX_SURVEY_RELATIVE_WIDTH)));
	  }
	  bean.setAddComment(Boolean.parseBoolean(item.getItemMetaDataByLabel(ItemMetaDataIfc.ADD_COMMENT_MATRIX)));
	  bean.setCommentField(item.getItemMetaDataByLabel(ItemMetaDataIfc.MX_SURVEY_QUESTION_COMMENTFIELD));
  }

  public void populateSubmissionsRemaining(PublishedAssessmentService service, PublishedAssessmentIfc pubAssessment, DeliveryBean delivery) {
      AssessmentAccessControlIfc control = pubAssessment.getAssessmentAccessControl();

      int totalSubmissions = service.getTotalSubmission(AgentFacade.getAgentString(), pubAssessment.getPublishedAssessmentId().toString()).intValue();
      delivery.setTotalSubmissions(totalSubmissions);

      if (!(Boolean.TRUE).equals(control.getUnlimitedSubmissions())){
        // when re-takes are allowed always display 1 as number of remaining submission
        int submissionsRemaining = control.getSubmissionsAllowed().intValue() - totalSubmissions;
        if (submissionsRemaining < 1) {
            submissionsRemaining = 1;
        }
        delivery.setSubmissionsRemaining(submissionsRemaining);
      }
  }

  /**
   * CALCULATED_QUESTION
   * This method essentially will convert a CalculatedQuestion item which is initially structured
   * like a Matching item and reshape it into something more akin to a Fill-in-the-blank numeric
   * item.
   */
  public void populateCalculatedQuestion(ItemDataIfc item, ItemContentsBean bean, DeliveryBean delivery)
  {
      long gradingId = determineCalcQGradingId(delivery);
      String agentId = determineCalcQAgentId(delivery, bean);

      Map<Integer, String> answersMap = new HashMap<>();
      LinkedHashMap<String, String> answersMapValues = new LinkedHashMap<>();
      LinkedHashMap<String, String> globalAnswersMapValues = new LinkedHashMap<>();
      LinkedHashMap<String, String> mainVariablesWithValues = new LinkedHashMap<>();

      List<List<String>> texts = gradingService.extractCalcQAnswersArray(answersMap, answersMapValues, globalAnswersMapValues, mainVariablesWithValues, item, gradingId, agentId);
      List<String> instructionSegments = texts.get(0);
      if (instructionSegments.isEmpty())
      {
          log.error("Unable to extract any question text from calculated question with item id {}. The formula for this question may be invalid.", item.getItemId());
          instructionSegments = new ArrayList<>(Collections.singletonList(rb.get("calc.extract_text_error").toString()));
          texts.set(0, instructionSegments);
      }

      //changing solutions ex: {{w}} with numbers
      gradingService.replaceSolutionOnFeedbackWithNumbers(answersMapValues, item, texts);

      String questionText = instructionSegments.get(0);

      ItemTextIfc text = (ItemTextIfc) item.getItemTextArraySorted().toArray()[0];
      List<FinBean> fins = new ArrayList<FinBean>();
      bean.setInstruction(questionText); // will be referenced in table of contents

      int i = 0;
      List<AnswerIfc> calcQuestionEntities = text.getAnswerArraySorted();

      // Here's where I had to do it a little messy, so I'll explain. The variable are like
      // matching pairs so they are stored as answers. But this question has real answers
      // too. So I recycle the answer object I stored the variables in again to represent
      // answers too.
      // I sort this list by answer id so that it will come back from the student in a 
      // predictable order.
      Collections.sort(calcQuestionEntities, new Comparator<AnswerIfc>(){
          public int compare(AnswerIfc a1, AnswerIfc a2) {
              return a1.getId().compareTo(a2.getId());
          }
      });

      Iterator<AnswerIfc> iter = calcQuestionEntities.iterator();
      while (iter.hasNext())
      {
          AnswerIfc answer = iter.next();
          
          // Checks if the 'answer' object is a variable, a global variable or a real answer
          if (StringUtils.isEmpty(answersMapValues.get(answer.getLabel()))) {
              continue;
          }

          FinBean fbean = new FinBean();
          fbean.setItemContentsBean(bean);
          fbean.setAnswer(answer);
          fbean.setText( i < instructionSegments.size() ? instructionSegments.get(i) : "");
          i++;
          fbean.setHasInput(Boolean.TRUE); // input box

          List<ItemGradingData> datas = bean.getItemGradingDataArray();
          if (datas == null || datas.isEmpty())
          {
              fbean.setIsCorrect(Boolean.FALSE);
          } else {
              for (ItemGradingData data : datas) {

                  if ((data.getPublishedAnswerId()!=null) && (data.getPublishedAnswerId().equals(answer.getId())))
                  {
                      fbean.setItemGradingData(data);
                      fbean.setResponse(formattedText.convertFormattedTextToPlaintext(data.getAnswerText()));
                      if (answer.getText() == null)
                      {
                          answer.setText("");
                      }
                      fbean.setIsCorrect(gradingService.getCalcQResult(data, item, answersMap, i));
                  }
              }
          }
          fins.add(fbean);
      }

      bean.setCalculatedQuestionAnswer(commaDelimitedCalcQuestionAnswers(item , delivery, bean));

      FinBean fbean = new FinBean();
      fbean.setText(i < instructionSegments.size() ? instructionSegments.get(i) : "");
      fbean.setHasInput(Boolean.FALSE);
      fins.add(fbean);

      bean.setFinArray((ArrayList) fins);

  }

  public void populateImageMapQuestion(ItemDataIfc item, ItemContentsBean bean, Map publishedAnswerHash)
  {	
	bean.setImageSrc(item.getImageMapSrc());
	bean.setImageAltText(item.getImageMapAltText());

	Iterator iter = item.getItemTextArraySorted().iterator();
    int j = 1;
    List beans = new ArrayList();
    List newAnswers = new ArrayList();
    while (iter.hasNext())
    {

      ItemTextIfc text = (ItemTextIfc) iter.next();
      ImageMapQuestionBean mbean = new  ImageMapQuestionBean();
      mbean.setText(Integer.toString(j++) + ". " + text.getText());
      mbean.setItemText(text);
      mbean.setItemContentsBean(bean);

      Iterator iter2 = text.getAnswerArraySorted().iterator();

      while (iter2.hasNext())
      {

        AnswerIfc answer = (AnswerIfc) iter2.next();
        newAnswers.add(answer.getText());
      }
      
      GradingService gs = new GradingService();
      
      iter2 = bean.getItemGradingDataArray().iterator();
      while (iter2.hasNext())
      {
        ItemGradingData data = (ItemGradingData) iter2.next();
        if (data.getPublishedItemTextId().equals(text.getId()))
        {
          mbean.setItemGradingData(data);
		  if (data.getIsCorrect() != null &&
				  data.getIsCorrect().booleanValue())
		  {
			  mbean.setIsCorrect(true);
		  }
		  else
		  {
			  mbean.setIsCorrect(false);
		  }
 
          if (data.getAnswerText() != null)
          {
            mbean.setResponse(data.getAnswerText());
          }
          break;
        }
      }

      beans.add(mbean);
    }
    bean.setMatchingArray(beans);
    bean.setAnswers(newAnswers); // Change the answers to just text

  }
  
  public String getAgentString(){
    PersonBean person = (PersonBean) ContextUtil.lookupBean("person");
    String agentString = person.getId();
    return agentString;
  }

  //added by daisy, used by DeliverBean.addMediaToItemGrading
  public void processAction(ActionEvent ae, boolean resetPageContents) throws
    AbortProcessingException{
    this.resetPageContents = resetPageContents;
    processAction(null);
  }

  public String getPublishedAssessmentId(DeliveryBean delivery){
    String id = ContextUtil.lookupParam("publishedId");
    if (id == null || id.equals("") || id.equals("null")){    
      id = delivery.getAssessmentId();
    }
    return id;
  }

  protected void clearElapsedTime(DeliveryBean delivery){
    if (!delivery.isTimeRunning()) {
      delivery.setTimeElapse(null);
    }
    delivery.setTimeOutSubmission("false");

    if (delivery.getTimeElapse() == null){
      delivery.setTimeElapse("0");
    }
  }

  protected void setFeedbackMode(DeliveryBean delivery){
    int action = delivery.getActionMode();
    String showfeedbacknow = ContextUtil.lookupParam("showfeedbacknow");
    delivery.setFeedback("false");
    delivery.setNoFeedback("false");
    switch (action){
    case 1: // take assessment
    case 5: // take assessment via url
            // Do not trust the showfeedbacknow request parameter on its own: while
            // actively taking, feedback is only served when Immediate Feedback is configured.
            // This is the server-side entitlement check behind the (hidden) Feedback link, so a
            // forged parameter cannot reveal "on specific dates" feedback during a take.
            if (showfeedbacknow != null && showfeedbacknow.equals("true")
                && delivery.getFeedbackComponent() != null && delivery.getFeedbackComponent().getShowImmediate()) {
              delivery.setFeedback("true");
            }
            break;
    case 2: // preview assessment
            if (showfeedbacknow != null && showfeedbacknow.equals("true")) {
              delivery.setFeedback("true");
            }
            break;
    case 3: // review assessment
            if (delivery.getFeedbackComponent()!=null) { 
                if(delivery.getFeedbackComponent().getShowImmediate() || delivery.getFeedbackComponent().getShowOnSubmission()){
                    delivery.setFeedback("true");
                } else if(delivery.getFeedbackComponent().getShowDateFeedback() && delivery.getSettings()!= null) {
                    if(delivery.getSettings().getFeedbackDate()!=null && delivery.getSettings().getFeedbackEndDate()==null){
                        delivery.setFeedback(String.valueOf(new Date().after(delivery.getSettings().getFeedbackDate())));
                    } else if(delivery.getSettings().getFeedbackDate()!=null && delivery.getSettings().getFeedbackEndDate()!=null){
                        delivery.setFeedback(String.valueOf(new Date().after(delivery.getSettings().getFeedbackDate()) && new Date().before(delivery.getSettings().getFeedbackEndDate())));
                    }
                }
            }
            break;
    case 4: // grade assessment
            delivery.setFeedback("true");
            break; 
    default:break;
    }

    String nofeedback = ContextUtil.lookupParam("nofeedback");
    if (nofeedback != null && nofeedback.equals("true")) {
      delivery.setNoFeedback("true");
    }
  }

  public PublishedAssessmentFacade getPublishedAssessment(DeliveryBean delivery, String id){
    PublishedAssessmentFacade publishedAssessment = null;
    if (delivery.getPublishedAssessment() != null &&
        delivery.getPublishedAssessment().getPublishedAssessmentId().toString().
        equals(id)) {
      publishedAssessment = delivery.getPublishedAssessment();
    }
    else {
      try{
        publishedAssessment =
          (new PublishedAssessmentService()).getPublishedAssessment(id);
	delivery.setPublishedAssessment(publishedAssessment);
      }
      catch(Exception e){
        log.warn(e.getMessage());
      }
    }
    return publishedAssessment;
  }

  public void setShowStudentScore(DeliveryBean delivery, PublishedAssessmentFacade publishedAssessment){
    if (Boolean.TRUE.equals(
        publishedAssessment.getAssessmentFeedback().getShowStudentScore())) {
      if (delivery.getFeedbackComponent()!=null && 
          delivery.getFeedbackComponent().getShowDateFeedback() && !delivery.isFeedbackOnDate())
        delivery.setShowStudentScore(false);
      else
        delivery.setShowStudentScore(true);
    } else {
      delivery.setShowStudentScore(false);
    }
  }

  public void setShowStudentQuestionScore(DeliveryBean delivery, PublishedAssessmentFacade publishedAssessment){
	int action = delivery.getActionMode();
	// Score should always be shown in grading flow 
	if (DeliveryBean.GRADE_ASSESSMENT == action) {
		delivery.setShowStudentQuestionScore(true);
	} else if (Boolean.TRUE.equals(publishedAssessment.getAssessmentFeedback().getShowStudentQuestionScore())) {
      if (delivery.getFeedbackComponent()!=null && 
    		  ((delivery.getFeedbackComponent().getShowDateFeedback() && !delivery.isFeedbackOnDate()) ||
    		  ((DeliveryBean.TAKE_ASSESSMENT == action || DeliveryBean.TAKE_ASSESSMENT_VIA_URL == action) && delivery.getFeedbackComponent().getShowOnSubmission())))
        delivery.setShowStudentQuestionScore(false);
      else
        delivery.setShowStudentQuestionScore(true);
    } else {
      delivery.setShowStudentQuestionScore(false);
    }
  }

  private void setDisplayByAssessment(DeliveryBean delivery){
    delivery.getSettings().setFormatByAssessment(true);
    delivery.getSettings().setFormatByPart(false);
    delivery.getSettings().setFormatByQuestion(false);
  }

  protected void setDeliverySettings(DeliveryBean delivery, PublishedAssessmentFacade publishedAssessment){
    if (delivery.getSettings() == null){
      BeginDeliveryActionListener listener = new BeginDeliveryActionListener();
      listener.populateBeanFromPub(delivery, publishedAssessment);
    }
  }

  public void overloadItemData(DeliveryBean delivery, Map itemGradingHash,
                               PublishedAssessmentFacade publishedAssessment){

    // We're going to overload itemGradingHash with the sequence in case
    // renumbering is turned off.
    itemGradingHash.put("sequence", 0L);
    long items = 0;
    int sequenceno = 1;
    if (publishedAssessment != null && publishedAssessment.getSectionArraySorted() != null) {    	
    	Iterator i1 = publishedAssessment.getSectionArraySorted().iterator();
    	while (i1.hasNext())
    	{
    		SectionDataIfc section = (SectionDataIfc) i1.next();
    		Iterator i2 = null;

    		List<ItemDataIfc> itemlist = section.getItemArray();
    		long seed = 0;
    		if (delivery.getActionMode()==DeliveryBean.GRADE_ASSESSMENT) {
    			StudentScoresBean studentscorebean = (StudentScoresBean) ContextUtil.lookupBean("studentScores");
    			seed = getSeed(section, delivery, (long) studentscorebean.getStudentId().hashCode());
    		}
    		else {
    			seed = getSeed(section, delivery, (long) AgentFacade.getAgentString().hashCode());
    		}

    		// adding fixed questions
    		List<ItemDataIfc> sortedlist = itemlist.stream()
    			.filter(item -> ((PublishedItemData) item).getIsFixed())
    			.collect(Collectors.toList());

    		// removing isFixed questions from itemlist
    		itemlist.removeIf(item -> ((PublishedItemData) item).getIsFixed());

    		// getting all hashes from the sortedlist
    		List<String> distinctHashValues = sortedlist.stream()
    			.filter(item -> item instanceof PublishedItemData)
    			.map(item -> ((PublishedItemData) item).getHash())
    			.distinct()
    		 	.collect(Collectors.toList());

    		// removing from itemlist if there are hashes repeated -> avoid fixed questions on the random draw
    		itemlist.removeIf(item -> item instanceof PublishedItemData &&
    								  distinctHashValues.stream().anyMatch(hash -> hash.equals(item.getHash())));

    		// adding randow draw
    		sortedlist.addAll(getItemArraySortedWithRandom(section, itemlist, seed));
    		i2 = sortedlist.iterator();

    		while (i2.hasNext()) {
    			items = items + 1; // bug 464
    			ItemDataIfc item = (ItemDataIfc) i2.next();
    			itemGradingHash.put("sequence" + item.getItemId().toString(), sequenceno++);
    		}
    	}
    }
    itemGradingHash.put("items", items);
  }

  private void setGraderComment(DeliveryBean delivery){
    if (delivery.getAssessmentGrading() != null) {
      delivery.setGraderComment
        (delivery.getAssessmentGrading().getComments());
    }
    else {
      delivery.setGraderComment(null);
    }
  }

  protected void setTimer(DeliveryBean delivery, PublishedAssessmentFacade publishedAssessment, boolean fromBeginAssessment, boolean isFirstTimeBegin){
    // i hope to use the property timedAssessment but it appears that this property
    // is not recorded properly in DB - daisyf
    int timeLimit = 0;
    AssessmentAccessControlIfc control = publishedAssessment.getAssessmentAccessControl();
    AssessmentGradingData ag = delivery.getAssessmentGrading();

    delivery.setBeginTime(ag.getAttemptDate());

		// Handle Extended Time Information
		ExtendedTimeDeliveryService extendedTimeDeliveryService = new ExtendedTimeDeliveryService(publishedAssessment);
		if (extendedTimeDeliveryService.hasExtendedTime()) {
			if (extendedTimeDeliveryService.getTimeLimit() > 0)
				publishedAssessment.setTimeLimit(extendedTimeDeliveryService.getTimeLimit());
			publishedAssessment.setDueDate(extendedTimeDeliveryService.getDueDate());
			publishedAssessment.setRetractDate(extendedTimeDeliveryService.getRetractDate());
		}
    
    String timeLimitInSetting = control.getTimeLimit() == null ? "0" : control.getTimeLimit().toString();
    String timeBeforeDueRetract = delivery.getTimeBeforeDueRetract(timeLimitInSetting);
    boolean isTimedAssessmentBySetting = delivery.isHasTimeLimit() && 
    		control.getTimeLimit() != null && control.getTimeLimit().intValue() > 0;
    //boolean turnIntoTimedAssessment = false;
    boolean releaseToAnonymouse = control.getReleaseTo() != null && control.getReleaseTo().indexOf("Anonymous Users")> -1;
    
    // Turn into timed assessment if:
    // 1. Not release to anonymous users
    // 2. Not from Auto Save, File Upload, or Table of Content (skipFlag == true)
    // 3. Not during Retake
    // 4. Not a timed assessment (timed assessment setting is not selected)
    // 5. time limit less than 30 min
    if (!delivery.isTurnIntoTimedAssessment() && !releaseToAnonymouse && !delivery.isSkipFlag() && delivery.getActualNumberRetake() >= delivery.getNumberRetake() && 
    		!isTimedAssessmentBySetting && (!"0".equals(timeBeforeDueRetract) && Integer.parseInt(timeBeforeDueRetract) <= 1800)) {
    	delivery.setTurnIntoTimedAssessment(true);
    }
    
    // reset skipFlag
    delivery.setSkipFlag(false);  
    
    delivery.setTurnIntoTimedAssessment(delivery.isTurnIntoTimedAssessment());
    if (delivery.isTurnIntoTimedAssessment() && !delivery.isHasShowTimeWarning() && (delivery.getDueDate() != null || delivery.getRetractDate() != null)) {
    	delivery.setShowTimeWarning(true);
    	delivery.setHasShowTimeWarning(true);
    } else {
    	delivery.setShowTimeWarning(false);
    }

    if (isTimedAssessmentBySetting) {
    	timeLimit = delivery.evaluateTimeLimit(publishedAssessment,fromBeginAssessment, extendedTimeDeliveryService.getTimeLimit());
    } else if (delivery.isTurnIntoTimedAssessment()) {
   		timeLimit = Integer.parseInt(delivery.updateTimeLimit(timeLimitInSetting));
    }    

    if (timeLimit==0) 
      delivery.setTimeRunning(false);
    else{
      delivery.setTimeRunning(true);
      delivery.setTimeLimit(timeLimit+"");

      // if assessment is half done, load setting saved in DB,
      // else set time elapsed as 0
      if (delivery.isTimeRunning() && delivery.isBeginAssessment()){
    	// no backend timer for non-timed assessment  
    	if (!delivery.isTurnIntoTimedAssessment()) {
    		queueTimedAssessment(delivery, timeLimit, fromBeginAssessment, publishedAssessment, isFirstTimeBegin);
    	}
        delivery.setBeginAssessment(false);
      } else{ // in midst of assessment taking, sync it with timedAG
        TimedAssessmentQueue queue = TimedAssessmentQueue.getInstance();
        TimedAssessmentGradingModel timedAG = queue.get(ag.getAssessmentGradingId());
        if (timedAG != null)
          syncTimeElapsedWithServer(timedAG, delivery, isFirstTimeBegin);
      }

      if (delivery.getLastTimer()==0){
        delivery.setLastTimer((new Date()).getTime()); //set the time when the user click Begin Assessment
      }
    }
  }

  private void queueTimedAssessment(DeliveryBean delivery, int timeLimit, boolean fromBeginAssessment, PublishedAssessmentFacade publishedAssessment, boolean isFirstTimeBegin){
	  AssessmentGradingData ag = delivery.getAssessmentGrading();
	  TimedAssessmentQueue queue = TimedAssessmentQueue.getInstance();
	  TimedAssessmentGradingModel timedAG = queue.get(ag.getAssessmentGradingId());
	  if (isFirstTimeBegin){
		  timedAG = new TimedAssessmentGradingModel(ag.getAssessmentGradingId(), 
				  timeLimit, timeLimit,
				  new Date(), new Date(), // need modify later
				  false, getTimerId(delivery), publishedAssessment);
		  queue.add(timedAG);
		  
		  delivery.setTimeElapse("0");
	  } else{
		  if (timedAG == null){
			  int timeElapsed  = Math.round((new Date().getTime() - ag.getAttemptDate().getTime())/1000.0f);
			  timedAG = new TimedAssessmentGradingModel(ag.getAssessmentGradingId(), 
					  timeLimit, timeLimit - timeElapsed,
					  new Date(), new Date(), 
					  false, getTimerId(delivery), publishedAssessment);
			  queue.add(timedAG);
			  delivery.setTimeElapse(String.valueOf(timeElapsed));
		  } else {
			  // if timedAG exists && beginAssessment==true, this is dodgy. It means that
			  // users may have exited the assessment via unusual mean (e.g. clicking at
			  // a leftnav bar link). In order to return to the assessment that he is taking,
			  // he must go through the beginAssessment screen again, hence, beginAssessment is set
			  // to true again. In this case, we need to sync up the JScript time with the server time
			  // We need to correct 2 settings based on timedAG: delivery.timeElapse
			  syncTimeElapsedWithServer(timedAG, delivery, false);
		  }
	  }
  }

  private void syncTimeElapsedWithServer(TimedAssessmentGradingModel timedAG, DeliveryBean delivery, boolean isFirstTimeBegin){
	    AssessmentGradingData ag = delivery.getAssessmentGrading();

        // this is to cover the scenerio when user took an assessment, Save & Exit, Then returned at a
        // later time, we need to account for the time taht he used before
        int timeElapsed  = Math.round((new Date().getTime() - ag.getAttemptDate().getTime())/1000.0f);
        log.debug("***setTimeElapsed="+timeElapsed);
	    ag.setTimeElapsed(Integer.valueOf(timeElapsed));

	    // not sure why isLate lost its value, so setting it again here
	    ag.setIsLate(Boolean.FALSE);
	    GradingService gradingService = new GradingService();
	    gradingService.updateTimedAttemptElapsedTime(ag.getAssessmentGradingId(), timeElapsed);
	    delivery.setTimeElapse(ag.getTimeElapsed().toString());
	  }

  protected AssessmentGradingData createAssessmentGrading(
                                PublishedAssessmentFacade publishedAssessment){
    AssessmentGradingData adata = new AssessmentGradingData();
    adata.setAgentId(getAgentString());
    adata.setPublishedAssessmentId(publishedAssessment.getPublishedAssessmentId());
    adata.setForGrade(Boolean.FALSE);
    adata.setAttemptDate(new Date());
    adata.setIsLate(Boolean.FALSE);
    adata.setStatus(Integer.valueOf(0));
    adata.setTotalOverrideScore(Double.valueOf(0));
    adata.setTimeElapsed(Integer.valueOf("0"));
    GradingService gradingService = new GradingService();
    gradingService.saveOrUpdateAssessmentGrading(adata);
    return adata;
  }

  protected void setAttemptDateIfNull(AssessmentGradingData ag){
	  if (ag.getAttemptDate() == null) {
		  ag.setAttemptDate(new Date());
		  GradingService gradingService = new GradingService();
		  gradingService.saveOrUpdateAssessmentGrading(ag);
	  }
  }
  
  /* this method takes the list returned from the data/dao class, and checks for part type and returns a sorted list of items. If part type is not random then return the original list
  */
  private List<ItemDataIfc> getItemArraySortedWithRandom(SectionDataIfc part, List<ItemDataIfc> list, long seed) {

    Integer numberToBeDrawn= null;

    if (part.getSectionMetaDataByLabel(SectionDataIfc.AUTHOR_TYPE) != null && (part.getSectionMetaDataByLabel(SectionDataIfc.AUTHOR_TYPE).equals(SectionDataIfc.RANDOM_DRAW_FROM_QUESTIONPOOL.toString()) ||
         part.getSectionMetaDataByLabel(SectionDataIfc.AUTHOR_TYPE).equals(SectionDataIfc.FIXED_AND_RANDOM_DRAW_FROM_QUESTIONPOOL.toString()) ||
         part.getSectionMetaDataByLabel(SectionDataIfc.AUTHOR_TYPE).equals(SectionDataIfc.RANDOM_DRAW_FROM_QUESTIONPOOLS.toString()))) {

      // same ordering for each student
      List randomsample = new ArrayList();
      Collections.shuffle(list,  new Random(seed));

      if (part.getSectionMetaDataByLabel(SectionDataIfc.NUM_QUESTIONS_DRAWN) !=null ) {
        numberToBeDrawn= Integer.valueOf(part.getSectionMetaDataByLabel(SectionDataIfc.NUM_QUESTIONS_DRAWN));
      }

      int samplesize = 0;
      if (numberToBeDrawn != null) {
    	  samplesize = numberToBeDrawn.intValue();
      }

      for (int i=0; i<samplesize && i<list.size(); i++){
        randomsample.add(list.get(i));
      }
      return randomsample;

    }
    else if((part.getSectionMetaDataByLabel(SectionDataIfc.QUESTIONS_ORDERING)!=null ) && (part.getSectionMetaDataByLabel(SectionDataIfc.QUESTIONS_ORDERING).equals(SectionDataIfc.RANDOM_WITHIN_PART.toString())) ){
         // same ordering for each student
    Collections.shuffle(list,  new Random(seed));
    return list;

    }
    else {
    Collections.sort(list);
    return list;
    }
  }

  // SAK-6990: if DeliveryActionListener is called by beginTakingAssessment.jsp, a timerId
  // is assigned to timedAssessment that we need to attach to TimedAssessmentGradingModel
  private String getTimerId(DeliveryBean delivery){
    String timerId = (String) ContextUtil.lookupParam("timerId");
    log.debug("***timerId="+timerId);
    return timerId;
  }
  
  private long getSeed(SectionDataIfc sectionData, DeliveryBean delivery, long userSeed) {
	  long seed = userSeed;
	  // If the section has a previous seed we must use it to use the same order.
	  String sectionRandomizationSeed = sectionData.getSectionMetaDataByLabel(SectionDataIfc.RANDOMIZATION_SEED);
	  if (StringUtils.isNotBlank(sectionRandomizationSeed)) {
	      seed += Long.parseLong(sectionRandomizationSeed);
	  }
	  log.debug("input seed = " + seed);
	  if (sectionData.getSectionMetaDataByLabel(SectionDataIfc.RANDOMIZATION_TYPE) != null && sectionData.getSectionMetaDataByLabel(SectionDataIfc.RANDOMIZATION_TYPE).equals(SectionDataIfc.PER_SUBMISSION)) {
		  Long id = delivery.getAssessmentGradingId();
		  log.debug("assessmentGradingId = " + id);
		  if (delivery.getActionMode() == 2) { // this happens during preview assessment
			  log.debug("preview assessment: seed = " + seed);
		  }
		  else if (id != null) {
			  seed = (long) (id.toString() + "_" + sectionData.getSectionId().toString()).hashCode();
			  log.debug("seed = " + seed);
		  }
		  else {
			  log.error("assessmentGradingId is null");
		  }
	  }
	  return seed;
  }

  // Set the published assessment status here
  // If it is retracted for edit, redirect to an error page
  protected void setStatus(DeliveryBean delivery, PublishedAssessmentService pubService, Long publishedAssessmentId) {
	Integer status = pubService.getPublishedAssessmentStatus(publishedAssessmentId);
	delivery.getPublishedAssessment().setStatus(status);
  }
  
  /**
   * CALCULATED_QUESTION
   * This returns the comma and space delimited answer key for display such as "42.1, 23.19"
   */
  private String commaDelimitedCalcQuestionAnswers(ItemDataIfc item, DeliveryBean delivery, ItemContentsBean itemBean) {
	  long gradingId = determineCalcQGradingId(delivery);
	  String agentId = determineCalcQAgentId(delivery, itemBean);
	  
	  String keysString = "";
	  String answer = "";

	Map<Integer, String> answersMap = new HashMap<>();
	LinkedHashMap<String, String> answersMapValues = new LinkedHashMap<>();
	LinkedHashMap<String, String> globalAnswersMapValues = new LinkedHashMap<>();
	LinkedHashMap<String, String> mainVariablesWithValues = new LinkedHashMap<>();

	List<List<String>> texts = gradingService.extractCalcQAnswersArray(answersMap, answersMapValues, globalAnswersMapValues, mainVariablesWithValues, item, gradingId, agentId);

	int answerSequence = 1; // this corresponds to the sequence value assigned in extractCalcQAnswersArray()
	int decimalPlaces = 3;
	while(answerSequence <= answersMap.size()) {
		  answer = (String) answersMap.get(answerSequence);
		  decimalPlaces = Integer.valueOf(answer.substring(answer.lastIndexOf(',')+1, answer.length()));
		  answer = answer.substring(0, answer.lastIndexOf("|")); // cut off extra data e.g. "|2,3"
		  // searching and replacing recursively global variables on the answer
		  answer = gradingService.checkingEmptyGlobalVariables(answer, mainVariablesWithValues, globalAnswersMapValues);
		  try {
		      answer = gradingService.processFormulaIntoValue(answer, decimalPlaces);
		  } catch (SamigoExpressionError e1) {
		      log.warn("Samigo calculated item ({}) calculation invalid: {}", item.getItemId(), e1.get());
		  }
		  
		  // We need the key formatted in scientificNotation
		  answer = gradingService.toScientificNotation(answer, decimalPlaces);
		  
		  keysString = keysString.concat(answer + ", ");
		  answerSequence++;
	}
	  if (keysString.length() > 2) {
		  keysString = keysString.substring(0, keysString.length()-2); // truncating the comma and blank on the end
	  }

	  //changing solutions ex: {{w}} with numbers
	  gradingService.replaceSolutionOnFeedbackWithNumbers(answersMapValues, item, texts);

	  return keysString;
  }

  /**
   * CALCULATED_QUESTION
   * We need the agentIds in order to properly set the pseudorandom seed
   * for calculated questions.
   */
  private String determineCalcQAgentId(DeliveryBean delivery, ItemContentsBean itemBean) {
	  String agentId = "";
	  if (delivery.getAssessmentGradingId() != null) { //not a preview
		  	if (delivery.getAssessmentGrading() != null) {
		  		agentId = delivery.getAssessmentGrading().getAgentId();
		  	}
		  	else { // Instructor or TA is accessing the data
		  		if (itemBean.getItemGradingDataArray().size() == 0) {
		  			return "error";
		  		}
		  		Iterator iterForAgent = itemBean.getItemGradingDataArray().iterator();
		  		ItemGradingData dataForAgent = (ItemGradingData) iterForAgent.next();
		  		agentId = dataForAgent.getAgentId();
		  	}
	  }
	  else { // preview
	  	// give the instructor a random value each time for this
	  	agentId = "instructor_preview"; // doesn't really matter for preview
	  }
	  return agentId;
  }
  
  /**
   * CALCULATED_QUESTION
   * We need the gradingIds in order to properly set the pseudorandom seed
   * for calculated questions.
   */
  private long determineCalcQGradingId(DeliveryBean delivery) {
	  long gradingId = 0;
	  if (delivery.getAssessmentGradingId() != null) { //not a preview
		  	gradingId = delivery.getAssessmentGradingId();
	  }
	  else { // preview
	  	// no grading row exists yet, so fall back to the preview's own seed. It has to come from the
	  	// bean rather than be drawn here: this method is called once for the question text and again
	  	// for the answer key, and those two have to be generated from the same seed to agree.
	  	gradingId = delivery.getPreviewGradingId();
	  }
	  return gradingId;
  }
  
}
