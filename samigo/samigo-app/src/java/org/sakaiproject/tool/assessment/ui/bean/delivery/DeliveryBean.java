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
package org.sakaiproject.tool.assessment.ui.bean.delivery;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.Serializable;
import java.nio.file.Files;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.faces.bean.SessionScoped;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.bean.ManagedBean;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;

import org.jsoup.nodes.Document;

import org.apache.commons.lang3.StringUtils;

import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.event.api.EventTrackingService;
import org.sakaiproject.event.api.NotificationService;
import org.sakaiproject.portal.util.PortalUtils;
import org.sakaiproject.samigo.util.SamigoConstants;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SitePage;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.time.api.UserTimeService;
import org.sakaiproject.tool.api.Placement;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.tool.api.ToolManager;
import org.sakaiproject.tool.assessment.data.dao.assessment.AssessmentAccessControl;
import org.sakaiproject.tool.assessment.data.dao.assessment.EventLogData;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedItemData;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedItemText;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedSectionData;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedSecuredIPAddress;
import org.sakaiproject.tool.assessment.data.dao.grading.AssessmentGradingAttachment;
import org.sakaiproject.tool.assessment.data.dao.grading.AssessmentGradingData;
import org.sakaiproject.tool.assessment.data.dao.grading.ItemGradingData;
import org.sakaiproject.tool.assessment.data.dao.grading.MediaData;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentAccessControlIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentBaseIfc;
import org.sakaiproject.tool.assessment.data.ifc.assessment.AssessmentMetaDataIfc;
import org.sakaiproject.tool.assessment.data.ifc.shared.TypeIfc;
import org.sakaiproject.tool.assessment.facade.AgentFacade;
import org.sakaiproject.tool.assessment.facade.AuthzQueriesFacadeAPI;
import org.sakaiproject.tool.assessment.facade.EventLogFacade;
import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacade;
import org.sakaiproject.tool.assessment.services.DataException;
import org.sakaiproject.tool.assessment.services.FinFormatException;
import org.sakaiproject.tool.assessment.services.GradingService;
import org.sakaiproject.tool.assessment.services.GradingService.TimedAttemptClosedException;
import org.sakaiproject.tool.assessment.services.SaLengthException;
import org.sakaiproject.tool.assessment.services.assessment.EventLogService;
import org.sakaiproject.tool.assessment.services.assessment.PublishedAssessmentService;
import org.sakaiproject.tool.assessment.services.assessment.SecureDeliverySeb;
import org.sakaiproject.tool.assessment.shared.api.assessment.SecureDeliveryServiceAPI;
import org.sakaiproject.tool.assessment.shared.api.assessment.SecureDeliveryServiceAPI.Phase;
import org.sakaiproject.tool.assessment.shared.api.assessment.SecureDeliveryServiceAPI.PhaseStatus;
import org.sakaiproject.tool.assessment.ui.bean.author.PublishedAssessmentSettingsBean;
import org.sakaiproject.tool.assessment.ui.bean.shared.PersonBean;
import org.sakaiproject.tool.assessment.ui.bean.util.Validator;
import org.sakaiproject.tool.assessment.ui.listener.delivery.BeginDeliveryActionListener;
import org.sakaiproject.tool.assessment.ui.listener.delivery.DeliveryActionListener;
import org.sakaiproject.tool.assessment.ui.listener.delivery.LinearAccessDeliveryActionListener;
import org.sakaiproject.tool.assessment.ui.listener.delivery.SubmitToGradingActionListener;
import org.sakaiproject.tool.assessment.ui.listener.select.SelectActionListener;
import org.sakaiproject.tool.assessment.ui.listener.util.ContextUtil;
import org.sakaiproject.tool.assessment.ui.model.delivery.TimedAssessmentGradingModel;
import org.sakaiproject.tool.assessment.ui.queue.delivery.TimedAssessmentQueue;
import org.sakaiproject.tool.assessment.ui.web.session.SessionUtil;
import org.sakaiproject.tool.assessment.util.ExtendedTimeDeliveryService;
import org.sakaiproject.user.api.PreferencesService;
import org.sakaiproject.util.api.FormattedText;
import org.sakaiproject.util.ResourceLoader;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.context.support.SpringBeanAutowiringSupport;

/* For delivery: Delivery backing bean */
@Slf4j
@ManagedBean(name="delivery")
@SessionScoped
public class DeliveryBean extends SpringBeanAutowiringSupport implements Serializable {

  @Autowired
  @Qualifier("AuthzQueriesFacade")
  private AuthzQueriesFacadeAPI authzQueriesFacade;

  @Autowired
  @Qualifier("SecureDeliveryServiceAPI")
  private SecureDeliveryServiceAPI secureDeliveryService;

  public static final String LINEAR_ACCESS = "1";
  public static final int TAKE_ASSESSMENT = 1;
  public static final int PREVIEW_ASSESSMENT = 2;
  public static final int REVIEW_ASSESSMENT = 3;
  public static final int GRADE_ASSESSMENT = 4;
  public static final int TAKE_ASSESSMENT_VIA_URL = 5;

  private static final String MATHJAX_SRC_PATH_SAKAI_PROP = "portal.mathjax.src.path";

  @Autowired
  @Qualifier("org.sakaiproject.event.api.EventTrackingService")
  private EventTrackingService eventTrackingService;
  @Autowired
  @Qualifier("org.sakaiproject.util.api.FormattedText")
  private FormattedText formattedText;
  @Autowired
  @Qualifier("org.sakaiproject.user.api.PreferencesService")
  private PreferencesService preferencesService;
  @Autowired
  @Qualifier("org.sakaiproject.component.api.ServerConfigurationService")
  private ServerConfigurationService serverConfigurationService;
  @Autowired
  @Qualifier("org.sakaiproject.tool.api.SessionManager")
  private SessionManager sessionManager;
  @Autowired
  @Qualifier("org.sakaiproject.site.api.SiteService")
  private SiteService siteService;
  @Autowired
  @Qualifier("org.sakaiproject.tool.api.ToolManager")
  private ToolManager toolManager;
  @Autowired
  @Qualifier("org.sakaiproject.time.api.UserTimeService")
  private UserTimeService userTimeService;

  private String questionProgressUnansweredPath;
  private String questionProgressAnsweredPath;
  private String questionProgressMardPath;
  private String accessbase;
  private String mathjaxSrcPath;
  private String recPath;

  @Getter @Setter
  private String assessmentId;
  @Getter @Setter
  private String assessmentTitle;
  @Getter @Setter
  private boolean honorPledge;
  private Locale locale;
  @Getter
  private String localeString;
  @Getter @Setter
  private List markedForReview;
  @Getter @Setter
  private List blankItems;
  @Getter @Setter
  private List markedForReviewIdents;
  @Getter @Setter
  private List blankItemIdents;
  @Getter @Setter
  private boolean reviewMarked;
  @Getter @Setter
  private boolean reviewAll;
  @Getter @Setter
  private boolean reviewBlank;
  @Getter @Setter
  private boolean displayMardForReview;
  @Getter @Setter
  private int itemIndex;
  @Getter @Setter
  private int size;
  @Getter @Setter
  private String action;
  @Getter @Setter
  private Date beginTime;
  @Getter @Setter
  private String endTime;
  @Getter @Setter
  private String currentTime;
  @Getter @Setter
  private String multipleAttempts;
  @Getter @Setter
  private String timeOutSubmission;
  @Getter @Setter
  private String submissionTicket;
  @Getter
  private String timeElapse;
  @Getter @Setter
  private String backupTimeElapse;
  @Getter @Setter
  private int sectionIndex;
  @Getter @Setter
  private boolean previous;
  @Getter @Setter
  private String duration;
  // this is the PublishedAccessControl.finalPageUrl
  @Getter @Setter
  private String url;
  @Getter @Setter
  private String confirmation;
  @Getter @Setter
  private String outcome;
  @Getter @Setter
  private String receiptEmailSetting;
  @Getter @Setter
  private Map<String, MediaData> submissionFiles = new HashMap<>();

  //Settings
  @Setter
  private String questionLayout;
  @Getter @Setter
  private String navigation;
  @Getter @Setter
  private String numbering;
  @Getter @Setter
  private String feedback;
  @Getter @Setter
  private String noFeedback;
  @Getter @Setter
  private String statistics;
  @Getter @Setter
  private String creatorName;
  @Getter @Setter
  private FeedbackComponent feedbackComponent;
  @Getter @Setter
  private String feedbackComponentOption;
  @Getter @Setter
  private boolean feedbackOnDate;
  @Getter @Setter
  private String errorMessage;
  @Setter
  private SettingsDeliveryBean settings;
  @Getter @Setter
  private Date dueDate;
  @Getter @Setter
  private Date adjustedTimedAssesmentDueDate;
  @Setter
  private Date retractDate;
  @Getter @Setter
  private boolean statsAvailable;
  @Getter @Setter
  private boolean submitted;
  // True if the assessment was completely submitted
  @Getter @Setter
  private boolean assessmentSubmitted = false;
  @Getter @Setter
  private boolean graded;
  @Setter
  private String graderComment;
  @Getter @Setter
  private List<AssessmentGradingAttachment> assessmentGradingAttachmentList;
  @Getter @Setter
  private boolean hasAssessmentGradingAttachment;
  @Getter @Setter
  private String rawScore;
  @Getter @Setter
  private String grade;
  @Getter @Setter
  private Date submissionDate;
  @Getter @Setter
  private Date submissionTime;
  @Getter @Setter
  private String image;
  @Getter @Setter
  private boolean hasImage;
  @Getter @Setter
  private String instructorMessage;
  @Getter @Setter
  private String courseName;
  @Getter @Setter
  private String timeLimit;
  @Getter @Setter
  private String backupTimeLimit;
  @Getter @Setter
  private int timeLimit_hour;
  @Getter @Setter
  private int timeLimit_minute;
  @Getter @Setter
  private String timeLimitString;
  /**
   * Bean with table of contents information and
   * a list of all the sections in the assessment
   * which in  turn has a list of all the item contents.
   */
  @Getter @Setter
  private ContentsDeliveryBean tableOfContents;
  @Getter @Setter
  private String submissionId;
  @Getter @Setter
  private String submissionMessage;
  @Getter @Setter
  private String instructorName;
  /**
   * Bean with a list of all the sections in the current page
   * which in turn has a list of all the item contents for the page.
   *
   * This is like the table of contents, but the selections are restricted to
   * that on one page.
   *
   *  Since these properties are on a page delivery basis--if:
   *  1. there is only one item per page the list of items will
   *  contain one item and the list of parts will return one part, or if--
   *
   *  2. there is one part per page the list of items will be that
   *  for that part only and there will only be one part, however--
   *
   *  3. if it is all parts and items on a single page there
   *  will be a list of all parts and items.
   *
   */
  @Getter @Setter
  private ContentsDeliveryBean pageContents;
  @Setter
  private int submissionsRemaining;
  @Getter @Setter
  private int totalSubmissions;
  @Getter @Setter
  private boolean forGrade;

  @Getter @Setter
  private String password;
  @Getter @Setter
  private int numberRetake;
  private boolean lastSave;
  @Getter @Setter
  private int actualNumberRetake;
  @Getter @Setter
  private Map itemContentsMap;

  // For paging
  @Getter @Setter
  private int partIndex;
  @Getter @Setter
  private int questionIndex;
  private boolean next_page;
  @Getter @Setter
  private boolean reload = true;
  @Getter @Setter
  private boolean nextEnabled;

  // daisy added these for SelectActionListener
  @Getter @Setter
  private boolean notTakeable = true;
  @Getter @Setter
  private boolean pastDue;
  @Getter @Setter
  private long subTime;
  @Getter @Setter
  private long raw;
  @Getter @Setter
  private String takenHours;
  @Getter @Setter
  private String takenMinutes;
  @Getter
  private AssessmentGradingData adata;
  @Getter
  private PublishedAssessmentFacade publishedAssessment;
  @Getter @Setter
  private Date feedbackDate;
  @Getter @Setter
  private Date feedbackEndDate;
  @Getter @Setter
  private String feedbackDelivery;
  @Getter @Setter
  private String showScore;
  @Getter @Setter
  private boolean hasTimeLimit;
  private boolean isMoreThanOneQuestion;
  @Getter @Setter
  private boolean toolHidden;
  @Getter @Setter
  private Integer scoringType;
  
  // daisyf added for servlet Login.java, to support anonymous login with publishedUrl
  @Getter @Setter
  private boolean anonymousLogin = false;
  @Getter @Setter
  private boolean accessByUrlAndAuthorized = false;
  @Getter @Setter
  private String contextPath;

  // SAK-6990 daisyf added this for timed assessment, to check if mutiple windows were open during timed assessment
  @Getter @Setter
  private String timerId=null;

  /** Use serialVersionUID for interoperability. */
  private final static long serialVersionUID = -1090852048737428722L;
  @Getter @Setter
  private boolean showStudentScore;
  @Getter @Setter
  private boolean showStudentQuestionScore;

  // SAM-387 esmiley added to track if timer has been started in timed assessments
  @Getter @Setter
  private boolean timeRunning;
  // SAM-535 esmiley added to track JavaScript
  @Getter @Setter
  private String javaScriptEnabledCheck;

  //cwent
  @Setter
  private String siteId;

  @Getter @Setter
  private boolean beginAssessment;

  // this instance tracks if the Agent is taking a test via URL, as well as
  // current agent string (if assigned). SAK-1927: esmiley
  private AgentFacade deliveryAgent;

  @Getter @Setter
  private boolean noQuestions = false;

