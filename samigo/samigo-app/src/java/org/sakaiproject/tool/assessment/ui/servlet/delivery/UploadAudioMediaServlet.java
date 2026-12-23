/**********************************************************************************
 * $URL$
 * $Id$
 ***********************************************************************************
 *
 * Copyright (c) 2006, 2008, 2009 The Sakai Foundation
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

package org.sakaiproject.tool.assessment.ui.servlet.delivery;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.OutputStream;
import java.io.Serial;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;

import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.component.cover.ComponentManager;
import org.sakaiproject.serialization.MapperFactory;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedItemData;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedItemText;
import org.sakaiproject.tool.assessment.data.dao.grading.AssessmentGradingData;
import org.sakaiproject.tool.assessment.data.dao.grading.ItemGradingData;
import org.sakaiproject.tool.assessment.data.dao.grading.MediaData;
import org.sakaiproject.tool.assessment.data.ifc.assessment.PublishedAssessmentIfc;
import org.sakaiproject.tool.assessment.data.ifc.shared.TypeIfc;
import org.sakaiproject.tool.assessment.services.GradingService;
import org.sakaiproject.tool.assessment.services.assessment.PublishedAssessmentService;
import org.sakaiproject.tool.assessment.ui.bean.delivery.DeliveryBean;
import org.sakaiproject.tool.assessment.ui.bean.shared.PersonBean;

import lombok.extern.slf4j.Slf4j;

/**
 * Saves an audio response for the signed-in student's open assessment attempt.
 * @author Ed Smiley
 * @version $Id$
 */
@Slf4j
public class UploadAudioMediaServlet extends HttpServlet {

	@Serial
    private static final long serialVersionUID = 8389831837152012411L;

	private final ObjectMapper jsonMapper;

  public UploadAudioMediaServlet() {
    jsonMapper = MapperFactory.createDefaultJsonMapper();
  }

  public void doGet(HttpServletRequest req, HttpServletResponse res)
      throws ServletException, IOException
  {
    doPost(req,res);
  }

  public void doPost(HttpServletRequest req, HttpServletResponse res)
      throws ServletException, IOException
  {
    Session session = ComponentManager.get(SessionManager.class).getCurrentSession();
    String agentId = session == null ? null : session.getUserId();
    if (agentId == null || agentId.isBlank()) {
      res.sendError(HttpServletResponse.SC_FORBIDDEN);
      return;
    }

    String questionId = req.getParameter("questionId");
    if (questionId == null || !questionId.matches("[0-9]+")) {
      res.sendError(HttpServletResponse.SC_BAD_REQUEST);
      return;
    }

    GradingService gradingService = new GradingService();
    PublishedAssessmentIfc assessment = gradingService.getPublishedAssessmentByPublishedItemId(questionId);
    if (assessment == null) {
      res.sendError(HttpServletResponse.SC_FORBIDDEN);
      return;
    }

    // A standalone anonymous delivery can remain in the session when a site quiz is opened.
    String assessmentId = assessment.getPublishedAssessmentId().toString();
    HttpSession toolSession = req.getSession(false);
    if (toolSession != null && toolSession.getAttribute("delivery") instanceof DeliveryBean delivery
        && delivery.isAnonymousLogin() && assessmentId.equals(delivery.getAssessmentId())) {
      agentId = toolSession.getAttribute("person") instanceof PersonBean person ? person.getAnonymousId() : null;
    }
    if (agentId == null || agentId.isBlank() || !agentId.equals(req.getParameter("agent"))) {
      res.sendError(HttpServletResponse.SC_FORBIDDEN, "The assessment agent and the session user does not match.");
      return;
    }

    AssessmentGradingData attempt = gradingService.getLastSavedAssessmentGradingByAgentId(assessmentId, agentId);
    if (attempt == null) {
      res.sendError(HttpServletResponse.SC_FORBIDDEN);
      return;
    }

    PublishedItemData item = new PublishedAssessmentService().loadPublishedItem(questionId);
    if (item == null || !TypeIfc.AUDIO_RECORDING.equals(item.getTypeId())) {
      res.sendError(HttpServletResponse.SC_FORBIDDEN);
      return;
    }

    int attemptsRemaining;
    try {
      attemptsRemaining = Integer.parseInt(req.getParameter("attempts"));
    } catch (NumberFormatException e) {
      res.sendError(HttpServletResponse.SC_BAD_REQUEST);
      return;
    }

    byte[] recording = readRecording(req);
    if (recording.length == 0) {
      res.sendError(HttpServletResponse.SC_BAD_REQUEST);
      return;
    }

    ObjectNode json;
    try {
      json = submitMediaAsAnswer(gradingService, attempt, item, recording, req.getContentType(),
          req.getParameter("lastDuration"), attemptsRemaining);
    } catch (RuntimeException e) {
      log.warn("Could not save audio for assessment grading {} and question {}", attempt.getAssessmentGradingId(), questionId, e);
      res.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
      return;
    }
    res.setContentType("application/json");
    res.setCharacterEncoding("UTF-8");
    jsonMapper.writeValue(res.getWriter(), json);
  }

