/**********************************************************************************
 * $URL$
 * $Id$
 ***********************************************************************************
 *
 * Copyright (c) 2004, 2005, 2006, 2008 The Sakai Foundation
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

import java.util.Iterator;
import java.util.Set;
import java.util.Date;

import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.faces.event.AbortProcessingException;
import jakarta.faces.event.ActionEvent;
import jakarta.faces.event.ActionListener;

import lombok.extern.slf4j.Slf4j;

import org.sakaiproject.tool.assessment.services.FinFormatException;
import org.sakaiproject.tool.assessment.services.GradingService.TimedAttemptClosedException;
import org.sakaiproject.tool.assessment.services.SaLengthException;
import org.sakaiproject.tool.assessment.ui.bean.delivery.DeliveryBean;
import org.sakaiproject.tool.assessment.ui.listener.delivery.SubmitToGradingActionListener;
import org.sakaiproject.tool.assessment.ui.listener.delivery.UpdateTimerListener;
import org.sakaiproject.tool.assessment.ui.listener.delivery.DeliveryActionListener;
import org.sakaiproject.tool.assessment.ui.listener.util.ContextUtil;

/**
 * <p>Title: Samigo</p>
 * <p>Purpose:  this module handles the beginning of the assessment
 * <p>Description: Sakai Assessment Manager</p>
 * @author Ed Smiley
 * @version $Id$
 */
@Slf4j
public class ShowFeedbackActionListener implements ActionListener
{
  private static ContextUtil cu;

  /**
   * ACTION.
   * @param ae
   * @throws AbortProcessingException
   */
  public void processAction(ActionEvent ae) throws
    AbortProcessingException
  {
    log.debug("ShowFeedbackActionListener.processAction() ");

    // get managed bean and set its action accordingly
    DeliveryBean delivery = (DeliveryBean) cu.lookupBean("delivery");
    String nextAction = delivery.checkBeforeProceed();
    if (!("safeToProceed").equals(nextAction)) {
	  delivery.setOutcome(nextAction);
      return;
    }

    boolean timedLinearFeedback = delivery.isHasTimeLimit() && "1".equals(delivery.getNavigation());
    SubmitToGradingActionListener grading = new SubmitToGradingActionListener();
    DeliveryActionListener view = new DeliveryActionListener();
    try {
      if (timedLinearFeedback) {
        delivery.syncTimeElapsedWithServer();
        view.setFeedbackMode(delivery);
        if ("true".equals(delivery.getFeedback())) {
          view.showFeedbackOnCurrentPage(delivery, grading.gradeFeedback(ae, delivery));
        }
      } else {
        new UpdateTimerListener().processAction(ae);
        grading.processAction(ae);
        view.processAction(ae);
      }
      delivery.setOutcome("takeAssessment");
    } catch (FinFormatException | SaLengthException e) {
      log.debug(e.getMessage());
      if (timedLinearFeedback) {
        delivery.setFeedback("false");
      }
      delivery.setOutcome("takeAssessment");
    } catch (TimedAttemptClosedException e) {
      delivery.setOutcome(delivery.handleGradingDataException(e));
    }
  }

}