  // this assessmentGradingId is used to generate seed in getSeed(...) of DeliveryActaionListener.java
  // We need this because the assessmentGradingData in delivery bean might not be the one we want to display
  // especially for review assessment and grade assessment. In other word, if student has started taking another assessment, 
  // the assessmentGradingData in deliver bean will be the newly created one. Then, of course, the assessmentGradingId 
  // will be the new id which is not what we want in review assessment or grade assessment
  @Getter @Setter
  private Long assessmentGradingId;

  @Getter @Setter
  private Long nextAssessmentGradingId;

  // CALCULATED_QUESTION
  // Stands in for assessmentGradingId when previewing, where no grading row exists yet. It seeds the
  // pseudorandom variable values, so it has to stay stable for the life of the preview: a question's
  // text and its answer key are generated by separate calls, and a fresh value per call would make
  // the key disagree with the values shown in the question. Drawn here rather than lazily so that
  // concurrent requests on this session-scoped bean have nothing to race over. Never zero: the seed
  // is a product of this and the item id, and a zero would collapse it.
  @Getter
  private final long previewGradingId = ThreadLocalRandom.current().nextLong(1, 1000);

  @Getter @Setter
  private boolean fromTableOfContents;
  @Getter @Setter
  private int fileUploadSizeMax;

  @Getter @Setter
  private boolean isAnyInvalidFinInput;
  @Getter @Setter
  private String redrawAnchorName;
  
  // If set to true, delivery of the assessment is blocked.
  // This attribute is set to true if a secure delivery module is selected for the assessment and the security
  // check fails. If a module is selected, but is no longer installed or is disabled then the check is bypassed
  // and this attribute remains false.
  @Getter @Setter
  private boolean blockDelivery = false;
  
  // HTML fragment injected by the secure delivery module selected. Nothing is injected if no module has
  // been selected or if the selected module is no longer installed or disabled.
  @Getter @Setter
  private String secureDeliveryHTMLFragment;

  @Getter @Setter
  private PhaseStatus secureDeliveryStatus = null;

  @Getter @Setter
  private boolean isFromPrint;

  /**
   * Id of the throwaway assessment published so a draft could be rendered for print. Only set on
   * the print-a-draft path, and the only assessment the print flow is ever allowed to remove.
   */
  @Getter @Setter
  private String printPreviewPublishedId;

  private ExtendedTimeDeliveryService extendedTimeDeliveryService = null;

  @Getter
  private boolean itemTimersDisabled;

  @Getter @Setter
  private boolean showTimeWarning;
  @Getter @Setter
  private boolean showTimer = true;
  @Getter @Setter
  private boolean hasShowTimeWarning;
  @Getter @Setter
  private boolean turnIntoTimedAssessment;
  @Getter @Setter
  private boolean submitFromTimeoutPopup;
  @Getter @Setter
  private boolean skipFlag;
  @Getter
  private Date deadline;
  @Getter @Setter
  private boolean firstTimeTaking;
  @Setter
  private boolean timeExpired = false;
  @Setter @Getter
  private boolean trackingQuestions = false;
  @Getter @Setter
  private long lastTimer=0;

  // Rubrics
  @Getter @Setter
  private String rubricAssociation;

  @Getter @Setter
  private int actionMode;
  @Getter
  private String actionString;

  @Getter
  private String timeElapseAfterFileUpload;
  @Getter @Setter
  private double timeElapseDouble=0;
  @Getter @Setter
  private double timeElapseAfterFileUploadDouble;
  @Getter @Setter
  private String protocol;
  @Getter @Setter
  private long timeStamp;
  @Setter
  private Map publishedItemHash = new HashMap();
  @Setter
  private Map publishedItemTextHash = new HashMap();
  @Setter
  private Map publishedAnswerHash = new HashMap();
  @Getter @Setter
  private List attachmentList;

  @Getter @Setter
  private String secureToken;

  @Getter @Setter
  private boolean sebSetup;

  @Getter @Setter
  private String sebConfigUploadLink;

  @Getter @Setter
  private String sebLaunchLink;

  public DeliveryBean() {
    initialize();
  }

  public DeliveryBean(EventTrackingService eventTrackingService,
                      FormattedText formattedText,
                      PreferencesService preferencesService,
                      ServerConfigurationService serverConfigurationService,
                      SessionManager sessionManager,
                      SiteService siteService,
                      ToolManager toolManager,
                      UserTimeService userTimeService) {
    this.eventTrackingService = eventTrackingService;
    this.formattedText = formattedText;
    this.preferencesService = preferencesService;
    this.serverConfigurationService = serverConfigurationService;
    this.sessionManager = sessionManager;
    this.siteService = siteService;
    this.toolManager = toolManager;
    this.userTimeService = userTimeService;

    initialize();
  }

  private void initialize() {
    accessbase = serverConfigurationService.getAccessUrl();
    recPath = serverConfigurationService.getString("samigo.recommendations.path");
    mathjaxSrcPath = serverConfigurationService.getString(MATHJAX_SRC_PATH_SAKAI_PROP);

    questionProgressUnansweredPath = serverConfigurationService.getString("samigo.questionprogress.unansweredpath", "/images/whiteBubble15.png");
    questionProgressAnsweredPath = serverConfigurationService.getString("samigo.questionprogress.answeredpath", "/images/blackBubble15.png");
    questionProgressMardPath = serverConfigurationService.getString("samigo.questionprogress.mardpath", "/images/questionMarkBubble15.png");

    deliveryAgent = new AgentFacade();
    locale = preferencesService.getLocale(deliveryAgent.getAgentString());
    localeString = PortalUtils.getLocaleString(locale);
  }

  public TimeZone getUserTimeZone() {
    return userTimeService.getLocalTimeZone();
  }

  public String getBeginTimeString() {
	    if (beginTime == null) {
	      return "";
	    }

      return userTimeService.dateTimeFormat(beginTime, locale, DateFormat.MEDIUM);
  }

  public String getCurrentTimeElapse() {
    syncTimeElapsedWithServer();
    return timeElapse;
  }

  public void setTimeElapse(String timeElapse) {
    try{
      if (timeElapse!=null && !("").equals(timeElapse)
          && getTimeLimit()!=null && !("").equals(getTimeLimit())){
        if (!"0".equals(timeElapse)) {
          setBackupTimeElapse(timeElapse);
        }
        if (!"0".equals(getTimeLimit())) {
          setBackupTimeLimit(getTimeLimit());
        }
        double limit = (Double.valueOf(getTimeLimit()));
        double elapsed = (Double.valueOf(timeElapse));
        if (limit > elapsed)
          this.timeElapse = timeElapse;
        else
          this.timeElapse = getTimeLimit();
        setTimeElapseDouble((Double.valueOf(timeElapse)));
      }
    } catch (Exception e){
      log.warn("setTimeElapse error:"+e.getMessage());
    }
  }

  /**
   *
   *
   * @return
   */
  public int getDisplayIndex() {
    return this.itemIndex + 1;
  }

  //Settings
  public String getQuestionLayout() {
      if(getSettings().isFormatByQuestion()) {
          questionLayout = "1";
      } else if (getSettings().isFormatByPart()) {
          questionLayout = "2";
      } else if (getSettings().isFormatByAssessment()) {
          questionLayout = "3";
      }

    return questionLayout;
  }

  /*
   * Types of feedback in FeedbackComponent:
   *
   * SHOW CORRECT SCORE
   * SHOW STUDENT SCORE
   * SHOW ITEM LEVEL
   * SHOW SECTION LEVEL
   * SHOW GRADER COMMENT
   * SHOW STATS
   * SHOW QUESTION
   * SHOW RESPONSE
   */

  /**
   * @return
   */
  public SettingsDeliveryBean getSettings() {
    // SAM-1438 - We occasionally see the settings bean as null during
    // submission, within a JSF phase of deliverAssessment.jsp but it is
    // generally not reproducible. This block protects against the bug
    // by loading up the settings for this assessment. They are not assigned
    // to the local settings variable as to avoid changing any more behavior
    // than is needed. This is effectively a failsafe and diagnostic that
    // should not really be necessary.
	  
    if (settings == null) {
      Session session = sessionManager.getCurrentSession();
      StringBuilder sb = new StringBuilder(400);
      sb.append("SAM-1438 - Delivery settings bean is null.\n");
      if (session != null) {
        sb.append("         - User EID  : ").append(session.getUserEid()).append("\n");
        sb.append("         - User ID   : ").append(session.getUserId()).append("\n");
      } else {
        sb.append("         - Session is null. Cannot determine user.\n");
      }
      sb.append("         - Published Assessment ID: ");
      if (publishedAssessment == null) {
        sb.append("<null>\n");
      } else {
        sb.append(publishedAssessment.getPublishedAssessmentId()).append("\n");
        sb.append("         - Assessment Title       : ").append(publishedAssessment.getTitle()).append("\n");
        sb.append("         - Assessment Site ID     : ").append(publishedAssessment.getOwnerSiteId());
        // Setting the siteId in the bean may help in contexts like taking the exam via URL or lessons.
        this.setSiteId(publishedAssessment.getOwnerSiteId());
        BeginDeliveryActionListener listener = new BeginDeliveryActionListener();
        //settings variable may be populated by populateBeanFromPub
        listener.populateBeanFromPub(this, publishedAssessment);
      }
      log.warn(sb.toString());
    }

    //If the settings is still null, need to return something
    if (settings == null) {
      log.warn("SAM-2410 - Delivery settings bean is still null, returning an empty bean");
      SettingsDeliveryBean tempSettings = new SettingsDeliveryBean();
      return tempSettings;
    }
	
    return settings;
  }

  public String getAdjustedTimedAssesmentDueDateString () {
    if (adjustedTimedAssesmentDueDate == null) {
      return "";
    }

    return userTimeService.dateTimeFormat(adjustedTimedAssesmentDueDate, locale, DateFormat.MEDIUM);
  }

  public Date getRetractDate() {
    return (publishedAssessment != null && isAcceptLateSubmission()) ? retractDate : null;
  }

  public String getGraderComment() {
    if (graderComment == null) {
      return "";
    }
    return graderComment;
  }

  public String getRoundedRawScore() {
   try {
      String newscore= ContextUtil.getRoundedValue(rawScore, 2);
      return Validator.check(newscore, "N/A");
    } catch (Exception e) {
      // encountered some weird number format/locale
      return Validator.check(rawScore, "0");
    }
  }
  
  public String getRoundedRawScoreViaURL() {
	  if (adata.getFinalScore() != null){
		  rawScore = adata.getFinalScore().toString();
	  } else {
		  rawScore = "0";
	  }

	  try {
		  String newscore= ContextUtil.getRoundedValue(rawScore, 2);
		  return Validator.check(newscore, "N/A");
	  } catch (Exception e) {
		  // encountered some weird number format/locale
		  return Validator.check(rawScore, "0");
	  }
  }

  public void syncSubmissionsRemaining() {
    if (adata != null) {
      Long publishedAssessmentId = adata.getPublishedAssessmentId();
      AssessmentAccessControlIfc control = publishedAssessment.getAssessmentAccessControl();
      PublishedAssessmentService service = new PublishedAssessmentService();
      GradingService gradingService = new GradingService();
      int totalSubmissions =
          (service.getTotalSubmission(
                  AgentFacade.getAgentString(), publishedAssessmentId.toString()))
              .intValue();
      setTotalSubmissions(totalSubmissions);
      if (!(Boolean.TRUE).equals(control.getUnlimitedSubmissions())) {
        int submissionsRemaining = control.getSubmissionsAllowed().intValue() - totalSubmissions;
        setNumberRetake(
            gradingService.getNumberRetake(publishedAssessmentId, AgentFacade.getAgentString()));

        // dont return a negative value in case of retakes
        if (submissionsRemaining < 0) submissionsRemaining = 0;
        setSubmissionsRemaining(submissionsRemaining);
      }
    }
  }

  public int getSubmissionsRemaining() {
    syncSubmissionsRemaining();
    return submissionsRemaining;
  }

  public String submitForGradeFromTimer() {
    return submitForGrade(true, false);
  }
  
  public String submitForGrade() {
    return submitForGrade(false, false);
  }
  
  public String submitFromTimeoutPopup() {
 	  return submitForGrade(false, true);
  }
   
  private String submitForGrade(boolean isFromTimer, boolean submitFromTimeoutPopup) {
	try{
	  Map<String, Object> notificationValues = new HashMap<>();
	  Long local_assessmentGradingID = adata.getAssessmentGradingId();
	  if (this.actionMode == PREVIEW_ASSESSMENT) {
		  return "editAssessment";
	  }
	  
	  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_CLICKSUB, "siteId=" + AgentFacade.getCurrentSiteId() + ", submissionId=" + adata.getAssessmentGradingId(), siteId, true, NotificationService.NOTI_REQUIRED));