  private byte[] readRecording(HttpServletRequest req) throws IOException {
    ServerConfigurationService config = ComponentManager.get(ServerConfigurationService.class);
    Path repository = Path.of(config.getString("samigo.answerUploadRepositoryPath", "${sakai.home}/samigo/answerUploadRepositoryPath/"));
    Files.createDirectories(repository);
    Path tempFile = Files.createTempFile(repository, "audio_", ".au");
    try {
      try (ServletInputStream input = req.getInputStream(); OutputStream output = Files.newOutputStream(tempFile)) {
        input.transferTo(output);
      }
      return Files.readAllBytes(tempFile);
    } finally {
      Files.deleteIfExists(tempFile);
    }
  }

  private ObjectNode submitMediaAsAnswer(GradingService gradingService, AssessmentGradingData attempt,
      PublishedItemData item, byte[] recording, String mimeType, String duration, int attemptsRemaining) {
    String agentId = attempt.getAgentId();
    ItemGradingData itemGrading = gradingService.getItemGradingData(
        attempt.getAssessmentGradingId().toString(), item.getItemId().toString());
    if (item.getTriesAllowed() >= 9999) {
      attemptsRemaining = 9999;
    } else if (itemGrading != null && itemGrading.getAttemptsRemaining() != null && itemGrading.getAttemptsRemaining() <= 0) {
      throw new IllegalStateException("No recording attempts remaining");
    }

    if (itemGrading != null) {
      if (itemGrading.getItemGradingId() != null) {
        List<MediaData> mediaList = gradingService.getMediaArray(itemGrading.getItemGradingId().toString());
        if (!mediaList.isEmpty()) {
          gradingService.deleteAll(mediaList);
        }
      }
    } else {
      PublishedItemText itemText = (PublishedItemText) item.getItemTextSet().iterator().next();
      itemGrading = new ItemGradingData();
      itemGrading.setAssessmentGradingId(attempt.getAssessmentGradingId());
      itemGrading.setPublishedItemId(item.getItemId());
      itemGrading.setPublishedItemTextId(itemText.getId());
      itemGrading.setAgentId(agentId);
      itemGrading.setOverrideScore(Double.valueOf(0));
      itemGrading.setSubmittedDate(new Date());
      itemGrading.setAttemptsRemaining(Integer.valueOf(attemptsRemaining));
      itemGrading.setLastDuration(duration);
      gradingService.saveItemGrading(itemGrading);
    }

    String filename = "audio_" + attempt.getAssessmentGradingId() + "_" + item.getItemId() + ".au";
    MediaData mediaData = new MediaData(itemGrading, recording, (long) recording.length,
        mimeType, "description", null, filename, false, 1, agentId, new Date(), agentId, new Date(), duration);
    Long mediaId = gradingService.saveMedia(mediaData);
    mediaData.setMediaId(mediaId);

    itemGrading.setAttemptsRemaining(Integer.valueOf(attemptsRemaining));
    itemGrading.setSubmittedDate(new Date());
    itemGrading.setAnswerText(mediaId.toString());
    itemGrading.setAutoScore(Double.valueOf(0));
    gradingService.saveItemGrading(itemGrading);

    ObjectNode json = jsonMapper.createObjectNode();
    json.put("mediaId", mediaId);
    json.put("duration", mediaData.getDuration());
    json.put("createdDate", mediaData.getCreatedDate().toString());
    json.put("attemptsRemaining", attemptsRemaining);
    return json;
  }
}
