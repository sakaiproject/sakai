/**
 * Copyright (c) 2026 The Apereo Foundation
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
package org.sakaiproject.lti.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sakaiproject.assignment.api.AssignmentConstants;
import org.sakaiproject.assignment.api.AssignmentReferenceReckoner;
import org.sakaiproject.assignment.api.AssignmentService;
import org.sakaiproject.assignment.api.model.Assignment;
import org.sakaiproject.assignment.api.model.AssignmentSubmission;
import org.sakaiproject.assignment.api.model.AssignmentSubmissionSubmitter;
import org.sakaiproject.authz.cover.SecurityService;
import org.sakaiproject.component.cover.ComponentManager;
import org.sakaiproject.component.cover.ServerConfigurationService;
import org.sakaiproject.grading.api.AssessmentInUseException;
import org.sakaiproject.grading.api.GradingService;
import org.sakaiproject.lti.api.LTIService;
import org.sakaiproject.lti13.LineItemUtil;
import org.sakaiproject.site.api.Group;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.time.api.UserTimeService;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.cover.SessionManager;
import org.sakaiproject.user.api.PreferencesService;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.cover.UserDirectoryService;
import org.tsugi.ags2.objects.Score;

public class SakaiLTIUtilHandleAssignmentTest {

	private static final String SITE_ID = "site1";
	private static final String GROUP_ID = "group1";
	private static final String GROUP_REF = "/site/" + SITE_ID + "/group/" + GROUP_ID;
	private static final String ASSIGNMENT_ID = "assignment1";

	private MockedStatic<ComponentManager> componentManager;
	private MockedStatic<UserDirectoryService> userDirectoryService;
	private MockedStatic<SessionManager> sessionManager;
	private MockedStatic<SecurityService> securityService;
	private MockedStatic<ServerConfigurationService> serverConfigurationService;

	private AssignmentService assignmentService;
	private SiteService siteService;

	@Before
	public void setUp() {
		assignmentService = mock(AssignmentService.class);
		siteService = mock(SiteService.class);
		PreferencesService preferencesService = mock(PreferencesService.class);
		UserTimeService userTimeService = mock(UserTimeService.class);

		when(preferencesService.getLocale(anyString())).thenReturn(Locale.US);
		when(userTimeService.getLocalTimeZone(anyString())).thenReturn(TimeZone.getTimeZone("UTC"));

		componentManager = Mockito.mockStatic(ComponentManager.class);
		componentManager.when(() -> ComponentManager.get(AssignmentService.class)).thenReturn(assignmentService);
		componentManager.when(() -> ComponentManager.get(SiteService.class)).thenReturn(siteService);
		componentManager.when(() -> ComponentManager.get(PreferencesService.class)).thenReturn(preferencesService);
		componentManager.when(() -> ComponentManager.get(UserTimeService.class)).thenReturn(userTimeService);

		userDirectoryService = Mockito.mockStatic(UserDirectoryService.class);
		userDirectoryService.when(() -> UserDirectoryService.getUser(anyString())).thenAnswer(i -> {
			User user = mock(User.class);
			when(user.getId()).thenReturn(i.getArgument(0));
			return user;
		});

		Session session = mock(Session.class);
		sessionManager = Mockito.mockStatic(SessionManager.class);
		sessionManager.when(SessionManager::getCurrentSession).thenReturn(session);

		securityService = Mockito.mockStatic(SecurityService.class);
		serverConfigurationService = Mockito.mockStatic(ServerConfigurationService.class);
	}

	@After
	public void tearDown() {
		componentManager.close();
		userDirectoryService.close();
		sessionManager.close();
		securityService.close();
		serverConfigurationService.close();
	}

	@Test
	public void resolvesLegacyGradingOwnershipFromTheAssignmentReference() {
		Assignment assignment = ltiAssignment(false, false);
		assignment.setContentId(17);
		when(assignmentService.getAssignmentsForContext(SITE_ID)).thenReturn(List.of(assignment));
		LTIService lti = mock(LTIService.class);
		componentManager.when(() -> ComponentManager.get(LTIService.class)).thenReturn(lti);
		when(lti.getContent(17L, SITE_ID)).thenReturn(Map.of(LTIService.LTI_TOOL_ID, 30L, LTIService.LTI_ID, 17L));

		String assignmentRef = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
		assertEquals(List.of(30L), LineItemUtil.getGradebookScoreToolIds(SITE_ID, null, "IMS-AGS", assignmentRef, "legacy"));
		assertEquals(List.of(30L), LineItemUtil.getGradebookScoreToolIds(SITE_ID, null, "Assignments", assignmentRef, null));
		assertEquals(List.of(31L), LineItemUtil.getGradebookScoreToolIds(SITE_ID, null, "IMS-AGS", assignmentRef, "31|17"));
		assertEquals(List.of(), LineItemUtil.getGradebookScoreToolIds("copied-site", null, "IMS-AGS", assignmentRef, null));
	}

	@Test
	public void resolvesGradingOwnershipFromAllAssignmentsLinkedByGradebookItemId() throws Exception {
		Assignment assignment = ltiAssignment(false, false);
		assignment.setContentId(17);
		Assignment anotherTool = ltiAssignment(false, false);
		anotherTool.setContentId(18);
		Assignment noTool = ltiAssignment(false, false);
		noTool.setContentId(null);
		when(assignmentService.getAssignmentsForGradebookLink(SITE_ID, "42"))
				.thenReturn(List.of(noTool, anotherTool, assignment));
		LTIService lti = mock(LTIService.class);
		componentManager.when(() -> ComponentManager.get(LTIService.class)).thenReturn(lti);
		when(lti.getContent(17L, SITE_ID)).thenReturn(Map.of(LTIService.LTI_TOOL_ID, 30L, LTIService.LTI_ID, 17L));
		when(lti.getContent(18L, SITE_ID)).thenReturn(Map.of(LTIService.LTI_TOOL_ID, 31L, LTIService.LTI_ID, 18L));

		assertEquals(List.of(30L, 31L), LineItemUtil.getGradebookScoreToolIds(SITE_ID, 42L, null, null, null));
		assertEquals(List.of(29L, 30L, 31L), LineItemUtil.getGradebookScoreToolIds(SITE_ID, 42L, "IMS-AGS", "29|0", null));
		assertEquals(List.of(31L, 30L), LineItemUtil.getGradebookScoreToolIds(SITE_ID, 42L, "IMS-AGS", "31|18", null));
		assertNull(LineItemUtil.getAssignmentForGradebookLink(SITE_ID, 42L));
		assertEquals(List.of(), LineItemUtil.getGradebookScoreToolIds(SITE_ID, 43L, null, null, null));
	}

	@Test
	public void checkNewLineItemAdoptionSkipsSitesWithoutGradebookAndChecksMatchingColumn() {
		org.sakaiproject.grading.api.Assignment column = new org.sakaiproject.grading.api.Assignment();
		column.setId(99L);
		column.setName("Essay");
		boolean[] gradebookDefined = { false };
		int[] getAssignmentsCalls = { 0 };
		GradingService gradingService = (GradingService) Proxy.newProxyInstance(
				GradingService.class.getClassLoader(),
				new Class<?>[] { GradingService.class },
				(proxy, method, args) -> switch (method.getName()) {
					case "isGradebookDefined" -> gradebookDefined[0];
					case "getAssignments" -> {
						getAssignmentsCalls[0]++;
						yield List.of(column);
					}
					case "checkExternalGradeSourceAdoption" -> {
						if (SITE_ID.equals(args[0]) && column.equals(args[1]) && Long.valueOf(30L).equals(args[2])) {
							throw new AssessmentInUseException("Rubric attached");
						}
						yield null;
					}
					default -> throw new UnsupportedOperationException(method.getName());
				});
		componentManager.when(() -> ComponentManager.get(GradingService.class)).thenReturn(gradingService);
		componentManager.when(() -> ComponentManager.get("org.sakaiproject.grading.api.GradingService")).thenReturn(gradingService);

		LineItemUtil.checkNewLineItemAdoption(SITE_ID, 30L, "Essay");
		assertEquals(0, getAssignmentsCalls[0]);

		gradebookDefined[0] = true;
		assertThrows(AssessmentInUseException.class, () -> LineItemUtil.checkNewLineItemAdoption(SITE_ID, 30L, "Essay"));
		LineItemUtil.checkNewLineItemAdoption(SITE_ID, 30L, "Other title");
		assertEquals(2, getAssignmentsCalls[0]);
	}

	@Test
	public void autoReleasedGroupSubmissionIsSyncedToGradebook() throws Exception {
		Assignment assignment = ltiAssignment(true, true);
		AssignmentSubmission submission = submission(assignment, "student1", "student2", "student3");

		Site site = mock(Site.class);
		Group group = mock(Group.class);
		when(group.getId()).thenReturn(GROUP_ID);
		when(group.getReference()).thenReturn(GROUP_REF);
		when(site.getGroupsWithMember("student1")).thenReturn(List.of(group));
		when(siteService.getSite(SITE_ID)).thenReturn(site);
		when(assignmentService.getSubmission(ASSIGNMENT_ID, GROUP_ID)).thenReturn(submission);

		Object result = SakaiLTIUtil.handleAssignment(assignment, "student1", score(8.0, "Nice work"));

		assertEquals(Boolean.TRUE, result);
		verify(assignmentService).syncSubmissionToGradebook(submission);
	}

	@Test
	public void autoReleasedIndividualSubmissionIsSyncedToGradebook() throws Exception {
		Assignment assignment = ltiAssignment(false, true);
		AssignmentSubmission submission = submission(assignment, "student1");

		when(assignmentService.getSubmission(eq(ASSIGNMENT_ID), any(User.class))).thenReturn(submission);

		Object result = SakaiLTIUtil.handleAssignment(assignment, "student1", score(8.0, "Nice work"));

		assertEquals(Boolean.TRUE, result);
		verify(assignmentService).syncSubmissionToGradebook(submission);
	}

	@Test
	public void groupScoreIsNotSentToGradebookWithoutAutoRelease() throws Exception {
		Assignment assignment = ltiAssignment(true, false);
		AssignmentSubmission submission = submission(assignment, "student1", "student2");

		Site site = mock(Site.class);
		Group group = mock(Group.class);
		when(group.getId()).thenReturn(GROUP_ID);
		when(group.getReference()).thenReturn(GROUP_REF);
		when(site.getGroupsWithMember("student1")).thenReturn(List.of(group));
		when(siteService.getSite(SITE_ID)).thenReturn(site);
		when(assignmentService.getSubmission(ASSIGNMENT_ID, GROUP_ID)).thenReturn(submission);

		Object result = SakaiLTIUtil.handleAssignment(assignment, "student1", score(8.0, "Nice work"));

		assertEquals(Boolean.TRUE, result);
		verify(assignmentService, never()).syncSubmissionToGradebook(any());
	}

	private Assignment ltiAssignment(boolean isGroup, boolean autoRelease) {
		Assignment assignment = new Assignment();
		assignment.setId(ASSIGNMENT_ID);
		assignment.setContext(SITE_ID);
		assignment.setIsGroup(isGroup);
		assignment.setGroups(isGroup ? Set.of(GROUP_REF) : Set.of());
		assignment.setTypeOfSubmission(Assignment.SubmissionType.EXTERNAL_TOOL_SUBMISSION);
		assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
		assignment.setMaxGradePoint(1000);
		assignment.setScaleFactor(100);
		Map<String, String> properties = assignment.getProperties();
		properties.put(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK, AssignmentConstants.GRADEBOOK_INTEGRATION_ADD);
		properties.put(AssignmentConstants.NEW_ASSIGNMENT_CHECK_LTI_AUTO_RELEASE_GRADES, Boolean.toString(autoRelease));
		return assignment;
	}

	private AssignmentSubmission submission(Assignment assignment, String... submitterIds) {
		AssignmentSubmission submission = new AssignmentSubmission();
		submission.setId("submission1");
		submission.setAssignment(assignment);
		for (String submitterId : submitterIds) {
			AssignmentSubmissionSubmitter submitter = new AssignmentSubmissionSubmitter();
			submitter.setSubmitter(submitterId);
			submission.getSubmitters().add(submitter);
		}
		return submission;
	}

	private Score score(Double scoreGiven, String comment) {
		Score score = new Score();
		score.scoreGiven = scoreGiven;
		score.scoreMaximum = 10.0;
		score.comment = comment;
		score.activityProgress = Score.ACTIVITY_COMPLETED;
		score.gradingProgress = Score.GRADING_FULLYGRADED;
		return score;
	}
}