	  if (!submitFromTimeoutPopup) {
		  String nextAction = checkBeforeProceed(true, isFromTimer);
		  log.debug("***** next Action={}", nextAction);
		  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_CHECKED, "siteId=" + AgentFacade.getCurrentSiteId() + ", submissionId=" + adata.getAssessmentGradingId(), siteId, true, NotificationService.NOTI_REQUIRED));

		  if (!("safeToProceed").equals(nextAction)){
			  if (isFromTimer && "assessmentHasBeenSubmitted".equals(nextAction)) {
				  return showTimedSubmissionReceipt();
			  }
			  return nextAction;
		  }
	  }
	  setForGrade(true);
	  
	  if (submitFromTimeoutPopup) {
		  setSubmitFromTimeoutPopup(true);
	  } else {
		  setSubmitFromTimeoutPopup(false);
	  }
	  
	  SessionUtil.setSessionTimeout(FacesContext.getCurrentInstance(), this, false);

	  // Timed submission persists the elapsed time with the answers and score.
	  syncTimeElapsedWithServer();
	  GradingService gradingService = new GradingService();
	  if (!isHasTimeLimit()) {
		  gradingService.saveOrUpdateAssessmentGradingOnly(adata);
	  }
	  log.debug("submitForGrade: aid={}, timeElapsed={}, forGrade={}", adata.getAssessmentGradingId(), adata.getTimeElapsed(), adata.getForGrade());
	  
	  SubmitToGradingActionListener listener = new SubmitToGradingActionListener();
	  // submission remaining and totalSubmissionPerAssessmentHash is updated inside 
    // SubmitToGradingListener
    try {
      listener.processAction(null);
    } catch (FinFormatException | SaLengthException e) {
      log.debug(e.getMessage());
      return "takeAssessment";
    } catch (TimedAttemptClosedException e) {
      return isFromTimer || submitFromTimeoutPopup ? showTimedSubmissionReceipt() : handleGradingDataException(e);
    } catch (DataException e) {
      return handleGradingDataException(e);
    }
	  
	  // We don't need to call completeItemGradingData to create new ItemGradingData for linear access
	  // because each ItemGradingData is created when it is viewed/answered 
	  if (!"1".equals(navigation) && !isHasTimeLimit()) {
		  gradingService.completeItemGradingData(adata);
	  }

	  String returnValue="submitAssessment";
	  PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
	  String siteId = publishedAssessmentService.getPublishedAssessmentOwner(adata.getPublishedAssessmentId());
	  String resource = "siteId=" + AgentFacade.getCurrentSiteId() + ", submissionId=" + local_assessmentGradingID;

	  setAssessmentSubmitted(true);

	  if (!isFromTimer) {
		  if (this.actionMode == TAKE_ASSESSMENT_VIA_URL) {// this is for accessing via published url		  
			  returnValue="anonymousThankYou";
			  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_VIA_URL, resource, siteId, true, NotificationService.NOTI_REQUIRED));
		  } else {
			  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED, resource, true));
		  }
	  } else {
		  if (this.actionMode == TAKE_ASSESSMENT_VIA_URL) {// this is for accessing via published url		  
			  returnValue="anonymousThankYou";
			  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_TIMER_VIA_URL, resource , siteId, true, NotificationService.NOTI_REQUIRED));
		  } else {
			  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_TIMER, resource, true));
		  }
	  }
	  forGrade = false;
	  SelectActionListener l2 = new SelectActionListener();
	  l2.processAction(null);
	  reload = true;

	  // finish within time limit, clean timedAssessment from queue
	  removeTimedAssessmentFromQueue();
	  
	  // finish secure delivery
	  setSecureDeliveryHTMLFragment( "" );
	  setBlockDelivery( false );
	  SecureDeliveryServiceAPI secureDelivery = secureDeliveryService;
	  if (secureDelivery.isSecureDeliveryAvaliable(Long.valueOf(assessmentId))) {
		  String moduleId = publishedAssessment.getAssessmentMetaDataByLabel( SecureDeliveryServiceAPI.MODULE_KEY );
		  if (moduleExists(moduleId)) {
			  
			  HttpServletRequest request = (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest();
			  secureDeliveryStatus = secureDelivery.validatePhase(moduleId, Phase.ASSESSMENT_FINISH, publishedAssessment, request );
			  	setSecureDeliveryHTMLFragment( 
					secureDelivery.getHTMLFragment(moduleId, publishedAssessment, request, Phase.ASSESSMENT_FINISH, secureDeliveryStatus, locale) );
		  }
	  }
	 
	  EventLogService eventService = new EventLogService();
 	  EventLogFacade eventLogFacade = new EventLogFacade();
 	 
 	  List eventLogDataList = eventService.getEventLogData(adata.getAssessmentGradingId());
	  if(eventLogDataList != null && eventLogDataList.size() > 0) {
	 	  EventLogData eventLogData= (EventLogData) eventLogDataList.get(0);
	 	  if (submitFromTimeoutPopup) {
	 	    eventLogData.setErrorMsg("timer_submit");
	 	  } else {
	 	    eventLogData.setErrorMsg("no_error_user_submit");
	 	  }
	 	  Date endDate = new Date();
	 	  eventLogData.setEndDate(endDate);
	 	  if(eventLogData.getStartDate() != null) {
	 	      double minute= 1000*60;
	 	      int eclipseTime = (int)Math.round(((endDate.getTime() - eventLogData.getStartDate().getTime())/minute));
	 	      eventLogData.setEclipseTime(eclipseTime);
	 	  } else {
	 	      eventLogData.setEclipseTime(null);
	 	      eventLogData.setErrorMsg("error_take");
	 	  }

		  String thisIp = ( (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest()).getRemoteAddr();
		  eventLogData.setIpAddress(thisIp);

	 	  eventLogFacade.setData(eventLogData);
	 	  eventService.saveOrUpdateEventLog(eventLogFacade);
	  }
	  notificationValues.put("assessmentGradingID", local_assessmentGradingID);
	  notificationValues.put("userID", adata.getAgentId());
	  notificationValues.put("submissionDate", getSubmissionDate());
	  notificationValues.put("publishedAssessmentID", adata.getPublishedAssessmentId());
	  notificationValues.put("confirmationNumber", confirmation);
	  
      String [] releaseToGroups = getReleaseToGroups();
      if (releaseToGroups != null){
          notificationValues.put("releaseToGroups", Arrays.stream(releaseToGroups).collect(Collectors.joining(";")));
      }

	  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_NOTI, notificationValues.toString(), AgentFacade.getCurrentSiteId(), true, SamigoConstants.NOTI_EVENT_ASSESSMENT_SUBMITTED));
 
	  return returnValue;
	  } catch(Exception e) {
		  EventLogService eventService = new EventLogService();
		  EventLogFacade eventLogFacade = new EventLogFacade();
		  EventLogData eventLogData;

		  List eventLogDataList = eventService.getEventLogData(adata.getAssessmentGradingId());
		  if(eventLogDataList != null && eventLogDataList.size() > 0) {
			  eventLogData= (EventLogData) eventLogDataList.get(0);
			  eventLogData.setErrorMsg("error_submit");
			  eventLogData.setEndDate(new Date());
			  			  
			  String thisIp = ( (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest()).getRemoteAddr();
			  eventLogData.setIpAddress(thisIp);
		  	  			  
			  eventLogFacade.setData(eventLogData);
			  eventService.saveOrUpdateEventLog(eventLogFacade);
		  }

		  return null;
	 }
  }
  
  private String[] getReleaseToGroups(){      
      String [] releaseToGroups = null;
      
      if (getPublishedAssessment().getAssessmentAccessControl().getReleaseTo().equals(AssessmentAccessControl.RELEASE_TO_SELECTED_GROUPS)) {
          PublishedAssessmentSettingsBean publishedAssessmentSettings = (PublishedAssessmentSettingsBean) ContextUtil.lookupBean("publishedSettings");
          releaseToGroups = publishedAssessmentSettings.getGroupsAuthorized(adata.getPublishedAssessmentId().toString());
      }
      
      return releaseToGroups;
  }

  public String confirmSubmit()
  {	  
	  if (this.actionMode == TAKE_ASSESSMENT
			  || this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
		  if (adata != null) {
			  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_FROM_LASTPAGE, "siteId=" + AgentFacade.getCurrentSiteId() + ", submissionId=" + adata.getAssessmentGradingId(), siteId, true, NotificationService.NOTI_REQUIRED));
		  } else {
			  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_FROM_LASTPAGE, "siteId=" + AgentFacade.getCurrentSiteId() + ", adata is null", siteId, true, NotificationService.NOTI_REQUIRED));
		  }
	  }
	  
	  String nextAction = checkBeforeProceed();
	  log.debug("***** next Action={}", nextAction);
	  if (!("safeToProceed").equals(nextAction)){
		  return nextAction;
	  }

	  setForGrade(false);
	  
	  if (this.actionMode == TAKE_ASSESSMENT
			  || this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
		  syncTimeElapsedWithServer();
		  SubmitToGradingActionListener listener = new SubmitToGradingActionListener();
      try {
        listener.processAction(null);
      } catch (FinFormatException | SaLengthException e) {
        log.debug(e.getMessage());
        return "takeAssessment";
      } catch (DataException e) {
        return handleGradingDataException(e);
      }
	  }

	  skipFlag = true;
	  DeliveryActionListener l2 = new DeliveryActionListener();
	  l2.processAction(null);
	  return "confirmsubmit";
  }
  
  public String confirmSubmitTOC() {
	  if (this.actionMode == TAKE_ASSESSMENT
			  || this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
		  if (adata != null) {
			  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_FROM_TOC, "siteId=" + AgentFacade.getCurrentSiteId() + ", submissionId=" + adata.getAssessmentGradingId(), siteId, true, NotificationService.NOTI_REQUIRED));
		  } else {
			  eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_SUBMITTED_FROM_TOC, "siteId=" + AgentFacade.getCurrentSiteId() + ", adata is null", siteId, true, NotificationService.NOTI_REQUIRED));
		  }
	  }
	  
	  String nextAction = checkBeforeProceed();
	  log.debug("***** next Action={}", nextAction);
	  if (!("safeToProceed").equals(nextAction)){
		  return nextAction;
	  }

	  setForGrade(false);
	  
	  if (this.actionMode == TAKE_ASSESSMENT
			  || this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
		  syncTimeElapsedWithServer();
		  SubmitToGradingActionListener listener = new SubmitToGradingActionListener();
      try {
        listener.processAction(null);
      } catch (FinFormatException | SaLengthException e) {
        log.debug(e.getMessage());
        return "takeAssessment";
      } catch (DataException e) {
        return handleGradingDataException(e);
      }
	  }
	  
	  setFromTableOfContents(true);
	  DeliveryActionListener l2 = new DeliveryActionListener();
	  l2.processAction(null);

	  setContinue(false);
	  return "confirmsubmit";
  }

  public String saveAndExit() {
	  return saveAndExit(true);
  }
  
  public String saveAndExit(boolean needToCheck) {
	  if (needToCheck) {
		  String nextAction = checkBeforeProceed();
		  log.debug("***** next Action={}", nextAction);
		  if (!("safeToProceed").equals(nextAction)){
			  return nextAction;
		  }
	  }

    FacesContext context = FacesContext.getCurrentInstance();
    SessionUtil.setSessionTimeout(context, this, false);
    log.debug("***DeliverBean.saveAndEXit face context ={}", context);

    forGrade = false;
    if (this.actionMode == TAKE_ASSESSMENT
			  || this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
    	syncTimeElapsedWithServer();
    	SubmitToGradingActionListener listener = new SubmitToGradingActionListener();
      try {
        listener.processAction(null);
      } catch (FinFormatException | SaLengthException e) {
        log.debug(e.getMessage());
        return "takeAssessment";
      } catch (DataException e) {
        return handleGradingDataException(e);
      }
    }
    
    String returnValue;
    if (needToCheck) {
    	if (this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
    		returnValue = "anonymousQuit";
    	} else {
    		returnValue = "saveForLaterWarning";
    	}
    } else {
    	if (this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
    		returnValue = "notSubmitted";
    	} else {
    		returnValue = "select";
    	}
    }

    SelectActionListener l2 = new SelectActionListener();
    l2.processAction(null);
    reload = true;

    // quit within time limit, clean timedAssessment from queue,
    // removeTimedAssessmentFromQueue();
    return returnValue;
  }
  
  public String nextPage() {
   return nextHelper(false);
  }

  public String gotoQuestion() {
    return nextHelper(true);
  }

  private String nextHelper(boolean isGoToQuestion) {
    String nextAction = checkBeforeProceed();
    log.debug("***** next Action={}", nextAction);
    if (!("safeToProceed").equals(nextAction)){
      return nextAction;
    }

    forGrade = false;

    if (this.actionMode == TAKE_ASSESSMENT
            || this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
      syncTimeElapsedWithServer();

      SubmitToGradingActionListener listener =
              new SubmitToGradingActionListener();
      try {
        listener.processAction(null);
      } catch (FinFormatException | SaLengthException e) {
        log.debug(e.getMessage());
        return "takeAssessment";
      } catch (DataException e) {
        return handleGradingDataException(e);
      }
    }

    int oPartIndex = partIndex;
    int oQuestionIndex = questionIndex;

    if (getSettings().isFormatByPart()) {
      String partIndexString = (String) FacesContext.getCurrentInstance().getExternalContext().getRequestParameterMap().get("partnumber");
      if(isGoToQuestion) {
        partIndex = Integer.parseInt(partIndexString);
      } else {
        partIndex++;
      }
    }
    if (getSettings().isFormatByQuestion()) {
      String questionIndexString = (String) FacesContext.getCurrentInstance().getExternalContext().getRequestParameterMap().get("questionnumber");
      if(isGoToQuestion) {
        questionIndex = Integer.parseInt(questionIndexString);
      } else {
        questionIndex++;
      }
    }

    DeliveryActionListener l2 = new DeliveryActionListener();
    l2.processAction(null);


    if ("1".equals(navigation) && this.actionMode != PREVIEW_ASSESSMENT) {
      LinearAccessDeliveryActionListener linearAccessDeliveryActionListener = new LinearAccessDeliveryActionListener();
      if(isGoToQuestion) {
        linearAccessDeliveryActionListener.saveLastVisitedPosition(this, oPartIndex, oQuestionIndex);
      } else {
        linearAccessDeliveryActionListener.saveLastVisitedPosition(this, partIndex, questionIndex);
      }
    }
    reload = false;
    return "takeAssessment";
  }

  public String samePage() {
    String nextAction = checkBeforeProceed();
    log.debug("***** next Action={}", nextAction);
    if (!("safeToProceed").equals(nextAction)){
      return nextAction;
    }

    forGrade = false;

    if (this.actionMode == TAKE_ASSESSMENT
        || this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
      syncTimeElapsedWithServer();
        	
      SubmitToGradingActionListener listener =
        new SubmitToGradingActionListener();
      try {
        listener.processAction(null);
      } catch (FinFormatException | SaLengthException e) {
        log.debug(e.getMessage());
        return "takeAssessment";
      } catch (DataException e) {
        return handleGradingDataException(e);
      }
    }

    DeliveryActionListener l2 = new DeliveryActionListener();
    l2.processAction(null);

    reload = false;
    return "takeAssessment";
  }
  
  public String autoSave() {
	  skipFlag = true;
	  return saveWork();
  }
  
  public String saveWork() {
      boolean fromTimer = isHasTimeLimit() && "true".equals(ContextUtil.lookupParam("timerExpirySave"));
      String nextAction = checkBeforeProceed();
      log.debug("***** next Action={}", nextAction);
      if (!("safeToProceed").equals(nextAction)) {
          if (fromTimer && "assessmentHasBeenSubmitted".equals(nextAction)) {
              return showTimedSubmissionReceipt();
          }
          return nextAction;
      }
      forGrade = false;
      if (this.actionMode == TAKE_ASSESSMENT ||
          this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
          syncTimeElapsedWithServer();
          SubmitToGradingActionListener listener =
              new SubmitToGradingActionListener();
          TimedAssessmentQueue queue = TimedAssessmentQueue.getInstance();
          TimedAssessmentGradingModel timedAG = queue.get(adata.getAssessmentGradingId());
          long effectiveTimeLimit = getEffectiveTimeLimit(timedAG);
          if (timedAG != null && Integer.parseInt(timeElapse) >= effectiveTimeLimit) {
			  // This is a final save after thread timer expiration
			  // remove the buffers to speed up the submit.
			  // setup the confirmation for AJAX request
			  timedAG.setLatencyBuffer(0);
			  timedAG.setTransactionBuffer(0);
			  timedAG.setBufferedExpirationDate(timedAG.getExpirationDate());
			  String confirmation =
				  adata.getAssessmentGradingId() +
				  "-" +
				  publishedAssessment.getPublishedAssessmentId() +
				  "-" +
				  adata.getAgentId() +
				  "-" +
				  timedAG.getExpirationDate().getTime();
			  setConfirmation(confirmation);
			  lastSave = true;
          }
        try {
          listener.processAction(null);
        } catch (FinFormatException | SaLengthException e) {
          log.debug(e.getMessage());
          return "takeAssessment";
        } catch (TimedAttemptClosedException e) {
          return fromTimer ? showTimedSubmissionReceipt() : handleGradingDataException(e);
        } catch (DataException e) {
          return handleGradingDataException(e);
        }
      }
      DeliveryActionListener l2 = new DeliveryActionListener();
      l2.processAction(null);
      reload = false;
      return "takeAssessment";
  }

  private String showTimedSubmissionReceipt() {
      AssessmentGradingData submitted = new GradingService().load(adata.getAssessmentGradingId().toString(), false);
      if (submitted == null || !Boolean.TRUE.equals(submitted.getForGrade()) || submitted.getSubmittedDate() == null) {
          return "assessmentHasBeenSubmitted";
      }

      setAssessmentGrading(submitted);
      setSubmissionDate(submitted.getSubmittedDate());
      new SubmitToGradingActionListener().prepareSubmissionReceipt(submitted, publishedAssessment, this);
      setAssessmentSubmitted(true);
      forGrade = false;
      return actionMode == TAKE_ASSESSMENT_VIA_URL ? "anonymousThankYou" : "submitAssessment";
  }

  /**
   * For a timed assessment returns the smaller of these two:
   * -The duration from the attempt's start time until the retract date
   * -The time limit
   * @param timedAG the TimedAssessmentGradingModel - accepts null if assessment isn't timed
   * @return the duration in seconds, or 0 if a retract date / time limit is not set
   */
  private long getEffectiveTimeLimit(TimedAssessmentGradingModel timedAG)
  {
    long startToRetract = 0;
    if (adata != null)
    {
      long attemptStart = adata.getAttemptDate().getTime();
      Date retractDate = getRetractOrExtendedDate();
      if (retractDate != null)
      {
        long retractTime = retractDate.getTime();
        startToRetract = (retractTime - attemptStart)/1000;
      }
      return timedAG == null ? startToRetract : Math.min(startToRetract, timedAG.getTimeLimit());
    }
    return startToRetract;
  }

  public String previous() {
    String nextAction = checkBeforeProceed();
    log.debug("***** next Action={}", nextAction);
    if (!("safeToProceed").equals(nextAction)){
      return nextAction;
    }

    if (getSettings().isFormatByPart()) {
      partIndex--;
      questionIndex = 0;
    }
    if (getSettings().isFormatByQuestion()) {
      questionIndex--;

    }
    forGrade = false;

    if (this.actionMode == TAKE_ASSESSMENT
        || this.actionMode == TAKE_ASSESSMENT_VIA_URL) {
      syncTimeElapsedWithServer();
      SubmitToGradingActionListener listener =
        new SubmitToGradingActionListener();
      try {
        listener.processAction(null);
      } catch (FinFormatException | SaLengthException e) {
        log.debug(e.getMessage());
        return "takeAssessment";
      } catch (DataException e) {
        return handleGradingDataException(e);
      }
    }
    
    DeliveryActionListener l2 = new DeliveryActionListener();
    l2.processAction(null);

    reload = false;
    return "takeAssessment";
  }

  public String confirmSubmitPrevious() {
    String nextAction = checkBeforeProceed();
    log.debug("***** next Action={}", nextAction);
    if (!("safeToProceed").equals(nextAction)){
      return nextAction;
    }

    forGrade = false;

    syncTimeElapsedWithServer();

    DeliveryActionListener l2 = new DeliveryActionListener();
    l2.processAction(null);

    return "takeAssessment";
  }

  public String validatePassword() {
    if (StringUtils.isBlank(password)) {
    	return "passwordAccessError";
    }
    if(StringUtils.isNotBlank(getSettings().getPassword()) && !StringUtils.equals(StringUtils.trim(password), formattedText.convertFormattedTextToPlaintext(StringUtils.trim(getSettings().getPassword())))) {
    	return "passwordAccessError";
    }

	// in post 2.1, clicking at Begin Assessment takes users to the 1st question.
	return "takeAssessment";
  }

  public void validateSecureDeliveryPhase(Phase phase) {
    String moduleId = getSecureDeliveryModuleId();

    if (moduleId != null) {
      HttpServletRequest request = (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest();

      setSecureDeliveryStatus(secureDeliveryService.validatePhase(moduleId, phase, publishedAssessment, request));

      setSecureDeliveryHTMLFragment(secureDeliveryService.getHTMLFragment(moduleId, publishedAssessment, request,
          phase, secureDeliveryStatus, locale));
    }
  }

  private String getSecureDeliveryModuleId() {
    String moduleId = publishedAssessment.getAssessmentMetaDataByLabel(SecureDeliveryServiceAPI.MODULE_KEY);

    boolean isSecureDeliveryAvailable = secureDeliveryService.isSecureDeliveryAvaliable(publishedAssessment.getPublishedAssessmentId());
    boolean moduleExists = moduleExists(moduleId);

    return isSecureDeliveryAvailable && moduleExists ? moduleId : null;
  }

  public String validateIP() {
    String thisIp = ( (HttpServletRequest) FacesContext.
                     getCurrentInstance().getExternalContext().getRequest()).
      getRemoteAddr();
    Iterator addresses = getSettings().getIpAddresses().iterator();
    while (addresses.hasNext()) {
      String next = ( (PublishedSecuredIPAddress) addresses.next()).
        getIpAddress();
      if (next != null && next.contains( "*" )) {
        next = next.substring(0, next.indexOf("*"));
        if (thisIp.trim().startsWith(next.trim())) {
        	return "takeAssessment";
        }
      }
      if (next == null || next.trim().equals("") || next.trim().equals(thisIp.trim())) {
        // in post 2.1, clicking at Begin Assessment takes users to the 1st question.
        return "takeAssessment";
      }
    }
    
    return "ipAccessError";
  }

  public String validate() {
    try {
      String results = "takeAssessment";

      // #1. check password
      if (!getSettings().getPassword().equals("")) {
        results = validatePassword();
        log.debug("*** checked password={}", results);
        
        if("passwordAccessError".equals(results)) {
        	updatEventLog("error_pw_access");
        }
      }

      // #2. check IP
      if (!"passwordAccessError".equals(results) &&
          getSettings().getIpAddresses() != null &&
          !getSettings().getIpAddresses().isEmpty()) {
         results = validateIP();
         log.debug("*** checked password & IP={}", results);
         
         if(("ipAccessError").equals(results)) {
        	updatEventLog("error_ip_access");
         }         
      }

      // secure delivery START phase
      // should occur before timer check, so that timer will be stopped if access is denied
      if (secureDeliveryStatus == null) {
        setSecureDeliveryHTMLFragment( "" );
        setBlockDelivery( false );
      } else if (PhaseStatus.FAILURE.equals(secureDeliveryStatus) && StringUtils.isBlank(secureDeliveryHTMLFragment)) {
        validateSecureDeliveryPhase(Phase.ASSESSMENT_START);
      }

      if (SamigoConstants.OUTCOME_DELIVERY_TAKE_ASSESSMENT.equals(results) && getSecureDeliveryModuleId() != null) {
        if (secureDeliveryStatus == null) {
          validateSecureDeliveryPhase(Phase.ASSESSMENT_START);
        }

        if (PhaseStatus.SUCCESS.equals(secureDeliveryStatus)) {
          results = SamigoConstants.OUTCOME_DELIVERY_TAKE_ASSESSMENT;
        } else {
          results = SamigoConstants.OUTCOME_DELIVERY_SECURE_DELIVERY_ERROR;
          setBlockDelivery(true);
          updatEventLog("error_secure_delivery");
        }
      }

      // if results != "takeAssessment", stop the clock if it is a timed assessment
      // Trouble was the timer was started by DeliveryActionListener before validate() is being run.
      // So, we need to remove the timer thread as soon as we realized that the validation fails.
      if (!("takeAssessment".equals(results)) && adata!=null) {
        TimedAssessmentQueue queue = TimedAssessmentQueue.getInstance();
        TimedAssessmentGradingModel timedAG = (TimedAssessmentGradingModel)queue.
                                             get(adata.getAssessmentGradingId());
        if (timedAG != null){
          String agTimerId = timedAG.getTimerId();
          if (agTimerId != null && agTimerId.equals(timerId)){
            // SAK-6990: it is only safe to remove if timedAG was started by your beginTakingAssessment.jsp
            // we added a hidden field timerId on beginTakingAssessment.jsp. Upon successful security check, a timedAG
            // will be created that carried this timerId. If user open another browser to take the same timed 
            // assessment. If the security check of the new one fails, it won't stop the clock for existing one.
            queue.remove(timedAG);
            timeRunning = false;
          }
        }
        return results;
      }
      
      // check before proceed
      String nextAction = checkBeforeProceed();
      log.debug("***** next Action={}", nextAction);
      if (!("safeToProceed").equals(nextAction)){
        return nextAction;
      }
      
      // #3. results="" => no security checking required
      if ("".equals(results)) {
        // in post 2.1, clicking at Begin Assessment takes users to the
        // 1st question.
        return "takeAssessment";
      }
      return results;
    } catch (Exception e) {
    	log.error("accessError{}", e.getMessage());
      EventLogService eventService = new EventLogService();
		 EventLogFacade eventLogFacade = new EventLogFacade();
		 EventLogData eventLogData = null;

		 List eventLogDataList = eventService.getEventLogData(adata.getAssessmentGradingId());
		 if(eventLogDataList != null && eventLogDataList.size() > 0) {
			 eventLogData= (EventLogData) eventLogDataList.get(0);
			 eventLogData.setErrorMsg("error_access");
		 }
		 
		 String thisIp = ( (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest()).getRemoteAddr();
		 eventLogData.setIpAddress(thisIp);
		 
		 eventLogFacade.setData(eventLogData);
		 eventService.saveOrUpdateEventLog(eventLogFacade);
      return "accessError";
    }
  }

  // Used for AJAX update of timer submission status
  //
  public int getSubmissionStatus() {
    // 0 - non-timer submission state
    // 1 - timer thread finished, assessment submitted
    // 2 - timer thread running, time is up, final saved.
    // 3 - timer thread running, time not up.
    // 4 - timer thread running, time is up, not final saved.
    if (adata != null) {
      TimedAssessmentQueue queue = TimedAssessmentQueue.getInstance();
      TimedAssessmentGradingModel timedAG = queue.get(adata.getAssessmentGradingId());
      if (timedAG != null) {
        if (Integer.parseInt(getTimeElapse()) >= timedAG.getTimeLimit()) {
          if (lastSave) {
            return 2;
          } else {
            return 4;
          }
        } else {
          return 3;
        }
      } else {
        if (lastSave) {
          return 1;
        } else {
          return 0;
        }
      }
    } else {
      return 0;
    }
  }

  /**
   * Returns an appropriate error message if an error occurred with the SecureDeliveryService (E.g. if the remote proctoring service is down)
   */
  public String getSecureDeliveryErrorMessage()
  {
    Phase phase;
    String messageKey;
    switch (actionMode)
    {
        case REVIEW_ASSESSMENT:
        case GRADE_ASSESSMENT:
            phase = Phase.ASSESSMENT_REVIEW;
            messageKey = "secure_delivery_error_review_message";
            break;
        default:
            phase = Phase.ASSESSMENT_START;
            messageKey = "secure_delivery_error_take_message";
    }

    SecureDeliveryServiceAPI secureDelivery = secureDeliveryService;
    String moduleId = publishedAssessment.getAssessmentMetaDataByLabel(SecureDeliveryServiceAPI.MODULE_KEY);

    if (moduleExists(moduleId))
    {
      HttpServletRequest request = (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest();
      if (PhaseStatus.FAILURE == secureDeliveryStatus || PhaseStatus.FAILURE == secureDelivery.validatePhase(moduleId, phase, publishedAssessment, request))
      {
        ResourceLoader rb = new ResourceLoader("org.sakaiproject.tool.assessment.bundle.DeliveryMessages");
        Optional<String> moduleName = secureDelivery.getSecureDeliveryServiceNameForModule(moduleId, rb.getLocale());
        if (moduleName.isPresent())
        {
            return rb.getFormattedMessage(messageKey, moduleName.get());
        }
      }
    }
    return "";
  }

  public boolean moduleExists(String moduleId)
  {
    return moduleId != null && !SecureDeliveryServiceAPI.NONE_ID.equals(moduleId);
  }


  public void updatEventLog(String errorMsg) {
	  EventLogService eventService = new EventLogService();
      EventLogFacade eventLogFacade = new EventLogFacade();
      EventLogData eventLogData = new EventLogData();
      
	  eventLogData.setAssessmentId(publishedAssessment.getPublishedAssessmentId());
	  eventLogData.setStartDate(new Date());
	  String agentEid = AgentFacade.getEid();
	  //ONC-3500
	  if(agentEid == null || "".equals(agentEid)){
		  agentEid= "N/A";
	  }
	  eventLogData.setUserEid(agentEid);
	  eventLogData.setTitle(formattedText.convertFormattedTextToPlaintext(publishedAssessment.getTitle()));
	  String site_id= AgentFacade.getCurrentSiteId();
	  if(site_id == null) {
		  //take assessment via url
		  PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
		  site_id = publishedAssessmentService.getPublishedAssessmentOwner(publishedAssessment.getPublishedAssessmentId());
	  }
	  eventLogData.setSiteId(site_id);
	  eventLogData.setProcessId(null);
	  eventLogData.setEndDate(null);
	  eventLogData.setEclipseTime(null);
	  eventLogData.setErrorMsg(errorMsg);
	  	  
	  String thisIp = ( (HttpServletRequest) FacesContext.getCurrentInstance().getExternalContext().getRequest()).getRemoteAddr();
	  eventLogData.setIpAddress(thisIp);
	  	  
	  eventLogFacade.setData(eventLogData);
	  eventService.saveOrUpdateEventLog(eventLogFacade);
  }
  
  public String pvalidate() {
    // in post 2.1, clicking at Begin Assessment takes users to the
    // 1st question.
    return "takeAssessment";
  }

  public boolean getDoContinue() {
    return next_page;
  }

  public boolean isSebActive() {
    SecureDeliveryServiceAPI secureDelivery = secureDeliveryService;
    return secureDelivery.isSecureDeliveryAvaliable(Long.valueOf(assessmentId))
        && StringUtils.equals(SecureDeliverySeb.MODULE_NAME, publishedAssessment.getAssessmentMetaDataByLabel(SecureDeliveryServiceAPI.MODULE_KEY));
  }

  public void setContinue(boolean docontinue) {
    next_page = docontinue;
  }

  // Store for paging
  public AssessmentGradingData getAssessmentGrading() {
    return adata;
  }

  public void setAssessmentGrading(AssessmentGradingData newdata) {
    adata = newdata;
  }

  private byte[] getMediaStream(String mediaLocation) {
    byte[] mediaByte = new byte[0];
    try {
      mediaByte = Files.readAllBytes(new File(mediaLocation).toPath());
    } catch (FileNotFoundException ex) {
      log.error("File not found in DeliveryBean.getMediaStream(): {}", ex.getMessage());
    } catch (IOException ex) {
      log.error("IO Exception in DeliveryBean.getMediaStream(): {}", ex.getMessage());
    }
    return mediaByte;
  }

  /**
   * This method is used by jsf/delivery/deliveryFileUpload.jsp
   *   <corejsf:upload
   *     target="/jsf/upload_tmp/assessment#{delivery.assessmentId}/
   *             question#{question.itemData.itemId}/admin"
   *     valueChangeListener="#{delivery.addMediaToItemGrading}" />
     * @param e
   */
  public void addMediaToItemGrading(jakarta.faces.event.ValueChangeEvent e) {
    if (isTimeRunning() && getTimeExpired())
      setOutcome("timeExpired");

    String mediaLocation = (String) e.getNewValue();
    String action = addMediaToItemGrading(mediaLocation);
    syncTimeElapsedWithServer();
    log.debug("****time passed after fileupload before loading of next question{}", getTimeElapse());
    setTimeElapseAfterFileUpload(getTimeElapse());
    setOutcome(action);
  }

  /**
   * This method is used by jsf/delivery/deliverAudioRecording.jsp and
   * is called by addMediaToItemGrading(javax.faces.event.ValueChangeEvent e)
   *
   * @param mediaLocation the  media location
   * @return the action string
   */
  public String addMediaToItemGrading(String mediaLocation) {
    log.debug("****{} {}", mediaLocation, new Date());
    
    if (!mediaIsValid()) {
    	reload = true;
        return "takeAssessment";
    }
    
    GradingService gradingService = new GradingService();
    //PublishedAssessmentService publishedService = new PublishedAssessmentService();
    Map itemHash = getPublishedItemHash();
    PersonBean person = (PersonBean) ContextUtil.lookupBean("person");
    String agent = person.getId();

    // 2. format of the media location is: assessmentXXX/questionXXX/agentId/myfile
    // 3. get the questionId (which is the PublishedItemData.itemId)
    String fileMediaLocation = mediaLocation.replace("/".equals(File.separator) ? "\\" : "/" , File.separator);
    String[] mediaLocationParts = fileMediaLocation.split(Pattern.quote(File.separator));
    int numberOfMediaLocationParts = mediaLocationParts.length;

    if (numberOfMediaLocationParts < 4) {
        reload = true;
        return "takeAssessment";
    }

    String agentId = mediaLocationParts[numberOfMediaLocationParts - 2];
    String questionId = mediaLocationParts[numberOfMediaLocationParts - 3];
    String assessmentId = mediaLocationParts[numberOfMediaLocationParts - 4];
    questionId = StringUtils.remove(questionId, "question");
    assessmentId = StringUtils.remove(assessmentId, "assessment");

    log.debug("***3a. addMediaToItemGrading, questionId ={}", questionId);
    log.debug("***3b. addMediaToItemGrading, assessmentId ={}", assessmentId);
    if (agent == null){
      log.debug("**** agentId={}", agentId);
      agent = agentId;
    }
    log.debug("***3c. addMediaToItemGrading, agent ={}", agent);

    // 4. prepare itemGradingData and attach it to assessmentGarding
    PublishedItemData item = (PublishedItemData)itemHash.get(Long.valueOf(questionId));
    log.debug("***4a. addMediaToItemGrading, itemText(0) ={}", item.getItemTextArray().get(0));
    // there is only one text in audio question
    PublishedItemText itemText = (PublishedItemText) item.
      getItemTextArraySorted().get(0);
    ItemGradingData itemGradingData = getItemGradingData(questionId);
    boolean newItemGradingData = false;
    if (itemGradingData == null) {
      newItemGradingData = true;
      itemGradingData = new ItemGradingData();
      itemGradingData.setAssessmentGradingId(adata.getAssessmentGradingId());
      itemGradingData.setPublishedItemId(item.getItemId());
      itemGradingData.setPublishedItemTextId(itemText.getId());
      itemGradingData.setSubmittedDate(new Date());
      itemGradingData.setAgentId(agent);
      itemGradingData.setOverrideScore( Double.valueOf(0));
    }
    itemGradingData.setAutoScore(Double.valueOf(0));
    setAssessmentGrading(adata);

    // 5. save ItemGradingData alone 'cos assessmentGrading score won't be changed
    // we don't need to update every itemGrading in assessmentGrading 
    gradingService.saveItemGrading(itemGradingData);

    //if media is uploaded, create media record and attach to itemGradingData
    saveMedia(agent, mediaLocation, itemGradingData, gradingService);

    // 8. do whatever need doing
    DeliveryActionListener dlistener = new DeliveryActionListener();
    // false => do not reset the entire current delivery.pageContents.
    // we will do it ourselves and only update the question that this media
    // is attached to
    skipFlag = true;
    dlistener.processAction(null, false);
    if (newItemGradingData)
      attachToItemContentBean(itemGradingData, questionId);

    reload = true;
    return "takeAssessment";// which doesn't exists to force it to reload
  }

  public void saveMedia(String agent, String mediaLocation, ItemGradingData itemGradingData,
                        GradingService gradingService){
    // 1. create a media record
    File media = new File(mediaLocation);
    MediaData mediaData;
    log.debug("***6a. addMediaToItemGrading, itemGradinDataId={}", itemGradingData.getItemGradingId());
    // 1b. get filename
    String fullname = media.getName().trim();
    int underscore_index = fullname.lastIndexOf("_");
    int dot_index = fullname.lastIndexOf(".");
    String filename = fullname.substring(0,underscore_index);

    if (dot_index >= 0) {
    	filename = filename + fullname.substring(dot_index);
    }
    log.debug("**** filename={}", filename);

    String updatedFilename = gradingService.getFileName(itemGradingData.getItemGradingId(), agent, filename);
    log.debug("**** updatedFilename={}", updatedFilename);
    
      byte[] mediaByte = getMediaStream(mediaLocation);
      mediaData = new MediaData(itemGradingData, mediaByte,
                                Long.valueOf(mediaByte.length + ""),
                                null, "description", null,
                                updatedFilename, false, 1,
                                agent, new Date(),
                                agent, new Date(), null);
    Long mediaId = gradingService.saveMedia(mediaData);
    log.debug("mediaId={}", mediaId);
    log.debug("***6c. addMediaToItemGrading, media.itemGradinDataId={}", ( (ItemGradingData) mediaData.getItemGradingData()).getItemGradingId());
    log.debug("***6d. addMediaToItemGrading, mediaId={}", mediaData.getMediaId());

    // 2. store mediaId in itemGradingRecord.answerText
    log.debug("***7. addMediaToItemGrading, adata={}", adata);
    itemGradingData.setAnswerText(mediaId + "");
    gradingService.saveItemGrading(itemGradingData);
    eventTrackingService.post(eventTrackingService.newEvent(SamigoConstants.EVENT_ASSESSMENT_ATTACHMENT_NEW, "itemGradingId=" + itemGradingData.getItemGradingId() + ", " + mediaData.getFilename(), null, true, NotificationService.NOTI_REQUIRED));
    // 3. if saveToDB, remove file from file system
    try {
      	    boolean success = media.delete();
      	    if (!success){
      		    log.warn("Error: media.delete() failed for mediaId ={}", mediaId);
      	    }
    } catch(Exception e) {
      log.warn(e.getMessage());
    }
  }

  public boolean mediaIsValid() {
    boolean returnValue =true;
    // check if file is too big
    FacesContext context = FacesContext.getCurrentInstance();
    ExternalContext external = context.getExternalContext();
    Long fileSize = (Long)((ServletContext)external.getContext()).getAttribute("TEMP_FILEUPLOAD_SIZE");
    Long maxSize = Long.valueOf(serverConfigurationService.getInt("samigo.sizeMax", 20480));

    ((ServletContext)external.getContext()).removeAttribute("TEMP_FILEUPLOAD_SIZE");
    if (fileSize!=null){
      float fileSize_float = fileSize.floatValue()/1024;
      int tmp = Math.round(fileSize_float * 10.0f);
      fileSize_float = (float)tmp / 10.0f;
      float maxSize_float = maxSize.floatValue()/1024;
      int tmp0 = Math.round(maxSize_float * 10.0f);
      maxSize_float = (float)tmp0 / 10.0f;

      String err1=(String)ContextUtil.getLocalizedString("org.sakaiproject.tool.assessment.bundle.DeliveryMessages", "file_upload_error");
      String err2=(String)ContextUtil.getLocalizedString("org.sakaiproject.tool.assessment.bundle.DeliveryMessages", "file_uploaded");
      String err3=(String)ContextUtil.getLocalizedString("org.sakaiproject.tool.assessment.bundle.DeliveryMessages", "max_size_allowed");
      String err4=(String)ContextUtil.getLocalizedString("org.sakaiproject.tool.assessment.bundle.DeliveryMessages", "upload_again");
      String err = err2 + fileSize_float + err3 + maxSize_float + err4;
      context.addMessage("file_upload_error",new FacesMessage(err1));
      context.addMessage("file_upload_error",new FacesMessage(err));
      returnValue = false;
    }
    return returnValue;
  }

  public void setPublishedAssessment(PublishedAssessmentFacade publishedAssessment) {
	  this.publishedAssessment = publishedAssessment;
	  itemTimersDisabled = false;
	  // Draft preview uses a detached assessment whose temporary database row is removed.
	  if (actionMode == PREVIEW_ASSESSMENT || publishedAssessment == null || publishedAssessment.getPublishedAssessmentId() == null) {
		  extendedTimeDeliveryService = null;
		  return;
	  }

	  // Setup extendedTimeDeliveryService
	  if (extendedTimeDeliveryService == null
			  || StringUtils.isBlank(extendedTimeDeliveryService.getAgentId())
			  || !Objects.equals(extendedTimeDeliveryService.getPublishedAssessmentId(), publishedAssessment.getPublishedAssessmentId())) {
		  extendedTimeDeliveryService = new ExtendedTimeDeliveryService(publishedAssessment);
	  }

	  itemTimersDisabled = extendedTimeDeliveryService.shouldDisableItemTimers();
  }

  public String doit() {
    return outcome;
  }

  public ItemGradingData getItemGradingData(String publishedItemId) {
    ItemGradingData selected = null;
    if (adata != null) {
      Set items = adata.getItemGradingSet();
      if (items != null) {
        Iterator iter = items.iterator();
        while (iter.hasNext()) {
          ItemGradingData itemGradingData = (ItemGradingData) iter.next();
          String itemPublishedId = itemGradingData.getPublishedItemId().
            toString();
          if ( (publishedItemId).equals(itemPublishedId)) {
            log.debug("*** addMediaToItemGrading, same : found it");
            selected = itemGradingData;
          } else {
            log.debug("*** addMediaToItemGrading, not the same");
          }
        }
        log.debug("*** addMediaToItemGrading, publishedItemId ={}", publishedItemId);
        if (selected != null) {
          log.debug("*** addMediaToItemGrading, itemGradingData.publishedItemId ={}", selected.getPublishedItemId());
        }
      }
    }
    return selected;
  }

  public String getSiteId() {

    if (StringUtils.isNotBlank(siteId)) {
      return siteId;
    } else {
      Placement currentPlacement = toolManager.getCurrentPlacement();
      if (currentPlacement != null) {
        siteId = currentPlacement.getContext();
      }
      return siteId;
    }
  }

  public String getAgentAccessString() {
    return deliveryAgent.getAgentInstanceString();
  }
  public void setAgentAccessString(String agentString) {
    deliveryAgent.setAgentInstanceString(agentString);
  }

  public void attachToItemContentBean(ItemGradingData itemGradingData, String questionId){
    List<ItemGradingData> list = new ArrayList<>();
    list.add(itemGradingData);
    //find out sectionId from questionId
    log.debug("**** attachToItemContentBean, questionId={}", questionId);

    PublishedItemData publishedItem = (PublishedItemData) getPublishedItemHash().get(Long.valueOf(questionId));
    PublishedSectionData publishedSection = (PublishedSectionData) publishedItem.getSection();
    String sectionId = publishedSection.getSectionId().toString();
    SectionContentsBean partSelected = null;

    //get all partContents
    List<SectionContentsBean> parts = getPageContents().getPartsContents();
    for (SectionContentsBean part : parts) {
      log.debug("**** question's sectionId{}", sectionId);
      log.debug("**** partId{}", part.getSectionId());
      if (sectionId.equals(part.getSectionId())) {
        partSelected = part;
        break;
      }
    }
    //locate the itemContentBean - the hard way, sigh...
    List<ItemContentsBean> items = new ArrayList<>();
    if (partSelected!=null)
      items = partSelected.getItemContents();
    for (ItemContentsBean item : items) {
      if ((publishedItem.getItemId()).equals(item.getItemData().getItemId())) { // comparing itemId not object
        item.setItemGradingDataArray(list);
        break;
      }
    }
  }

  public void setActionString(String actionString){
    this.actionString = actionString;
    // the follwoing two values will be evaluated when reviewing assessment
    // based on PublishedFeedback settings
    setFeedback("false");
    setNoFeedback("true");

    if (null != actionString) {
        switch( actionString ) {
          case "previewAssessment":
              setActionMode(PREVIEW_ASSESSMENT);
              break;
          case "reviewAssessment":
              setActionMode(REVIEW_ASSESSMENT);
              break;
          case "gradeAssessment":
              setFeedback("true");
              setNoFeedback("false");
              setActionMode(GRADE_ASSESSMENT);
              break;
          case "takeAssessment":
              setActionMode(TAKE_ASSESSMENT);
              break;
          case "takeAssessmentViaUrl":
              setActionMode(TAKE_ASSESSMENT_VIA_URL);
              break;
        }
    }
  }

  public boolean getTimeExpired(){
    if (adata == null) {
    	return false;
    }
    return timeExpired;
  }

  public void removeTimedAssessmentFromQueue(){
    if (adata==null) {
      return;
    }
    TimedAssessmentQueue queue = TimedAssessmentQueue.getInstance();
    TimedAssessmentGradingModel timedAG = (TimedAssessmentGradingModel)queue.get(adata.getAssessmentGradingId());
    if (timedAG != null){
      queue.remove(timedAG);
      timeRunning = false;
    }
  }

  public void syncTimeElapsedWithServer(){
	    if (("takeAssessment").equals(actionString) || ("takeAssessmentViaUrl").equals(actionString)){
	      if (adata==null) {
	         if (log.isDebugEnabled()) {
	            log.debug("aData is null for actionString"+actionString);
	         }
	         return;
	      }
	        int timeElapsed  = Math.round((new Date().getTime() - adata.getAttemptDate().getTime())/1000.0f);
	        log.debug("***setTimeElapsed={}, aid={}", timeElapsed, adata.getAssessmentGradingId());
	        // If timer submit exceeds timeLimit by one second, set the elapsed time to the time limit
	        setTimeElapse(String.valueOf(timeElapsed));
	        adata.setTimeElapsed(Integer.valueOf(getTimeElapse()));

	    }
	  }
	  
	  public void syncTimeElapsedWithServerLinear(){
		    if (("takeAssessment").equals(actionString) || ("takeAssessmentViaUrl").equals(actionString)){
		      if (adata==null) {
		          if (log.isDebugEnabled()) {
		              log.debug("aData is null for actionString"+actionString);
		          }
		          return;
		      }
		    	int timeElapsed  = Math.round((new Date().getTime() - adata.getAttemptDate().getTime())/1000.0f);
		        adata.setTimeElapsed(timeElapsed);
		        GradingService gradingService = new GradingService();
		        if (isHasTimeLimit()) {
		          gradingService.updateTimedAttemptElapsedTime(adata.getAssessmentGradingId(), timeElapsed);
		        } else {
		          gradingService.saveOrUpdateAssessmentGradingOnly(adata);
		        }
		        setTimeElapse(adata.getTimeElapsed().toString());
		    }
	  }

  public void setTimeElapseAfterFileUpload(String timeElapseAfterFileUpload) {
    this.timeElapseAfterFileUpload = timeElapseAfterFileUpload;
    if (timeElapseAfterFileUpload!=null && !("").equals(timeElapseAfterFileUpload))
      setTimeElapseAfterFileUploadDouble(( Double.valueOf(timeElapseAfterFileUpload)));
  }

  public Map getPublishedItemHash(){
    if (this.publishedItemHash.isEmpty()){
      PublishedAssessmentService pubService = new PublishedAssessmentService();
      this.publishedItemHash = pubService.preparePublishedItemHash(getPublishedAssessment());
    }
    return this.publishedItemHash;
  }

  public Map getPublishedItemTextHash(){
    if (this.publishedItemTextHash.isEmpty()){
      PublishedAssessmentService pubService = new PublishedAssessmentService();
      this.publishedItemTextHash = pubService.preparePublishedItemTextHash(getPublishedAssessment());
    }
    return this.publishedItemTextHash;
  }

  public Map getPublishedAnswerHash(){
    if (this.publishedAnswerHash.isEmpty()){
      PublishedAssessmentService pubService = new PublishedAssessmentService();
      this.publishedAnswerHash = pubService.preparePublishedAnswerHash(getPublishedAssessment());
    }
    return this.publishedAnswerHash;
  }
   
   public boolean getIsMoreThanOneQuestion() {
	   log.debug("getIsMoreThanOneQuestion() starts");
	   List partsContents = this.pageContents.getPartsContents();
	   if (partsContents.size() == 1) {
		   String size = ((SectionContentsBean) partsContents.get(0)).getItemContentsSize();
		   log.debug("ItemContentsSize = {}", size);
		   if ("1".equals(size)) {
			   log.debug("isMoreThanOneQuestion set to false");
			   isMoreThanOneQuestion = false;
		   }
	   } else {
		   log.debug("isMoreThanOneQuestion set to true");
		   isMoreThanOneQuestion = true;
	   }
	   return isMoreThanOneQuestion;
   }

  public boolean getHasAttachment(){
    boolean hasAttachment = false;
    if (attachmentList!=null && attachmentList.size() >0){
        hasAttachment = true;
    }
    return hasAttachment;
  }

  public boolean getShowFeedbackLink() {
      boolean takingAssessment = "takeAssessment".equals(getActionString())
              || "takeAssessmentViaUrl".equals(getActionString());
      boolean reviewingOrPreviewing = "reviewAssessment".equals(getActionString())
              || "previewAssessment".equals(getActionString());
      if (!takingAssessment && !reviewingOrPreviewing) {
          return false;
      }
      if ("1".equals(getNavigation()) && getPageContents().getIsNoParts()) {
          return false;
      }
      // While a student is actively taking the assessment, only Immediate Feedback shows
      // feedback mid-take. "On specific dates" feedback is for review after submission, so
      // feedbackOnDate must not surface the Feedback link during a take (also covers post-deadline
      // retakes/resubmits, where feedbackOnDate has since flipped true).
      if (takingAssessment) {
          return getFeedbackComponent().getShowImmediate();
      }
      return getFeedbackComponent().getShowImmediate() || feedbackOnDate;
  }

  public boolean getShowReturnToAssessmentLink() {
    return "reviewAssessment".equals(getActionString()) && !isAnonymousLogin() && !isToolHidden();
  }

  public String checkBeforeProceed(boolean isSubmitForGrade, boolean isFromTimer, boolean isViaUrlLogin){
    // public method, who know if publishedAssessment is set, so check to be sure
    if (getPublishedAssessment() == null){
      return "error";
    }

    boolean acceptLateSubmission = isAcceptLateSubmission();

    if (this.actionMode == PREVIEW_ASSESSMENT) {
		  return "safeToProceed";
    }
  
    GradingService service = new GradingService();
    AssessmentGradingData assessmentGrading=null;
    if (adata!=null){
      assessmentGrading = service.load(adata.getAssessmentGradingId().toString(), false);
    }

    if (!canAccess(isViaUrlLogin)) {
      return "accessDenied";
    }

    if (isRemoved()){
        return "isRemoved";
    }
    
    log.debug("check 1");
    // check 0: check for start date
    if (!isAvailable()){
      return ("assessmentNotAvailable");
    }
    
    log.debug("check 2");
    // check 2: is it still available?
    if (!isFromTimer && isRetracted(isSubmitForGrade) && acceptLateSubmission){
      // Assessment is retracted. If the attempt started at such a time that retraction time elapsed before the timer, we should lead the user to the submission confirmation screen.
      // Otherwise, show them that the assessment is retracted.
      if (adata != null) {
        long attemptStart = adata.getAttemptDate().getTime();
        Date retractDate =  getRetractOrExtendedDate();
        if (retractDate != null)
        {
          long retractTime = retractDate.getTime();

          TimedAssessmentQueue queue = TimedAssessmentQueue.getInstance();
          TimedAssessmentGradingModel timedAG = queue.get(adata.getAssessmentGradingId());
          // timedAG might no longer be in the queue; fall back to assessment access control as necessary
          int timeLimit = timedAG == null ? getPublishedAssessment().getAssessmentAccessControl().getTimeLimit() : timedAG.getTimeLimit();
          // Convert to milliseconds; value is and remains 0 if no time limit is present
          timeLimit*=1000;

          if (timeLimit != 0 && retractTime - attemptStart <= timeLimit && attemptStart <= retractTime)
          {
            // leads to js callback; saves user's response to the current question and sends them to "submitAssessment" face.
            return "safeToProceed";
          }
        }
      }
      return "isRetracted";
    }
    
    log.debug("check 3");
    // check 3: is it still available?
    if (isRetractedForEdit()){
        return "isRetractedForEdit";
    }
    
    log.debug("check 4");
    // check 4: check for multiple window & browser trick 
    boolean discrepancyInData = false;
    if (assessmentGrading!=null && !checkDataIntegrity(assessmentGrading)){
      discrepancyInData = true;
    }

    log.debug("check 5");
    // check 5: if workingassessment has been submiited?
    // this is to prevent student submit assessment and use a 2nd window to 
    // continue working on the submitted work.
    if (assessmentGrading!=null && getAssessmentHasBeenSubmitted(assessmentGrading)){
      return "assessmentHasBeenSubmitted";
    }

    log.debug("check 6");
    // check 6: is it need to resubmit? If yes, we don't check on submission number, dates, or time.
    if (isNeedResubmit() && !discrepancyInData){
        return "safeToProceed";
    }
    
    if (numberRetake == -1 || actualNumberRetake == -1) {
    	GradingService gradingService = new GradingService();
    	numberRetake = gradingService.getNumberRetake(publishedAssessment.getPublishedAssessmentId(), AgentFacade.getAgentString());
    	actualNumberRetake = gradingService.getActualNumberRetake(publishedAssessment.getPublishedAssessmentId(), AgentFacade.getAgentString());
    }
    	
    log.debug("check 7");
    // check 7: any submission attempt left?
    if (!getHasSubmissionLeft(numberRetake, actualNumberRetake)) {
      return "noSubmissionLeft";
    }

    log.debug("check 8");
    // check 8: has dueDate arrived? if so, does it allow late submission?
    // If it is a timed assessment and "No Late Submission" and not during a Retake, always go through. Because in this case the
   	// assessment will be auto-submitted anyway - when time is up or when current date reaches due date (if the time limited is
   	// longer than due date,) for either case, we want to redirect to the normal "submision successful page" after submitting.
    if (pastDueDate()){
    	// If Accept Late and there is no submission yet, go through
    	if (acceptLateSubmission){
    		if(totalSubmissions == 0) {
    			log.debug("Accept Late Submission && totalSubmissions == 0");
    		} else {
    			log.debug("take from bean: actualNumberRetake ={}", actualNumberRetake);
    			// Not during a Retake
    			if (actualNumberRetake == numberRetake) {
    				return "noLateSubmission";
    			} else if (actualNumberRetake == numberRetake - 1) {// During a Retake
    				log.debug("actualNumberRetake == numberRetake - 1: through Retake");
    			} else {// Should not come to here
    				log.error("Should NOT come to here - wrong actualNumberRetake or numberRetake");
    			}
    		}
    	} else {
    		if(!isRetracted(isSubmitForGrade)){
    			log.debug("take from bean: actualNumberRetake ={}", actualNumberRetake);
    			// Not during a Retake
    			if (actualNumberRetake == numberRetake) {
    				// When taking the assessment via URL (from LoginServlet), if pass due date, throw an error 
    				if (isViaUrlLogin) {
    					return "noLateSubmission";
    				} else if (this.isTimedAssessment()) {// If No Late, this is a timed assessment, and not during a Retake, go through (see above reason)
    					log.debug("No Late Submission && timedAssessment");
    				} else {
    					log.debug("noLateSubmission");
    					return "noLateSubmission";
    				}
    			} else if (actualNumberRetake == numberRetake - 1) {// During a Retake
    				log.debug("actualNumberRetake == numberRetake - 1: through Retake");
    			} else {// Should not come to here
    				log.error("Should NOT come to here - wrong actualNumberRetake or numberRetake");
    			}
    		} else {
    		     return "isRetracted";
    		}
    	}
    }

    if (discrepancyInData){
        return ("discrepancyInData");
    }
    
    log.debug("check9");
    // check 9: is timed assessment? and time has expired?
    if (isTimeRunning() && getTimeExpired() && !turnIntoTimedAssessment){
      return "timeExpired";
    }

    // Check 10: see if SecureDelivery is okay with this
    log.debug("check10-SecureDelivery");

    if (isViaUrlLogin) {
      String secureDeliveryModuleId = publishedAssessment.getAssessmentMetaDataByLabel(SecureDeliveryServiceAPI.MODULE_KEY);

      if (secureDeliveryModuleId != null && !SecureDeliveryServiceAPI.NONE_ID.equals(secureDeliveryModuleId)) {
        validateSecureDeliveryPhase(Phase.ASSESSMENT_START);

        if (PhaseStatus.FAILURE.equals(secureDeliveryStatus)) {
          // For SEB, we expect the first validation to fail, because no validation data is provided yet
          // Also, we need to set sebSetup. With sebSetup the beginDelivery page will refresh once the validation data is sent
          if(StringUtils.equals(secureDeliveryModuleId, SecureDeliverySeb.MODULE_NAME)) {
            setSebSetup(true);
          } else {
            return SamigoConstants.OUTCOME_DELIVERY_SECURE_DELIVERY_ERROR;
          }
        }
      } else {
        setSebSetup(false);
      }
    }

    return "safeToProceed";
  }
  
  public String checkFromViaUrlLogin(){
	  return checkBeforeProceed(false, false, true);
  }
  
  public String checkBeforeProceed(){
	  return checkBeforeProceed(false, false);
  }
  
  public String checkBeforeProceed(boolean isSubmitForGrade, boolean isFromTimer){
	  boolean isViaUrlLogin = false;
	  if(AgentFacade.getCurrentSiteId() == null){
	    isViaUrlLogin = true;
	  }
	  return checkBeforeProceed(isSubmitForGrade, isFromTimer, isViaUrlLogin);
  }

  private boolean getHasSubmissionLeft(final int numberRetake, final int actualNumberRetake) {
    boolean hasSubmissionLeft = false;
    int maxSubmissionsAllowed = 9999;
    if ( (Boolean.FALSE).equals(publishedAssessment.getAssessmentAccessControl().getUnlimitedSubmissions())){
      maxSubmissionsAllowed = publishedAssessment.getAssessmentAccessControl().getSubmissionsAllowed();
    }
    if ("takeAssessmentViaUrl".equals(actionString) && !anonymousLogin && settings == null) {
      SettingsDeliveryBean settingsDeliveryBean = new SettingsDeliveryBean();
      settingsDeliveryBean.setAssessmentAccessControl(publishedAssessment);
      settingsDeliveryBean.setMaxAttempts(maxSubmissionsAllowed);
      settings = settingsDeliveryBean;
    }
    log.debug("getHasSubmissionLeft: totalSubmissions={}, maxSubmissionsAllowed={}, actualNumberTakes={}, numberRetakeAllowed={}", 
    		totalSubmissions, maxSubmissionsAllowed, actualNumberRetake, numberRetake);
    if (totalSubmissions < maxSubmissionsAllowed + numberRetake){
      hasSubmissionLeft = true;
    }
    return hasSubmissionLeft;
  }

  public boolean isAvailable(){
	  boolean isAvailable = true;
	  Date currentDate = new Date();
		Date startDate;
		verifyExtendedTimeDeliveryService();
		if (extendedTimeDeliveryService != null && extendedTimeDeliveryService.hasExtendedTime()) {
			startDate = extendedTimeDeliveryService.getStartDate();
		} else {
			startDate = publishedAssessment.getAssessmentAccessControl().getStartDate();
		}
	  if (startDate != null && startDate.after(currentDate)){
		  isAvailable = false;
	  }
	  return isAvailable;
  }
  
  public boolean pastDueDate(){
    boolean pastDueDate = true;
    Date currentDate = new Date();
    verifyExtendedTimeDeliveryService();
    Date due = (extendedTimeDeliveryService != null && extendedTimeDeliveryService.hasExtendedTime()) ? extendedTimeDeliveryService.getDueDate() : publishedAssessment.getAssessmentAccessControl().getDueDate();

    if (due == null && AssessmentAccessControlIfc.ACCEPT_LATE_SUBMISSION.equals(publishedAssessment.getAssessmentAccessControl().getLateHandling())) {
      Date retract = (extendedTimeDeliveryService != null && extendedTimeDeliveryService.hasExtendedTime()) ? extendedTimeDeliveryService.getRetractDate() : publishedAssessment.getAssessmentAccessControl().getRetractDate();
      if (due == null && retract != null) {
        due = retract;
      }
    }

    if (due == null || due.after(currentDate)) {
      pastDueDate = false;
    }
    return pastDueDate;
  }

  public boolean isAcceptLateSubmission() {
	  boolean acceptLateSubmission = AssessmentAccessControlIfc.ACCEPT_LATE_SUBMISSION.equals(publishedAssessment.getAssessmentAccessControl().getLateHandling());
	  //If using extended Time Delivery, the late submission setting is based on retracted
	  verifyExtendedTimeDeliveryService();
	  if (extendedTimeDeliveryService != null && extendedTimeDeliveryService.hasExtendedTime()) {
		  //Accept if extended time late submission field is blank or has not expired
		  acceptLateSubmission = !isRetracted(false);
	  }
	  return acceptLateSubmission;
  }

  public boolean isRetracted(boolean isSubmitForGrade){
    Date currentDate = new Date();
    Date retractDate = getRetractOrExtendedDate();
    return retractDate != null && retractDate.before(currentDate);
  }

  /**
   * Gets the retract date.
   * Returns the retract date provided by the ExtendedTimeDeliveryService when applicable
   */
  public Date getRetractOrExtendedDate()
  {
    Date retractDate = null;
    boolean acceptLateSubmission = AssessmentAccessControlIfc.ACCEPT_LATE_SUBMISSION.equals(publishedAssessment.getAssessmentAccessControl().getLateHandling());
    verifyExtendedTimeDeliveryService();
    if (extendedTimeDeliveryService != null && extendedTimeDeliveryService.hasExtendedTime()) {
    	retractDate = extendedTimeDeliveryService.getRetractDate();
    } else if (acceptLateSubmission) {
    	retractDate = publishedAssessment.getAssessmentAccessControl().getRetractDate();
    }
    return retractDate;
  }

  private boolean canAccess(boolean fromUrl) {
    if (isAnonymousLogin()) {
      return true;
    }

    String siteId = fromUrl ? publishedAssessment.getOwnerSiteId() : AgentFacade.getCurrentSiteId();
    return authzQueriesFacade
        .hasPrivilege(SamigoConstants.AUTHZ_TAKE_ASSESSMENT, siteId);
  }

  private boolean isRemoved(){
	  Integer status = publishedAssessment.getStatus();
	  return status.equals(AssessmentBaseIfc.DEAD_STATUS);
  }
  
  private boolean isRetractedForEdit(){
	  Integer status = publishedAssessment.getStatus();
	  return status.equals(AssessmentBaseIfc.RETRACT_FOR_EDIT_STATUS);
  }
  
  private boolean isNeedResubmit(){
	  if (adata == null) {
		  return false;
	  }
	  Integer status = adata.getStatus();
	  return status.equals(AssessmentGradingData.ASSESSMENT_UPDATED_NEED_RESUBMIT);
  }
  
  private boolean checkDataIntegrity(AssessmentGradingData assessmentGrading){
    // get assessmentGrading from DB, this is to avoid same assessment being
    // opened in the differnt browser
    if (assessmentGrading !=null){
      long DBdate = 0;
      if (assessmentGrading.getSubmittedDate()!=null){
         DBdate = assessmentGrading.getSubmittedDate().getTime();
      }
      String browserDateString = ContextUtil.lookupParam("lastSubmittedDate1");
      if (browserDateString == null){
        browserDateString = ContextUtil.lookupParam("lastSubmittedDate2");
      }

      // SAK-7106:jsf doesn't like id with same name even though there is a rendering condition there
      // so we have to use 2 differnt id and check it this way instead.
      long browserDate=0;
      try{
        if (browserDateString!=null){
          browserDate = Long.parseLong(browserDateString);
        } else {
        	return true;
        }
      } catch(Exception e){
	  log.warn(e.getMessage());
      }
      
      log.debug("last modified date in DB={}", DBdate);
      log.debug("last modified date in browser={}", browserDate);
      log.debug("date is equal={}", DBdate==browserDate);
      return (DBdate==browserDate);
    }
    else return true;
  }

  private boolean getAssessmentHasBeenSubmitted(AssessmentGradingData assessmentGrading){
    // get assessmentGrading from DB, this is to avoid same assessment being
    // opened in the differnt browser
    if (assessmentGrading !=null){
      return assessmentGrading.getForGrade();
    }
    else return false;
  }

  public String getPortal(){
   return serverConfigurationService.getString("portalPath");
  }

  // Needed because beginTakingAssessment.jsp binds the sebReturnUrl hidden input to selectURL:
  // JSF writes the submitted value back on every form submit. The value is computed, so ignore it.
  public void setSelectURL(String selectURL) {
  }

  public String getSelectURL(){
   	  Session session = sessionManager.getCurrentSession();
	  String returnUrl = (String)session.getAttribute("LESSONBUILDER_RETURNURL_SAMIGO");
	  if (returnUrl != null)
	      return returnUrl;
	  StringBuilder url = new StringBuilder(serverConfigurationService.getString("portalPath"));
	  url.append("/site/");
	  String currentSiteId = AgentFacade.getCurrentSiteId();
	  if(currentSiteId == null){
	      PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
	      currentSiteId = publishedAssessmentService.getPublishedAssessmentSiteId(getAssessmentId());
	  }
	  url.append(currentSiteId);
	  url.append("/page/");
	  url.append(getCurrentPageId(currentSiteId));
	  return url.toString();
  }

    private Optional<Site> getCurrentSite(String id) {
        return siteService.getOptionalSite(id);
    }

    private String getCurrentPageId(String id) {
        List<SitePage> pages = getCurrentSite(id).map(Site::getPages).orElse(null);
        if (pages != null) {
            for (SitePage page : pages) {
                List<ToolConfiguration> tools = page.getTools();
                if (tools.isEmpty() || tools.get(0) == null || tools.get(0).getTool() == null) {
                    continue;
                }
                String toolId = tools.get(0).getToolId();
                if (toolId != null && toolId.equalsIgnoreCase("sakai.samigo")) {
                    return page.getId();
                }
            }
        }
        return "";
    }

	  public String updateTimeLimit(String timeLimit) {
  	    if (numberRetake == -1 || actualNumberRetake == -1) {
		    	GradingService gradingService = new GradingService();
		    	numberRetake = gradingService.getNumberRetake(publishedAssessment.getPublishedAssessmentId(), AgentFacade.getAgentString());
		    	log.debug("numberRetake = {}", numberRetake);
		    	actualNumberRetake = gradingService.getActualNumberRetake(publishedAssessment.getPublishedAssessmentId(), AgentFacade.getAgentString());
		    	log.debug("actualNumberRetake ={}", actualNumberRetake);
		}
		String returnedTimeLimit = timeLimit;
		if (!("previewAssessment").equals(actionString) && actualNumberRetake >= numberRetake && beginTime != null) {
			returnedTimeLimit = getTimeBeforeDueRetract(timeLimit);
		}
		
		return returnedTimeLimit;
	  }

	  public String getDeadlineString() {
		    if (deadline == null) {
		      return "";
		    }

		    return userTimeService.dateTimeFormat(deadline, locale, DateFormat.MEDIUM);
	  }

	  public void setDeadline() {
		  if (this.firstTimeTaking) {
			  boolean acceptLateSubmission = isAcceptLateSubmission();

			  if (dueDate != null) {
				  if (!acceptLateSubmission) {
					  deadline = dueDate;
				  } else {
					  if (totalSubmissions > 0) {
						  deadline = dueDate;
					  } else {
						  if (retractDate != null) {
							  deadline = retractDate;
						  }
					  }
				  }
			  } else {
				  if (retractDate != null) {
					  deadline = retractDate;
				  }
			  }
		  } else {
			  if (dueDate != null) {
				  deadline = dueDate;
			  } else {
				  if (retractDate != null) {
					  deadline = retractDate;
				  } else {
					  deadline = null;
				  }
			  }
		  }
	  }
	  
	  public String getTimeBeforeDueRetract(String timeLimit) {
		  return getTimeBeforeDueRetract(timeLimit, beginTime);
	  }
	  public String getTimeBeforeDueRetract(String timeLimit, Date givenBeginTime) {
		  boolean acceptLateSubmission = isAcceptLateSubmission();
		  
		  String finalTimeLimit = timeLimit;
		  if (dueDate != null) {
			  if (!acceptLateSubmission) {
				  finalTimeLimit = getTimeBeforeDue(timeLimit, givenBeginTime);
			  } else {
				  if (totalSubmissions > 0) {
					  finalTimeLimit = getTimeBeforeDue(timeLimit, givenBeginTime);
				  } else {
					  if (retractDate != null) {
						  finalTimeLimit = getTimeBeforeRetract(timeLimit, givenBeginTime);
					  }
				  }
			  }
		  } else {
			  if (retractDate != null) {
				  finalTimeLimit = getTimeBeforeRetract(timeLimit, givenBeginTime);
			  }
		  }
		 
		  return finalTimeLimit;
	  }
	  
	  private String getTimeBeforeDue(String timeLimit) {
		  return getTimeBeforeDue(timeLimit, beginTime);
	  }
	  private String getTimeBeforeDue(String timeLimit, Date givenBeginTime) {
		  if (timeLimit != null && Integer.parseInt(timeLimit) > 0 && givenBeginTime != null) {
			  int timeBeforeDue  = Math.round((dueDate.getTime() - givenBeginTime.getTime())/1000.0f);
			  if (timeBeforeDue < Integer.parseInt(timeLimit)) {
				  timeLimit = String.valueOf(timeBeforeDue);
			  }
		  } else {
			  int timeBeforeDue  = Math.round((dueDate.getTime() - System.currentTimeMillis())/1000.0f);
			  timeLimit = String.valueOf(timeBeforeDue);
		  }
		  
		  return timeLimit;
	  }
	  
	  private String getTimeBeforeRetract(String timeLimit) {
		  return getTimeBeforeRetract(timeLimit, beginTime);
	  }
	  private String getTimeBeforeRetract(String timeLimit, Date givenBeginTime) {
		  String returnedTime = timeLimit;
		  if (timeLimit != null && Integer.parseInt(timeLimit) > 0 && givenBeginTime != null) {
			  int timeBeforeRetract  = Math.round((retractDate.getTime() - givenBeginTime.getTime())/1000.0f);
			  if (timeBeforeRetract < Integer.parseInt(timeLimit)) {
				  returnedTime = String.valueOf(timeBeforeRetract);
			  }
		  } else {
			  int timeBeforeRetract  = Math.round((retractDate.getTime() - System.currentTimeMillis())/1000.0f);
			  returnedTime = String.valueOf(timeBeforeRetract);
		  }
		  return returnedTime;
	  }	  
	  
	  private boolean isTimedAssessment() {
		  return !this.getPublishedAssessment().getAssessmentAccessControl().getTimeLimit().equals(0);
	  }
	  
  public String handleGradingDataException(DataException exception) {
    if (exception instanceof TimedAttemptClosedException) {
      return "assessmentHasBeenSubmitted";
    }
    log.error(exception.getMessage());
    return "discrepancyInData";
  }

  public String cleanRadioButton() {

		  // We get the id of the question
		  String radioId = (String) FacesContext.getCurrentInstance().getExternalContext().getRequestParameterMap().get("radioId");
		  StringBuilder redrawAnchorName = new StringBuilder("p");
		  String tmpAnchorName = "";
		  List<SectionContentsBean> parts = this.pageContents.getPartsContents();
		  GradingService gradingService = new GradingService();
		  HashSet<ItemGradingData> toDelete = new HashSet<>();

        for (SectionContentsBean part : parts) {
          String partSeq = part.getNumber();

          List<ItemContentsBean> items = part.getItemContents();
          for (ItemContentsBean item : items) {
            //Just delete the checkbox of the current question
            if (!item.getItemData().getItemId().toString().equals(radioId)) continue;

            String itemSeq = item.getItemData().getSequence().toString();
            redrawAnchorName.append(partSeq);
            redrawAnchorName.append("q");
            redrawAnchorName.append(itemSeq);
            if ("".equals(tmpAnchorName) || tmpAnchorName.compareToIgnoreCase(redrawAnchorName.toString()) > 0) {
              tmpAnchorName = redrawAnchorName.toString();
            }

            if (item.getItemData().getTypeId().longValue() == TypeIfc.MULTIPLE_CHOICE.longValue() ||
                    item.getItemData().getTypeId().longValue() == TypeIfc.MULTIPLE_CORRECT.longValue() ||
                    item.getItemData().getTypeId().longValue() == TypeIfc.MULTIPLE_CORRECT_SINGLE_SELECTION.longValue() ||
                    item.getItemData().getTypeId().longValue() == TypeIfc.MULTIPLE_CHOICE_SURVEY.longValue() ||
                    item.getItemData().getTypeId().longValue() == TypeIfc.MATRIX_CHOICES_SURVEY.longValue()) {
              item.setUnanswered(true);
              if (item.getItemData().getTypeId().longValue() == TypeIfc.MATRIX_CHOICES_SURVEY.longValue()) {
                for (int k = 0; k < item.getMatrixArray().size(); k++) {
                  MatrixSurveyBean selection = (MatrixSurveyBean) item.getMatrixArray().get(k);
                  selection.setResponseFromCleanRadioButton();
                }
              } else {
                for (int k = 0; k < item.getSelectionArray().size(); k++) {
                  SelectionBean selection = (SelectionBean) item.getSelectionArray().get(k);
                  //selection.setResponse(false);
                  selection.setResponseFromCleanRadioButton();
                }
              }

              for (ItemGradingData itemgrading : item.getItemGradingDataArray()) {
                if (itemgrading.getItemGradingId() != null && itemgrading.getItemGradingId().intValue() > 0) {
                  toDelete.add(itemgrading);
                }
              }
              item.setItemGradingDataArray(new ArrayList<>());
            }

            if (item.getItemData().getTypeId().longValue() == TypeIfc.TRUE_FALSE.longValue()) {
              item.setResponseId(null);
              for (ItemGradingData itemgrading : item.getItemGradingDataArray()) {
                  if (itemgrading.getItemGradingId() != null && itemgrading.getItemGradingId().intValue() > 0) {
                      toDelete.add(itemgrading);
                  }
              }
              item.setItemGradingDataArray(new ArrayList<>());
            }
            item.setReview(false);
            item.setRationale("");

          }
        }

        if (!toDelete.isEmpty()) {
            if (isHasTimeLimit() && adata != null) {
                try {
                    AssessmentGradingData updated = gradingService.clearTimedAttemptItems(adata.getAssessmentGradingId(), toDelete);
                    adata.setTotalAutoScore(updated.getTotalAutoScore());
                    adata.setFinalScore(updated.getFinalScore());
                } catch (DataException e) {
                    return handleGradingDataException(e);
                }
            } else {
                gradingService.deleteAll(toDelete);
            }
            if (adata != null) {
                Set<ItemGradingData> itemGradingSet = adata.getItemGradingSet();
                if (itemGradingSet != null) {
                    itemGradingSet.removeAll(toDelete);
                }
            }
        }

		  syncTimeElapsedWithServer();
		  
		  // Set the anchor
		  setRedrawAnchorName(tmpAnchorName);
		  
		  return "takeAssessment";
	  }
	  
	  public String cleanAndSaveRadioButton(){
		  String outcome = cleanRadioButton();
		  return "takeAssessment".equals(outcome) ? saveWork() : outcome;
	  }

	  public int getAutoSaveRepeatMilliseconds() {
  	    return serverConfigurationService.getInt("samigo.autoSave.repeat.milliseconds", 300000);
	  }

	  public String getRecURL() {
  	    if (recPath == null || recPath.trim().equals("")) {
  	    	return "";
  	    }
		String recURL = accessbase + recPath;
	    return recURL;
	  }

	/**
	 * Return the time limit as a String
	 * 
	 * @param pubAssessment
	 * @param fromBeginAssessment
	 * @param extTimeVal
	 * @return
	 */
	public int evaluateTimeLimit(PublishedAssessmentFacade pubAssessment, Boolean fromBeginAssessment, int extTimeVal) {
		publishedAssessment = pubAssessment; // synchronize the passed in values
		Integer timeLimit = 0;
		Integer originalTimeLimit = publishedAssessment.getAssessmentAccessControl().getTimeLimit();
		int extTimeAdjust = 0;

		// Calcuate the adjustment due to extended time if necessary
		if (extTimeVal > 0) {
			extTimeAdjust = extTimeVal - originalTimeLimit; // adjustment to add
															// to time remaining
		}

		if (fromBeginAssessment) {
			timeLimit = Integer.parseInt(this.updateTimeLimit(originalTimeLimit.toString())) + extTimeAdjust;
		} else {
			if (this.getTimeLimit() != null) {
				timeLimit = Integer.parseInt(this.getTimeLimit());
			}
		}
		this.setTimeLimit(timeLimit.toString());

		return timeLimit;
	}

    public boolean getIsMathJaxEnabled() {
        if (!serverConfigurationService.getBoolean("portal.mathjax.enabled", true)) {
            return false;
        }
        String siteId = AgentFacade.getCurrentSiteId();
        if (StringUtils.isBlank(siteId)) {
            siteId = getSiteId();
        }
        if (StringUtils.isBlank(siteId) && publishedAssessment != null) {
            siteId = publishedAssessment.getOwnerSiteId();
        }
        if (StringUtils.isBlank(siteId) && StringUtils.isNumeric(getAssessmentId())) {
            PublishedAssessmentService publishedAssessmentService = new PublishedAssessmentService();
            siteId = publishedAssessmentService.getPublishedAssessmentOwner(Long.parseLong(getAssessmentId()));
        }
        if (StringUtils.isBlank(siteId)) {
            log.debug("No site id available to read the MathJax setting; treating it as disabled");
            return false;
        }
        return getCurrentSite(siteId)
                .map(Site::getProperties)
                .map(properties -> properties.getBooleanProperty(Site.PROP_SITE_MATHJAX_ALLOWED, true))
                .orElse(false);
    }

    public String getMathJaxHeader(){
      Document headMJ = new Document("");
      headMJ.appendElement("script").attr("src", "/library/js/mathjax-config.js"+PortalUtils.getCDNQuery());
      headMJ.appendElement("script").attr("type", "text/javascript").attr("src", mathjaxSrcPath);
      return headMJ.toString();
    }

    public String getQuestionProgressUnansweredPath () {
      return questionProgressUnansweredPath;
    }

    public String getQuestionProgressAnsweredPath () {
      return questionProgressAnsweredPath;
    }

    public String getQuestionProgressMardPath () {
      return questionProgressMardPath;
    }

    public String getMinReqScale() {
      return serverConfigurationService.getString("samigo.ajaxTimerMinReqScale","5000");
    }

    public String getCDNQuery() {
        return PortalUtils.getCDNQuery();
    }

    public String getPublishedURL() {
        PublishedAssessmentSettingsBean pasBean = (PublishedAssessmentSettingsBean) ContextUtil.lookupBean("publishedSettings");
        return pasBean.generatePublishedURL(publishedAssessment);
    }

    public String getSubmittedDateString() {
        return userTimeService.timeFormat(getAssessmentGrading().getSubmittedDate(), locale, DateFormat.MEDIUM);
    }

    public void setSubmittedDateString(String value) {
        // derived property but JSF needs a setter to be happy
    }

    /**
     * Ensure that the ExtendedTimeDeliveryService instance is making reference to the correct assessment.
     */
    private void verifyExtendedTimeDeliveryService() {
        if (actionMode != PREVIEW_ASSESSMENT && (extendedTimeDeliveryService == null
                || !Objects.equals(extendedTimeDeliveryService.getPublishedAssessmentId(), publishedAssessment.getPublishedAssessmentId()))) {
            extendedTimeDeliveryService = new ExtendedTimeDeliveryService(publishedAssessment);
        }
    }

    public String getSebDownloadLink() {
      return serverConfigurationService.getString(SecureDeliverySeb.SEB_DOWNLOAD_LINK_PROPERTY, SecureDeliverySeb.SEB_DOWNLOAD_LINK_DEFAULT);
    }
    
    public Boolean isTrackingQuestions() {
    	return Boolean.valueOf(publishedAssessment.getAssessmentMetaDataByLabel(AssessmentMetaDataIfc.TRACK_QUESTIONS));
    }

    public Boolean getTrackingQuestions() {
    	return Boolean.valueOf(publishedAssessment.getAssessmentMetaDataByLabel(AssessmentMetaDataIfc.TRACK_QUESTIONS));
    }
}
