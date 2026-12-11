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

package org.sakaiproject.tool.assessment.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Set;

import org.hibernate.SessionFactory;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.sakaiproject.component.cover.ComponentManager;
import org.sakaiproject.tool.assessment.data.dao.assessment.PublishedAssessmentData;
import org.sakaiproject.tool.assessment.data.dao.grading.AssessmentGradingData;
import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacade;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = SamigoCancellationTestConfiguration.class)
public class GradingServiceTimedSubmissionTest {

    @Autowired private GradingService gradingService;
    @Autowired private PersistenceService persistenceService;
    @Autowired private SessionFactory sessionFactory;
    @Autowired private PlatformTransactionManager transactionManager;

    private Long attemptId;

    @BeforeClass
    public static void initializeComponentManager() {
        ComponentManager.testingMode = true;
    }

    @Before
    public void setUp() {
        ComponentManager.loadComponent("PersistenceService", persistenceService);
    }

    @After
    public void removeAttempt() {
        if (attemptId != null) {
            new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                    sessionFactory.getCurrentSession().remove(
                            sessionFactory.getCurrentSession().get(AssessmentGradingData.class, attemptId)));
        }
    }

    @Test
    public void timedSubmissionPreservesScoresSavedAfterTheTimerLoadedTheAttempt() {
        AssessmentGradingData timerSnapshot = createAttempt(6.5);
        AssessmentGradingData browserAttempt = gradingService.load(attemptId.toString(), false);
        browserAttempt.setTotalAutoScore(9.5);
        browserAttempt.setFinalScore(9.5);
        gradingService.saveOrUpdateAssessmentGrading(browserAttempt);

        Instant submittedAt = Instant.parse("2026-11-30T12:00:00Z");
        AssessmentGradingData submitted = gradingService.submitTimedAssessment(timerSnapshot.getAssessmentGradingId(), submittedAt, 60, true)
                .orElseThrow();

        assertEquals(Double.valueOf(6.5), timerSnapshot.getTotalAutoScore());
        assertEquals(Double.valueOf(9.5), submitted.getTotalAutoScore());
        assertEquals(Double.valueOf(9.5), submitted.getFinalScore());
        assertEquals(AssessmentGradingData.SUBMITTED, submitted.getStatus());
        assertTrue(submitted.getForGrade());
        assertTrue(submitted.getIsLate());
        assertEquals(Integer.valueOf(60), submitted.getTimeElapsed());
        assertEquals(Date.from(submittedAt), submitted.getSubmittedDate());
        assertTrue(gradingService.submitTimedAssessment(timerSnapshot.getAssessmentGradingId(), submittedAt.plusSeconds(5), 65, false).isEmpty());
        assertEquals(submitted.getSubmittedDate(), gradingService.load(attemptId.toString(), false).getSubmittedDate());
    }

    @Test
    public void timedSubmissionRecordsZeroForAnUnansweredAttempt() {
        AssessmentGradingData timerSnapshot = createAttempt(null);

        AssessmentGradingData submitted = gradingService.submitTimedAssessment(timerSnapshot.getAssessmentGradingId(), Instant.now(), 60, false)
                .orElseThrow();

        assertTrue(submitted.getForGrade());
        assertEquals(AssessmentGradingData.SUBMITTED, submitted.getStatus());
        assertEquals(Double.valueOf(0), submitted.getTotalAutoScore());
        assertEquals(Double.valueOf(0), submitted.getFinalScore());
    }

    @Test
    public void browserSaveCannotChangeAnAttemptFinalizedByTheTimer() {
        AssessmentGradingData browserAttempt = createAttempt(6.5);
        Instant submittedAt = Instant.now();
        gradingService.submitTimedAssessment(attemptId, submittedAt, 60, false).orElseThrow();

        PublishedAssessmentData assessment = new PublishedAssessmentData();
        assessment.setSectionSet(Set.of());
        PublishedAssessmentFacade published = new PublishedAssessmentFacade(assessment);
        assertThrows(GradingService.TimedAttemptClosedException.class,
                () -> gradingService.saveTimedDelivery(browserAttempt, published, Set.of(), Set.of(),
                        false, false, false, new HashMap<>(), new ArrayList<>()));
        gradingService.updateTimedAttemptElapsedTime(attemptId, 59);
        gradingService.updateTimedAttemptPosition(attemptId, 1, 2);

        AssessmentGradingData persisted = gradingService.load(attemptId.toString(), false);
        assertTrue(persisted.getForGrade());
        assertEquals(AssessmentGradingData.SUBMITTED, persisted.getStatus());
        assertEquals(Double.valueOf(6.5), persisted.getFinalScore());
        assertEquals(Integer.valueOf(60), persisted.getTimeElapsed());
        assertEquals(Integer.valueOf(0), persisted.getLastVisitedQuestion());
    }

    private AssessmentGradingData createAttempt(Double score) {
        attemptId = new TransactionTemplate(transactionManager).execute(status -> {
            AssessmentGradingData attempt = new AssessmentGradingData();
            attempt.setPublishedAssessmentId(100L);
            attempt.setAgentId("student");
            attempt.setForGrade(false);
            attempt.setIsLate(false);
            attempt.setStatus(AssessmentGradingData.IN_PROGRESS);
            attempt.setTotalAutoScore(score);
            attempt.setFinalScore(score);
            sessionFactory.getCurrentSession().persist(attempt);
            return attempt.getAssessmentGradingId();
        });
        return gradingService.load(attemptId.toString(), false);
    }
}
