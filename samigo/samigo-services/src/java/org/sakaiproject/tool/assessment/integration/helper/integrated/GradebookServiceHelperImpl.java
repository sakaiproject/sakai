/**********************************************************************************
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

package org.sakaiproject.tool.assessment.integration.helper.integrated;

import java.text.NumberFormat;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.text.StringEscapeUtils;
import org.apache.commons.math3.util.Precision;
import org.sakaiproject.entity.api.ResourceProperties;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.grading.api.AssessmentNotFoundException;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SitePage;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.site.cover.SiteService;
import org.sakaiproject.tool.api.Tool;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedAssessmentData;
import org.sakaiproject.tool.assessment.data.dao.grading.AssessmentGradingData;
import org.sakaiproject.tool.assessment.data.ifc.assessment.PublishedAssessmentIfc;
import org.sakaiproject.tool.assessment.facade.AgentFacade;
import org.sakaiproject.tool.assessment.facade.GradebookFacade;
import org.sakaiproject.tool.assessment.integration.helper.ifc.GradebookServiceHelper;
import org.sakaiproject.tool.assessment.services.GradingService;
import org.sakaiproject.tool.assessment.services.assessment.PublishedAssessmentService;
import org.sakaiproject.tool.cover.ToolManager;
import org.sakaiproject.user.cover.PreferencesService;

/**
 *
 * <p>Description:
 * This is an integrated context implementation helper delegate class for
 * the GradebookService class.
 * "Integrated" means that Samigo (Tests and Quizzes)
 * is running within the context of the Sakai portal and authentication
 * mechanisms, and therefore makes calls on Sakai for things it needs.</p>
 * <p>Note: To customize behavior you can add your own helper class to the
 * Spring injection via the integrationContext.xml for your context.
 * The particular integrationContext.xml to be used is selected by the
 * build process.
 * </p>
 * <p>Sakai Project Copyright (c) 2005</p>
 * <p> </p>
 * @author Ed Smiley <esmiley@stanford.edu>
 */
@Slf4j
public class GradebookServiceHelperImpl implements GradebookServiceHelper
{
	private Site getCurrentSite(String id) {
		Site site = null;
		try {
			site = SiteService.getSite(id);
		} catch (IdUnusedException e) {
			log.error(e.getMessage());
		}
		return site;
	}
	
   /**
    * Remove a published assessment from the gradebook, if it is linked to one.
    * @param gradebookUId the gradebook id
    * @param g  the Gradebook Service
    * @param publishedAssessmentId the id of the published assessment
    * @return true if a gradebook item was removed, false if the assessment was not in the gradebook
    * @throws java.lang.Exception
    */
    public boolean removeExternalAssessment(String gradebookUId, String publishedAssessmentId, org.sakaiproject.grading.api.GradingService g)
        throws Exception {

        if (gradebookUId == null) {
            log.debug("No gradebook uid, nothing to remove for published assessment {}", publishedAssessmentId);
            return false;
        }

        if (g.isExternalAssignmentDefined(gradebookUId, publishedAssessmentId)) {
            g.removeExternalAssignment(gradebookUId, publishedAssessmentId);
            return true;
        }

        log.debug("No external assessment id={} in gradebook uid={}", publishedAssessmentId, gradebookUId);
        return false;
    }

  public boolean isAssignmentDefined(String assessmentTitle,
		  org.sakaiproject.grading.api.GradingService g)
  {
    String gradebookUId = GradebookFacade.getGradebookUId();
    return g.isAssignmentDefined(gradebookUId, assessmentTitle);
  }
  
  public String getAppName()
  {
      return "sakai.samigo";
  }

  /**
   * Add a published assessment to gradebook.
   * @param publishedAssessment the published assessment
   * @param g  the Gradebook Service
   * @return false: cannot add to gradebook
   * @throws java.lang.Exception
   */
  public boolean addToGradebook(PublishedAssessmentData publishedAssessment, Long categoryId, 
		  org.sakaiproject.grading.api.GradingService g) throws
    Exception
  {
    boolean added = false;
    String gradebookUId = GradebookFacade.getGradebookUId();
    if (gradebookUId == null)
    {
      return false;
    }

    String title = StringEscapeUtils.unescapeHtml4(publishedAssessment.getTitle());
    if(!g.isAssignmentDefined(gradebookUId, title))
    {
      g.addExternalAssessment(gradebookUId,
              publishedAssessment.getPublishedAssessmentId().toString(),
              null,
              title,
              publishedAssessment.getTotalScore(),
              publishedAssessment.getAssessmentAccessControl().getDueDate(),
              getAppName(), // Use the app name from sakai
              null,
              false,
              categoryId,
              publishedAssessment.getReference());
      added = true;
    }
    return added;
  }

  /**
   * Update a gradebook.
   * @param publishedAssessment the published assessment
   * @param g  the Gradebook Service
   * @return false: cannot update the gradebook
   * @throws java.lang.Exception
   */
  public boolean updateGradebook(PublishedAssessmentIfc publishedAssessment,
		  org.sakaiproject.grading.api.GradingService g) throws Exception
  {
    log.debug("updateGradebook start");
    String gradebookUId = GradebookFacade.getGradebookUId();
    if (gradebookUId == null)
    {
      return false;
    }

    log.debug("before g.isAssignmentDefined()");
	g.updateExternalAssessment(gradebookUId,
            publishedAssessment.getPublishedAssessmentId().toString(),
            null,
            null,
            publishedAssessment.getTitle(),
            publishedAssessment.getTotalScore(),
            publishedAssessment.getAssessmentAccessControl().getDueDate());
    return true;
  }

  /**
   * Update the grading of the assessment.
   * @param ag the assessment grading.
   * @param g  the Gradebook Service
   * @throws java.lang.Exception
   */
  public void updateExternalAssessmentScore(AssessmentGradingData ag,
		  org.sakaiproject.grading.api.GradingService g) throws
    Exception
  {
    boolean testErrorHandling=false;
    PublishedAssessmentService pubService = new PublishedAssessmentService();
    GradingService gradingService = new GradingService();

    //Following line seems just for the need of getting publishedAssessmentId
    //use ag.getPublishedAssessmentId() instead of pub.getPublishedAssessmentId() to
    //get publishedAssessmentId 
    //comment out following 3 lines since it returns null for not submitted students which we 
    //need not save to assessmentgrading table but will need to notify gradebook only  
    
   /* PublishedAssessmentIfc pub = (PublishedAssessmentIfc) gradingService.getPublishedAssessmentByAssessmentGradingId(ag.getAssessmentGradingId().toString());

    String gradebookUId = pubService.getPublishedAssessmentOwner(
           pub.getPublishedAssessmentId());*/
    String gradebookUId = pubService.getPublishedAssessmentOwner(
            ag.getPublishedAssessmentId());
    if (gradebookUId == null)
    {
      return;
    }
    
    //Will pass to null value when last submission is deleted
    String points = null;
    if(ag.getFinalScore() != null) {
        //SAM-1562 We need to round the double score and covert to a double -DH
        double fScore = Precision.round(ag.getFinalScore(), 2);
        Double score = Double.valueOf(fScore).doubleValue();
        points = getFormattedScore(score, gradebookUId);
        log.debug("rounded:  " + ag.getFinalScore() + " to: " + score.toString() );
    }
    g.updateExternalAssessmentScore(gradebookUId,
      ag.getPublishedAssessmentId().toString(),
      ag.getAgentId(),  points);
    if (testErrorHandling){
      throw new Exception("Encountered an error in update ExternalAssessmentScore.");
    }
  }

  private String getFormattedScore(Double score, String gradebookUId) {
    String currentLocaleStr = null;
    String userId = AgentFacade.getEid();

    try {
      Site site = SiteService.getSite(gradebookUId);
      ResourceProperties siteProperties = site.getProperties();
      currentLocaleStr = (String) siteProperties.get("locale_string");
    } catch (IdUnusedException iue) {
      log.warn("Not possible to get siteProperties, {}", iue.toString());
    }

    if (currentLocaleStr == null && userId != null) {
      currentLocaleStr = PreferencesService.getLocale(userId).toString();
    }

    if (currentLocaleStr == null) {
      currentLocaleStr = Locale.ENGLISH.toString();
    }

    String[] localeParts = new String[]{"", ""};
    List<String> localePartsList = Arrays.asList(currentLocaleStr.split("_"));
    for (int i = 0; i < localePartsList.size(); i++) {
      localeParts[i] = localePartsList.get(i);
    }

    NumberFormat nf = NumberFormat.getInstance(new Locale(localeParts[0], localeParts[1]));
    return nf.format(score);
  }

  public void updateExternalAssessmentScores(Long publishedAssessmentId, final Map<String, Double> studentUidsToScores,
		  org.sakaiproject.grading.api.GradingService g) throws Exception {
	  boolean testErrorHandling=false;
	  PublishedAssessmentService pubService = new PublishedAssessmentService();
	  String gradebookUId = pubService.getPublishedAssessmentOwner(publishedAssessmentId);
	  if (gradebookUId == null) {
		  return;
	  }
	  g.updateExternalAssessmentScores(gradebookUId,
			  publishedAssessmentId.toString(),
			  studentUidsToScores);

	  if (testErrorHandling){
		  throw new Exception("Encountered an error in update ExternalAssessmentScore.");
	  }
  }
  
  public void updateExternalAssessmentComment(Long publishedAssessmentId, String studentUid, String comment,
          org.sakaiproject.grading.api.GradingService g) throws Exception {
	  boolean testErrorHandling=false;
	  PublishedAssessmentService pubService = new PublishedAssessmentService();
	  String gradebookUId = pubService.getPublishedAssessmentOwner(publishedAssessmentId);
	  if (gradebookUId == null) {
		  return;
	  }	
	  g.updateExternalAssessmentComment(gradebookUId, publishedAssessmentId.toString(), studentUid, comment);

	  if (testErrorHandling){
          throw new Exception("Encountered an error in update ExternalAssessmentComment.");
	  }
  }


	public Long getExternalAssessmentCategoryId(String gradebookUId,
        String publishedAssessmentId, org.sakaiproject.grading.api.GradingService g) {
        try {
            return g.getExternalAssessmentCategoryId(gradebookUId, publishedAssessmentId);
        }
        catch (AssessmentNotFoundException e) {
            log.info("No category defined for publishedAssessmentId={} in gradebookUid={}", publishedAssessmentId, gradebookUId);
        }
		return null;
	}

}
