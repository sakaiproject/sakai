/**********************************************************************************
 * $URL$
 * $Id$
 ***********************************************************************************
 *
 * Copyright (c) 2003, 2004, 2005, 2006, 2007, 2008 The Sakai Foundation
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

package org.sakaiproject.assignment.impl;

import static org.hamcrest.CoreMatchers.is;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.Period;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import jakarta.annotation.Resource;

import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.sakaiproject.announcement.api.AnnouncementChannel;
import org.sakaiproject.announcement.api.AnnouncementMessage;
import org.sakaiproject.announcement.api.AnnouncementMessageEdit;
import org.sakaiproject.announcement.api.AnnouncementMessageHeader;
import org.sakaiproject.announcement.api.AnnouncementMessageHeaderEdit;
import org.sakaiproject.announcement.api.AnnouncementService;
import org.sakaiproject.api.app.scheduler.ScheduledInvocationManager;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.sakaiproject.assignment.api.AssignmentConstants;
import org.sakaiproject.assignment.api.AssignmentPeerAssessmentService;
import org.sakaiproject.assignment.api.AssignmentReferenceReckoner;
import org.sakaiproject.assignment.api.AssignmentService;
import org.sakaiproject.assignment.api.AssignmentService.OpenDateNotification;
import org.sakaiproject.assignment.api.AssignmentServiceConstants;
import org.sakaiproject.assignment.api.model.Assignment;
import org.sakaiproject.assignment.api.model.AssignmentSubmission;
import org.sakaiproject.assignment.api.model.AssignmentSubmissionSubmitter;
import org.sakaiproject.assignment.api.model.AssessorSubmissionId;
import org.sakaiproject.assignment.api.model.PeerAssessmentAttachment;
import org.sakaiproject.assignment.api.model.PeerAssessmentItem;
import org.sakaiproject.authz.api.AuthzGroup;
import org.sakaiproject.authz.api.AuthzGroupService;
import org.sakaiproject.authz.api.GroupNotDefinedException;
import org.sakaiproject.authz.api.Member;
import org.sakaiproject.authz.api.Role;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.entity.api.Entity;
import org.sakaiproject.entity.api.EntityManager;
import org.sakaiproject.entity.api.EntityTransferrer;
import org.sakaiproject.rubrics.api.RubricsService;
import org.sakaiproject.rubrics.api.model.ToolItemRubricAssociation;
import org.sakaiproject.entity.api.ResourceProperties;
import org.sakaiproject.entity.api.ResourcePropertiesEdit;
import org.sakaiproject.event.api.Event;
import org.sakaiproject.event.api.LearningResourceStoreService.LRS_Statement;
import org.sakaiproject.exception.IdInvalidException;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.IdUsedException;
import org.sakaiproject.exception.PermissionException;
import org.sakaiproject.grading.api.GradingService;
import org.sakaiproject.grading.api.GradingConstants;
import org.sakaiproject.grading.api.GradeDefinition;
import org.sakaiproject.calendar.api.Calendar;
import org.sakaiproject.calendar.api.CalendarEvent;
import org.sakaiproject.calendar.api.CalendarEventEdit;
import org.sakaiproject.calendar.api.CalendarService;
import org.sakaiproject.event.api.EventTrackingService;
import org.sakaiproject.event.api.NotificationService;
import org.sakaiproject.message.api.MessageHeader;
import org.sakaiproject.messaging.api.Message;
import org.sakaiproject.messaging.api.MessageMedium;
import org.sakaiproject.messaging.api.UserMessagingService;
import org.sakaiproject.site.api.Group;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.tags.api.TagService;
import org.sakaiproject.tasks.api.Priorities;
import org.sakaiproject.tasks.api.Task;
import org.sakaiproject.tasks.api.TaskService;
import org.sakaiproject.tasks.api.UserTaskAdapterBean;
import org.sakaiproject.time.api.TimeService;
import org.sakaiproject.time.api.UserTimeService;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;
import org.sakaiproject.util.BaseResourceProperties;
import org.sakaiproject.util.ResourceLoader;
import org.sakaiproject.util.Xml;
import org.sakaiproject.util.api.FormattedText;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.AbstractTransactionalJUnit4SpringContextTests;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.github.javafaker.Faker;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = {AssignmentTestConfiguration.class})
public class AssignmentServiceTest extends AbstractTransactionalJUnit4SpringContextTests {

    private static final Faker faker = new Faker();
    private static final String PEER_REVIEW_INVOKEE = "org.sakaiproject.assignment.api.AssignmentPeerAssessmentService";

    @Resource(name = "org.sakaiproject.announcement.api.AnnouncementService")
    private AnnouncementService announcementService;
    @Autowired private AssignmentEventObserver assignmentEventObserver;
    @Autowired private AssignmentPeerAssessmentService assignmentPeerAssessmentService;
    @Autowired private AssignmentService assignmentService;
    @Autowired private org.hibernate.SessionFactory sessionFactory;
    @Autowired private org.springframework.orm.hibernate5.HibernateTransactionManager transactionManager;
    @Autowired private AuthzGroupService authzGroupService;
    @Resource(name = "org.sakaiproject.calendar.api.CalendarService")
    private CalendarService calendarService;
    @Autowired private EntityManager entityManager;
    @Resource(name = "org.sakaiproject.event.api.EventTrackingService")
    private EventTrackingService eventTrackingService;
    @Autowired private FormattedText formattedText;
    @Autowired private GradingService gradingService;
    @Autowired private RubricsService rubricsService;
    @Autowired private ScheduledInvocationManager scheduledInvocationManager;
    @Autowired private SecurityService securityService;
    @Autowired private SessionManager sessionManager;
    @Autowired private ServerConfigurationService serverConfigurationService;
    @Autowired private SiteService siteService;
    @Autowired private TagService tagService;
    @Autowired private TaskService taskService;
    @Resource(name = "org.sakaiproject.time.api.TimeService")
    private TimeService timeService;
    @Resource(name = "org.sakaiproject.time.api.UserTimeService")
    private UserTimeService userTimeService;
    @Autowired private UserDirectoryService userDirectoryService;
    @Autowired private UserMessagingService userMessagingService;
    private ResourceLoader resourceLoader;

    @Before
    public void setUp() {
        when(serverConfigurationService.getBoolean("tagservice.enable.integrations", true)).thenReturn(false);
        when(serverConfigurationService.getAccessUrl()).thenReturn("http://localhost:8080/access");
        resourceLoader = mock(ResourceLoader.class);
        when(resourceLoader.getLocale()).thenReturn(Locale.ENGLISH);
        when(resourceLoader.getString("gen.inpro")).thenReturn("In progress");
        when(resourceLoader.getString("gen.dra2")).thenReturn("Draft -");
        when(resourceLoader.getString("gen.subm4")).thenReturn("Submitted");
        when(resourceLoader.getString("gen.nograd")).thenReturn("No Grade");
        when(resourceLoader.getString("ungra")).thenReturn(AssignmentConstants.UNGRADED_GRADE_TYPE_STRING);
        when(resourceLoader.getString("gen.returned")).thenReturn("Returned");
        when(resourceLoader.getString("pass")).thenReturn("Pass");
        when(resourceLoader.getString("fail")).thenReturn("Fail");
        when(resourceLoader.getString("gen.checked")).thenReturn("Checked");
        when(resourceLoader.getString("assignment.copy")).thenReturn("Copy");
        when(resourceLoader.getString("listsub.nosub")).thenReturn("No Submission");
        when(resourceLoader.getString("gen.notsta")).thenReturn("Not Started");
        when(formattedText.getDecimalSeparator()).thenReturn(".");
        when(serverConfigurationService.getString("csv.separator", ",")).thenReturn(",");
        when(resourceLoader.getString("grades.id")).thenReturn("ID");
        when(resourceLoader.getString("grades.eid")).thenReturn("EID");
        when(resourceLoader.getString("grades.lastname")).thenReturn("Last Name");
        when(resourceLoader.getString("grades.firstname")).thenReturn("First Name");
        when(resourceLoader.getString("grades.grade")).thenReturn("Grade");
        when(resourceLoader.getString("grades.submissionTime")).thenReturn("Submission Time");
        when(resourceLoader.getString("grades.late")).thenReturn("Late");
        ((AssignmentServiceImpl) AopTestUtils.getTargetObject(assignmentService)).setResourceLoader(resourceLoader);
        when(userTimeService.getLocalTimeZone()).thenReturn(TimeZone.getDefault());
    }

    @Test
    public void copiedExternalAssessmentTitleIsPlainTextInGradebook() throws Exception {
        String fromContext = UUID.randomUUID().toString();
        String toContext = UUID.randomUUID().toString();
        Assignment source = createNewAssignment(fromContext);
        String nextContext = UUID.randomUUID().toString();
        for (String context : List.of(fromContext, toContext, nextContext)) {
            String contextRef = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, contextRef)).thenReturn(true);
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, contextRef)).thenReturn(true);
            when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextRef)).thenReturn(true);
        }
        source.setDraft(false);
        source.setOpenDate(Instant.now().minus(2, ChronoUnit.DAYS));
        source.setDueDate(Instant.now().plus(2, ChronoUnit.DAYS));
        source.setCloseDate(Instant.now().plus(3, ChronoUnit.DAYS));
        source.setTypeOfAccess(Assignment.Access.SITE);
        String storedTitle = "Cami&oacute;n &amp; &quot;quotes&quot; &amp;lt;img src=x onerror=alert(1)&amp;gt;";
        String plainTitle = "Camión & \"quotes\" &lt;img src=x onerror=alert(1)&gt;";
        source.setTitle(storedTitle);
        source.setMaxGradePoint(100);
        source.setScaleFactor(1);
        String sourceRef = AssignmentReferenceReckoner.reckoner().assignment(source).reckon().getReference();
        source.getProperties().put(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK,
                AssignmentConstants.GRADEBOOK_INTEGRATION_ASSOCIATE);
        source.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, sourceRef);
        assignmentService.updateAssignment(source);
        when(gradingService.isExternalAssignmentDefined(fromContext, sourceRef)).thenReturn(true);
        when(formattedText.unEscapeHtml(storedTitle)).thenReturn(plainTitle);

        ((EntityTransferrer) assignmentService).transferCopyEntities(fromContext, toContext,
                List.of(source.getId()), List.of(EntityTransferrer.PUBLISH_OPTION));

        verify(gradingService).addExternalAssessment(eq(toContext), eq(toContext), anyString(), Mockito.isNull(),
                eq(plainTitle), Mockito.any(), Mockito.any(), eq(assignmentService.getToolId()), Mockito.isNull(), eq(false), Mockito.isNull(), Mockito.isNull());
        Collection<Assignment> copies = assignmentService.getAssignmentsForContext(toContext);
        Assert.assertEquals(1, copies.size());
        Assignment copy = copies.iterator().next();
        Assert.assertEquals(storedTitle, copy.getTitle());

        String copyRef = AssignmentReferenceReckoner.reckoner().assignment(copy).reckon().getReference();
        when(gradingService.isExternalAssignmentDefined(toContext, copyRef)).thenReturn(true);
        ((EntityTransferrer) assignmentService).transferCopyEntities(toContext, nextContext,
                List.of(copy.getId()), List.of(EntityTransferrer.PUBLISH_OPTION));
        verify(gradingService).addExternalAssessment(eq(nextContext), eq(nextContext), anyString(), Mockito.isNull(),
                eq(plainTitle), Mockito.any(), Mockito.any(), eq(assignmentService.getToolId()), Mockito.isNull(), eq(false), Mockito.isNull(), Mockito.isNull());
        Assert.assertEquals(storedTitle, assignmentService.getAssignmentsForContext(nextContext).iterator().next().getTitle());
        Assert.assertEquals(storedTitle, assignmentService.getAssignment(source.getId()).getTitle());
    }

    @Test
    public void transferCopyEntitiesPreservesVisibleDate() throws Exception {
        String fromContext = UUID.randomUUID().toString();
        String toContext = UUID.randomUUID().toString();
        for (String context : List.of(fromContext, toContext)) {
            String contextRef = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, contextRef)).thenReturn(true);
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, contextRef)).thenReturn(true);
            when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextRef)).thenReturn(true);
        }

        Instant visibleDate = Instant.now().minus(5, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        Instant openDate = Instant.now().minus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

        Assignment withVisibleDate = createNewAssignment(fromContext);
        withVisibleDate.setTitle("With visible date");
        withVisibleDate.setVisibleDate(visibleDate);
        withVisibleDate.setOpenDate(openDate);
        withVisibleDate.setDueDate(Instant.now().plus(2, ChronoUnit.DAYS));
        withVisibleDate.setCloseDate(Instant.now().plus(3, ChronoUnit.DAYS));
        withVisibleDate.getProperties().put(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK, AssignmentConstants.GRADEBOOK_INTEGRATION_NO);
        assignmentService.updateAssignment(withVisibleDate);

        Assignment withoutVisibleDate = createNewAssignment(fromContext);
        withoutVisibleDate.setTitle("Without visible date");
        withoutVisibleDate.setVisibleDate(null);
        withoutVisibleDate.setOpenDate(openDate);
        withoutVisibleDate.setDueDate(Instant.now().plus(2, ChronoUnit.DAYS));
        withoutVisibleDate.setCloseDate(Instant.now().plus(3, ChronoUnit.DAYS));
        withoutVisibleDate.getProperties().put(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK, AssignmentConstants.GRADEBOOK_INTEGRATION_NO);
        assignmentService.updateAssignment(withoutVisibleDate);

        ((EntityTransferrer) assignmentService).transferCopyEntities(fromContext, toContext,
                List.of(withVisibleDate.getId(), withoutVisibleDate.getId()), null);

        Map<String, Assignment> copies = assignmentService.getAssignmentsForContext(toContext).stream()
                .collect(Collectors.toMap(Assignment::getTitle, a -> a));
        Assert.assertEquals(2, copies.size());

        Assignment copyWithVisibleDate = copies.get("With visible date");
        Assert.assertEquals(visibleDate, copyWithVisibleDate.getVisibleDate());
        Assert.assertEquals(openDate, copyWithVisibleDate.getOpenDate());
        Assert.assertNotEquals(copyWithVisibleDate.getOpenDate(), copyWithVisibleDate.getVisibleDate());

        Assert.assertNull(copies.get("Without visible date").getVisibleDate());
    }

    @Test
    public void siteImportCopiesAssignmentWithoutGradebookPreference() {
        String fromContext = UUID.randomUUID().toString();
        String toContext = UUID.randomUUID().toString();
        Assignment source = createNewAssignment(fromContext);
        source.setTitle("Assignment without Gradebook settings");
        String destinationRef = AssignmentReferenceReckoner.reckoner().context(toContext).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, destinationRef)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, destinationRef)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, destinationRef)).thenReturn(true);

        Map<String, String> ids = ((EntityTransferrer) assignmentService).transferCopyEntities(
                fromContext, toContext, List.of(source.getId()), List.of(EntityTransferrer.PUBLISH_OPTION), false);

        Assignment copy = assignmentService.getAssignmentsForContext(toContext).iterator().next();
        Assert.assertEquals("assignment/" + copy.getId(), ids.get("assignment/" + source.getId()));
        Assert.assertEquals(AssignmentConstants.GRADEBOOK_INTEGRATION_NO,
                copy.getProperties().get(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK));
    }

    @Test
    public void AssignmentServiceIsValid() {
        Assert.assertNotNull(assignmentService);
    }

    @Test
    public void checkAssignmentToolId() {
        Assert.assertNotNull(assignmentService.getToolId());
    }

    @Test
    public void testIntegrateWithAnnouncementPublishesLinkedDraftImport() throws Exception {
        AssignmentServiceImpl service = integrationService();
        AnnouncementChannel channel = mock(AnnouncementChannel.class);
        AnnouncementMessage existingMessage = mock(AnnouncementMessage.class);
        AnnouncementMessageHeader existingHeader = mock(AnnouncementMessageHeader.class);
        AnnouncementMessageEdit editMessage = mock(AnnouncementMessageEdit.class);
        AnnouncementMessageHeaderEdit editHeader = mock(AnnouncementMessageHeaderEdit.class);
        ResourcePropertiesEdit editProperties = mock(ResourcePropertiesEdit.class);
        Assignment assignment = mock(Assignment.class);
        Map<String, String> properties = new HashMap<>();
        Instant openTime = Instant.parse("2026-04-14T16:00:00Z");

        properties.put(ResourceProperties.NEW_ASSIGNMENT_CHECK_AUTO_ANNOUNCE, Boolean.TRUE.toString());
        properties.put(ResourceProperties.PROP_ASSIGNMENT_OPENDATE_ANNOUNCEMENT_MESSAGE_ID, "draft-announcement-id");

        when(assignment.getProperties()).thenReturn(properties);
        when(assignment.getTypeOfAccess()).thenReturn(Assignment.Access.SITE);
        when(assignment.getId()).thenReturn("assignment-id");
        when(assignment.getContext()).thenReturn("site-id");
        when(announcementService.channelReference("site-id", SiteService.MAIN_CONTAINER)).thenReturn("announcement-ref");
        when(announcementService.getAnnouncementChannel("announcement-ref")).thenReturn(channel);
        when(channel.getAnnouncementMessage("draft-announcement-id")).thenReturn(existingMessage);
        when(existingMessage.getId()).thenReturn("draft-announcement-id");
        when(existingMessage.getAnnouncementHeader()).thenReturn(existingHeader);
        when(existingHeader.getDraft()).thenReturn(true);
        when(existingHeader.getSubject()).thenReturn("Open Assignment Imported Assignment");
        when(existingHeader.getAccess()).thenReturn(MessageHeader.MessageAccess.CHANNEL);
        when(existingMessage.getBody()).thenReturn("<p>Open Date Body</p>");
        when(channel.editAnnouncementMessage("draft-announcement-id")).thenReturn(editMessage);
        when(editMessage.getAnnouncementHeaderEdit()).thenReturn(editHeader);
        when(editMessage.getPropertiesEdit()).thenReturn(editProperties);
        when(editMessage.getId()).thenReturn("draft-announcement-id");
        when(entityManager.newReferenceList()).thenReturn(new ArrayList<>());
        when(formattedText.convertPlaintextToFormattedText("Imported Assignment")).thenReturn("Imported Assignment");
        when(resourceLoader.getFormattedMessage("assig6", "Imported Assignment")).thenReturn("Open Assignment Imported Assignment");
        when(resourceLoader.getFormattedMessage("opedat", "Imported Assignment", "Apr 14, 2026 12:00 PM EDT"))
                .thenReturn("Open Date Body");
        when(userTimeService.dateTimeFormat(openTime, FormatStyle.MEDIUM, FormatStyle.LONG)).thenReturn("Apr 14, 2026 12:00 PM EDT");
        when(userTimeService.dateTimeFormat(openTime, null, null)).thenReturn("Apr 14, 2026 12:00 PM EDT");

        service.integrateAssignmentWithCalendarAndAnnouncement(assignment, "Imported Assignment", openTime, null,
                openTime, null, false, true, OpenDateNotification.NONE);

        verify(channel).editAnnouncementMessage("draft-announcement-id");
        verify(editHeader).setDraft(false);
        verify(channel).commitMessage(editMessage, NotificationService.NOTI_NONE,
                "org.sakaiproject.announcement.impl.SiteEmailNotificationAnnc");
        Assert.assertEquals(Boolean.TRUE.toString(), properties.get(AssignmentConstants.NEW_ASSIGNMENT_OPEN_DATE_ANNOUNCED));
        Assert.assertEquals("draft-announcement-id", properties.get(ResourceProperties.PROP_ASSIGNMENT_OPENDATE_ANNOUNCEMENT_MESSAGE_ID));
        verify(service).updateAssignment(assignment);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void testPublishAssignmentIntegratesCalendarAndAnnouncement() throws Exception {
        Assignment assignment = createPublishableAssignment(false);
        String siteId = assignment.getContext();
        String assignmentId = assignment.getId();
        Calendar calendar = mock(Calendar.class);
        CalendarEvent calendarEvent = mock(CalendarEvent.class);
        CalendarEventEdit calendarEventEdit = mock(CalendarEventEdit.class);
        AnnouncementChannel channel = mock(AnnouncementChannel.class);
        AnnouncementMessageEdit message = mock(AnnouncementMessageEdit.class);
        AnnouncementMessageHeaderEdit header = mock(AnnouncementMessageHeaderEdit.class);
        ResourcePropertiesEdit messageProperties = mock(ResourcePropertiesEdit.class);
        Event updateEvent = mock(Event.class);
        Event availableEvent = mock(Event.class);
        Map<String, String> properties = assignment.getProperties();
        Instant openTime = Instant.parse("2099-04-14T16:00:00Z");
        Instant dueTime = Instant.parse("2099-04-21T16:00:00Z");

        properties.put(ResourceProperties.NEW_ASSIGNMENT_CHECK_ADD_DUE_DATE, Boolean.TRUE.toString());
        properties.put(ResourceProperties.NEW_ASSIGNMENT_CHECK_AUTO_ANNOUNCE, Boolean.TRUE.toString());
        properties.put(AssignmentConstants.ASSIGNMENT_OPENDATE_NOTIFICATION,
                AssignmentConstants.ASSIGNMENT_OPENDATE_NOTIFICATION_NONE);

        assignment.setTitle("Bulk Publish Assignment");
        assignment.setDueDate(dueTime);
        assignment.setOpenDate(openTime);
        when(calendarService.calendarReference(siteId, SiteService.MAIN_CONTAINER)).thenReturn("calendar-ref");
        when(calendarService.getCalendar("calendar-ref")).thenReturn(calendar);
        when(calendar.addEvent(Mockito.any(), Mockito.anyString(), Mockito.anyString(),
                Mockito.eq("Deadline"), Mockito.eq(""), Mockito.eq(CalendarEvent.EventAccess.SITE),
                Mockito.anyList(), Mockito.isNull())).thenReturn(calendarEvent);
        when(calendarEvent.getId()).thenReturn("calendar-event-id");
        when(calendar.getEditEvent("calendar-event-id", CalendarService.EVENT_ADD_CALENDAR)).thenReturn(calendarEventEdit);
        when(announcementService.channelReference(siteId, SiteService.MAIN_CONTAINER)).thenReturn("announcement-ref");
        when(announcementService.getAnnouncementChannel("announcement-ref")).thenReturn(channel);
        when(channel.addAnnouncementMessage()).thenReturn(message);
        when(message.getAnnouncementHeaderEdit()).thenReturn(header);
        when(message.getPropertiesEdit()).thenReturn(messageProperties);
        when(message.getId()).thenReturn("announcement-id");
        when(entityManager.newReferenceList()).thenReturn(new ArrayList<>());
        when(formattedText.convertPlaintextToFormattedText("Bulk Publish Assignment")).thenReturn("Bulk Publish Assignment");
        when(resourceLoader.getString("gen.due")).thenReturn("Due");
        when(resourceLoader.getFormattedMessage("assign_due_event_desc", "Bulk Publish Assignment", "Apr 21, 2026 12:00 PM EDT"))
                .thenReturn("Due Date Body");
        when(resourceLoader.getFormattedMessage("assig6", "Bulk Publish Assignment")).thenReturn("Open Assignment Bulk Publish Assignment");
        when(resourceLoader.getFormattedMessage("opedat", "Bulk Publish Assignment", "Apr 14, 2026 12:00 PM EDT"))
                .thenReturn("Open Date Body");
        when(userTimeService.dateTimeFormat(openTime, FormatStyle.MEDIUM, FormatStyle.LONG)).thenReturn("Apr 14, 2026 12:00 PM EDT");
        when(userTimeService.dateTimeFormat(openTime, null, null)).thenReturn("Apr 14, 2026 12:00 PM EDT");
        when(userTimeService.dateTimeFormat(dueTime, FormatStyle.MEDIUM, FormatStyle.LONG)).thenReturn("Apr 21, 2026 12:00 PM EDT");
        when(eventTrackingService.newEvent(AssignmentConstants.EVENT_UPDATE_ASSIGNMENT,
                "/assignment/a/" + siteId + "/" + assignmentId, true)).thenReturn(updateEvent);
        when(eventTrackingService.newEvent(AssignmentConstants.EVENT_AVAILABLE_ASSIGNMENT,
                "/assignment/a/" + siteId + "/" + assignmentId, true)).thenReturn(availableEvent);

        assignmentService.publishAssignment(assignment);

        Assert.assertFalse(assignmentService.getAssignment(assignmentId).getDraft());
        verify(calendar).addEvent(Mockito.any(), Mockito.anyString(), Mockito.anyString(),
                Mockito.eq("Deadline"), Mockito.eq(""), Mockito.eq(CalendarEvent.EventAccess.SITE),
                Mockito.anyList(), Mockito.isNull());
        verify(calendar).commitEvent(calendarEventEdit);
        verify(channel).addAnnouncementMessage();
        verify(header).setDraft(false);
        verify(channel).commitMessage(message, NotificationService.NOTI_NONE,
                "org.sakaiproject.announcement.impl.SiteEmailNotificationAnnc");
        Assert.assertEquals(Boolean.TRUE.toString(), properties.get(AssignmentConstants.NEW_ASSIGNMENT_DUE_DATE_SCHEDULED));
        Assert.assertEquals("calendar-event-id", properties.get(ResourceProperties.PROP_ASSIGNMENT_DUEDATE_CALENDAR_EVENT_ID));
        Assert.assertEquals(Boolean.TRUE.toString(), properties.get(AssignmentConstants.NEW_ASSIGNMENT_OPEN_DATE_ANNOUNCED));
        Assert.assertEquals("announcement-id", properties.get(ResourceProperties.PROP_ASSIGNMENT_OPENDATE_ANNOUNCEMENT_MESSAGE_ID));
        verify(eventTrackingService).post(updateEvent);
        verify(eventTrackingService).delay(availableEvent, openTime);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void publishAssignmentSkipsDeletedGroupAndLocksRemainingGroup() throws Exception {
        Assignment assignment = createPublishableAssignment(false);
        String groupReference = "/site/" + assignment.getContext() + "/group/remaining";
        String deletedGroupReference = "/site/" + assignment.getContext() + "/group/deleted";
        Site site = siteService.getSite(assignment.getContext());
        Group group = mock(Group.class);
        when(group.getProperties()).thenReturn(new BaseResourceProperties());
        when(site.getGroup(groupReference)).thenReturn(group);
        when(site.getGroup(deletedGroupReference)).thenReturn(null);
        when(authzGroupService.getAuthzGroup(deletedGroupReference)).thenThrow(new GroupNotDefinedException(deletedGroupReference));
        AuthzGroup authzGroup = mock(AuthzGroup.class);
        when(authzGroupService.getAuthzGroup(groupReference)).thenReturn(authzGroup);
        assignment.setIsGroup(true);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.getGroups().addAll(Set.of(groupReference, deletedGroupReference));
        assignmentService.updateAssignment(assignment);

        AnnouncementChannel channel = mock(AnnouncementChannel.class);
        AnnouncementMessageEdit message = mock(AnnouncementMessageEdit.class);
        AnnouncementMessageHeaderEdit header = mock(AnnouncementMessageHeaderEdit.class);
        when(announcementService.channelReference(assignment.getContext(), SiteService.MAIN_CONTAINER))
                .thenReturn("group-announcement-ref");
        when(announcementService.getAnnouncementChannel("group-announcement-ref")).thenReturn(channel);
        when(channel.addAnnouncementMessage()).thenReturn(message);
        when(message.getAnnouncementHeaderEdit()).thenReturn(header);
        when(message.getPropertiesEdit()).thenReturn(mock(ResourcePropertiesEdit.class));
        assignment.getProperties().put(ResourceProperties.NEW_ASSIGNMENT_CHECK_AUTO_ANNOUNCE, Boolean.TRUE.toString());

        assignmentService.publishAssignment(assignment);

        Assert.assertFalse(assignmentService.getAssignment(assignment.getId()).getDraft());
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        verify(authzGroup, Mockito.atLeastOnce()).setLockForReference(reference, AuthzGroup.RealmLockMode.ALL);
        verify(header).setGroupAccess(List.of(group));
        verify(channel).commitMessage(message, NotificationService.NOTI_NONE,
                "org.sakaiproject.announcement.impl.SiteEmailNotificationAnnc");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void publishAssignmentSchedulesPeerReview() throws Exception {
        Assignment assignment = createPublishableAssignment(true);

        assignmentService.publishAssignment(assignment);

        Assert.assertFalse(assignmentService.getAssignment(assignment.getId()).getDraft());
        org.mockito.InOrder order = Mockito.inOrder(scheduledInvocationManager);
        order.verify(scheduledInvocationManager).deleteDelayedInvocation(
                PEER_REVIEW_INVOKEE, assignment.getId());
        order.verify(scheduledInvocationManager).createDelayedInvocation(
                assignment.getCloseDate(), PEER_REVIEW_INVOKEE, assignment.getId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void republishAssignmentReplacesPeerReviewSchedule() throws Exception {
        Assignment assignment = createPublishableAssignment(true);
        assignmentService.publishAssignment(assignment);
        Instant newCloseDate = assignment.getCloseDate().plusSeconds(3600);
        assignment.setCloseDate(newCloseDate);

        assignmentService.publishAssignment(assignment);

        verify(scheduledInvocationManager, Mockito.times(2)).deleteDelayedInvocation(
                PEER_REVIEW_INVOKEE, assignment.getId());
        verify(scheduledInvocationManager).createDelayedInvocation(
                newCloseDate, PEER_REVIEW_INVOKEE, assignment.getId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void publishAssignmentWithoutPeerAssessmentRemovesStaleSchedule() throws Exception {
        Assignment assignment = createPublishableAssignment(false);

        assignmentService.publishAssignment(assignment);

        verify(scheduledInvocationManager).deleteDelayedInvocation(PEER_REVIEW_INVOKEE, assignment.getId());
        verify(scheduledInvocationManager, Mockito.never()).createDelayedInvocation(
                Mockito.any(Instant.class), eq(PEER_REVIEW_INVOKEE), eq(assignment.getId()));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void unpublishAssignmentRemovesPeerReviewSchedule() throws Exception {
        Assignment assignment = createPublishableAssignment(true);
        assignmentService.publishAssignment(assignment);

        assignmentService.unpublishAssignment(assignment);

        Assert.assertTrue(assignmentService.getAssignment(assignment.getId()).getDraft());
        verify(scheduledInvocationManager, Mockito.times(2)).deleteDelayedInvocation(
                PEER_REVIEW_INVOKEE, assignment.getId());
        verify(scheduledInvocationManager, Mockito.times(1)).createDelayedInvocation(
                assignment.getCloseDate(), PEER_REVIEW_INVOKEE, assignment.getId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void deniedPublishDoesNotSchedulePeerReview() throws Exception {
        Assignment assignment = createPublishableAssignment(true);
        denyUpdate(assignment);

        Assert.assertThrows(PermissionException.class, () -> assignmentService.publishAssignment(assignment));

        Assert.assertTrue(assignmentService.getAssignment(assignment.getId()).getDraft());
        verify(scheduledInvocationManager, Mockito.never()).deleteDelayedInvocation(
                PEER_REVIEW_INVOKEE, assignment.getId());
        verify(scheduledInvocationManager, Mockito.never()).createDelayedInvocation(
                Mockito.any(Instant.class), eq(PEER_REVIEW_INVOKEE), eq(assignment.getId()));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void deniedUnpublishPreservesPeerReviewSchedule() throws Exception {
        Assignment assignment = createPublishableAssignment(true);
        assignmentService.publishAssignment(assignment);
        denyUpdate(assignment);

        Assert.assertThrows(PermissionException.class, () -> assignmentService.unpublishAssignment(assignment));

        Assert.assertFalse(assignmentService.getAssignment(assignment.getId()).getDraft());
        verify(scheduledInvocationManager, Mockito.times(1)).deleteDelayedInvocation(
                PEER_REVIEW_INVOKEE, assignment.getId());
    }

    private Assignment createPublishableAssignment(boolean peerAssessment) throws Exception {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        when(securityService.unlock(eq(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT),
                eq(AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference())))
                .thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT,
                AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        Site site = mock(Site.class);
        when(site.getId()).thenReturn(context);
        when(siteService.getSite(context)).thenReturn(site);
        assignment.setDraft(true);
        assignment.setAllowPeerAssessment(peerAssessment);
        assignment.setOpenDate(Instant.parse("2099-04-14T16:00:00Z"));
        assignment.setDueDate(Instant.parse("2099-04-21T16:00:00Z"));
        assignment.setCloseDate(Instant.parse("2099-04-22T16:00:00Z"));
        assignmentService.updateAssignment(assignment);
        return assignment;
    }

    private void denyUpdate(Assignment assignment) {
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT,
                AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference())).thenReturn(false);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT,
                AssignmentReferenceReckoner.reckoner().context(assignment.getContext()).reckon().getReference())).thenReturn(false);
    }

    private AssignmentServiceImpl integrationService() throws PermissionException {
        AssignmentServiceImpl service = Mockito.spy(new AssignmentServiceImpl());
        TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
        service.setAnnouncementService(announcementService);
        service.setAdditionalCalendarService(mock(CalendarService.class));
        service.setCalendarService(calendarService);
        service.setEntityManager(entityManager);
        service.setEventTrackingService(eventTrackingService);
        service.setFormattedText(formattedText);
        service.setResourceLoader(resourceLoader);
        service.setServerConfigurationService(serverConfigurationService);
        service.setSiteService(siteService);
        service.setTimeService(timeService);
        service.setTransactionTemplate(transactionTemplate);
        service.setUserTimeService(userTimeService);
        Mockito.doAnswer(invocation -> {
            Consumer<TransactionStatus> callback = invocation.getArgument(0);
            callback.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(Mockito.any());
        Mockito.doNothing().when(service).updateAssignment(Mockito.any(Assignment.class));
        return service;
    }

    @Test
    public void securityAllowAddAssignment() {
        // normal user security check
        String context1 = UUID.randomUUID().toString();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context1).reckon().getReference())).thenReturn(true);
        Assert.assertTrue(assignmentService.allowAddAssignment(context1));

        // group security check
        String context2 = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        when(sessionManager.getCurrentSessionUserId()).thenReturn(userId);
        Site site = mock(Site.class);
        Collection<Group> siteGroups = new HashSet<>();
        Set<String> groupARef = new HashSet<>();
        Group groupA = mock(Group.class);
        String groupAId = UUID.randomUUID().toString();
        when(groupA.getId()).thenReturn(groupAId);
        when(groupA.getReference()).thenReturn("/site/" + context2 + "/group/" + groupAId);
        siteGroups.add(groupA);
        groupARef.add(groupA.getReference());
        when(site.getGroups()).thenReturn(siteGroups);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context2).reckon().getReference())).thenReturn(false);
        try {
            when(siteService.getSite(context2)).thenReturn(site);
        } catch (IdUnusedException e) {
            Assert.fail("missing mock site\n" + e.toString());
        }
        when(authzGroupService.getAuthzGroupsIsAllowed(userId, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, groupARef)).thenReturn(groupARef);

        Assert.assertTrue(assignmentService.allowAddAssignment(context2));
    }

    @Test
    public void addAndGetAssignment() {
        String userId = UUID.randomUUID().toString();
        String context = UUID.randomUUID().toString();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        when(sessionManager.getCurrentSessionUserId()).thenReturn(userId);

        String assignmentId = null;
        try {
            Assignment asn = assignmentService.addAssignment(context);
            assignmentId = asn.getId();
        } catch (PermissionException e) {
            Assert.fail(e.toString());
        }
        Assignment assignment = null;
        try {
            assignment = assignmentService.getAssignment(assignmentId);
        } catch (IdUnusedException | PermissionException e) {
            Assert.fail(e.toString());
        }
        Assert.assertNotNull(assignment);
        Assert.assertEquals(assignmentId, assignment.getId());
    }

    @Test
    public void getAssignmentsForContextStudentsCantViewFutureAssignments() {
    	String context = UUID.randomUUID().toString();
    	
    	Site site = mock(Site.class);
    	Collection<Group> siteGroups = new HashSet<>();
    	Set<String> groupARef = new HashSet<>();
    	Group groupA = mock(Group.class);
    	String groupAId = UUID.randomUUID().toString();
    	when(groupA.getId()).thenReturn(groupAId);
    	when(groupA.getReference()).thenReturn("/site/" + context + "/group/" + groupAId);
    	siteGroups.add(groupA);
    	groupARef.add(groupA.getReference());
    	when(site.getGroups()).thenReturn(siteGroups);
    	try {
    		when(siteService.getSite(context)).thenReturn(site);
    	} catch (IdUnusedException e) {
    		Assert.fail("missing mock site\n" + e.toString());
    	}
    	
    	createNewFutureAssignment(context);
        
		when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(false);
        Collection assignments = assignmentService.getAssignmentsForContext(context);
        Assert.assertNotNull(assignments);
        Assert.assertEquals(0, assignments.size());
    }

    @Test
    public void getAssignmentsForContextInstructorsCanViewFutureAssignments() {
    	String context = UUID.randomUUID().toString();
    	
    	Site site = mock(Site.class);
    	Collection<Group> siteGroups = new HashSet<>();
    	Set<String> groupARef = new HashSet<>();
    	Group groupA = mock(Group.class);
    	String groupAId = UUID.randomUUID().toString();
    	when(groupA.getId()).thenReturn(groupAId);
    	when(groupA.getReference()).thenReturn("/site/" + context + "/group/" + groupAId);
    	siteGroups.add(groupA);
    	groupARef.add(groupA.getReference());
    	when(site.getGroups()).thenReturn(siteGroups);
    	try {
    		when(siteService.getSite(context)).thenReturn(site);
    	} catch (IdUnusedException e) {
    		Assert.fail("missing mock site\n" + e.toString());
    	}
    	
    	createNewFutureAssignment(context);

        Collection assignments = assignmentService.getAssignmentsForContext(context);
        Assert.assertNotNull(assignments);
        Assert.assertEquals(1, assignments.size());
    }

    @Test
    public void getAssignmentsForContext() {
        String context = UUID.randomUUID().toString();
        createNewAssignment(context);
        Collection assignments = assignmentService.getAssignmentsForContext(context);
        Assert.assertNotNull(assignments);
        Assert.assertEquals(1, assignments.size());
    }

    @Test
    public void getAssignmentStatus() {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        String assignmentId = assignment.getId();
        assignment.setDraft(Boolean.TRUE);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference())).thenReturn(true);
        try {
            assignmentService.updateAssignment(assignment);
            AssignmentConstants.Status status = assignmentService.getAssignmentCannonicalStatus(assignmentId);
            Assert.assertEquals(AssignmentConstants.Status.DRAFT, status);
        } catch (Exception e) {
            Assert.fail(e.toString());
        }
    }

    @Test
    public void parseEntityReference() {
        String context = UUID.randomUUID().toString();
        String assignmentId = UUID.randomUUID().toString();

        String refA = AssignmentReferenceReckoner.reckoner().context(context).subtype("a").id(assignmentId).reckon().getReference();
        FakeReference reference = new FakeReference(assignmentService, refA);
        Assert.assertTrue(assignmentService.parseEntityReference(refA, reference));
        Assert.assertEquals(AssignmentServiceConstants.SAKAI_ASSIGNMENT, reference.getType());
        Assert.assertEquals("a", reference.getSubType());
        Assert.assertEquals(context, reference.getContext());
        Assert.assertEquals(assignmentId, reference.getId());
        Assert.assertEquals(refA, reference.getReference());
    }

    @Test
    public void createAssignmentEntity() {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        String stringRef = AssignmentReferenceReckoner.reckoner().context(assignment.getContext()).subtype("a").id(assignment.getId()).reckon().getReference();
        FakeReference reference = new FakeReference(assignmentService, stringRef);
        assignmentService.parseEntityReference(stringRef, reference);
        when(entityManager.newReference(stringRef)).thenReturn(reference);
        Entity entity = assignmentService.createAssignmentEntity(assignment.getId());
        Assert.assertEquals(assignment.getId(), entity.getId());
        Assert.assertEquals(reference.getReference(), entity.getReference());
    }

    @Test
    public void submissionWorkIncludesSavedGradesAndFeedbackButNotEmptyGradingPlaceholders() throws Exception {
        AssignmentSubmission submission = createNewGroupSubmission(UUID.randomUUID().toString(),
                UUID.randomUUID().toString(), Set.of("student"));
        submission.setSubmitted(true);
        submission.setDateSubmitted(Instant.now());
        submission.setUserSubmission(false);
        submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "2");
        submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, "123456");
        Assert.assertFalse("Empty grading placeholders remain removable", assignmentService.hasSubmissionWork(submission));
        submission.setGrade("0");
        Assert.assertTrue("Zero is saved grading work", assignmentService.hasSubmissionWork(submission));
        submission.setGrade(null);
        submission.setFeedbackComment("Feedback without a grade or student submission");
        Assert.assertTrue("Feedback alone is saved work", assignmentService.hasSubmissionWork(submission));
        submission.setFeedbackComment(null);
        submission.setUserSubmission(true);
        Assert.assertTrue("Student submissions are work", assignmentService.hasSubmissionWork(submission));
    }

    @Test
    public void gradebookLinksMatchIndividualItemsAndIgnoreDeletedAssignments() throws Exception {
        String context = UUID.randomUUID().toString();
        Site site = mock(Site.class);
        when(site.getGroups()).thenReturn(List.of());
        when(siteService.getSite(context)).thenReturn(site);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT,
                AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        Assignment shared = createNewAssignment(context);
        shared.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, "12,123,raw%_\\literal");
        String reference = AssignmentReferenceReckoner.reckoner().assignment(shared).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, reference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, reference)).thenReturn(true);
        assignmentService.updateAssignment(shared);
        Assert.assertEquals(List.of(shared), assignmentService.getAssignmentsForGradebookLink(context, "12"));
        Assert.assertEquals(List.of(shared), assignmentService.getAssignmentsForGradebookLink(context, "123"));
        Assert.assertTrue(assignmentService.getAssignmentsForGradebookLink(context, "2").isEmpty());
        Assert.assertEquals(List.of(shared), assignmentService.getAssignmentsForGradebookLink(context, "raw%_\\literal"));
        Assert.assertTrue(assignmentService.getAssignmentsForGradebookLink(context, "rawXX\\literal").isEmpty());
        AssignmentGradeInfoProvider provider = new AssignmentGradeInfoProvider();
        provider.setAssignmentService(assignmentService);
        provider.setSiteService(siteService);
        org.sakaiproject.grading.api.Assignment item = new org.sakaiproject.grading.api.Assignment();
        item.setId(456L);
        item.setName("12");
        Assert.assertFalse("A numeric title is not another item's ID", provider.isGradebookItemInUse(context, item));
        item.setName("raw%_\\literal");
        Assert.assertTrue("Legacy nonnumeric names still match", provider.isGradebookItemInUse(context, item));
        item.setId(12L);
        Assert.assertTrue(provider.isGradebookItemInUse(context, item));
        assignmentService.softDeleteAssignment(shared);
        Assert.assertTrue(assignmentService.getAssignmentsForGradebookLink(context, "12").isEmpty());
    }

    @Test
    public void linkedGroupGradebookReceivesTheGroupGradeAndIndividualOverride() throws Exception {
        String siteId = UUID.randomUUID().toString();
        String groupId = "group-a";
        String otherGroupId = "group-b";
        String otherGroupRef = "/site/" + siteId + "/group/" + otherGroupId;
        AssignmentSubmission submission = createNewGroupSubmission(siteId, groupId, Set.of("student-a", "student-b"));
        Assignment assignment = submission.getAssignment();
        assignment.getGroups().add(otherGroupRef);
        assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        assignment.setScaleFactor(100);
        assignment.getProperties().put(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK, AssignmentConstants.GRADEBOOK_INTEGRATION_ASSOCIATE);
        assignment.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, "101,102");

        Site site = siteService.getSite(siteId);
        Group otherGroup = mock(Group.class);
        when(otherGroup.getId()).thenReturn(otherGroupId);
        when(site.getGroup(otherGroupRef)).thenReturn(otherGroup);
        String assignmentRef = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(sessionManager.getCurrentSessionUserId()).thenReturn("instructor");
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentRef)).thenReturn(true);
        when(gradingService.currentUserHasGradingPerm(siteId)).thenReturn(true);
        when(gradingService.isGradebookGroupEnabled(siteId)).thenReturn(true);
        org.sakaiproject.grading.api.Assignment linkedItem = new org.sakaiproject.grading.api.Assignment();
        linkedItem.setId(101L);
        when(gradingService.getAssignment(groupId, siteId, "101")).thenReturn(linkedItem);
        org.sakaiproject.grading.api.Assignment otherItem = new org.sakaiproject.grading.api.Assignment();
        otherItem.setId(102L);
        when(gradingService.getAssignment(otherGroupId, siteId, "102")).thenReturn(otherItem);
        when(formattedText.convertFormattedTextToPlaintext("<p>Feedback</p>")).thenReturn("Feedback");
        configureScale(100, Locale.ENGLISH);

        submission.setGrade("800");
        submission.setGraded(true);
        submission.setGradeReleased(true);
        submission.setFeedbackComment("<p>Feedback</p>");
        submission.getSubmitters().stream().filter(submitter -> "student-b".equals(submitter.getSubmitter()))
                .findFirst().orElseThrow().setGrade("925");
        assignmentService.updateSubmission(submission, false);

        assignmentService.syncSubmissionToGradebook(submission);
        verify(gradingService).setAssignmentScoreString(groupId, siteId, 101L, "student-a", "8.00", "", null);
        verify(gradingService).setAssignmentScoreString(groupId, siteId, 101L, "student-b", "9.25", "", null);
        verify(gradingService).setAssignmentScoreComment(groupId, 101L, "student-a", "Feedback");
        verify(gradingService).setAssignmentScoreComment(groupId, 101L, "student-b", "Feedback");

        assignmentService.syncReleasedGradesToGradebook(assignment.getId());
        verify(gradingService, Mockito.times(2)).setAssignmentScoreString(groupId, siteId, 101L, "student-a", "8.00", "", null);
        verify(gradingService, Mockito.times(2)).setAssignmentScoreString(groupId, siteId, 101L, "student-b", "9.25", "", null);
        verify(gradingService, Mockito.never()).setAssignmentScoreString(eq(otherGroupId), eq(siteId),
                Mockito.anyLong(), anyString(), anyString(), anyString(), Mockito.isNull());

        submission.setFeedbackComment(null);
        assignmentService.updateSubmission(submission, false);
        assignmentService.syncReleasedGradesToGradebook(assignment.getId());
        verify(gradingService).setAssignmentScoreComment(groupId, 101L, "student-a", null);

        submission.setGrade(null);
        submission.setFeedbackComment("<p>Feedback</p>");
        assignmentService.updateSubmission(submission, false);
        Mockito.clearInvocations(gradingService);
        assignmentService.syncReleasedGradesToGradebook(assignment.getId());
        verify(gradingService).setAssignmentScoreComment(groupId, 101L, "student-a", "Feedback");
        verify(gradingService, Mockito.never()).setAssignmentScoreString(eq(groupId), eq(siteId), eq(101L),
                eq("student-a"), Mockito.nullable(String.class), eq(""), Mockito.isNull());
    }

    @Test
    public void updatingAssignmentWithGradebookDecodesTheStoredTitleOnce() throws Exception {
        Assignment assignment = createPublishableAssignment(false);
        String storedTitle = "Cami&oacute;n &amp; &quot;quotes&quot; &amp;lt;literal&amp;gt;";
        String plainTitle = "Camión & \"quotes\" &lt;literal&gt;";
        assignment.setTitle(storedTitle);
        assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        assignment.setMaxGradePoint(10000);
        assignment.setScaleFactor(100);
        when(formattedText.unEscapeHtml(storedTitle)).thenReturn(plainTitle);
        assignmentService.updateAssignmentWithGradebook(assignment, AssignmentConstants.GRADEBOOK_INTEGRATION_ADD,
                Map.of(assignment.getContext(), -1L), Map.of());
        verify(gradingService).addExternalAssessment(eq(assignment.getContext()), eq(assignment.getContext()),
                anyString(), Mockito.isNull(), eq(plainTitle), eq(100D), Mockito.any(),
                eq(assignmentService.getToolId()), Mockito.isNull(), eq(false), Mockito.isNull(), anyString());
        Assert.assertEquals(storedTitle, assignment.getTitle());
    }

    @Test
    public void failedGradebookCreationPreservesTheExistingAssociation() throws Exception {
        Assignment assignment = createPublishableAssignment(false);
        assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        assignment.setMaxGradePoint(10000);
        assignment.setScaleFactor(100);
        assignment.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, "existing-item");
        assignment.getProperties().put(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK, AssignmentConstants.GRADEBOOK_INTEGRATION_ASSOCIATE);
        assignmentService.updateAssignment(assignment);
        when(formattedText.unEscapeHtml(assignment.getTitle())).thenReturn(assignment.getTitle());
        Mockito.doThrow(new org.sakaiproject.grading.api.ConflictingAssignmentNameException("Duplicate title"))
                .when(gradingService).addExternalAssessment(eq(assignment.getContext()), eq(assignment.getContext()),
                        anyString(), Mockito.isNull(), eq(assignment.getTitle()), Mockito.any(), Mockito.any(),
                        anyString(), Mockito.isNull(), eq(false), Mockito.isNull(), anyString());
        Assert.assertThrows(org.sakaiproject.grading.api.ConflictingAssignmentNameException.class,
                () -> assignmentService.updateAssignmentWithGradebook(assignment, AssignmentConstants.GRADEBOOK_INTEGRATION_ADD,
                        Map.of(assignment.getContext(), -1L), Map.of()));
        Assert.assertEquals("existing-item", assignment.getProperties().get(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT));
    }

    @Test
    public void deletingAnAssignmentRetainsItsSharedGradebookItem() throws Exception {
        String context = UUID.randomUUID().toString();
        Site site = mock(Site.class);
        when(site.getGroups()).thenReturn(List.of());
        when(siteService.getSite(context)).thenReturn(site);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT,
                AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        Assignment original = createNewAssignment(context);
        Assignment copy = createNewAssignment(context);
        String originalRef = AssignmentReferenceReckoner.reckoner().assignment(original).reckon().getReference();
        for (Assignment assignment : List.of(original, copy)) {
            String ref = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
            when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, ref)).thenReturn(true);
            when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, ref)).thenReturn(true);
            FakeReference entityRef = new FakeReference(assignmentService, ref);
            assignmentService.parseEntityReference(ref, entityRef);
            when(entityManager.newReference(ref)).thenReturn(entityRef);
            assignment.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, originalRef);
            assignmentService.updateAssignment(assignment);
        }
        assignmentService.deleteAssignmentAndAllReferences(original);
        verify(gradingService, Mockito.never()).removeExternalAssignment(Mockito.any(), eq(originalRef), Mockito.any());
        AssignmentGradeInfoProvider provider = new AssignmentGradeInfoProvider();
        provider.setAssignmentService(assignmentService);
        Assert.assertTrue(provider.getAllExternalAssignments(context).contains(originalRef));
        assignmentService.deleteAssignmentAndAllReferences(copy);
        verify(gradingService).removeExternalAssignment(Mockito.isNull(), eq(originalRef), anyString());
    }

    @Test
    public void softDeleteAssignment() {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        String stringRef = AssignmentReferenceReckoner.reckoner().context(assignment.getContext()).subtype("a").id(assignment.getId()).reckon().getReference();

        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, stringRef)).thenReturn(true);
        try {
            assignmentService.softDeleteAssignment(assignment);
            Assignment deleted = assignmentService.getAssignment(assignment.getId());
            Assert.assertNotNull(deleted);
            Assert.assertTrue(assignment.getDeleted());
        } catch (PermissionException | IdUnusedException e) {
            Assert.fail("Assignment soft deleted\n" + e.toString());
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void savingDraftUnlocksGroupsWithoutWork() throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        for (boolean unpublish : new boolean[] {false, true}) {
            // No submissions, an empty grading placeholder, and saved student/instructor work.
            for (int state = 0; state < 3; state++) {
                final int submissionState = state;
                Assignment assignment = transaction.execute(status -> {
                    try {
                        if (submissionState == 0) {
                            return createPublishedGroupAssignment();
                        }
                        AssignmentSubmission submission = createNewGroupSubmission(UUID.randomUUID().toString(),
                                UUID.randomUUID().toString(), Set.of("student"));
                        Assignment parent = submission.getAssignment();
                        parent.setDraft(false);
                        assignmentService.updateAssignment(parent);
                        if (submissionState == 2) {
                            submission.setSubmittedText("Student draft");
                            submission.setGrade("0");
                            submission.setFeedbackComment("Instructor feedback");
                            submission.getAttachments().add("/content/student-work");
                            submission.getSubmitters().iterator().next().setGrade("0");
                        }
                        return parent;
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                });
                String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
                AuthzGroup group = authzGroupService.getAuthzGroup(assignment.getGroups().iterator().next());
                Mockito.clearInvocations(group);
                try {
                    if (unpublish) {
                        assignmentService.unpublishAssignment(assignment);
                    } else {
                        assignment.setDraft(true);
                        assignmentService.updateAssignment(assignment);
                    }
                    if (state < 2) {
                        verify(group).setLockForReference(reference, AuthzGroup.RealmLockMode.NONE);
                    } else {
                        Mockito.verifyNoInteractions(group);
                    }
                    transaction.executeWithoutResult(status -> {
                        Assignment saved = sessionFactory.getCurrentSession().get(Assignment.class, assignment.getId());
                        Assert.assertTrue(saved.getDraft());
                        Assert.assertEquals(submissionState == 0 ? 0 : 1, saved.getSubmissions().size());
                        if (submissionState == 2) {
                            AssignmentSubmission retained = saved.getSubmissions().iterator().next();
                            Assert.assertEquals("Student draft", retained.getSubmittedText());
                            Assert.assertEquals("0", retained.getGrade());
                            Assert.assertEquals("Instructor feedback", retained.getFeedbackComment());
                            Assert.assertEquals(Set.of("/content/student-work"), retained.getAttachments());
                            Assert.assertEquals("0", retained.getSubmitters().iterator().next().getGrade());
                        }
                    });
                } finally {
                    try {
                        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, reference)).thenReturn(true);
                        assignmentService.deleteAssignment(assignmentService.getAssignment(assignment.getId()));
                    } catch (Exception e) {
                        log.warn("Could not clean up assignment {} after the draft test", assignment.getId(), e);
                    }
                }
            }
        }
    }

    @Test
    public void softDeleteEmptyGroupAssignmentReleasesOnlyItsOwnLocks() throws Exception {
        Assignment assignment = createPublishedGroupAssignment();
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        AuthzGroup group = authzGroupService.getAuthzGroup(assignment.getGroups().iterator().next());
        Mockito.clearInvocations(group);

        Assert.assertTrue(assignmentService.canReleaseGroupLocks(assignment));
        assignmentService.softDeleteAssignment(assignment);

        Assert.assertTrue(assignmentService.getAssignment(assignment.getId()).getDeleted());
        verify(group).setLockForReference(reference, AuthzGroup.RealmLockMode.NONE);
        Mockito.verifyNoMoreInteractions(group);
    }

    @Test
    public void restoreEmptyGroupAssignmentAsDraftWithCurrentGroups() throws Exception {
        Assignment assignment = createPublishedGroupAssignment();
        assignment.getProperties().put(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK,
                AssignmentConstants.GRADEBOOK_INTEGRATION_ASSOCIATE);
        assignment.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, "old-gradebook-item");
        Set<String> groups = new HashSet<>(assignment.getGroups());
        assignmentService.softDeleteAssignment(assignment);
        Assignment restored = assignmentService.restoreAssignment(assignment.getId());

        Assert.assertFalse(restored.getDeleted());
        Assert.assertTrue(restored.getDraft());
        Assert.assertNull(restored.getSoftRemovedDate());
        Assert.assertEquals(groups, restored.getGroups());
        Assert.assertEquals(AssignmentConstants.GRADEBOOK_INTEGRATION_ADD,
                restored.getProperties().get(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK));
        Assert.assertFalse(restored.getProperties().containsKey(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT));
    }

    @Test
    public void restoreEmptyGroupAssignmentWithDeletedGroups() throws Exception {
        Assignment assignment = createPublishedGroupAssignment();
        String groupReference = assignment.getGroups().iterator().next();
        assignmentService.softDeleteAssignment(assignment);
        when(siteService.getSite(assignment.getContext()).getGroup(groupReference)).thenReturn(null);
        when(authzGroupService.getAuthzGroup(groupReference)).thenThrow(new GroupNotDefinedException(groupReference));

        Assignment restored = assignmentService.restoreAssignment(assignment.getId());

        Assert.assertFalse(restored.getDeleted());
        Assert.assertTrue(restored.getDraft());
        Assert.assertTrue(restored.getGroups().isEmpty());
    }

    @Test
    public void softDeleteAndRestoreProtectsUnsubmittedGroupWork() throws Exception {
        assertGroupSubmissionLocksRetained(submission -> submission.setSubmittedText("Saved draft"));
    }

    @Test
    public void softDeleteAndRestoreProtectsInstructorGradeWithoutSubmission() throws Exception {
        assertGroupSubmissionLocksRetained(submission -> {
            submission.setGrade("85");
            submission.setFeedbackComment("Instructor feedback");
        });
    }

    @Test
    public void softDeleteAndRestoreProtectsSubmittedGroupWork() throws Exception {
        assertGroupSubmissionLocksRetained(submission -> {
            submission.setSubmitted(true);
            submission.setDateSubmitted(Instant.now());
            submission.setSubmittedText("Submitted work");
        });
    }

    @Test
    public void gradingPlaceholdersUnlockAndRestoreWithCurrentMembers() throws Exception {
        Assignment assignment = createPublishedGroupAssignment();
        String groupReference = assignment.getGroups().iterator().next();
        String groupId = groupReference.substring(groupReference.lastIndexOf('/') + 1);
        Site site = siteService.getSite(assignment.getContext());
        Group group = site.getGroup(groupReference);
        when(group.getId()).thenReturn(groupId);
        when(site.getGroup(groupId)).thenReturn(group);
        Member oldMember = buildGroupMember("old-student");
        when(group.getMembers()).thenReturn(Set.of(oldMember));
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
        assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "2");
        assignmentService.updateAssignment(assignment);

        // This is the service call made by the group grading screen.
        assignmentService.getSubmitterGroupList(null, groupId, null, assignment.getId(), assignment.getContext());
        AssignmentSubmission placeholder = assignmentService.getSubmissions(assignment).iterator().next();
        String placeholderId = placeholder.getId();
        Assert.assertTrue(placeholder.getSubmitted());
        Assert.assertFalse(placeholder.getUserSubmission());
        Assert.assertTrue(assignmentService.canReleaseGroupLocks(assignment));
        assignmentService.softDeleteAssignment(assignment);
        verify(authzGroupService.getAuthzGroup(groupReference)).setLockForReference(reference, AuthzGroup.RealmLockMode.NONE);

        Member newMember = buildGroupMember("new-student");
        when(group.getMembers()).thenReturn(Set.of(newMember));
        Assignment restored = assignmentService.restoreAssignment(assignment.getId());
        sessionFactory.getCurrentSession().flush();
        Assert.assertTrue(restored.getDraft());
        Assert.assertTrue(assignmentService.getSubmissions(restored).isEmpty());
        Assert.assertNull(sessionFactory.getCurrentSession().get(AssignmentSubmission.class, placeholderId));
        restored.setDraft(false);
        assignmentService.updateAssignment(restored);
        AssignmentSubmission recreated = assignmentService.addSubmission(restored.getId(), groupId);
        Assert.assertEquals(Set.of("new-student"), recreated.getSubmitters().stream()
                .map(AssignmentSubmissionSubmitter::getSubmitter).collect(Collectors.toSet()));
    }

    @Test
    public void softDeleteAndRestoreProtectsWorkOnGradingPlaceholders() throws Exception {
        List<Consumer<AssignmentSubmission>> work = Arrays.asList(
                submission -> submission.setUserSubmission(true),
                submission -> submission.setGrade("0"),
                submission -> submission.setFeedbackComment("Feedback only"),
                submission -> submission.setPrivateNotes("Instructor notes"),
                submission -> submission.getAttachments().add("/content/student-draft"),
                submission -> submission.getFeedbackAttachments().add("/content/feedback"),
                submission -> submission.getSubmitters().iterator().next().setGrade("0"),
                submission -> submission.getSubmitters().iterator().next().setFeedback("Individual feedback"),
                submission -> submission.getProperties().put(ResourceProperties.PROP_SUBMISSION_PREVIOUS_FEEDBACK_TEXT, "Earlier work"));
        for (Consumer<AssignmentSubmission> populate : work) {
            assertGroupSubmissionLocksRetained(submission -> {
                submission.setSubmitted(true);
                submission.setUserSubmission(false);
                populate.accept(submission);
            });
        }
    }

    @Test
    public void rubricLinkedSubmissionRecordsKeepTheirLocks() throws Exception {
        assertGroupSubmissionLocksRetained(submission -> {
            ToolItemRubricAssociation association = new ToolItemRubricAssociation();
            when(rubricsService.getRubricAssociation(AssignmentConstants.TOOL_ID, submission.getAssignment().getId()))
                    .thenReturn(Optional.of(association));
        });
    }

    @Test
    public void rubricLookupFailureRetainsLocksWithoutRollingBackAssignmentChanges() throws Exception {
        org.hibernate.Session assignmentSession = sessionFactory.getCurrentSession();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(assignmentStatus -> {
            try {
                assertGroupSubmissionLocksRetained(submission -> {
                    Mockito.doAnswer(invocation -> {
                        Assert.assertTrue(TransactionSynchronizationManager.isCurrentTransactionReadOnly());
                        Assert.assertNotSame(assignmentSession, sessionFactory.getCurrentSession());
                        // Simulate a failing rubric service that marks its participating transaction for rollback.
                        return transaction.execute(rubricStatus -> {
                            rubricStatus.setRollbackOnly();
                            throw new org.springframework.dao.DataAccessResourceFailureException("Rubric lookup unavailable");
                        });
                    }).when(rubricsService).getRubricAssociation(AssignmentConstants.TOOL_ID, submission.getAssignment().getId());
                });
                Assert.assertSame(assignmentSession, sessionFactory.getCurrentSession());
                Assert.assertFalse("Rubric failure must not mark assignment changes for rollback", assignmentStatus.isRollbackOnly());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    public void cannotAddFirstSubmissionToDeletedGroupAssignment() throws Exception {
        Assignment assignment = createPublishedGroupAssignment();
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
        assignmentService.softDeleteAssignment(assignment);

        Assert.assertThrows(PermissionException.class,
                () -> assignmentService.addSubmission(assignment.getId(), "student"));
        Assert.assertTrue(assignmentService.canReleaseGroupLocks(assignment));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void deletionBlocksFirstSubmissionFromAnAlreadyOpenRequest() throws Exception {
        assertDeletionBlocksSubmission(false);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void deletionBlocksGradingFromAnAlreadyOpenRequest() throws Exception {
        assertDeletionBlocksSubmission(true);
    }

    private void assertDeletionBlocksSubmission(boolean existingPlaceholder) throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        Assignment assignment = transaction.execute(status -> {
            try {
                return createPublishedGroupAssignment();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String groupReference = assignment.getGroups().iterator().next();
        String groupId = groupReference.substring(groupReference.lastIndexOf('/') + 1);
        Group group = siteService.getSite(assignment.getContext()).getGroup(groupReference);
        when(siteService.getSite(assignment.getContext()).getGroup(groupId)).thenReturn(group);
        Member member = buildGroupMember(UUID.randomUUID().toString());
        when(group.getMembers()).thenReturn(Set.of(member));
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);

        String submissionId = existingPlaceholder ? assignmentService.addSubmission(assignment.getId(), groupId).getId() : null;
        if (existingPlaceholder) {
            String submissionReference = AssignmentReferenceReckoner.reckoner().context(assignment.getContext())
                    .container(assignment.getId()).id(submissionId).subtype("s").reckon().getReference();
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);
        }
        CountDownLatch assignmentRead = new CountDownLatch(1);
        CountDownLatch deletionLocked = new CountDownLatch(1);
        CountDownLatch submissionAttempted = new CountDownLatch(1);
        CountDownLatch finishDeletion = new CountDownLatch(1);
        Mockito.doAnswer(invocation -> {
            deletionLocked.countDown();
            Assert.assertTrue("Deletion was not released", finishDeletion.await(10, TimeUnit.SECONDS));
            return null;
        }).when(taskService).removeTaskByReference(reference);

        ExecutorService requests = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> submissionRejected = requests.submit(() -> transaction.execute(status -> {
                try {
                    // Keep the pre-deletion entity in this request's Hibernate session.
                    assignmentService.getAssignment(assignment.getId());
                    AssignmentSubmission placeholder = existingPlaceholder
                            ? assignmentService.getSubmission(submissionId) : null;
                    assignmentRead.countDown();
                    Assert.assertTrue("Deletion did not acquire its lock", deletionLocked.await(10, TimeUnit.SECONDS));
                    submissionAttempted.countDown();
                    try {
                        if (existingPlaceholder) {
                            placeholder.setGrade("0");
                            assignmentService.updateSubmission(placeholder);
                        } else {
                            assignmentService.addSubmission(assignment.getId(), groupId);
                        }
                        return false;
                    } catch (PermissionException expected) {
                        status.setRollbackOnly();
                        return true;
                    }
                } catch (IdUnusedException | PermissionException | InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            }));
            Assert.assertTrue("Submission request did not load the assignment", assignmentRead.await(10, TimeUnit.SECONDS));
            Future<?> deletion = requests.submit(() -> {
                assignmentService.softDeleteAssignment(assignment);
                return null;
            });
            Assert.assertTrue("Submission request did not reach the locked assignment", submissionAttempted.await(10, TimeUnit.SECONDS));
            Assert.assertThrows(TimeoutException.class, () -> submissionRejected.get(200, TimeUnit.MILLISECONDS));
            finishDeletion.countDown();
            deletion.get(10, TimeUnit.SECONDS);
            Assert.assertTrue("The stale request must not save submission work", submissionRejected.get(10, TimeUnit.SECONDS));
            Assert.assertTrue(transaction.execute(status -> assignmentService.canReleaseGroupLocks(assignment)));
            verify(authzGroupService.getAuthzGroup(groupReference))
                    .setLockForReference(reference, AuthzGroup.RealmLockMode.NONE);
        } finally {
            finishDeletion.countDown();
            requests.shutdownNow();
            try {
                if (!requests.awaitTermination(10, TimeUnit.SECONDS)) {
                    log.warn("Request threads did not finish for assignment {}", assignment.getId());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Interrupted while cleaning up requests for assignment {}", assignment.getId(), e);
            }
            try {
                // The service proxy starts a separate transaction because this test has none.
                assignmentService.deleteAssignment(assignment);
            } catch (Exception e) {
                log.warn("Could not clean up assignment {} after the concurrency test", assignment.getId(), e);
            }
        }
    }

    @Test
    public void cannotRestoreAssignmentWithoutUpdatePermission() throws Exception {
        Assignment assignment = createPublishedGroupAssignment();
        assignmentService.softDeleteAssignment(assignment);
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(assignment.getContext()).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, reference)).thenReturn(false);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextReference)).thenReturn(false);

        Assert.assertThrows(PermissionException.class, () -> assignmentService.restoreAssignment(assignment.getId()));
        Assert.assertTrue(assignmentService.getAssignment(assignment.getId()).getDeleted());
    }

    private Assignment createPublishedGroupAssignment() throws Exception {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        String groupReference = "/site/" + context + "/group/" + UUID.randomUUID();
        assignment.setIsGroup(true);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setDraft(false);
        assignment.getGroups().add(groupReference);
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, reference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT,
                AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, reference)).thenReturn(true);
        Site site = mock(Site.class);
        Group group = mock(Group.class);
        when(group.getProperties()).thenReturn(new BaseResourceProperties());
        when(group.getReference()).thenReturn(groupReference);
        when(site.getGroup(groupReference)).thenReturn(group);
        when(siteService.getSite(context)).thenReturn(site);
        when(authzGroupService.getAuthzGroup(groupReference)).thenReturn(mock(AuthzGroup.class));
        assignmentService.updateAssignment(assignment);
        // The deletion and restore APIs deliberately reload persisted state.
        sessionFactory.getCurrentSession().flush();
        return assignment;
    }

    private void assertGroupSubmissionLocksRetained(Consumer<AssignmentSubmission> populateWork) throws Exception {
        String context = UUID.randomUUID().toString();
        String groupId = UUID.randomUUID().toString();
        AssignmentSubmission submission = createNewGroupSubmission(context, groupId, Set.of(UUID.randomUUID().toString()));
        Assignment assignment = submission.getAssignment();
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(sessionManager.getCurrentSessionUserId()).thenReturn(assignment.getAuthor());
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT,
                AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, reference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
        assignment.setDraft(false);
        assignmentService.updateAssignment(assignment);
        populateWork.accept(submission);
        assignmentService.updateSubmission(submission);
        sessionFactory.getCurrentSession().flush();
        AuthzGroup group = authzGroupService.getAuthzGroup("/site/" + context + "/group/" + groupId);
        Mockito.clearInvocations(group);

        Assert.assertFalse(assignmentService.canReleaseGroupLocks(assignment));
        assignmentService.softDeleteAssignment(assignment);
        Mockito.verifyNoInteractions(group);
        Assignment restored = assignmentService.restoreAssignment(assignment.getId());

        Assert.assertFalse(restored.getDraft());
        Assert.assertFalse(restored.getDeleted());
        Assert.assertEquals(1, assignmentService.getSubmissions(restored).size());
        AssignmentSubmission restoredSubmission = assignmentService.getSubmissions(restored).iterator().next();
        Assert.assertEquals(submission.getGrade(), restoredSubmission.getGrade());
        Assert.assertEquals(submission.getSubmittedText(), restoredSubmission.getSubmittedText());
        Assert.assertEquals(submission.getFeedbackComment(), restoredSubmission.getFeedbackComment());
        verify(group).setLockForReference(reference, AuthzGroup.RealmLockMode.ALL);
        verify(group, Mockito.never()).setLockForReference(reference, AuthzGroup.RealmLockMode.NONE);
    }

    @Test
    public void deleteAssignment() {
        when(serverConfigurationService.getBoolean("tagservice.enable.integrations", true)).thenReturn(true);
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        String stringRef = AssignmentReferenceReckoner.reckoner().context(assignment.getContext()).subtype("a").id(assignment.getId()).reckon().getReference();
        Assignment deleted = null;
        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, stringRef)).thenReturn(true);
        try {
            assignmentService.deleteAssignment(assignment);
            verify(tagService).updateTagAssociations(context, assignment.getId(), Collections.emptyList(), true);
            deleted = assignmentService.getAssignment(assignment.getId());
        } catch (PermissionException e) {
            Assert.fail("Assignment not deleted\n" + e.toString());
        } catch (IdUnusedException e) {
            // tests pass if assignment doesn't exist
            Assert.assertNull(deleted);
            return;
        }
        Assert.fail("Should never reach this line");
    }

    @Test
    public void deleteAssignmentPermissionDenied() {
        when(serverConfigurationService.getBoolean("tagservice.enable.integrations", true)).thenReturn(true);
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        String stringRef = AssignmentReferenceReckoner.reckoner().context(assignment.getContext()).subtype("a").id(assignment.getId()).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, stringRef)).thenReturn(false);
        try {
            assignmentService.deleteAssignment(assignment);
        } catch (PermissionException e) {
            verify(tagService, Mockito.never()).updateTagAssociations(eq(context), eq(assignment.getId()), anyCollection(), eq(true));
            Assignment notDeleted = null;
            try {
                notDeleted = assignmentService.getAssignment(assignment.getId());
            } catch (Exception e1) {
                Assert.fail("Cannot verify if assignment exists\n" + e1.toString());
            }
            Assert.assertNotNull(notDeleted);
            Assert.assertEquals(assignment.getId(), notDeleted.getId());
            return;
        }
        Assert.fail("Should never reach this line");
    }

    @Test
    public void deleteAssignmentWithTagIntegrationsDisabled() throws Exception {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, reference)).thenReturn(true);

        assignmentService.deleteAssignment(assignment);

        Assert.assertThrows(IdUnusedException.class, () -> assignmentService.getAssignment(assignment.getId()));
        verify(tagService, Mockito.never()).updateTagAssociations(eq(context), eq(assignment.getId()), anyCollection(), eq(true));
    }

    @Test
    public void updateAssignment() {
        final String title = "ASSIGNMENT TITLE";
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        assignment.setTitle(title);
        Assignment updatedAssignment = null;
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference())).thenReturn(true);
        try {
            assignmentService.updateAssignment(assignment);
            updatedAssignment = assignmentService.getAssignment(assignment.getId());
        } catch (Exception e) {
            Assert.fail("Could not update assignment\n" + e.toString());
        }
        Assert.assertNotNull(updatedAssignment);
        // TODO check all fields
        Assert.assertEquals(title, updatedAssignment.getTitle());
        Assert.assertEquals(context, updatedAssignment.getContext());
    }

    @Test
    public void addAndGetSubmission() {
        String context = UUID.randomUUID().toString();
        String submitterId = UUID.randomUUID().toString();
        try {
            AssignmentSubmission savedSubmission = createNewSubmission(context, submitterId, null);
            Assert.assertNotNull(savedSubmission);
            Assert.assertNotNull(savedSubmission.getId());

            when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION,
                                        AssignmentReferenceReckoner.reckoner().submission(savedSubmission).reckon().getReference())).thenReturn(true);
            AssignmentSubmission getSubmission = assignmentService.getSubmission(savedSubmission.getId());
            Assert.assertNotNull(getSubmission);
            Assert.assertNotNull(getSubmission.getId());

            Assignment assignment = getSubmission.getAssignment();
            Assert.assertNotNull(assignment.getId());
            Assert.assertEquals(context, assignment.getContext());

            Set<AssignmentSubmissionSubmitter> submitters = getSubmission.getSubmitters();
            Assert.assertEquals(1, submitters.size());
            AssignmentSubmissionSubmitter submitter = submitters.stream().findAny().get();
            Assert.assertNotNull(submitter);
            Assert.assertEquals(submitterId, submitter.getSubmitter());
        } catch (Exception e) {
            Assert.fail("Could not create submission\n" + e.toString());
        }
    }

    @Test
    public void addAndGetGroupSubmission() {
        String context = UUID.randomUUID().toString();
        String groupSubmitter = UUID.randomUUID().toString();
        String submitter1 = UUID.randomUUID().toString();
        String submitter2 = UUID.randomUUID().toString();
        Set<String> submitters = new HashSet<>();
        submitters.add(submitter1);
        submitters.add(submitter2);

        try {
            AssignmentSubmission savedSubmission = createNewGroupSubmission(context, groupSubmitter, submitters);
            Assert.assertNotNull(savedSubmission);
            Assert.assertNotNull(savedSubmission.getId());

            when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION,
                                        AssignmentReferenceReckoner.reckoner().submission(savedSubmission).reckon().getReference())).thenReturn(true);
            AssignmentSubmission getSubmission = assignmentService.getSubmission(savedSubmission.getId());
            Assert.assertNotNull(getSubmission);
            Assert.assertNotNull(getSubmission.getId());

            Assignment assignment = getSubmission.getAssignment();
            Assert.assertNotNull(assignment.getId());
            Assert.assertEquals(context, assignment.getContext());

            Set<AssignmentSubmissionSubmitter> submissionSubmitters = getSubmission.getSubmitters();
            Assert.assertEquals(2, submissionSubmitters.size());
            submissionSubmitters.forEach(s -> Assert.assertTrue(submitters.contains(s.getSubmitter())));
            Assert.assertEquals(1, submissionSubmitters.stream().filter(AssignmentSubmissionSubmitter::getSubmittee).collect(Collectors.toList()).size());
            Assert.assertEquals(groupSubmitter, getSubmission.getGroupId());

            getSubmission.setGrade("44");
            Optional<AssignmentSubmissionSubmitter> optAss = submissionSubmitters.stream().filter(ass -> ass.getSubmitter().equals(submitter1)).findAny();
            Assert.assertTrue(optAss.isPresent());
            optAss.get().setGrade("22");
            assignmentService.updateSubmission(getSubmission);
            Assert.assertTrue(assignmentService.isGradeOverridden(getSubmission, submitter1));
        } catch (Exception e) {
            Assert.fail("Could not create submission\n" + e.toString());
        }
    }

    @Test
    public void removeSubmission() {
        String context = UUID.randomUUID().toString();
        String submitterId = UUID.randomUUID().toString();

        AssignmentSubmission submission = null;
        try {
            submission = createNewSubmission(context, submitterId, null);
        } catch (Exception e) {
            Assert.fail("Could not create submission\n" + e.toString());
        }

        String reference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
        String submissionId = submission.getId();

        try {
            assignmentService.removeSubmission(submission);
        } catch (Exception e) {
            Assert.fail("Could not remove submission\n" + e.toString());
        }

        try {
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
            AssignmentSubmission removedSubmmision = assignmentService.getSubmission(submissionId);
            Assert.assertNull(removedSubmmision);
        } catch (Exception e) {
            Assert.fail("Could not get removed submission\n" + e.toString());
        }
    }

    @Test
    public void findSubmissionForUser() {
        String context = UUID.randomUUID().toString();
        String submitterId = UUID.randomUUID().toString();
        AssignmentSubmission submission = null;

        try {
            submission = createNewSubmission(context, submitterId, null);
        } catch (Exception e) {
            Assert.fail("Could not create submission\n" + e.toString());
        }

        Assignment assignment = submission.getAssignment();
        String reference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
        try {
            AssignmentSubmission submission1 = assignmentService.getSubmission(assignment.getId(), submitterId);
            Assert.assertEquals(submission.getId(), submission1.getId());
        } catch (Exception e) {
            Assert.fail("Could not fetch submission\n" + e.toString());
        }
    }

    @Test
    public void duplicateSubmissionsViaService() {
        String context = UUID.randomUUID().toString();
        String submitterId = UUID.randomUUID().toString();
        AssignmentSubmission submission = null;

        try {
            submission = createNewSubmission(context, submitterId, null);
        } catch (Exception e) {
            Assert.fail("Could not create submission\n" + e.toString());
        }

        Assignment assignment = submission.getAssignment();
        String reference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
        try {
            AssignmentSubmission submission1 = assignmentService.getSubmission(assignment.getId(), submitterId);
            Assert.assertEquals(submission.getId(), submission1.getId());
        } catch (Exception e) {
            Assert.fail("Could not fetch submission\n" + e.toString());
        }

        // Lets test TRY to create a duplicate submission
        AssignmentSubmission dupSubmission = null;
        try {
            // returns the original vs creating duplicate
            dupSubmission = assignmentService.addSubmission(assignment.getId(), submitterId);
            // submission is the same
            Assert.assertEquals(dupSubmission.getId(), submission.getId());
        } catch (Exception e) {
            Assert.fail("Could not create duplicate submission\n" + e.toString());
        }
    }

    @Test
    public void duplicateSubmissionRemoval() {
        String context = UUID.randomUUID().toString();
        String submitterId = UUID.randomUUID().toString();
        AssignmentSubmission submission = null;

        try {
            submission = createNewSubmission(context, submitterId, null);
        } catch (Exception e) {
            Assert.fail("Could not create submission\n" + e.toString());
        }

        Assignment assignment = submission.getAssignment();
        AssignmentSubmission duplicateSubmission = duplicateSubmission(submission);
        assignment.getSubmissions().add(duplicateSubmission);

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        try {
            assignmentService.updateAssignment(assignment);
        } catch (Exception e) {
            Assert.fail("Could not update assignment with duplicate submission\n" + e.toString());
        }

        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference())).thenReturn(true);
        try {
            AssignmentSubmission fetchSubmission = assignmentService.getSubmission(assignment.getId(), submitterId);
            Assert.assertEquals(submission.getId(), fetchSubmission.getId());
        } catch (Exception e) {
            Assert.fail("Could not fetch submission\n" + e.toString());
        }

        AssignmentSubmission duplicateSubmission1 = duplicateSubmission(submission);
        submission.setUserSubmission(true);
        assignment.getSubmissions().add(duplicateSubmission1);
        try {
            assignmentService.updateAssignment(assignment);
        } catch (Exception e) {
            Assert.fail("Could not update assignment with duplicate submission\n" + e.toString());
        }

        try {
            AssignmentSubmission fetchSubmission = assignmentService.getSubmission(assignment.getId(), submitterId);
            Assert.assertNotNull(fetchSubmission);
            Assert.assertEquals(submission.getId(), fetchSubmission.getId());
            Assert.assertTrue(fetchSubmission.getUserSubmission());
        } catch (Exception e) {
            Assert.fail("Could not fetch submission\n" + e.toString());
        }

        // create multiple user submissions which can not be deleted
        AssignmentSubmission duplicateSubmission2 = duplicateSubmission(submission);
        assignment.getSubmissions().add(duplicateSubmission2);
        try {
            assignmentService.updateAssignment(assignment);
        } catch (Exception e) {
            Assert.fail("Could not update assignment with duplicate submission\n" + e.toString());
        }

        try {
            AssignmentSubmission finalSubmission = assignmentService.getSubmission(assignment.getId(), submitterId);
            Assert.assertNotNull(finalSubmission);
            Assert.assertEquals(submission.getId(), finalSubmission.getId());
        } catch (Exception e) {
            Assert.fail("No exception should be thrown\n" + e.toString());
        }
    }

    @Test
    public void groupSubmissionLookupUsesCurrentGroupWithoutDeletingOtherSubmission() {
        String context = UUID.randomUUID().toString();
        String teamOneId = "team-1";
        String teamFourId = "team-4";
        String overlapUser = "ypalmer";
        String teamOneOnlyUser = "team-1-only";
        String teamFourOnlyUser = "team-4-only";

        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        assignment.setOpenDate(Instant.now().minus(Period.ofDays(1)));

        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        String teamOneReference = siteReference + "/group/" + teamOneId;
        String teamFourReference = siteReference + "/group/" + teamFourId;
        Set<String> teamOneAccess = Collections.singleton(teamOneReference);
        Set<String> teamFourAccess = Collections.singleton(teamFourReference);

        assignment.getGroups().add(teamOneReference);
        assignment.getGroups().add(teamFourReference);

        Site site = mock(Site.class);
        Group teamOne = mock(Group.class);
        Group teamFour = mock(Group.class);
        AuthzGroup teamOneAuthzGroup = mock(AuthzGroup.class);
        AuthzGroup teamFourAuthzGroup = mock(AuthzGroup.class);

        when(siteService.siteReference(context)).thenReturn(siteReference);
        try {
            when(siteService.getSite(context)).thenReturn(site);
            when(authzGroupService.getAuthzGroup(teamOneReference)).thenReturn(teamOneAuthzGroup);
            when(authzGroupService.getAuthzGroup(teamFourReference)).thenReturn(teamFourAuthzGroup);
        } catch (Exception e) {
            Assert.fail("Could not configure group assignment mocks\n" + e.toString());
        }

        when(teamOne.getId()).thenReturn(teamOneId);
        when(teamOne.getReference()).thenReturn(teamOneReference);
        when(teamOne.getProperties()).thenReturn(new BaseResourceProperties());

        when(teamFour.getId()).thenReturn(teamFourId);
        when(teamFour.getReference()).thenReturn(teamFourReference);
        when(teamFour.getProperties()).thenReturn(new BaseResourceProperties());

        when(site.getGroups()).thenReturn(new HashSet<>(Arrays.asList(teamOne, teamFour)));
        when(site.getGroup(teamOneId)).thenReturn(teamOne);
        when(site.getGroup(teamFourId)).thenReturn(teamFour);
        when(site.getGroup(teamOneReference)).thenReturn(teamOne);
        when(site.getGroup(teamFourReference)).thenReturn(teamFour);
        when(site.getGroupsWithMember(overlapUser)).thenReturn(Collections.singleton(teamFour));

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamOneReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamFourReference)).thenReturn(true);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(teamOneOnlyUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(teamOneAccess);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(teamFourOnlyUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(teamFourAccess);

        Set<Member> teamOneMembers = new HashSet<>(Arrays.asList(
                buildGroupMember(overlapUser),
                buildGroupMember(teamOneOnlyUser)));
        Set<Member> teamFourMembers = new HashSet<>(Arrays.asList(
                buildGroupMember(overlapUser),
                buildGroupMember(teamFourOnlyUser)));
        when(teamOne.getMembers()).thenReturn(teamOneMembers);
        when(teamFour.getMembers()).thenReturn(teamFourMembers);

        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Could not update assignment for group submission test\n" + e.toString());
        }

        AssignmentSubmission teamOneSubmission = null;
        AssignmentSubmission teamFourSubmission = null;
        try {
            when(sessionManager.getCurrentSessionUserId()).thenReturn(teamOneOnlyUser);
            teamOneSubmission = assignmentService.addSubmission(assignment.getId(), teamOneId);
            when(sessionManager.getCurrentSessionUserId()).thenReturn(teamFourOnlyUser);
            teamFourSubmission = assignmentService.addSubmission(assignment.getId(), teamFourId);
        } catch (Exception e) {
            Assert.fail("Could not create group submissions\n" + e.toString());
        }

        Assert.assertNotNull(teamOneSubmission);
        Assert.assertNotNull(teamFourSubmission);
        Assert.assertEquals(teamOneId, teamOneSubmission.getGroupId());
        Assert.assertEquals(teamFourId, teamFourSubmission.getGroupId());
        Assert.assertTrue(teamOneSubmission.getSubmitters().stream().anyMatch(s -> overlapUser.equals(s.getSubmitter())));
        Assert.assertTrue(teamFourSubmission.getSubmitters().stream().anyMatch(s -> overlapUser.equals(s.getSubmitter())));

        String teamOneSubmissionReference = AssignmentReferenceReckoner.reckoner().submission(teamOneSubmission).reckon().getReference();
        String teamFourSubmissionReference = AssignmentReferenceReckoner.reckoner().submission(teamFourSubmission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, teamOneSubmissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, teamFourSubmissionReference)).thenReturn(true);

        try {
            AssignmentSubmission lookupByCurrentUser = assignmentService.getSubmission(assignment.getId(), overlapUser);
            Assert.assertNotNull(lookupByCurrentUser);
            Assert.assertEquals(teamFourSubmission.getId(), lookupByCurrentUser.getId());

            AssignmentSubmission persistedTeamOneSubmission = assignmentService.getSubmission(assignment.getId(), teamOneId);
            AssignmentSubmission persistedTeamFourSubmission = assignmentService.getSubmission(assignment.getId(), teamFourId);
            Assert.assertNotNull(persistedTeamOneSubmission);
            Assert.assertNotNull(persistedTeamFourSubmission);
            Assert.assertEquals(teamOneSubmission.getId(), persistedTeamOneSubmission.getId());
            Assert.assertEquals(teamFourSubmission.getId(), persistedTeamFourSubmission.getId());
        } catch (Exception e) {
            Assert.fail("Could not look up group submissions without deleting one\n" + e.toString());
        }
    }

    @Test
    public void groupSubmissionPostReconcilesSubmittersToCurrentGroupMembers() {
        String context = UUID.randomUUID().toString();
        String groupId = "team-4";
        String currentUser = "student0011";
        String removedUser = "student0012";
        String addedUser = "student0013";

        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        assignment.setOpenDate(Instant.now().minus(Period.ofDays(1)));

        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        String groupReference = siteReference + "/group/" + groupId;

        assignment.getGroups().add(groupReference);

        Site site = mock(Site.class);
        Group group = mock(Group.class);
        AuthzGroup authzGroup = mock(AuthzGroup.class);

        Set<Member> initialMembers = new HashSet<>(Arrays.asList(
                buildGroupMember(currentUser),
                buildGroupMember(removedUser)));
        Set<Member> updatedMembers = new HashSet<>(Arrays.asList(
                buildGroupMember(currentUser),
                buildGroupMember(addedUser)));

        when(siteService.siteReference(context)).thenReturn(siteReference);
        try {
            when(siteService.getSite(context)).thenReturn(site);
            when(authzGroupService.getAuthzGroup(groupReference)).thenReturn(authzGroup);
        } catch (Exception e) {
            Assert.fail("Could not configure submitter reconciliation mocks\n" + e.toString());
        }

        when(group.getId()).thenReturn(groupId);
        when(group.getReference()).thenReturn(groupReference);
        when(group.getProperties()).thenReturn(new BaseResourceProperties());
        when(group.getMembers()).thenReturn(initialMembers, updatedMembers);
        when(site.getGroups()).thenReturn(Collections.singleton(group));
        when(site.getGroup(groupId)).thenReturn(group);
        when(site.getGroup(groupReference)).thenReturn(group);

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, groupReference)).thenReturn(true);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(currentUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(Collections.singleton(groupReference));
        when(sessionManager.getCurrentSessionUserId()).thenReturn(currentUser);

        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Could not update assignment for submitter reconciliation test\n" + e.toString());
        }

        AssignmentSubmission submission = null;
        try {
            submission = assignmentService.addSubmission(assignment.getId(), groupId);
        } catch (Exception e) {
            Assert.fail("Could not create group submission draft\n" + e.toString());
        }

        Assert.assertNotNull(submission);
        assertSubmitterSetStable(submission);
        sessionFactory.getCurrentSession().flush();
        Assert.assertTrue(submission.getSubmitters().stream().anyMatch(s -> currentUser.equals(s.getSubmitter())));
        Assert.assertTrue(submission.getSubmitters().stream().anyMatch(s -> removedUser.equals(s.getSubmitter())));

        Optional<AssignmentSubmissionSubmitter> currentSubmitter = submission.getSubmitters().stream()
                .filter(s -> currentUser.equals(s.getSubmitter()))
                .findFirst();
        Assert.assertTrue(currentSubmitter.isPresent());
        currentSubmitter.get().setGrade("92");
        currentSubmitter.get().setFeedback("Current member feedback");
        currentSubmitter.get().setTimeSpent("45");
        Long currentSubmitterId = currentSubmitter.get().getId();

        String submissionReference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);

        submission.setUserSubmission(true);
        submission.setSubmitted(true);
        submission.setDateSubmitted(Instant.now());

        try {
            assignmentService.updateSubmission(submission);
            sessionFactory.getCurrentSession().flush();
            sessionFactory.getCurrentSession().clear();
            AssignmentSubmission reconciledSubmission = assignmentService.getSubmission(submission.getId());
            Set<String> submitterIds = reconciledSubmission.getSubmitters().stream()
                    .map(AssignmentSubmissionSubmitter::getSubmitter)
                    .collect(Collectors.toSet());

            Assert.assertEquals(new HashSet<>(Arrays.asList(currentUser, addedUser)), submitterIds);
            Assert.assertEquals(1, reconciledSubmission.getSubmitters().stream().filter(AssignmentSubmissionSubmitter::getSubmittee).count());
            Assert.assertTrue(reconciledSubmission.getSubmitters().stream()
                    .filter(AssignmentSubmissionSubmitter::getSubmittee)
                    .anyMatch(s -> currentUser.equals(s.getSubmitter())));
            Assert.assertFalse(reconciledSubmission.getSubmitters().stream().anyMatch(s -> removedUser.equals(s.getSubmitter())));
            Assert.assertTrue(reconciledSubmission.getSubmitters().stream().anyMatch(s -> addedUser.equals(s.getSubmitter())));

            Optional<AssignmentSubmissionSubmitter> reconciledCurrentSubmitter = reconciledSubmission.getSubmitters().stream()
                    .filter(s -> currentUser.equals(s.getSubmitter()))
                    .findFirst();
            Assert.assertTrue(reconciledCurrentSubmitter.isPresent());
            Assert.assertEquals(currentSubmitterId, reconciledCurrentSubmitter.get().getId());
            Assert.assertEquals("92", reconciledCurrentSubmitter.get().getGrade());
            Assert.assertEquals("Current member feedback", reconciledCurrentSubmitter.get().getFeedback());
            Assert.assertEquals("45", reconciledCurrentSubmitter.get().getTimeSpent());
        } catch (Exception e) {
            Assert.fail("Could not reconcile group submitters on post\n" + e.toString());
        }
    }

    @Test
    public void instructorGroupUpdatePreservesCurrentMemberSubmitterRows() {
        String context = UUID.randomUUID().toString();
        String groupId = "team-4";
        String instructorId = "instructor001";
        String currentUser = "student0011";
        String removedUser = "student0012";
        String addedUser = "student0013";

        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        assignment.setOpenDate(Instant.now().minus(Period.ofDays(1)));
        assignment.setAuthor(instructorId);

        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        String groupReference = siteReference + "/group/" + groupId;

        assignment.getGroups().add(groupReference);

        Site site = mock(Site.class);
        Group group = mock(Group.class);
        AuthzGroup authzGroup = mock(AuthzGroup.class);

        Set<Member> initialMembers = new HashSet<>(Arrays.asList(
                buildGroupMember(currentUser),
                buildGroupMember(removedUser)));
        Set<Member> updatedMembers = new HashSet<>(Arrays.asList(
                buildGroupMember(currentUser),
                buildGroupMember(addedUser)));

        when(siteService.siteReference(context)).thenReturn(siteReference);
        try {
            when(siteService.getSite(context)).thenReturn(site);
            when(authzGroupService.getAuthzGroup(groupReference)).thenReturn(authzGroup);
        } catch (Exception e) {
            Assert.fail("Could not configure instructor group submission mocks\n" + e.toString());
        }

        when(group.getId()).thenReturn(groupId);
        when(group.getReference()).thenReturn(groupReference);
        when(group.getProperties()).thenReturn(new BaseResourceProperties());
        when(group.getMembers()).thenReturn(initialMembers, updatedMembers);
        when(site.getGroups()).thenReturn(Collections.singleton(group));
        when(site.getGroup(groupId)).thenReturn(group);
        when(site.getGroup(groupReference)).thenReturn(group);

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentReference)).thenReturn(true);
        when(sessionManager.getCurrentSessionUserId()).thenReturn(instructorId);

        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Could not update assignment for instructor group submission test\n" + e.toString());
        }

        AssignmentSubmission submission = null;
        try {
            submission = assignmentService.addSubmission(assignment.getId(), groupId);
        } catch (Exception e) {
            Assert.fail("Could not create instructor group submission\n" + e.toString());
        }

        Assert.assertNotNull(submission);

        Optional<AssignmentSubmissionSubmitter> currentSubmitter = submission.getSubmitters().stream()
                .filter(s -> currentUser.equals(s.getSubmitter()))
                .findFirst();
        Assert.assertTrue(currentSubmitter.isPresent());
        currentSubmitter.get().setGrade("88");
        currentSubmitter.get().setFeedback("Instructor grading note");
        currentSubmitter.get().setTimeSpent("30");
        Long currentSubmitterId = currentSubmitter.get().getId();

        String submissionReference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);

        submission.setSubmitted(true);
        submission.setUserSubmission(false);

        try {
            assignmentService.updateSubmission(submission);
            AssignmentSubmission reconciledSubmission = assignmentService.getSubmission(submission.getId());

            Assert.assertNotNull(reconciledSubmission);
            Assert.assertFalse(reconciledSubmission.getSubmitters().stream().anyMatch(s -> removedUser.equals(s.getSubmitter())));
            Assert.assertTrue(reconciledSubmission.getSubmitters().stream().anyMatch(s -> addedUser.equals(s.getSubmitter())));

            Optional<AssignmentSubmissionSubmitter> reconciledCurrentSubmitter = reconciledSubmission.getSubmitters().stream()
                    .filter(s -> currentUser.equals(s.getSubmitter()))
                    .findFirst();
            Assert.assertTrue(reconciledCurrentSubmitter.isPresent());
            Assert.assertEquals(currentSubmitterId, reconciledCurrentSubmitter.get().getId());
            Assert.assertEquals("88", reconciledCurrentSubmitter.get().getGrade());
            Assert.assertEquals("Instructor grading note", reconciledCurrentSubmitter.get().getFeedback());
            Assert.assertEquals("30", reconciledCurrentSubmitter.get().getTimeSpent());
        } catch (Exception e) {
            Assert.fail("Could not preserve current member submitter rows for instructor update\n" + e.toString());
        }
    }

    @Test
    public void groupSubmissionFirstLtiPostByNonMemberPreservesExplicitSubmittee() {
        // Replays the real LTI sequence: student flagged directly (as SakaiLTIUtil does),
        // then updateSubmission() called once by the non-member service identity.
        String context = UUID.randomUUID().toString();
        String groupId = "team-7";
        String submittingStudent = "student0041";
        String otherMember = "student0042";
        String ltiServiceIdentity = "lti-score-callback-2";

        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        assignment.setOpenDate(Instant.now().minus(Period.ofDays(1)));

        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        String groupReference = siteReference + "/group/" + groupId;

        assignment.getGroups().add(groupReference);

        Site site = mock(Site.class);
        Group group = mock(Group.class);
        AuthzGroup authzGroup = mock(AuthzGroup.class);

        Set<Member> members = new HashSet<>(Arrays.asList(
                buildGroupMember(submittingStudent),
                buildGroupMember(otherMember)));

        when(siteService.siteReference(context)).thenReturn(siteReference);
        try {
            when(siteService.getSite(context)).thenReturn(site);
            when(authzGroupService.getAuthzGroup(groupReference)).thenReturn(authzGroup);
        } catch (Exception e) {
            Assert.fail("Could not configure LTI-post mocks\n" + e.toString());
        }

        when(group.getId()).thenReturn(groupId);
        when(group.getReference()).thenReturn(groupReference);
        when(group.getProperties()).thenReturn(new BaseResourceProperties());
        when(group.getMembers()).thenReturn(members);
        when(site.getGroups()).thenReturn(Collections.singleton(group));
        when(site.getGroup(groupId)).thenReturn(group);
        when(site.getGroup(groupReference)).thenReturn(group);

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, assignmentReference)).thenReturn(true);
        // Stands in for pushAdvisor(): grants access despite not being a member.
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentReference)).thenReturn(true);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(ltiServiceIdentity), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(Collections.singleton(groupReference));

        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Could not update assignment for LTI-post test\n" + e.toString());
        }

        when(sessionManager.getCurrentSessionUserId()).thenReturn(ltiServiceIdentity);

        AssignmentSubmission submission = null;
        try {
            submission = assignmentService.addSubmission(assignment.getId(), groupId);
        } catch (Exception e) {
            Assert.fail("Could not create group submission\n" + e.toString());
        }

        Assert.assertNotNull(submission);
        Assert.assertEquals("Nobody should be flagged yet - the LTI service identity isn't a member",
                0, submission.getSubmitters().stream().filter(AssignmentSubmissionSubmitter::getSubmittee).count());

        submission.getSubmitters().stream()
                .filter(s -> submittingStudent.equals(s.getSubmitter()))
                .findFirst()
                .ifPresent(s -> s.setSubmittee(true));

        submission.setUserSubmission(true);
        submission.setSubmitted(true);
        submission.setDateSubmitted(Instant.now());

        String submissionReference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);

        try {
            assignmentService.updateSubmission(submission);
            AssignmentSubmission reloaded = assignmentService.getSubmission(submission.getId());

            Assert.assertEquals(1, reloaded.getSubmitters().stream().filter(AssignmentSubmissionSubmitter::getSubmittee).count());
            Assert.assertTrue(reloaded.getSubmitters().stream()
                    .filter(AssignmentSubmissionSubmitter::getSubmittee)
                    .anyMatch(s -> submittingStudent.equals(s.getSubmitter())));
        } catch (Exception e) {
            Assert.fail("Could not post first LTI submission for the group\n" + e.toString());
        }
    }

    @Test
    public void groupSubmissionUpdateByNonMemberWithoutGradePermissionIsRejected() {
        // Has update permission but not grade permission, and isn't a group member.
        String context = UUID.randomUUID().toString();
        String groupId = "team-6";
        String submittingUser = "student0031";
        String otherMember = "student0032";
        String nonMemberUpdater = "support-role-0001";

        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        assignment.setOpenDate(Instant.now().minus(Period.ofDays(1)));

        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        String groupReference = siteReference + "/group/" + groupId;

        assignment.getGroups().add(groupReference);

        Site site = mock(Site.class);
        Group group = mock(Group.class);
        AuthzGroup authzGroup = mock(AuthzGroup.class);

        Set<Member> members = new HashSet<>(Arrays.asList(
                buildGroupMember(submittingUser),
                buildGroupMember(otherMember)));

        when(siteService.siteReference(context)).thenReturn(siteReference);
        try {
            when(siteService.getSite(context)).thenReturn(site);
            when(authzGroupService.getAuthzGroup(groupReference)).thenReturn(authzGroup);
        } catch (Exception e) {
            Assert.fail("Could not configure non-member update mocks\n" + e.toString());
        }

        when(group.getId()).thenReturn(groupId);
        when(group.getReference()).thenReturn(groupReference);
        when(group.getProperties()).thenReturn(new BaseResourceProperties());
        when(group.getMembers()).thenReturn(members);
        when(site.getGroups()).thenReturn(Collections.singleton(group));
        when(site.getGroup(groupId)).thenReturn(group);
        when(site.getGroup(groupReference)).thenReturn(group);

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, groupReference)).thenReturn(true);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(submittingUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(Collections.singleton(groupReference));
        when(sessionManager.getCurrentSessionUserId()).thenReturn(submittingUser);

        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Could not update assignment for non-member update test\n" + e.toString());
        }

        AssignmentSubmission submission = null;
        try {
            submission = assignmentService.addSubmission(assignment.getId(), groupId);
        } catch (Exception e) {
            Assert.fail("Could not create group submission\n" + e.toString());
        }

        Assert.assertNotNull(submission);

        String submissionReference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);

        // A real member posts first, establishing a legitimate submittee.
        submission.setUserSubmission(true);
        submission.setSubmitted(true);
        submission.setDateSubmitted(Instant.now());

        try {
            assignmentService.updateSubmission(submission);
        } catch (PermissionException e) {
            Assert.fail("Group member's own post should not require grade permission\n" + e.toString());
        }

        AssignmentSubmission afterMemberPost = null;
        try {
            afterMemberPost = assignmentService.getSubmission(submission.getId());
        } catch (Exception e) {
            Assert.fail("Could not reload submission after member post\n" + e.toString());
        }
        Assert.assertEquals(1, afterMemberPost.getSubmitters().stream().filter(AssignmentSubmissionSubmitter::getSubmittee).count());

        // Grade permission is left unstubbed - only update permission lets this actor in.
        when(sessionManager.getCurrentSessionUserId()).thenReturn(nonMemberUpdater);
        // Forces reconcile to run again (a real resubmission keeps the old dateSubmitted, so
        // wouldn't reach it) - pins down behavior if it ever does.
        afterMemberPost.setDateSubmitted(Instant.now());
        afterMemberPost.setFeedbackComment("A comment from a non-member updater");

        boolean threw = false;
        try {
            assignmentService.updateSubmission(afterMemberPost);
        } catch (PermissionException e) {
            threw = true;
        } catch (Exception e) {
            Assert.fail("Expected a PermissionException, got\n" + e.toString());
        }

        Assert.assertTrue("A non-member with update-only (not grade) permission should be rejected here, "
                + "even though a submittee is already recorded", threw);
    }

    @Test
    public void ambiguousGroupUserLookupFindsMatchingSubmissionAndCanSubmit() {
        String context = UUID.randomUUID().toString();
        String teamOneId = "team-1";
        String teamFourId = "team-4";
        String overlapUser = "ypalmer";
        String teamFourOnlyUser = "team-4-only";
        Instant now = Instant.now();

        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        assignment.setOpenDate(now.minus(Period.ofDays(2)));
        assignment.setCloseDate(now.minus(Period.ofDays(1)));

        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        String teamOneReference = siteReference + "/group/" + teamOneId;
        String teamFourReference = siteReference + "/group/" + teamFourId;
        Set<String> overlapAccess = new HashSet<>(Arrays.asList(teamOneReference, teamFourReference));
        Set<String> teamFourAccess = Collections.singleton(teamFourReference);

        assignment.getGroups().add(teamOneReference);
        assignment.getGroups().add(teamFourReference);

        Site site = mock(Site.class);
        Group teamOne = mock(Group.class);
        Group teamFour = mock(Group.class);
        AuthzGroup teamOneAuthzGroup = mock(AuthzGroup.class);
        AuthzGroup teamFourAuthzGroup = mock(AuthzGroup.class);

        when(siteService.siteReference(context)).thenReturn(siteReference);
        try {
            when(siteService.getSite(context)).thenReturn(site);
            when(authzGroupService.getAuthzGroup(teamOneReference)).thenReturn(teamOneAuthzGroup);
            when(authzGroupService.getAuthzGroup(teamFourReference)).thenReturn(teamFourAuthzGroup);
        } catch (Exception e) {
            Assert.fail("Could not configure ambiguous group submission mocks\n" + e.toString());
        }

        when(teamOne.getId()).thenReturn(teamOneId);
        when(teamOne.getReference()).thenReturn(teamOneReference);
        when(teamOne.getProperties()).thenReturn(new BaseResourceProperties());

        when(teamFour.getId()).thenReturn(teamFourId);
        when(teamFour.getReference()).thenReturn(teamFourReference);
        when(teamFour.getProperties()).thenReturn(new BaseResourceProperties());

        when(site.getGroups()).thenReturn(new HashSet<>(Arrays.asList(teamOne, teamFour)));
        when(site.getGroup(teamOneId)).thenReturn(teamOne);
        when(site.getGroup(teamFourId)).thenReturn(teamFour);
        when(site.getGroup(teamOneReference)).thenReturn(teamOne);
        when(site.getGroup(teamFourReference)).thenReturn(teamFour);
        when(site.getGroupsWithMember(overlapUser)).thenReturn(new HashSet<>(Arrays.asList(teamOne, teamFour)));

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamOneReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamFourReference)).thenReturn(true);
        when(securityService.unlock(overlapUser, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamOneReference)).thenReturn(true);
        when(securityService.unlock(overlapUser, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamFourReference)).thenReturn(true);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(overlapUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(overlapAccess);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(teamFourOnlyUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(teamFourAccess);

        Set<Member> teamOneMembers = new HashSet<>(Collections.singletonList(buildGroupMember(overlapUser)));
        Set<Member> teamFourMembers = new HashSet<>(Arrays.asList(
                buildGroupMember(overlapUser),
                buildGroupMember(teamFourOnlyUser)));
        when(teamOne.getMembers()).thenReturn(teamOneMembers);
        when(teamFour.getMembers()).thenReturn(teamFourMembers);

        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Could not update assignment for ambiguous group submission test\n" + e.toString());
        }

        AssignmentSubmission teamFourSubmission = null;
        try {
            when(sessionManager.getCurrentSessionUserId()).thenReturn(teamFourOnlyUser);
            teamFourSubmission = assignmentService.addSubmission(assignment.getId(), teamFourId);
        } catch (Exception e) {
            Assert.fail("Could not create ambiguous group submission\n" + e.toString());
        }

        Assert.assertNotNull(teamFourSubmission);
        Assert.assertNull(assignmentService.getSubmitterIdForAssignment(assignment, overlapUser));

        String submissionReference = AssignmentReferenceReckoner.reckoner().submission(teamFourSubmission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);

        teamFourSubmission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, Long.toString(now.plus(Period.ofDays(2)).toEpochMilli()));

        try {
            assignmentService.updateSubmission(teamFourSubmission);

            when(sessionManager.getCurrentSessionUserId()).thenReturn(overlapUser);
            AssignmentSubmission lookupByCurrentUser = assignmentService.getSubmission(assignment.getId(), overlapUser);
            Assert.assertNotNull(lookupByCurrentUser);
            Assert.assertEquals(teamFourSubmission.getId(), lookupByCurrentUser.getId());
            Assert.assertTrue(assignmentService.canSubmit(assignment, overlapUser));
        } catch (Exception e) {
            Assert.fail("Could not resolve ambiguous group submission lookup\n" + e.toString());
        }
    }

    @Test
    public void ambiguousGroupUserWithoutResolvedSubmitterCannotSubmitWithoutSubmission() {
        String context = UUID.randomUUID().toString();
        String teamOneId = "team-1";
        String teamFourId = "team-4";
        String overlapUser = "ypalmer";
        String teamFourOnlyUser = "team-4-only";
        Instant now = Instant.now();

        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        assignment.setOpenDate(now.minus(Period.ofDays(2)));
        assignment.setCloseDate(now.plus(Period.ofDays(2)));

        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        String teamOneReference = siteReference + "/group/" + teamOneId;
        String teamFourReference = siteReference + "/group/" + teamFourId;
        Set<String> overlapAccess = new HashSet<>(Arrays.asList(teamOneReference, teamFourReference));
        Set<String> teamFourAccess = Collections.singleton(teamFourReference);

        assignment.getGroups().add(teamOneReference);
        assignment.getGroups().add(teamFourReference);

        Site site = mock(Site.class);
        Group teamOne = mock(Group.class);
        Group teamFour = mock(Group.class);
        AuthzGroup teamOneAuthzGroup = mock(AuthzGroup.class);
        AuthzGroup teamFourAuthzGroup = mock(AuthzGroup.class);

        when(siteService.siteReference(context)).thenReturn(siteReference);
        try {
            when(siteService.getSite(context)).thenReturn(site);
            when(authzGroupService.getAuthzGroup(teamOneReference)).thenReturn(teamOneAuthzGroup);
            when(authzGroupService.getAuthzGroup(teamFourReference)).thenReturn(teamFourAuthzGroup);
        } catch (Exception e) {
            Assert.fail("Could not configure ambiguous no-submission mocks\n" + e.toString());
        }

        when(teamOne.getId()).thenReturn(teamOneId);
        when(teamOne.getReference()).thenReturn(teamOneReference);
        when(teamOne.getProperties()).thenReturn(new BaseResourceProperties());

        when(teamFour.getId()).thenReturn(teamFourId);
        when(teamFour.getReference()).thenReturn(teamFourReference);
        when(teamFour.getProperties()).thenReturn(new BaseResourceProperties());

        when(site.getGroups()).thenReturn(new HashSet<>(Arrays.asList(teamOne, teamFour)));
        when(site.getGroup(teamOneId)).thenReturn(teamOne);
        when(site.getGroup(teamFourId)).thenReturn(teamFour);
        when(site.getGroup(teamOneReference)).thenReturn(teamOne);
        when(site.getGroup(teamFourReference)).thenReturn(teamFour);
        when(site.getGroupsWithMember(overlapUser)).thenReturn(new HashSet<>(Arrays.asList(teamOne, teamFour)));

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamOneReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamFourReference)).thenReturn(true);
        when(securityService.unlock(overlapUser, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamOneReference)).thenReturn(true);
        when(securityService.unlock(overlapUser, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamFourReference)).thenReturn(true);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(overlapUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(overlapAccess);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(teamFourOnlyUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(teamFourAccess);

        Set<Member> teamOneMembers = new HashSet<>(Collections.singletonList(buildGroupMember(overlapUser)));
        Set<Member> teamFourMembers = new HashSet<>(Arrays.asList(
                buildGroupMember(overlapUser),
                buildGroupMember(teamFourOnlyUser)));
        when(teamOne.getMembers()).thenReturn(teamOneMembers);
        when(teamFour.getMembers()).thenReturn(teamFourMembers);

        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Could not update assignment for ambiguous no-submission test\n" + e.toString());
        }

        when(sessionManager.getCurrentSessionUserId()).thenReturn(overlapUser);
        Assert.assertNull(assignmentService.getSubmitterIdForAssignment(assignment, overlapUser));
        Assert.assertFalse(assignmentService.canSubmit(assignment, overlapUser));
    }

    @Test
    public void ambiguousGroupUserLookupPrefersSubmissionWithRealModifiedDateOverNullModifiedDate() {
        String context = UUID.randomUUID().toString();
        String teamOneId = "team-1";
        String teamFourId = "team-4";
        String overlapUser = "ypalmer";
        String teamFourOnlyUser = "team-4-only";
        Instant now = Instant.now();

        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        assignment.setOpenDate(now.minus(Period.ofDays(2)));
        assignment.setCloseDate(now.plus(Period.ofDays(2)));

        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        String teamOneReference = siteReference + "/group/" + teamOneId;
        String teamFourReference = siteReference + "/group/" + teamFourId;
        Set<String> overlapAccess = new HashSet<>(Arrays.asList(teamOneReference, teamFourReference));
        Set<String> teamFourAccess = Collections.singleton(teamFourReference);

        assignment.getGroups().add(teamOneReference);
        assignment.getGroups().add(teamFourReference);

        Site site = mock(Site.class);
        Group teamOne = mock(Group.class);
        Group teamFour = mock(Group.class);
        AuthzGroup teamOneAuthzGroup = mock(AuthzGroup.class);
        AuthzGroup teamFourAuthzGroup = mock(AuthzGroup.class);

        when(siteService.siteReference(context)).thenReturn(siteReference);
        try {
            when(siteService.getSite(context)).thenReturn(site);
            when(authzGroupService.getAuthzGroup(teamOneReference)).thenReturn(teamOneAuthzGroup);
            when(authzGroupService.getAuthzGroup(teamFourReference)).thenReturn(teamFourAuthzGroup);
        } catch (Exception e) {
            Assert.fail("Could not configure ambiguous group submission comparator mocks\n" + e.toString());
        }

        when(teamOne.getId()).thenReturn(teamOneId);
        when(teamOne.getReference()).thenReturn(teamOneReference);
        when(teamOne.getProperties()).thenReturn(new BaseResourceProperties());

        when(teamFour.getId()).thenReturn(teamFourId);
        when(teamFour.getReference()).thenReturn(teamFourReference);
        when(teamFour.getProperties()).thenReturn(new BaseResourceProperties());

        when(site.getGroups()).thenReturn(new HashSet<>(Arrays.asList(teamOne, teamFour)));
        when(site.getGroup(teamOneId)).thenReturn(teamOne);
        when(site.getGroup(teamFourId)).thenReturn(teamFour);
        when(site.getGroup(teamOneReference)).thenReturn(teamOne);
        when(site.getGroup(teamFourReference)).thenReturn(teamFour);
        when(site.getGroupsWithMember(overlapUser)).thenReturn(new HashSet<>(Arrays.asList(teamOne, teamFour)));

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamOneReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamFourReference)).thenReturn(true);
        when(securityService.unlock(overlapUser, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamOneReference)).thenReturn(true);
        when(securityService.unlock(overlapUser, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, teamFourReference)).thenReturn(true);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(overlapUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(overlapAccess);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(teamFourOnlyUser), eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection()))
                .thenReturn(teamFourAccess);

        Set<Member> teamOneMembers = new HashSet<>(Collections.singletonList(buildGroupMember(overlapUser)));
        Set<Member> teamFourMembers = new HashSet<>(Arrays.asList(
                buildGroupMember(overlapUser),
                buildGroupMember(teamFourOnlyUser)));
        when(teamOne.getMembers()).thenReturn(teamOneMembers);
        when(teamFour.getMembers()).thenReturn(teamFourMembers);

        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Could not update assignment for ambiguous group submission comparator test\n" + e.toString());
        }

        AssignmentSubmission teamOneSubmission = null;
        AssignmentSubmission teamFourSubmission = null;
        try {
            when(sessionManager.getCurrentSessionUserId()).thenReturn(overlapUser);
            teamOneSubmission = assignmentService.addSubmission(assignment.getId(), teamOneId);

            when(sessionManager.getCurrentSessionUserId()).thenReturn(teamFourOnlyUser);
            teamFourSubmission = assignmentService.addSubmission(assignment.getId(), teamFourId);
        } catch (Exception e) {
            Assert.fail("Could not create ambiguous group submissions for comparator test\n" + e.toString());
        }

        Assert.assertNotNull(teamOneSubmission);
        Assert.assertNotNull(teamFourSubmission);
        Assert.assertNull(teamOneSubmission.getDateModified());
        Assert.assertNull(teamFourSubmission.getDateModified());

        String teamOneSubmissionReference = AssignmentReferenceReckoner.reckoner().submission(teamOneSubmission).reckon().getReference();
        String teamFourSubmissionReference = AssignmentReferenceReckoner.reckoner().submission(teamFourSubmission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, teamOneSubmissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, teamOneSubmissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, teamFourSubmissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, teamFourSubmissionReference)).thenReturn(true);

        try {
            when(sessionManager.getCurrentSessionUserId()).thenReturn(overlapUser);
            assignmentService.updateSubmission(teamOneSubmission);

            Assert.assertNotNull(teamOneSubmission.getDateModified());
            Assert.assertNull(teamFourSubmission.getDateModified());

            AssignmentSubmission lookupByCurrentUser = assignmentService.getSubmission(assignment.getId(), overlapUser);
            Assert.assertNotNull(lookupByCurrentUser);
            Assert.assertEquals(teamOneSubmission.getId(), lookupByCurrentUser.getId());
        } catch (Exception e) {
            Assert.fail("Could not resolve ambiguous group submission comparator ordering\n" + e.toString());
        }
    }

    @Test
    public void getDeletedAssignmentsForContext() {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        String stringRef = AssignmentReferenceReckoner.reckoner().context(assignment.getContext()).subtype("a").id(assignment.getId()).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, stringRef)).thenReturn(true);
        //The assignment list should contain the newly created element
        Collection<Assignment> assignmentCollection = assignmentService.getAssignmentsForContext(context);
        Assert.assertNotNull(assignmentCollection);
        Assert.assertEquals(1, assignmentCollection.size());
        //Soft delete the assignment
        try{
            assignmentService.softDeleteAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Get Deleted Assignments For context\n" + e.toString());
        }
        //The assignment list should not contain the assignment because it's deleted
        assignmentCollection = assignmentService.getAssignmentsForContext(context);
        Assert.assertNotNull(assignmentCollection);
        Assert.assertEquals(0, assignmentCollection.size());
        //The assignment list should contain the assignment because it's deleted
        Collection<Assignment> deletedAssignmentCollection = assignmentService.getDeletedAssignmentsForContext(context);
        Assert.assertNotNull(deletedAssignmentCollection);
        Assert.assertEquals(1, deletedAssignmentCollection.size());
    }

    @Test
    public void duplicateAssignment() throws IdUnusedException {
        // Setup a new Assignment
        String context = UUID.randomUUID().toString();
        User mockUser = mock(User.class);
        Assignment assignment = createNewAssignment(context);
        Assert.assertNotNull(assignment);

        Instant now = Instant.now();
        assignment.setTitle("Assignment Week One");
        assignment.setSection("0001");
        assignment.setOpenDate(now);
        assignment.setDueDate(now.plus(Duration.ofDays(1)));
        assignment.setDropDeadDate(now.plus(Duration.ofDays(2)));
        assignment.setCloseDate(now.plus(Duration.ofDays(3)));
        Map<String, String> properties = assignment.getProperties();
        IntStream.range(0, 10).forEach(i -> properties.put("PROP_NAME_" + i, "PROP_VALUE_" + i));
        AssignmentServiceConstants.PROPERTIES_EXCLUDED_FROM_DUPLICATE_ASSIGNMENTS.forEach(p -> properties.put(p, p + "_VALUE"));
        assignment.setProperties(properties);

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference())).thenReturn(true);
        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Updating assignment\n" + e.toString());
        }

        // Duplicate the Assignment
        Assignment duplicateAssignment = null;
        try {
            when(userDirectoryService.getCurrentUser()).thenReturn(mockUser);
            duplicateAssignment = assignmentService.addDuplicateAssignment(context, assignment.getId());
        } catch (IdInvalidException | PermissionException | IdUsedException e) {
            Assert.fail("Duplicating assignment\n" + e.toString());
        }
        Assert.assertNotNull(duplicateAssignment);
        // Compare the 2 assignments
        Assert.assertNotEquals(assignment, duplicateAssignment);
        Assert.assertNotEquals(assignment.getId(), duplicateAssignment.getId());
        Assert.assertEquals(assignment.getContext(), duplicateAssignment.getContext());
        Assert.assertEquals(assignment.getSection(), duplicateAssignment.getSection());
        Assert.assertEquals(assignment.getOpenDate(), duplicateAssignment.getOpenDate());
        Assert.assertEquals(assignment.getDueDate(), duplicateAssignment.getDueDate());
        Assert.assertEquals(assignment.getDropDeadDate(), duplicateAssignment.getDropDeadDate());
        Assert.assertEquals(assignment.getCloseDate(), duplicateAssignment.getCloseDate());
        Assert.assertEquals(assignment.getPosition(), duplicateAssignment.getPosition());

        // Check on AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK
        Assert.assertEquals(AssignmentConstants.GRADEBOOK_INTEGRATION_ADD, duplicateAssignment.getProperties().get(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK));
        duplicateAssignment.getProperties().remove(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK);

        // Check that the properties are the same
        Assert.assertEquals(
                assignment.getProperties().entrySet().stream()
                        .filter(e -> !AssignmentServiceConstants.PROPERTIES_EXCLUDED_FROM_DUPLICATE_ASSIGNMENTS.contains(e.getKey()))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)),
                duplicateAssignment.getProperties());
    }

    @Test
    public void submissionCanonicalStatus() {
        String context = UUID.randomUUID().toString();
        String assignmentId = UUID.randomUUID().toString();
        String submissionId = UUID.randomUUID().toString();
        String submitterId = UUID.randomUUID().toString();

        Instant now = Instant.now();
        Instant oneDayAgo = now.minus(1, ChronoUnit.DAYS);
        Instant tenDaysAgo = now.minus(10, ChronoUnit.DAYS);

        // submission not exists = NO_SUBMISSION
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.NO_SUBMISSION, assignmentService.getSubmissionCanonicalStatus(null, true));
        // submission not exists = NOT_STARTED
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.NOT_STARTED, assignmentService.getSubmissionCanonicalStatus(null, false));

        Assignment assignment = new Assignment();
        assignment.setId(assignmentId);
        assignment.setContext(context);
        AssignmentSubmission submission = new AssignmentSubmission();
        submission.setId(submissionId);
        submission.setUserSubmission(true);
        submission.setSubmittedText("Some Text");
        AssignmentSubmissionSubmitter submitter = new AssignmentSubmissionSubmitter();
        submitter.setId(1L);
        submitter.setSubmitter(submitterId);
        submitter.setSubmittee(true);

        submitter.setSubmission(submission);
        submission.setAssignment(assignment);
        submission.getSubmitters().add(submitter);
        assignment.getSubmissions().add(submission);

        Map<String, String> submissionProperties = submission.getProperties();

        String submissionReference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);

        // submission is Submitted | DateSubmitted exists | submission is Returned | DateReturned exists | DateReturned before DateSubmitted | submission not Graded | DateSubmitted after DueDate = LATE
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(true);
        submission.setDateReturned(submission.getDateSubmitted().minus(1, ChronoUnit.DAYS));
        submission.setGraded(false);
        assignment.setDueDate(submission.getDateSubmitted().minus(6, ChronoUnit.HOURS));
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.LATE, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission is Returned | DateReturned exists | DateReturned before DateSubmitted | submission not Graded | DateSubmitted before DueDate = RESUBMITTED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(true);
        submission.setDateReturned(submission.getDateSubmitted().minus(1, ChronoUnit.DAYS));
        submission.setGraded(false);
        assignment.setDueDate(submission.getDateSubmitted().plus(3, ChronoUnit.DAYS));
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RESUBMITTED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission is Returned | DateReturned exists | DateReturned before DateSubmitted | submission is Graded | resubmission is not allowed = RETURNED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(true);
        submission.setDateReturned(submission.getDateSubmitted().minus(1, ChronoUnit.DAYS));
        submission.setGraded(true);
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "0");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission is Returned | DateReturned not exists | resubmission is not allowed = RETURNED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(true);
        submission.setDateReturned(null);
        submission.setGraded(false);
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "0");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission is Returned | DateReturned after DateSubmitted | resubmission is not allowed = RETURNED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(true);
        submission.setDateReturned(submission.getDateSubmitted().plus(1, ChronoUnit.DAYS));
        submission.setGraded(false);
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "0");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission not Returned | submission is Graded | User can Grade | Grade exists = GRADED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(true);
        submission.setGrade("1000");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.GRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));

        // submission is Submitted | DateSubmitted exists | submission not Returned | submission is Graded | User can Grade | Comment exists | Grade not exists = COMMENTED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(true);
        submission.setGrade(null);
        submission.setFeedbackComment("Graders comment");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.COMMENTED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        submission.setFeedbackComment(null);

        // submission is Submitted | DateSubmitted exists | submission not Returned | User can't Grade = SUBMITTED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(false);
        submission.setGrade(null);
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.SUBMITTED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission not Returned | submission not Graded | User can Grade = UNGRADED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(false);
        submission.setGrade(null);
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.UNGRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));

        // submission is Submitted | DateSubmitted not exists | submission is Returned | resubmission is not allowed = RETURNED
        submission.setSubmitted(true);
        submission.setDateSubmitted(null);
        submission.setReturned(true);
        submission.setDateReturned(null);
        submission.setGraded(false);
        submission.setGrade(null);
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "0");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted not exists | submission not Returned | submission is Graded | User can Grade | Grade exists = GRADED
        submission.setSubmitted(true);
        submission.setDateSubmitted(null);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(true);
        submission.setGrade("1000");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.GRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));

        // submission is Submitted | DateSubmitted not exists | submission not Returned | submission is Graded | User can Grade | Comment exists | Grade not exists = COMMENTED
        submission.setSubmitted(true);
        submission.setDateSubmitted(null);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(true);
        submission.setGrade(null);
        submission.setFeedbackComment("Graders comment");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.COMMENTED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        submission.setFeedbackComment(null);

        // submission is Submitted | DateSubmitted not exists | submission not Returned | submission not Graded | User can't Grade | Assignment is HonorPledge | Submission is HonorPledge = HONOR_ACCEPTED
        submission.setSubmitted(true);
        submission.setDateSubmitted(null);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(false);
        submission.setGrade(null);
        submission.setHonorPledge(true);
        assignment.setDueDate(null);
        assignment.setHonorPledge(true);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.HONOR_ACCEPTED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted not exists | submission not Returned | submission Graded | User can't Grade | Assignment is HonorPledge | Submission is HonorPledge = HONOR_ACCEPTED
        submission.setSubmitted(true);
        submission.setDateSubmitted(null);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(true);
        submission.setGrade(null);
        submission.setHonorPledge(true);
        assignment.setDueDate(null);
        assignment.setHonorPledge(true);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.HONOR_ACCEPTED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted not exists | submission not Returned | submission not Graded | User can Grade = NO_SUBMISSION
        submission.setSubmitted(true);
        submission.setDateSubmitted(null);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(false);
        submission.setGrade(null);
        submission.setHonorPledge(false);
        assignment.setDueDate(null);
        assignment.setHonorPledge(false);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.NO_SUBMISSION, assignmentService.getSubmissionCanonicalStatus(submission, true));

        // submission is Submitted | DateSubmitted not exists | submission not Returned | submission Graded | User can't Grade | Assignment is HonorPledge | Submission not HonorPledge = NOT_STARTED
        submission.setSubmitted(true);
        submission.setDateSubmitted(null);
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(true);
        submission.setGrade(null);
        submission.setHonorPledge(false);
        assignment.setDueDate(null);
        assignment.setHonorPledge(true);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.NOT_STARTED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission not Submitted | submission Graded | submission Returned | DateModified exists | DateReturned exists | DateModified after DateReturned plus 10 seconds | User can't Grade = IN_PROGRESS
        submission.setSubmitted(false);
        submission.setReturned(true);
        submission.setDateReturned(oneDayAgo);
        submission.setGraded(true);
        submission.setGrade(null);
        submission.setDateModified(now.minus(12, ChronoUnit.HOURS));
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.IN_PROGRESS, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission not Submitted | submission Graded | submission Returned | DateModified not exists | resubmission is not allowed = RETURNED
        submission.setSubmitted(false);
        submission.setReturned(true);
        submission.setDateReturned(null);
        submission.setGraded(true);
        submission.setDateModified(null);
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "0");
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission not Submitted | submission Graded | submission Returned | DateReturned not exists | resubmission is not allowed = RETURNED
        submission.setSubmitted(false);
        submission.setReturned(true);
        submission.setDateReturned(null);
        submission.setGraded(true);
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "0");
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission not Submitted | submission Graded | submission Returned | DateModified before DateReturned plus 10 seconds | resubmission is not allowed = RETURNED
        submission.setSubmitted(false);
        submission.setReturned(true);
        submission.setDateReturned(now.minus(1, ChronoUnit.DAYS));
        submission.setGraded(true);
        submission.setDateModified(now.minus(2, ChronoUnit.DAYS));
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "0");
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission not Submitted | submission Graded | submission Returned | User can Grade | resubmission is not allowed = RETURNED
        submission.setSubmitted(false);
        submission.setReturned(true);
        submission.setGraded(true);
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "0");
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, true));

        // submission not Submitted | submission Graded | submission not Returned | User can Grade | Grade exists = GRADED
        submission.setSubmitted(false);
        submission.setReturned(false);
        submission.setGraded(true);
        submission.setGrade("1000");
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.GRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));

        // submission not Submitted | submission Graded | submission not Returned | User can Grade | Comment exists | Grade not exists = COMMENTED
        submission.setSubmitted(false);
        submission.setReturned(false);
        submission.setGraded(true);
        submission.setFeedbackComment("Graders comment");
        submission.setGrade(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.COMMENTED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        submission.setFeedbackComment(null);

        // submission not Submitted | submission Graded | submission not Returned | User can't Grade = IN_PROGRESS
        submission.setSubmitted(false);
        submission.setReturned(false);
        submission.setGraded(true);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.IN_PROGRESS, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission not Submitted | submission not Graded | User can Grade = UNGRADED
        submission.setSubmitted(false);
        submission.setReturned(false);
        submission.setGraded(false);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.UNGRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));

        // submission not Submitted | submission not Graded | DateCreated equals DateModified | Assignment is HonorPledge | Submission is HonorPledge = HONOR_ACCEPTED
        submission.setSubmitted(false);
        submission.setGraded(false);
        submission.setHonorPledge(true);
        submission.setDateCreated(tenDaysAgo);
        submission.setDateModified(tenDaysAgo);
        assignment.setHonorPledge(true);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.HONOR_ACCEPTED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission not Submitted | submission not Graded | DateCreated not equals DateModified = IN_PROGRESS
        submission.setSubmitted(false);
        submission.setGraded(false);
        submission.setHonorPledge(true);
        submission.setDateCreated(tenDaysAgo);
        submission.setDateModified(oneDayAgo);
        assignment.setHonorPledge(true);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.IN_PROGRESS, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission not Submitted | submission not Graded | Assignment not HonorPledge = IN_PROGRESS
        submission.setSubmitted(false);
        submission.setGraded(false);
        assignment.setHonorPledge(false);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.IN_PROGRESS, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission not Submitted | submission not Graded | Submission not HonorPledge = IN_PROGRESS
        submission.setSubmitted(false);
        submission.setGraded(false);
        submission.setHonorPledge(false);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.IN_PROGRESS, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission is Returned | DateReturned after DateSubmitted | resubmission is allowed | NO resubmission close time = RESUBMIT_ALLOWED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(true);
        submission.setDateReturned(submission.getDateSubmitted().plus(1, ChronoUnit.DAYS));
        submission.setGraded(false);
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "1");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RESUBMIT_ALLOWED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission is Returned | DateReturned exists | DateReturned before DateSubmitted | submission is Graded | resubmission is allowed | NO resubmission close time = RESUBMIT_ALLOWED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now);
        submission.setReturned(true);
        submission.setDateReturned(submission.getDateSubmitted().minus(1, ChronoUnit.DAYS));
        submission.setGraded(true);
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "1");
        assignment.setDueDate(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RESUBMIT_ALLOWED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission is Returned | DateReturned after DateSubmitted | resubmission are allowed | resubmission close time has past = RETURNED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now.minus(2, ChronoUnit.DAYS));
        submission.setReturned(true);
        submission.setDateReturned(submission.getDateSubmitted().plus(1, ChronoUnit.DAYS));
        submission.setGraded(false);
        assignment.setDueDate(now.minus(1, ChronoUnit.DAYS));
        assignment.setCloseDate(now.minus(12, ChronoUnit.HOURS));
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "1");
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, String.valueOf(now.minus(1, ChronoUnit.HOURS).toEpochMilli()));
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, false));

        // submission is Submitted | DateSubmitted exists | submission is Returned | DateReturned after DateSubmitted | resubmission are allowed | resubmission close time has past | assignment close date is after resubmission accept until date = RETURNED
        submission.setSubmitted(true);
        submission.setDateSubmitted(now.minus(2, ChronoUnit.DAYS));
        submission.setReturned(true);
        submission.setDateReturned(submission.getDateSubmitted().plus(1, ChronoUnit.DAYS));
        submission.setGraded(false);
        assignment.setDueDate(now.minus(1, ChronoUnit.DAYS));
        assignment.setCloseDate(now.plus(12, ChronoUnit.HOURS));
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "1");
        submissionProperties.put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, String.valueOf(now.minus(1, ChronoUnit.HOURS).toEpochMilli()));
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RESUBMIT_ALLOWED, assignmentService.getSubmissionCanonicalStatus(submission, false));

    }

    @Test
    public void assignedPeerCanReadOnlyTheirActiveReviewWithoutSubmissionReadPermission() throws Exception {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        assignment.setDraft(false);
        assignment.setAllowPeerAssessment(true);
        assignment.setCloseDate(Instant.now().minusSeconds(3600));
        assignment.setPeerAssessmentPeriodDate(Instant.now().plusSeconds(3600));
        AssignmentSubmission submission = createNewSubmission(context, "reviewed-student", assignment);
        PeerAssessmentItem review = new PeerAssessmentItem();
        review.setId(new AssessorSubmissionId(submission.getId(), "assigned-reviewer"));
        review.setAssignmentId(assignment.getId());
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, context, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW);
        when(sessionManager.getCurrentSessionUserId()).thenReturn("assigned-reviewer");
        when(securityService.unlock(eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyString())).thenReturn(false);
        when(securityService.unlock(eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION), anyString())).thenReturn(false);
        // This is the real Assignments permission check, not a stubbed getSubmission call.
        Assert.assertThrows(PermissionException.class, () -> assignmentService.getSubmission(submission.getId()));
        Assert.assertEquals(submission.getId(), assignmentService.getSubmissionForPeerAssessment(submission.getId(), "assigned-reviewer").getId());
        assignment.setDeleted(true);
        Assert.assertThrows(PermissionException.class, () -> assignmentService.getSubmissionForPeerAssessment(submission.getId(), "assigned-reviewer"));
        assignment.setDeleted(false);
        Assert.assertThrows(PermissionException.class, () -> assignmentService.getSubmissionForPeerAssessment(submission.getId(), "other-reviewer"));
        when(sessionManager.getCurrentSessionUserId()).thenReturn("other-reviewer");
        Assert.assertThrows(PermissionException.class, () -> assignmentService.getSubmissionForPeerAssessment(submission.getId(), "assigned-reviewer"));
        when(sessionManager.getCurrentSessionUserId()).thenReturn("assigned-reviewer");
        review.setRemoved(true);
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, context, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW);
        Assert.assertThrows(PermissionException.class, () -> assignmentService.getSubmissionForPeerAssessment(submission.getId(), "assigned-reviewer"));
        review.setRemoved(false);
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, context, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW);
        assignment.setPeerAssessmentPeriodDate(Instant.now().minusSeconds(60));
        Assert.assertThrows(PermissionException.class, () -> assignmentService.getSubmissionForPeerAssessment(submission.getId(), "assigned-reviewer"));
        assignment.setPeerAssessmentPeriodDate(Instant.now().plusSeconds(3600));
        review.setAssignmentId("another-assignment");
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, context, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW);
        Assert.assertThrows(PermissionException.class, () -> assignmentService.getSubmissionForPeerAssessment(submission.getId(), "assigned-reviewer"));
        Assert.assertNull(assignmentService.getSubmissionForPeerAssessment("missing", "assigned-reviewer"));
    }

    @Test
    public void assignedReviewGroupAllowsOnlyItsMembersToReadSubmission() throws Exception {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        assignment.setDraft(false);
        assignment.setAllowPeerAssessment(true);
        assignment.setCloseDate(Instant.now().minusSeconds(3600));
        assignment.setPeerAssessmentPeriodDate(Instant.now().plusSeconds(3600));
        AssignmentSubmission submission = createNewSubmission(context, "reviewed-student", assignment);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        String groupRef = "/site/" + context + "/group/reviewers";
        assignment.getGroups().add(groupRef);
        Site site = mock(Site.class);
        Group group = mock(Group.class);
        when(group.getId()).thenReturn("reviewers");
        when(group.getReference()).thenReturn(groupRef);
        when(site.getGroupsWithMember("group-member")).thenReturn(List.of(group));
        when(siteService.getSite(context)).thenReturn(site);
        PeerAssessmentItem review = new PeerAssessmentItem();
        review.setId(new AssessorSubmissionId(submission.getId(), "reviewers"));
        review.setAssignmentId(assignment.getId());
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, context, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW);
        when(sessionManager.getCurrentSessionUserId()).thenReturn("group-member");
        Assert.assertEquals(submission.getId(), assignmentService.getSubmissionForPeerAssessment(submission.getId(), "reviewers").getId());
        when(sessionManager.getCurrentSessionUserId()).thenReturn("nonmember");
        Assert.assertThrows(PermissionException.class, () -> assignmentService.getSubmissionForPeerAssessment(submission.getId(), "reviewers"));
    }

    @Test
    public void peerScoreSyncRequiresGradingPermissionAndRollsBackReviewOnFailure() throws Exception {
        String siteId = UUID.randomUUID().toString();
        String reviewer = "reviewer";
        String submitter = "reviewed-student";
        String gradebookItem = "linked-item";
        Assignment assignment = createNewAssignment(siteId);
        assignment.setAllowPeerAssessment(true);
        assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        assignment.setScaleFactor(100);
        assignment.getProperties().put(AssignmentConstants.NEW_ASSIGNMENT_ADD_TO_GRADEBOOK, AssignmentConstants.GRADEBOOK_INTEGRATION_ADD);
        assignment.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, gradebookItem);
        AssignmentSubmission submission = createNewSubmission(siteId, submitter, assignment);
        String submissionRef = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        String assignmentRef = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionRef)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, submissionRef)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentRef)).thenReturn(false);
        when(gradingService.currentUserHasGradingPerm(siteId)).thenReturn(false);
        when(gradingService.isExternalAssignmentDefined(siteId, gradebookItem)).thenReturn(true);
        when(sessionManager.getCurrentSessionUserId()).thenReturn(reviewer);

        PeerAssessmentItem review = new PeerAssessmentItem();
        review.setId(new AssessorSubmissionId(submission.getId(), reviewer));
        review.setAssignmentId(assignment.getId());
        review.setScore(800);
        review.setSubmitted(true);
        PeerAssessmentAttachment originalAttachment = new PeerAssessmentAttachment(submission.getId(), reviewer, "original");
        review.setAttachmentList(List.of(originalAttachment));
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, siteId, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW,
                true, List.of());
        Assert.assertEquals("800", assignmentService.getSubmission(submission.getId()).getGrade());
        verify(gradingService, Mockito.never()).isExternalAssignmentDefined(siteId, gradebookItem);
        TestTransaction.flagForCommit();
        TestTransaction.end();

        when(sessionManager.getCurrentSessionUserId()).thenReturn("instructor");
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentRef)).thenReturn(true);
        when(gradingService.currentUserHasGradingPerm(siteId)).thenReturn(true);
        IllegalStateException syncFailure = new IllegalStateException("Gradebook write failed");
        Mockito.doThrow(syncFailure).doNothing().when(gradingService)
                .updateExternalAssessmentScore(siteId, siteId, gradebookItem, submitter, "");
        PeerAssessmentAttachment replacement = new PeerAssessmentAttachment(submission.getId(), reviewer, "replacement");
        review.setAttachmentList(List.of(replacement));
        review.setRemoved(true);
        Assert.assertSame(syncFailure, Assert.assertThrows(IllegalStateException.class, () ->
                assignmentPeerAssessmentService.savePeerAssessmentItem(review, siteId, AssignmentConstants.EVENT_SAVE_PEER_REVIEW,
                        true, List.of(originalAttachment))));

        PeerAssessmentItem savedReview = assignmentPeerAssessmentService.getPeerAssessmentItem(submission.getId(), reviewer);
        Assert.assertFalse(savedReview.getRemoved());
        Assert.assertNotNull(assignmentPeerAssessmentService.getPeerAssessmentAttachment(submission.getId(), reviewer, "original"));
        Assert.assertNull(assignmentPeerAssessmentService.getPeerAssessmentAttachment(submission.getId(), reviewer, "replacement"));
        Assert.assertEquals("800", assignmentService.getSubmission(submission.getId()).getGrade());

        savedReview.setRemoved(true);
        savedReview.setAttachmentList(List.of(new PeerAssessmentAttachment(submission.getId(), reviewer, "replacement")));
        assignmentPeerAssessmentService.savePeerAssessmentItem(savedReview, siteId, AssignmentConstants.EVENT_SAVE_PEER_REVIEW,
                true, List.of(originalAttachment));
        Assert.assertNull(assignmentPeerAssessmentService.getPeerAssessmentAttachment(submission.getId(), reviewer, "original"));
        Assert.assertNotNull(assignmentPeerAssessmentService.getPeerAssessmentAttachment(submission.getId(), reviewer, "replacement"));
        Assert.assertTrue(assignmentPeerAssessmentService.getPeerAssessmentItem(submission.getId(), reviewer).getRemoved());
        Assert.assertNull(assignmentService.getSubmission(submission.getId()).getGrade());
        verify(gradingService, Mockito.times(2)).updateExternalAssessmentScore(siteId, siteId, gradebookItem, submitter, "");
    }

    @Test
    public void peerFeedbackWithoutScoreIsCommented() throws Exception {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        assignment.setAllowPeerAssessment(true);
        assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        AssignmentSubmission submission = createNewSubmission(context, UUID.randomUUID().toString(), assignment);
        submission.setSubmitted(true);
        submission.setDateSubmitted(Instant.now());

        Assert.assertEquals(AssignmentConstants.SubmissionStatus.UNGRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));

        PeerAssessmentItem review = new PeerAssessmentItem();
        review.setId(new AssessorSubmissionId(submission.getId(), UUID.randomUUID().toString()));
        review.setAssignmentId(assignment.getId());
        review.setComment("Peer feedback without a score");
        review.setSubmitted(true);
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, context, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW);

        Assert.assertEquals(AssignmentConstants.SubmissionStatus.COMMENTED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.SUBMITTED, assignmentService.getSubmissionCanonicalStatus(submission, false));
        Assert.assertNull(submission.getGrade());
        Assert.assertFalse(submission.getGradeReleased());
        Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(submission));

        review.setRemoved(true);
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, context, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.UNGRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));
        submission.setFeedbackComment("Instructor feedback with a removed peer review");
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.COMMENTED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(submission));
        submission.setFeedbackComment(null);

        review.setRemoved(false);
        review.setComment(" \t ");
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, context, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.UNGRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));

        review.setComment("Peer feedback without a score");
        assignmentPeerAssessmentService.savePeerAssessmentItem(review, context, AssignmentConstants.EVENT_SUBMIT_PEER_REVIEW);
        assignment.setAllowPeerAssessment(false);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.UNGRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));

        assignment.setAllowPeerAssessment(true);
        submission.setGraded(true);
        submission.setGrade("1000");
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.GRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));

        submission.setGrade(null);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.COMMENTED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(submission));
        submission.setReturned(true);
        submission.setGradeReleased(true);
        submission.setDateReturned(Instant.now());
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.RETURNED, assignmentService.getSubmissionCanonicalStatus(submission, false));
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));
        submission.setGradeReleased(false);
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));
    }

    @Test
    public void bulkReleaseIncludesInstructorFeedbackWithoutGrade() throws Exception {
        for (Assignment.GradeType gradeType : Assignment.GradeType.values()) {
            String context = UUID.randomUUID().toString();
            Assignment assignment = createNewAssignment(context);
            assignment.setAllowPeerAssessment(false);
            assignment.setTypeOfGrade(gradeType);
            AssignmentSubmission submission = createNewSubmission(context, UUID.randomUUID().toString(), assignment);
            submission.setSubmitted(true);
            submission.setDateSubmitted(Instant.now());
            Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));

            submission.setPrivateNotes("Instructor-only notes");
            submission.setFeedbackComment(" \t ");
            Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));

            submission.setFeedbackComment("Instructor feedback without a grade");
            Assert.assertEquals(AssignmentConstants.SubmissionStatus.COMMENTED, assignmentService.getSubmissionCanonicalStatus(submission, true));
            Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(submission));
            submission.setGradeReleased(true);
            Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));
            submission.setGradeReleased(false);

            submission.setFeedbackComment(null);
            Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));
            submission.getFeedbackAttachments().add("/content/feedback.txt");
            Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(submission));
            submission.setGradeReleased(true);
            Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));
            Assert.assertNull(submission.getGrade());
        }
    }

    @Test
    public void bulkReleasePreservesGradeEligibility() throws Exception {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        assignment.setAllowPeerAssessment(false);
        assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        AssignmentSubmission submission = createNewSubmission(context, UUID.randomUUID().toString(), assignment);
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));

        submission.setGrade(" \t ");
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));
        submission.setGrade("1000");
        Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(submission));
        assignment.setAllowPeerAssessment(true);
        Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(submission));
        submission.setGradeReleased(true);
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));
    }

    @Test
    public void submissionStatus() {
        // gen.resub         = Re-submitted
        // gen.late2         = - late
        // gen.subm4         = Submitted
        // gen.returned      = Returned
        // ungra             = Ungraded
        // listsub.nosub     = No Submission
        // gen.notsta        = Not Started
        // gen.dra2          = Draft -
        // gen.inpro         = In progress
        // gen.commented     = Commented
        // grad3             = Graded
        // gen.hpsta         = Honor Accepted

        String context = UUID.randomUUID().toString();
        String submitterId = UUID.randomUUID().toString();

        // test for non existent submission
        String status = assignmentService.getSubmissionStatus("SUBMISSION_DOESNT_EXIST", true);
        Assert.assertEquals("Not Started", status);

        try {
            AssignmentSubmission submission = createNewSubmission(context, submitterId, null);
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION,
                                        AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference())).thenReturn(true);
            status = assignmentService.getSubmissionStatus(submission.getId(), true);
            Assert.assertEquals("In progress", status);
            AssignmentConstants.SubmissionStatus subStatus = assignmentService.getSubmissionCanonicalStatus(submission, false);
            Assert.assertEquals(AssignmentConstants.SubmissionStatus.IN_PROGRESS, subStatus);
            Assert.assertFalse(submission.getSubmitted());

            // A grader should see additional info before about the status
            String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(submission.getAssignment()).reckon().getReference();
            when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentReference)).thenReturn(true);
            status = assignmentService.getSubmissionStatus(submission.getId(), true);
            Assert.assertEquals("Ungraded - In progress", status);

            String reference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
            when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
            when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentReference)).thenReturn(false);
            submission.setSubmitted(true);
            submission.setUserSubmission(true);
            submission.setDateSubmitted(Instant.now());
            submission.setSubmittedText("submittedText");
            assignmentService.updateSubmission(submission);
            status = assignmentService.getSubmissionStatus(submission.getId(), true);
            Assert.assertEquals("Submitted " + assignmentService.getUsersLocalDateTimeString(submission.getDateSubmitted()), status);
            String statusWithDate = assignmentService.getSubmissionStatus(submission.getId(), false);
            Assert.assertEquals("Submitted " + submission.getDateSubmitted(), statusWithDate);
            subStatus = assignmentService.getSubmissionCanonicalStatus(submission, false);
            Assert.assertEquals(AssignmentConstants.SubmissionStatus.SUBMITTED, subStatus);

        } catch (Exception e) {
            Assert.fail("Could not create/update submission\n" + e.toString());
        }
    }

    @Test
    public void gradeDisplay() {
        for(Locale locale : Arrays.asList(Locale.ENGLISH, Locale.FRANCE)) {
            Character ds = DecimalFormatSymbols.getInstance(locale).getDecimalSeparator();
            when(formattedText.getDecimalSeparator()).thenReturn(ds.toString());

            Assert.assertEquals("0", assignmentService.getGradeDisplay("0", Assignment.GradeType.SCORE_GRADE_TYPE, null));

            configureScale(10, locale);
            Assert.assertEquals(/*"0.5 or 0,5"*/"0"+ds+"5", assignmentService.getGradeDisplay("5", Assignment.GradeType.SCORE_GRADE_TYPE, 10));
            Assert.assertEquals(/*"10.0 or 10,0"*/"10"+ds+"0", assignmentService.getGradeDisplay("100", Assignment.GradeType.SCORE_GRADE_TYPE, 10));

            configureScale(100, locale);
            Assert.assertEquals(/*"0.05 or 0,05"*/"0"+ds+"05", assignmentService.getGradeDisplay("5", Assignment.GradeType.SCORE_GRADE_TYPE, 100));
            Assert.assertEquals(/*"5.00 or 5,00"*/"5"+ds+"00", assignmentService.getGradeDisplay("500", Assignment.GradeType.SCORE_GRADE_TYPE, 100));
            Assert.assertEquals(/*"100.00 or 100,0"*/"100"+ds+"00", assignmentService.getGradeDisplay("10000", Assignment.GradeType.SCORE_GRADE_TYPE, 100));

            configureScale(1000, locale);
            Assert.assertEquals(/*"0.005 or 0,005"*/"0"+ds+"005", assignmentService.getGradeDisplay("5", Assignment.GradeType.SCORE_GRADE_TYPE, 1000));
            Assert.assertEquals(/*"50.000 or 50,000"*/"50"+ds+"000", assignmentService.getGradeDisplay("50000", Assignment.GradeType.SCORE_GRADE_TYPE, 1000));

            Assert.assertEquals("0" + ds + "00", assignmentService.getGradeDisplay("Pass", Assignment.GradeType.SCORE_GRADE_TYPE, 100));
        }

        Assert.assertEquals("", assignmentService.getGradeDisplay("", Assignment.GradeType.UNGRADED_GRADE_TYPE, null));
        Assert.assertEquals("No Grade", assignmentService.getGradeDisplay("gen.nograd", Assignment.GradeType.UNGRADED_GRADE_TYPE, null));

        Assert.assertEquals("Pass", assignmentService.getGradeDisplay("pass", Assignment.GradeType.PASS_FAIL_GRADE_TYPE, null));
        Assert.assertEquals("Fail", assignmentService.getGradeDisplay("fail", Assignment.GradeType.PASS_FAIL_GRADE_TYPE, null));
        Assert.assertEquals("", assignmentService.getGradeDisplay("any", Assignment.GradeType.PASS_FAIL_GRADE_TYPE, null));

        Assert.assertEquals("", assignmentService.getGradeDisplay("any", Assignment.GradeType.CHECK_GRADE_TYPE, null));
        Assert.assertEquals("Checked", assignmentService.getGradeDisplay("checked", Assignment.GradeType.CHECK_GRADE_TYPE, null));

        Assert.assertEquals("", assignmentService.getGradeDisplay("", Assignment.GradeType.GRADE_TYPE_NONE, null));
        Assert.assertEquals("self", assignmentService.getGradeDisplay("self", Assignment.GradeType.GRADE_TYPE_NONE, null));
    }

    @Test
    public void peerAssignmentDateTests() {

        // Setup a new Assignment
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        Assert.assertNotNull(assignment);

        // assignment doesnt allow peer assessment
        Assert.assertFalse(assignmentService.isPeerAssessmentOpen(assignment));
        Assert.assertFalse(assignmentService.isPeerAssessmentPending(assignment));
        Assert.assertFalse(assignmentService.isPeerAssessmentClosed(assignment));

        assignment.setAllowPeerAssessment(true);
        Instant now = Instant.now();
        assignment.setCloseDate(now);
        assignment.setPeerAssessmentPeriodDate(now.minus(Duration.ofDays(1)));

        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference())).thenReturn(true);
        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Updating assignment\n" + e.toString());
        }
        // assignment allows peer assessment, close date and peer period past
        Assert.assertFalse(assignmentService.isPeerAssessmentOpen(assignment));
        Assert.assertFalse(assignmentService.isPeerAssessmentPending(assignment));
        Assert.assertTrue(assignmentService.isPeerAssessmentClosed(assignment));

        assignment.setCloseDate(now.plus(Duration.ofDays(3)));
        assignment.setPeerAssessmentPeriodDate(now.plus(Duration.ofDays(1)));
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference())).thenReturn(true);
        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Updating assignment\n" + e.toString());
        }
        // close date and peer period in the future
        Assert.assertFalse(assignmentService.isPeerAssessmentOpen(assignment));
        Assert.assertTrue(assignmentService.isPeerAssessmentPending(assignment));
        Assert.assertFalse(assignmentService.isPeerAssessmentClosed(assignment));

        assignment.setCloseDate(now.minus(Duration.ofDays(2)));
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference())).thenReturn(true);
        try {
            assignmentService.updateAssignment(assignment);
        } catch (PermissionException e) {
            Assert.fail("Updating assignment" + e.toString());
        }
        // close date past and peer period in the future
        Assert.assertTrue(assignmentService.isPeerAssessmentOpen(assignment));
        Assert.assertFalse(assignmentService.isPeerAssessmentPending(assignment));
        Assert.assertFalse(assignmentService.isPeerAssessmentClosed(assignment));

    }

    @Test
    public void allowAddSubmissionCheckGroups() {
        String context = UUID.randomUUID().toString();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        Assignment assignment = createNewAssignment(context);
        // permissions
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, contextReference)).thenReturn(false);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, contextReference)).thenReturn(false);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, "/site/" + context)).thenReturn(true);
        when(siteService.siteReference(context)).thenReturn(siteReference);

        // test with no groups
        Assert.assertTrue(assignmentService.allowAddSubmissionCheckGroups(assignment));

        // test with a groups
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        String groupA = UUID.randomUUID().toString();
        String groupB = UUID.randomUUID().toString();
        String groupRefA = "/site/" + context + "/group/" + groupA;
        String groupRefB = "/site/" + context + "/group/" + groupB;

        // group A is allowed
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, groupRefA)).thenReturn(true);
        assignment.getGroups().add(groupRefA);
        Assert.assertTrue(assignmentService.allowAddSubmissionCheckGroups(assignment));

        // group B is not allowed
        assignment.getGroups().clear();
        assignment.getGroups().add(groupRefB);
        Assert.assertFalse(assignmentService.allowAddSubmissionCheckGroups(assignment));

        // give group B asn.all.groups and should be allowed now
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ALL_GROUPS, siteReference)).thenReturn(true);
        Assert.assertTrue(assignmentService.allowAddSubmissionCheckGroups(assignment));
    }

    @Test
    public void getGroupsAllowAddAssignmentWithoutCurrentUserReturnsNoGroups() throws Exception {
        String context = UUID.randomUUID().toString();
        String siteReference = "/site/" + context;
        Site site = mock(Site.class);
        Group group = mock(Group.class);

        when(siteService.getSite(context)).thenReturn(site);
        when(siteService.siteReference(context)).thenReturn(siteReference);
        when(site.getGroups()).thenReturn(Collections.singleton(group));
        when(sessionManager.getCurrentSessionUserId()).thenReturn(null);

        Collection<Group> groups = assignmentService.getGroupsAllowAddAssignment(context, null);

        Assert.assertTrue(groups.isEmpty());
        Mockito.verify(securityService, Mockito.never()).unlock(Mockito.isNull(String.class),
                eq(AssignmentServiceConstants.SECURE_ALL_GROUPS), eq(siteReference));
    }

    @Test
    public void addingSubmissionDoesNotReloadExistingSubmissionGraph() throws Exception {
        Assignment assignment = createNewAssignment(UUID.randomUUID().toString());
        List<User> users = configurePlaceholderUsers(assignment, 2);
        assignmentService.addSubmission(assignment.getId(), users.get(0).getId());
        sessionFactory.getCurrentSession().flush();
        org.hibernate.stat.Statistics statistics = sessionFactory.getStatistics();
        boolean statisticsEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        long loadsBefore = statistics.getEntityLoadCount();
        try {
            Assert.assertNotNull(assignmentService.addSubmission(assignment.getId(), users.get(1).getId()));
            Assert.assertEquals("Adding a submission must not refresh the existing graph", loadsBefore, statistics.getEntityLoadCount());
        } finally {
            statistics.setStatisticsEnabled(statisticsEnabled);
        }
    }

    @Test
    public void placeholderCreationPreservesExistingWork() throws Exception {
        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "2");
        assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, "1795000000000");
        List<User> users = configurePlaceholderUsers(assignment, 3);
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        AssignmentSubmission existing = assignmentService.addSubmission(assignment.getId(), users.get(0).getId());
        assertSubmitterSetStable(existing);
        existing.setSubmittedText("Student work");
        existing.setFeedbackComment("Saved feedback");
        existing.setGrade("0");
        existing.setUserSubmission(true);
        String existingId = existing.getId();
        sessionFactory.getCurrentSession().flush();
        sessionFactory.getCurrentSession().clear();

        Mockito.clearInvocations(eventTrackingService);
        Map<User, AssignmentSubmission> submissions = assignmentService.getSubmitterMap("true", null, "student", reference, context);
        submissions.values().forEach(this::assertSubmitterSetStable);
        sessionFactory.getCurrentSession().flush();

        verify(eventTrackingService, Mockito.times(users.size() - 1))
                .newEvent(eq(AssignmentConstants.EVENT_ADD_ASSIGNMENT_SUBMISSION), anyString(), eq(true));
        Assert.assertEquals(users.size(), submissions.size());
        AssignmentSubmission preserved = submissions.get(users.get(0));
        Assert.assertEquals(existingId, preserved.getId());
        Assert.assertEquals("Student work", preserved.getSubmittedText());
        Assert.assertEquals("Saved feedback", preserved.getFeedbackComment());
        Assert.assertEquals("0", preserved.getGrade());
        Assert.assertTrue(preserved.getUserSubmission());
        for (User user : users.subList(1, users.size())) {
            AssignmentSubmission placeholder = submissions.get(user);
            Assert.assertTrue(placeholder.getSubmitted());
            Assert.assertFalse(placeholder.getUserSubmission());
            Assert.assertEquals("2", placeholder.getProperties().get(AssignmentConstants.ALLOW_RESUBMIT_NUMBER));
            Assert.assertEquals("1795000000000", placeholder.getProperties().get(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME));
        }

        sessionFactory.getCurrentSession().clear();
        Map<User, AssignmentSubmission> reopened = assignmentService.getSubmitterMap("true", null, "student", reference, context);
        reopened.values().forEach(this::assertSubmitterSetStable);
        Assert.assertEquals(submissions.values().stream().map(AssignmentSubmission::getId).collect(Collectors.toSet()),
                reopened.values().stream().map(AssignmentSubmission::getId).collect(Collectors.toSet()));
    }

    @Test
    public void placeholderPreservesOptionalResubmissionCloseTime() throws Exception {
        for (Instant closeDate : Arrays.asList(null, Instant.parse("2026-12-01T12:00:00Z"))) {
            for (String resubmitClose : List.of("", " ", "1795000000000")) {
                Assignment assignment = createNewAssignment(UUID.randomUUID().toString());
                assignment.setCloseDate(closeDate);
                assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "-1");
                assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, resubmitClose);
                configurePlaceholderUsers(assignment, 1);
                String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
                assignmentService.getSubmitterMap("true", null, "student", reference, assignment.getContext());
                sessionFactory.getCurrentSession().flush();
                sessionFactory.getCurrentSession().clear();

                AssignmentSubmission placeholder = assignmentService.getSubmitterMap("true", null, "student", reference, assignment.getContext())
                        .values().iterator().next();
                String expected = resubmitClose.isBlank() ? (closeDate == null ? null : String.valueOf(closeDate.toEpochMilli())) : resubmitClose;
                Assert.assertEquals(expected, placeholder.getProperties().get(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME));
                Assert.assertEquals(expected != null, placeholder.getProperties().containsKey(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME));
                Assert.assertEquals("-1", placeholder.getProperties().get(AssignmentConstants.ALLOW_RESUBMIT_NUMBER));
            }
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void placeholdersCommitWhenOneCreationEventFails() throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        Assignment assignment = transaction.execute(status -> createNewAssignment(UUID.randomUUID().toString()));
        configurePlaceholderUsers(assignment, 3);
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_REMOVE_ASSIGNMENT, reference)).thenReturn(true);
        Mockito.clearInvocations(eventTrackingService);
        Mockito.doThrow(new IllegalStateException("Event transport unavailable")).doNothing()
                .when(eventTrackingService).post(Mockito.nullable(Event.class));
        try {
            Map<User, AssignmentSubmission> submissions = assignmentService.getSubmitterMap("true", null, "student", reference, assignment.getContext());
            Assert.assertEquals(3, submissions.size());
            verify(eventTrackingService, Mockito.times(3)).post(Mockito.nullable(Event.class));

            // A second service call starts a new transaction and verifies the placeholders committed.
            Map<User, AssignmentSubmission> reopened = assignmentService.getSubmitterMap("true", null, "student", reference, assignment.getContext());
            Assert.assertEquals(submissions.values().stream().map(AssignmentSubmission::getId).collect(Collectors.toSet()),
                    reopened.values().stream().map(AssignmentSubmission::getId).collect(Collectors.toSet()));
            verify(eventTrackingService, Mockito.times(3)).post(Mockito.nullable(Event.class));
        } finally {
            Mockito.doNothing().when(eventTrackingService).post(Mockito.nullable(Event.class));
            assignmentService.deleteAssignmentAndAllReferences(assignment);
        }
    }

    @Test
    public void placeholdersShareOneGroupSubmissionAndCreationEvent() throws Exception {
        Assignment assignment = createNewAssignment(UUID.randomUUID().toString());
        List<User> users = configurePlaceholderUsers(assignment, 2);
        Site site = siteService.getSite(assignment.getContext());
        String groupId = UUID.randomUUID().toString();
        String groupReference = "/site/" + assignment.getContext() + "/group/" + groupId;
        Group group = mock(Group.class);
        when(group.getId()).thenReturn(groupId);
        when(group.getReference()).thenReturn(groupReference);
        Set<Member> members = users.stream().map(user -> buildGroupMember(user.getId())).collect(Collectors.toSet());
        when(group.getMembers()).thenReturn(members);
        when(site.getGroup(groupId)).thenReturn(group);
        for (User user : users) {
            when(site.getGroupsWithMember(user.getId())).thenReturn(List.of(group));
        }
        assignment.setIsGroup(true);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.getGroups().add(groupReference);
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
        Mockito.clearInvocations(eventTrackingService);

        Map<User, AssignmentSubmission> submissions = assignmentService.getSubmitterMap("true", null, "student", reference, assignment.getContext());
        submissions.values().forEach(this::assertSubmitterSetStable);
        sessionFactory.getCurrentSession().flush();
        Assert.assertEquals(2, submissions.size());
        Assert.assertSame(submissions.get(users.get(0)), submissions.get(users.get(1)));
        Assert.assertEquals(1, assignment.getSubmissions().size());
        Assert.assertEquals(2, submissions.get(users.get(0)).getSubmitters().size());
        verify(eventTrackingService).newEvent(eq(AssignmentConstants.EVENT_ADD_ASSIGNMENT_SUBMISSION), anyString(), eq(true));
    }

    private void assertSubmitterSetStable(AssignmentSubmission submission) {
        for (AssignmentSubmissionSubmitter member : List.copyOf(submission.getSubmitters())) {
            Assert.assertTrue(submission.getSubmitters().contains(member));
            Assert.assertTrue(submission.getSubmitters().remove(member));
            Assert.assertTrue(submission.getSubmitters().add(member));
        }
    }

    @Test
    public void groupPlaceholderPreservesOpenEndedResubmissionsWhenCreationEventFails() throws Exception {
        Assignment assignment = createPublishedGroupAssignment();
        String groupReference = assignment.getGroups().iterator().next();
        String groupId = groupReference.substring(groupReference.lastIndexOf('/') + 1);
        Site site = siteService.getSite(assignment.getContext());
        Group group = site.getGroup(groupReference);
        when(group.getId()).thenReturn(groupId);
        Member member = buildGroupMember(UUID.randomUUID().toString());
        when(group.getMembers()).thenReturn(Set.of(member));
        when(site.getGroup(groupId)).thenReturn(group);
        assignment.setCloseDate(null);
        assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, "-1");
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);

        Mockito.doThrow(new IllegalStateException("Event transport unavailable"))
                .when(eventTrackingService).post(Mockito.nullable(Event.class));
        try {
            Assert.assertEquals(1, assignmentService.getSubmitterGroupList("false", groupId, null, assignment.getId(), assignment.getContext()).size());
        } finally {
            Mockito.doNothing().when(eventTrackingService).post(Mockito.nullable(Event.class));
        }
        sessionFactory.getCurrentSession().flush();
        sessionFactory.getCurrentSession().clear();
        AssignmentSubmission submission = assignmentService.getAssignment(assignment.getId()).getSubmissions().iterator().next();
        Assert.assertNotNull("Group placeholder creation must complete despite the event failure", submission.getDateModified());
        Assert.assertTrue(submission.getSubmitted());
        Assert.assertFalse(submission.getUserSubmission());
        Assert.assertEquals("-1", submission.getProperties().get(AssignmentConstants.ALLOW_RESUBMIT_NUMBER));
        Assert.assertFalse(submission.getProperties().containsKey(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME));
    }

    private List<User> configurePlaceholderUsers(Assignment assignment, int count) throws Exception {
        String context = assignment.getContext();
        String reference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String submissionReference = AssignmentReferenceReckoner.reckoner().context(context).subtype("s").reckon().getReference();
        Site site = mock(Site.class);
        when(siteService.getSite(context)).thenReturn(site);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);
        List<User> users = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String id = UUID.randomUUID().toString();
            User user = mock(User.class);
            when(user.getId()).thenReturn(id);
            when(user.getSortName()).thenReturn("student " + i);
            when(site.getMember(id)).thenReturn(mock(Member.class));
            users.add(user);
        }
        when(securityService.unlockUsers(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, reference)).thenReturn(users);
        return users;
    }

    @Test
    public void countSubmissions() {
        String context = UUID.randomUUID().toString();
        List<String> submitterIds = Collections.nCopies(10,1).stream().map(i -> UUID.randomUUID().toString()).collect(Collectors.toList());
        List<User> submitterUsers = submitterIds.stream().map(id -> {
            User user = mock(User.class);
            when(user.getId()).thenReturn(id);
            return user;
        }).collect(Collectors.toList());
        Assignment assignment = createNewAssignment(context);
        String addSubmissionReference = AssignmentReferenceReckoner.reckoner().context(context).subtype("s").reckon().getReference();
        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlockUsers(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, assignmentReference)).thenReturn(submitterUsers);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, addSubmissionReference)).thenReturn(true);

        final Site site = mock(Site.class);
        try {
            when(siteService.getSite(context)).thenReturn(site);
        } catch (Exception e) {
            Assert.fail("Could not get site\n" + e.toString());
        }

        submitterIds.forEach(id -> {
            try {
                when(site.getGroup(id)).thenReturn(mock(Group.class));
                when(site.getMember(id)).thenReturn(mock(Member.class));
                AssignmentSubmission submission = assignmentService.addSubmission(assignment.getId(), id);
                String reference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
                when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
                when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
            } catch (Exception e) {
                Assert.fail("Could not create submission\n" + e.toString());
            }
        });

        Assert.assertThat(assignment.getSubmissions().size(), is(10)); // ensure we have 10 submissions created

        int count = assignmentService.countSubmissions(assignmentReference, false);
        Assert.assertThat(count, is(0)); // currently none of the submissions are submitted should be 0

        // submit 5 submissions
        assignment.getSubmissions().stream().limit(5).forEach(s -> {
            s.setSubmitted(true);
            s.setDateSubmitted(Instant.now());
            s.setUserSubmission(true);
            try {
                assignmentService.updateSubmission(s);
            } catch (Exception e) {
                Assert.fail("Could not update submission\n" + e.toString());
            }
        });

        int countSubmitted = assignmentService.countSubmissions(assignmentReference, false);
        Assert.assertThat(countSubmitted, is(5)); // should have 5 submissions submitted

        // grade 2 submitted submissions
        assignment.getSubmissions().stream().filter(AssignmentSubmission::getSubmitted).limit(2).forEach(s -> {
            s.setGrade("1000");
            s.setGraded(true);
            try {
                assignmentService.updateSubmission(s);
            } catch (Exception e) {
                Assert.fail("Could not update submission\n" + e.toString());
            }
        });

        int countGraded = assignmentService.countSubmissions(assignmentReference, true);
        Assert.assertThat(countGraded, is(2)); // should have 2 submissions graded

        when(securityService.unlockUsers(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, assignmentReference)).thenReturn(new ArrayList<>());
        int countNoUsers = assignmentService.countSubmissions(assignmentReference, false);
        Assert.assertThat(countNoUsers, is(0)); // should have 0 submissions submitted
    }

    @Test
    public void getSubmissionsForAssignmentIds() throws Exception {
        String context = UUID.randomUUID().toString();
        String submitterOne = UUID.randomUUID().toString();
        String submitterTwo = UUID.randomUUID().toString();
        Assignment homework = createNewAssignment(context);
        Assignment essay = createNewAssignment(context);
        AssignmentSubmission homeworkOne = createNewSubmission(context, submitterOne, homework);
        AssignmentSubmission homeworkTwo = createNewSubmission(context, submitterTwo, homework);
        AssignmentSubmission essayOne = createNewSubmission(context, submitterOne, essay);

        Assert.assertTrue(assignmentService.getSubmissions(Collections.emptyList()).isEmpty());
        Assert.assertTrue(assignmentService.getSubmissions((Collection<String>) null).isEmpty());
        Assert.assertTrue(assignmentService.getSubmissions(Arrays.asList("", "  ")).isEmpty());

        Map<String, Set<AssignmentSubmission>> byAssignment = assignmentService.getSubmissions(
                Arrays.asList(homework.getId(), essay.getId(), "missing-assignment-id", "", homework.getId()));

        Assert.assertEquals(3, byAssignment.size());
        Assert.assertThat(byAssignment.get(homework.getId()).size(), is(2));
        Assert.assertThat(byAssignment.get(essay.getId()).size(), is(1));
        Assert.assertTrue(byAssignment.get("missing-assignment-id").isEmpty());
        Assert.assertTrue(byAssignment.get(homework.getId()).contains(homeworkOne));
        Assert.assertTrue(byAssignment.get(homework.getId()).contains(homeworkTwo));
        Assert.assertTrue(byAssignment.get(essay.getId()).contains(essayOne));
        Assert.assertFalse(byAssignment.containsKey(""));

        AssignmentSubmission loaded = byAssignment.get(homework.getId()).iterator().next();
        Assert.assertNotNull(loaded.getAssignment());
        Assert.assertEquals(homework.getId(), loaded.getAssignment().getId());
        Assert.assertFalse(loaded.getSubmitters().isEmpty());
    }

    @Test
    public void gradeUpdateFromGradebook() {
        // the assignment references the gradebook item by its id, and the item has an ordinary title
        AssignmentSubmission updated = gradeThroughGradebook(true, "Item 1", "25.0");
        Assert.assertEquals(Boolean.TRUE, updated.getGraded());
        Assert.assertEquals("2500", updated.getGrade());
    }

    @Test
    public void gradeUpdateFromGradebookWithTitleLink() {
        // older data references the gradebook item by its title
        AssignmentSubmission updated = gradeThroughGradebook(false, "Item 1", "25.0");
        Assert.assertEquals(Boolean.TRUE, updated.getGraded());
        Assert.assertEquals("2500", updated.getGrade());
    }

    @Test
    public void gradeUpdateFromGradebookWithDecimalScore() {
        AssignmentSubmission updated = gradeThroughGradebook(true, "Item 1", "8.5");
        Assert.assertEquals(Boolean.TRUE, updated.getGraded());
        Assert.assertEquals("850", updated.getGrade());
    }

    @Test
    public void gradeUpdateFromGradebookWithGroupGradebooks() {
        // gradebookng.multipleGroupInstances: the link lists one item per group gradebook
        AssignmentSubmission updated = gradeThroughGradebook(true, "Item 1", "25.0", true);
        Assert.assertEquals(Boolean.TRUE, updated.getGraded());
        Assert.assertEquals("2500", updated.getGrade());
    }

    @Test
    public void titleLinkIgnoredWithGroupGradebooks() {
        // with group gradebooks a title can't identify which group's item it means
        AssignmentSubmission updated = gradeThroughGradebook(false, "Item 1", "25.0", true);
        Assert.assertNotEquals(Boolean.TRUE, updated.getGraded());
        Assert.assertNull(updated.getGrade());
    }

    @Test
    public void groupGradeRemovalDoesNotFallBackToGroupGrade() {
        // group grade 800, student A overrides with 900, student B inherits 800; A's score is removed in Gradebook
        AssignmentSubmission updated = gradeGroupThroughGradebook("800", "900", null, null, true);
        Assert.assertEquals("", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_A));
        Assert.assertTrue(assignmentService.isSubmitterGradeCleared(updated, GROUP_STUDENT_A));
        Assert.assertEquals("8.00", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_B));
        // B still inherits the shared grade rather than getting a copy of it as an override
        Assert.assertFalse(assignmentService.isGradeOverridden(updated, GROUP_STUDENT_B));
        Assert.assertEquals("800", updated.getGrade());
        Assert.assertEquals(Boolean.TRUE, updated.getGraded()); // B still has a grade
        Assert.assertEquals(GROUP_PREVIOUS_GRADER, updated.getGradedBy());
        // B's grade still counts: graders see it as graded and bulk release includes it
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.GRADED, assignmentService.getSubmissionCanonicalStatus(updated, true));
        Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(updated));
    }

    @Test
    public void groupMemberGradesCountForStatusAndRelease() throws Exception {
        AssignmentSubmission submission = createNewGroupSubmission(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                Set.of(GROUP_STUDENT_A, GROUP_STUDENT_B));
        submission.getAssignment().setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);

        // no shared grade, no member grades: nothing to release
        submission.setGrade(null);
        submission.setGraded(false);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.UNGRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));

        // only one member has a grade of their own
        submission.getSubmitters().stream()
                .filter(s -> GROUP_STUDENT_B.equals(s.getSubmitter()))
                .forEach(s -> s.setGrade("800"));
        submission.setGraded(true);
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.GRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(submission));
    }

    @Test
    public void groupGradeRemovalOfInheritingMemberKeepsOthersInheriting() {
        // group grade 800, both members inherit it; A's score is removed in Gradebook
        AssignmentSubmission updated = gradeGroupThroughGradebook("800", null, null, null, true);
        Assert.assertEquals("", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_A));
        Assert.assertEquals("8.00", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_B));
        Assert.assertFalse(assignmentService.isGradeOverridden(updated, GROUP_STUDENT_B));
        Assert.assertEquals(Boolean.TRUE, updated.getGraded());
        // the removal is recorded against the item it was removed from
        String itemId = updated.getAssignment().getProperties().get(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT);
        Assert.assertEquals(itemId, updated.getProperties().get(AssignmentConstants.PROP_SUBMISSION_SUBMITTER_GRADE_CLEARED + GROUP_STUDENT_A));
    }

    @Test
    public void groupScoreForClearedMemberRestoresTheirGrade() {
        // A was cleared earlier; a new Gradebook score gives A a grade again
        AssignmentSubmission updated = gradeGroupThroughGradebook("800", null, null, "9.0", true,
                submission -> submission.getProperties().put(AssignmentConstants.PROP_SUBMISSION_SUBMITTER_GRADE_CLEARED + GROUP_STUDENT_A, "true"));
        Assert.assertEquals("9.00", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_A));
        Assert.assertFalse(assignmentService.isSubmitterGradeCleared(updated, GROUP_STUDENT_A));
        Assert.assertFalse(updated.getProperties().containsKey(AssignmentConstants.PROP_SUBMISSION_SUBMITTER_GRADE_CLEARED + GROUP_STUDENT_A));
    }

    @Test
    public void groupGradebookScoreIgnoresTheStudentsOtherGroupSubmission() {
        // A is in two groups on the assignment and the other group's submission is the newer one. The score belongs to
        // the Gradebook item's group, so only that group's submission changes; a lookup by student would pick the other.
        String[] otherSubmissionId = new String[1];
        AssignmentSubmission updated = gradeGroupThroughGradebook(null, null, null, "9.0", true, submission -> {
            Assignment assignment = submission.getAssignment();
            String otherGroup = UUID.randomUUID().toString();
            assignment.getGroups().add("/site/" + assignment.getContext() + "/group/" + otherGroup);
            AssignmentSubmission other = new AssignmentSubmission();
            other.setAssignment(assignment);
            other.setGroupId(otherGroup);
            other.setDateCreated(Instant.now());
            other.setDateModified(Instant.now().plusSeconds(60));
            AssignmentSubmissionSubmitter member = new AssignmentSubmissionSubmitter();
            member.setSubmitter(GROUP_STUDENT_A);
            member.setSubmission(other);
            other.getSubmitters().add(member);
            sessionFactory.getCurrentSession().persist(other);
            otherSubmissionId[0] = other.getId();
        });
        Assert.assertEquals("9.00", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_A));

        sessionFactory.getCurrentSession().flush();
        sessionFactory.getCurrentSession().clear();
        AssignmentSubmission other = sessionFactory.getCurrentSession().get(AssignmentSubmission.class, otherSubmissionId[0]);
        Assert.assertNotEquals(Boolean.TRUE, other.getGraded());
        Assert.assertTrue(other.getSubmitters().stream().allMatch(s -> s.getGrade() == null));
    }

    @Test
    public void groupMemberGradesFromPreviousAttemptAreNotReleased() throws Exception {
        // a resubmission clears the shared grade and the graded flag but leaves members' grades from the previous attempt
        AssignmentSubmission submission = createNewGroupSubmission(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                Set.of(GROUP_STUDENT_A, GROUP_STUDENT_B));
        submission.getAssignment().setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        submission.setGrade(null);
        submission.setGraded(false);
        submission.setGradeReleased(false);
        submission.getSubmitters().forEach(s -> s.setGrade("800"));
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));
        Assert.assertNotEquals(AssignmentConstants.SubmissionStatus.GRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));
    }

    @Test
    public void newAttemptClearsMemberGradesAndClearMarkers() throws Exception {
        char ds = DecimalFormatSymbols.getInstance(Locale.ENGLISH).getDecimalSeparator();
        when(formattedText.getDecimalSeparator()).thenReturn(Character.toString(ds));
        configureScale(100, Locale.ENGLISH);
        AssignmentSubmission submission = createNewGroupSubmission(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                Set.of(GROUP_STUDENT_A, GROUP_STUDENT_B));
        submission.getAssignment().setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        submission.getAssignment().setScaleFactor(assignmentService.getScaleFactor());
        submission.setGrade("800");
        submission.setGraded(true);
        submission.setGradeReleased(true);
        submission.getSubmitters().stream().filter(s -> GROUP_STUDENT_B.equals(s.getSubmitter())).forEach(s -> s.setGrade("900"));
        submission.getProperties().put(AssignmentConstants.PROP_SUBMISSION_SUBMITTER_GRADE_CLEARED + GROUP_STUDENT_A, "true");

        assignmentService.resetGradesForNewAttempt(submission);

        Assert.assertNull(submission.getGrade());
        Assert.assertFalse(submission.getGraded());
        Assert.assertFalse(submission.getGradeReleased());
        Assert.assertTrue(submission.getSubmitters().stream().allMatch(s -> s.getGrade() == null));
        Assert.assertFalse(assignmentService.isSubmitterGradeCleared(submission, GROUP_STUDENT_A));
        Assert.assertFalse(assignmentService.isSubmissionEligibleForRelease(submission));

        // the new attempt is graded with a shared grade only: both members get it
        submission.setGrade("700");
        submission.setGraded(true);
        Assert.assertEquals("7.00", assignmentService.getGradeForSubmitter(submission, GROUP_STUDENT_A));
        Assert.assertEquals("7.00", assignmentService.getGradeForSubmitter(submission, GROUP_STUDENT_B));

        // a fresh member grade on its own still makes the new attempt releasable
        submission.setGrade(null);
        submission.getSubmitters().stream().filter(s -> GROUP_STUDENT_B.equals(s.getSubmitter())).forEach(s -> s.setGrade("650"));
        Assert.assertTrue(assignmentService.isSubmissionEligibleForRelease(submission));
    }

    @Test
    public void removedGradebookScoreLeavesNoSubmissionForAStudentWhoNeverSubmitted() throws Exception {
        char ds = DecimalFormatSymbols.getInstance(Locale.ENGLISH).getDecimalSeparator();
        when(formattedText.getDecimalSeparator()).thenReturn(Character.toString(ds));
        configureScale(100, Locale.ENGLISH);

        String context = UUID.randomUUID().toString();
        String studentId = UUID.randomUUID().toString();
        String instructorId = UUID.randomUUID().toString();
        Long itemId = Math.abs(new Random().nextInt()) + 1L;

        // an assignment linked to a Gradebook item; the student has no submission at all
        Assignment assignment = createNewAssignment(context);
        assignment.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, itemId.toString());
        assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        assignment.setScaleFactor(assignmentService.getScaleFactor());
        String assignmentRef = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentRef)).thenReturn(true);
        Site site = mock(Site.class);
        when(site.getMember(studentId)).thenReturn(mock(Member.class));
        when(siteService.getSite(context)).thenReturn(site);
        User student = mock(User.class);
        when(student.getId()).thenReturn(studentId);
        when(userDirectoryService.getUser(studentId)).thenReturn(student);

        org.sakaiproject.grading.api.Assignment gradebookItem = new org.sakaiproject.grading.api.Assignment();
        gradebookItem.setId(itemId);
        gradebookItem.setName("Item 1");
        gradebookItem.setContext(context);
        gradebookItem.setPoints(10D);
        when(gradingService.getAssignmentById(context, itemId)).thenReturn(gradebookItem);
        GradeDefinition score = new GradeDefinition();
        score.setGradeEntryType(GradingConstants.GRADE_TYPE_POINTS);
        score.setGraderUid(instructorId);
        when(gradingService.getGradeDefinitionForStudentForItem(context, context, itemId, studentId)).thenReturn(score);

        // the instructor scores the student in Gradebook by mistake
        score.setGrade("8.0");
        copyScoreFromGradebook(context, context, itemId, studentId, instructorId);
        AssignmentSubmission submission = findOnlySubmission(assignment.getId());
        Assert.assertEquals("800", submission.getGrade());
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.GRADED, assignmentService.getSubmissionCanonicalStatus(submission, true));
        // the next sync finds this submission, which needs the grader to be able to see it
        String submissionRef = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionRef)).thenReturn(true);

        // ... then empties the cell: the student is back to having no submission
        score.setGrade(null);
        copyScoreFromGradebook(context, context, itemId, studentId, instructorId);
        submission = findOnlySubmission(assignment.getId());
        Assert.assertNull(submission.getGrade());
        Assert.assertFalse(submission.getUserSubmission());
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.NO_SUBMISSION, assignmentService.getSubmissionCanonicalStatus(submission, true));
        Assert.assertEquals(AssignmentConstants.SubmissionStatus.NOT_STARTED, assignmentService.getSubmissionCanonicalStatus(submission, false));
    }

    private AssignmentSubmission findOnlySubmission(String assignmentId) {
        sessionFactory.getCurrentSession().flush();
        return sessionFactory.getCurrentSession()
                .createQuery("from AssignmentSubmission s where s.assignment.id = :id", AssignmentSubmission.class)
                .setParameter("id", assignmentId)
                .getSingleResult();
    }

    @Test
    public void gradebookScoreTooLargeForAssignmentsIsNotCopied() {
        // 30,000,000 points at scale factor 100 doesn't fit the integer Assignments stores
        AssignmentSubmission updated = gradeThroughGradebook(true, "Item 1", "30000000", false);
        Assert.assertNotEquals(Boolean.TRUE, updated.getGraded());
        Assert.assertNull(updated.getGrade());
    }

    @Test
    public void gradebookScoreSyncSendsNoReleaseNotification() {
        // the submission was already returned with its grade released; syncing a new score must not release it again
        AssignmentSubmission updated = gradeThroughGradebook(true, "Item 1", "8.0", false, submission -> {
            submission.setGrade("500");
            submission.setGraded(true);
            submission.setGradeReleased(true);
            submission.setReturned(true);
            submission.setDateReturned(Instant.now());
        });
        Assert.assertEquals("800", updated.getGrade());
        verify(eventTrackingService, Mockito.never()).newEvent(eq(AssignmentConstants.EVENT_GRADE_ASSIGNMENT_SUBMISSION),
                anyString(), org.mockito.ArgumentMatchers.isNull(), eq(true), eq(NotificationService.NOTI_NONE), eq(true));
        verify(eventTrackingService, Mockito.never()).newEvent(eq(AssignmentConstants.EVENT_SUBMIT_ASSIGNMENT_SUBMISSION),
                anyString(), org.mockito.ArgumentMatchers.isNull(), eq(true), eq(NotificationService.NOTI_OPTIONAL),
                org.mockito.ArgumentMatchers.any(org.sakaiproject.event.api.LearningResourceStoreService.LRS_Statement.class));
    }

    @Test
    public void groupGradeRemovalKeepsSharedStateWhileOthersRemainGraded() {
        // no group grade, both members have their own grades; A's score is removed in Gradebook
        AssignmentSubmission updated = gradeGroupThroughGradebook(null, "900", "700", null, true);
        Assert.assertEquals("", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_A));
        Assert.assertEquals("7.00", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_B));
        Assert.assertEquals(Boolean.TRUE, updated.getGraded());
        Assert.assertEquals(GROUP_PREVIOUS_GRADER, updated.getGradedBy());
    }

    @Test
    public void groupGradeRemovalOfLastGradeMarksUngraded() {
        AssignmentSubmission updated = gradeGroupThroughGradebook(null, "900", null, null, true);
        Assert.assertEquals(Boolean.FALSE, updated.getGraded());
        Assert.assertNull(updated.getGradedBy());
    }

    @Test
    public void groupGradebookScoreGoesToTheItemsGroupSubmission() {
        // the gradebook item belongs to the group's own gradebook: its group's submission is updated
        AssignmentSubmission updated = gradeGroupThroughGradebook(null, null, null, "9.0", true);
        Assert.assertEquals("9.00", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_A));
        Assert.assertEquals(Boolean.TRUE, updated.getGraded());
        // credited to whoever recorded the score in Gradebook, not the event's user
        Assert.assertEquals(GROUP_GRADEBOOK_GRADER, updated.getGradedBy());
    }

    @Test
    public void groupGradebookScoreIgnoredForAnotherGroupsSubmission() {
        // the gradebook item belongs to a group the assignment isn't for: no submission is touched
        AssignmentSubmission updated = gradeGroupThroughGradebook(null, null, null, "9.0", false);
        Assert.assertEquals("", assignmentService.getGradeForSubmitter(updated, GROUP_STUDENT_A));
        Assert.assertNotEquals(Boolean.TRUE, updated.getGraded());
    }

    /**
     * Calls the Gradebook score listener as Gradebook does after a save. Production runs the sync in a new transaction
     * because Gradebook's has committed; here it joins the test's transaction so it sees the test's uncommitted data.
     */
    private void copyScoreFromGradebook(String gradebookUid, String siteId, Long itemId, String studentId, String graderId) {
        AssignmentServiceImpl target = AopTestUtils.getUltimateTargetObject(assignmentService);
        target.setScoreSyncTransactionTemplate(new TransactionTemplate(transactionManager));
        // retries are captured, not run on another thread, which couldn't see the test's uncommitted data
        target.setScoreSyncRetryExecutor(scoreSyncRetryExecutor);
        target.onScoresUpdated(gradebookUid, siteId, itemId, Set.of(studentId), graderId);
    }

    private final ScheduledExecutorService scoreSyncRetryExecutor = mock(ScheduledExecutorService.class);

    @Test
    public void failedGradebookScoreCopyIsRetried() {
        // the first read of the score fails, as a lost database connection would; the retry copies it
        java.util.concurrent.atomic.AtomicBoolean failNextRead = new java.util.concurrent.atomic.AtomicBoolean(true);
        AssignmentSubmission updated = gradeThroughGradebook(true, "Item 1", "8.0", false, null, definition -> {
            if (failNextRead.getAndSet(false)) {
                throw new org.springframework.dao.TransientDataAccessResourceException("connection lost");
            }
            return definition;
        });
        Assert.assertNotEquals(Boolean.TRUE, updated.getGraded());

        ArgumentCaptor<Runnable> retry = ArgumentCaptor.forClass(Runnable.class);
        verify(scoreSyncRetryExecutor).schedule(retry.capture(), Mockito.anyLong(), eq(TimeUnit.SECONDS));
        retry.getValue().run();

        updated = findOnlySubmission(updated.getAssignment().getId());
        Assert.assertEquals("800", updated.getGrade());
        Assert.assertEquals(Boolean.TRUE, updated.getGraded());
        // it worked, so nothing more is scheduled
        verify(scoreSyncRetryExecutor, Mockito.times(1)).schedule(Mockito.any(Runnable.class), Mockito.anyLong(), Mockito.any(TimeUnit.class));
    }

    private static final String GROUP_STUDENT_A = "group-student-a";
    private static final String GROUP_STUDENT_B = "group-student-b";
    private static final String GROUP_PREVIOUS_GRADER = "previous-grader";
    private static final String GROUP_GRADEBOOK_GRADER = "gradebook-grader";

    /**
     * Builds a group submission for students A and B with the given group grade and per-student overrides (scaled,
     * e.g. "800"), then fires the Gradebook event for student A with storedPoints (null removes A's score). The item
     * lives in a group gradebook whose uid is the submission's group when itemInAssignmentGroup, else another group.
     */
    private AssignmentSubmission gradeGroupThroughGradebook(String groupGrade, String overrideA, String overrideB,
            String storedPoints, boolean itemInAssignmentGroup) {
        return gradeGroupThroughGradebook(groupGrade, overrideA, overrideB, storedPoints, itemInAssignmentGroup, null);
    }

    /** As above; prepare, when given, changes the group submission before the Gradebook event fires. */
    private AssignmentSubmission gradeGroupThroughGradebook(String groupGrade, String overrideA, String overrideB,
            String storedPoints, boolean itemInAssignmentGroup, java.util.function.Consumer<AssignmentSubmission> prepare) {
        char ds = DecimalFormatSymbols.getInstance(Locale.ENGLISH).getDecimalSeparator();
        when(formattedText.getDecimalSeparator()).thenReturn(Character.toString(ds));
        configureScale(100, Locale.ENGLISH);

        String context = UUID.randomUUID().toString();
        String groupId = UUID.randomUUID().toString();
        String instructorId = UUID.randomUUID().toString();
        Long itemId = Math.abs(new Random().nextInt()) + 1L;
        try {
            AssignmentSubmission submission = createNewGroupSubmission(context, groupId, Set.of(GROUP_STUDENT_A, GROUP_STUDENT_B));
            Assignment assignment = submission.getAssignment();
            assignment.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, itemId.toString());
            assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
            assignment.setScaleFactor(assignmentService.getScaleFactor());

            String assignmentRef = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
            String submissionRef = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionRef)).thenReturn(true);
            when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentRef)).thenReturn(true);

            submission.setGrade(groupGrade);
            submission.getSubmitters().forEach(s -> s.setGrade(GROUP_STUDENT_A.equals(s.getSubmitter()) ? overrideA : overrideB));
            boolean graded = groupGrade != null || overrideA != null || overrideB != null;
            submission.setGraded(graded);
            submission.setGradedBy(graded ? GROUP_PREVIOUS_GRADER : null);
            assignmentService.updateSubmission(submission);

            String gradebookUid = itemInAssignmentGroup ? groupId : UUID.randomUUID().toString();
            when(gradingService.isGradebookGroupEnabled(context)).thenReturn(true);
            org.sakaiproject.grading.api.Assignment gradebookItem = new org.sakaiproject.grading.api.Assignment();
            gradebookItem.setId(itemId);
            gradebookItem.setName("Item 1");
            gradebookItem.setContext(gradebookUid);
            gradebookItem.setPoints(10D);
            when(gradingService.getAssignmentById(context, itemId)).thenReturn(gradebookItem);

            GradeDefinition definition = new GradeDefinition();
            definition.setGrade(storedPoints);
            definition.setGradeEntryType(GradingConstants.GRADE_TYPE_POINTS);
            definition.setGraderUid(GROUP_GRADEBOOK_GRADER); // not the event's user: the grader comes with the score
            when(gradingService.getGradeDefinitionForStudentForItem(gradebookUid, context, itemId, GROUP_STUDENT_A)).thenReturn(definition);

            User mockUser = mock(User.class);
            when(mockUser.getId()).thenReturn(GROUP_STUDENT_A);
            when(userDirectoryService.getUser(GROUP_STUDENT_A)).thenReturn(mockUser);

            if (prepare != null) {
                prepare.accept(submission);
                sessionFactory.getCurrentSession().flush();
            }

            copyScoreFromGradebook(gradebookUid, context, itemId, GROUP_STUDENT_A, instructorId);

            // check what was stored, not the copy cached in the session
            sessionFactory.getCurrentSession().flush();
            sessionFactory.getCurrentSession().clear();
            return assignmentService.getSubmission(submission.getId());
        } catch (Exception e) {
            Assert.fail("Could not grade group submission through gradebook\n" + e);
            return null;
        }
    }

    @Test
    public void gradeRemovedFromGradebook() {
        AssignmentSubmission updated = gradeThroughGradebook(true, "Item 1", null);
        Assert.assertEquals(Boolean.FALSE, updated.getGraded());
        Assert.assertNull(updated.getGrade());
    }

    /**
     * Links a new submission's assignment to a gradebook item (by id or by title), fires the event GradebookNG posts
     * when a score is entered (its second segment is the gradebook's numeric id), and returns the updated submission.
     */
    private AssignmentSubmission gradeThroughGradebook(boolean linkById, String itemTitle, String storedPoints) {
        return gradeThroughGradebook(linkById, itemTitle, storedPoints, false);
    }

    /**
     * With groupGradebooks the site uses gradebookng.multipleGroupInstances: the item lives in a group's gradebook
     * (its uid is not the site id) and the assignment's link lists one item id per group gradebook.
     */
    private AssignmentSubmission gradeThroughGradebook(boolean linkById, String itemTitle, String storedPoints, boolean groupGradebooks) {
        return gradeThroughGradebook(linkById, itemTitle, storedPoints, groupGradebooks, null);
    }

    /** As above; prepare, when given, changes the submission before the Gradebook event fires. */
    private AssignmentSubmission gradeThroughGradebook(boolean linkById, String itemTitle, String storedPoints, boolean groupGradebooks,
            java.util.function.Consumer<AssignmentSubmission> prepare) {
        return gradeThroughGradebook(linkById, itemTitle, storedPoints, groupGradebooks, prepare, null);
    }

    /** As above; readScore, when given, stands in for Gradebook's read of the stored score. */
    private AssignmentSubmission gradeThroughGradebook(boolean linkById, String itemTitle, String storedPoints, boolean groupGradebooks,
            java.util.function.Consumer<AssignmentSubmission> prepare,
            java.util.function.UnaryOperator<GradeDefinition> readScore) {
        char ds = DecimalFormatSymbols.getInstance(Locale.ENGLISH).getDecimalSeparator();
        when(formattedText.getDecimalSeparator()).thenReturn(Character.toString(ds));
        configureScale(100, Locale.ENGLISH);

        String context = UUID.randomUUID().toString();
        String submitterId = UUID.randomUUID().toString();
        String instructorId = UUID.randomUUID().toString();
        Long itemId = Math.abs(new Random().nextInt()) + 1L;
        try {
            AssignmentSubmission newSubmission = createNewSubmission(context, submitterId, null);
            Assignment assignment = newSubmission.getAssignment();
            String link = linkById ? itemId.toString() : itemTitle;
            String gradebookUid = context;
            if (groupGradebooks) {
                gradebookUid = UUID.randomUUID().toString(); // the group's id
                link = linkById ? (itemId + 1) + "," + itemId : itemTitle; // another group's item first
                when(gradingService.isGradebookGroupEnabled(context)).thenReturn(true);
            }
            assignment.getProperties().put(AssignmentConstants.PROP_ASSIGNMENT_ASSOCIATE_GRADEBOOK_ASSIGNMENT, link);
            assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
            assignment.setScaleFactor(assignmentService.getScaleFactor());

            String submissionRef = AssignmentReferenceReckoner.reckoner().submission(newSubmission).reckon().getReference();
            String assignmentRef = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionRef)).thenReturn(true);
            when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentRef)).thenReturn(true);

            org.sakaiproject.grading.api.Assignment gradebookItem = new org.sakaiproject.grading.api.Assignment();
            gradebookItem.setId(itemId);
            gradebookItem.setName(itemTitle);
            gradebookItem.setContext(gradebookUid);
            gradebookItem.setPoints(100D);
            when(gradingService.getAssignmentById(context, itemId)).thenReturn(gradebookItem);

            GradeDefinition definition = new GradeDefinition();
            definition.setGrade(storedPoints);
            definition.setGradeEntryType(GradingConstants.GRADE_TYPE_POINTS);
            definition.setGraderUid(instructorId);
            if (readScore == null) {
                when(gradingService.getGradeDefinitionForStudentForItem(gradebookUid, context, itemId, submitterId)).thenReturn(definition);
            } else {
                when(gradingService.getGradeDefinitionForStudentForItem(gradebookUid, context, itemId, submitterId))
                        .thenAnswer(invocation -> readScore.apply(definition));
            }

            User mockUser = mock(User.class);
            when(mockUser.getId()).thenReturn(submitterId);
            when(userDirectoryService.getUser(submitterId)).thenReturn(mockUser);

            if (storedPoints == null) {
                // start from a graded submission so removing the score has something to clear
                newSubmission.setGrade("1000");
                newSubmission.setGraded(true);
                assignmentService.updateSubmission(newSubmission);
            }
            if (prepare != null) {
                // set up the starting state directly: saving it through the service would run the release path
                prepare.accept(newSubmission);
                sessionFactory.getCurrentSession().flush();
            }
            Mockito.clearInvocations(eventTrackingService);

            copyScoreFromGradebook(gradebookUid, context, itemId, submitterId, instructorId);

            // check what was stored, not the copy cached in the session
            sessionFactory.getCurrentSession().flush();
            sessionFactory.getCurrentSession().clear();
            AssignmentSubmission updated = assignmentService.getSubmission(newSubmission.getId());
            if (storedPoints != null && updated.getGraded()) {
                Assert.assertEquals(instructorId, updated.getGradedBy());
            }
            return updated;
        } catch (Exception e) {
            Assert.fail("Could not grade through gradebook\n" + e);
            return null;
        }
    }

    @Test
    public void mergeAssignmentFromXML() {
        String context = UUID.randomUUID().toString();
        String xml = readResourceToString("/importAssignment.xml");
        Document doc = Xml.readDocument(xml);

        if (doc != null) {
            // Mock everything needed to have permission
            Site siteMock = mock(Site.class);
            Collection<Group> groupCollection = new ArrayList<>();
            Group groupMock = mock(Group.class);
            when(groupMock.getReference()).thenReturn("reference");
            groupCollection.add(groupMock);
            when(siteMock.getGroups()).thenReturn(groupCollection);
            Set<String> references = new HashSet<>();
            references.add("reference");
            when(authzGroupService.getAuthzGroupsIsAllowed(anyString(), anyString(), anyCollection())).thenReturn(references);
            try {
                when(siteService.getSite(context)).thenReturn(siteMock);
            } catch (IdUnusedException e) {
                Assert.fail("Site mock failed");
            }

            when(securityService.unlock("asn.new", "/assignment/a/SITE_ID")).thenReturn(true);
            when(securityService.unlock("asn.revise", "/assignment/a/SITE_ID")).thenReturn(true);
            when(securityService.unlock("asn.read", "/assignment/a/SITE_ID")).thenReturn(true);

            // verify the root element
            Element root = doc.getDocumentElement();
            // the children
            NodeList children = root.getChildNodes();
            int length = children.getLength();

            for (int i = 0; i < length; i++) {
                Node child = children.item(i);
                if (child.getNodeType() != Node.ELEMENT_NODE) continue;

                Element element = (Element) child;
                if ("org.sakaiproject.assignment.api.AssignmentService".equals(element.getTagName())) {
                    assignmentService.merge(context, element, null, null, null, null, null);
                    Assert.assertEquals(1, assignmentService.getAssignmentsForContext(context).size());
                }
            }
        }
    }

    @Test
    public void assignmentsByStudentAppliesSubmitterAndGradingPermissions() throws Exception {
        String context = UUID.randomUUID().toString();
        String siteRef = "/site/" + context;
        String groupRef = siteRef + "/group/assigned";
        String otherGroupRef = siteRef + "/group/other";
        String teachingAssistant = "teaching-assistant";
        User student = mock(User.class);
        User otherStudent = mock(User.class);
        when(student.getId()).thenReturn("student");
        when(otherStudent.getId()).thenReturn("other-student");
        when(userDirectoryService.getOptionalUser("student")).thenReturn(Optional.of(student));
        when(userDirectoryService.getOptionalUser("other-student")).thenReturn(Optional.of(otherStudent));
        Site site = mock(Site.class);
        Group group = mock(Group.class);
        Group otherGroup = mock(Group.class);
        Member studentMember = mock(Member.class);
        Member taMember = mock(Member.class);
        Role studentRole = mock(Role.class);
        Role taRole = mock(Role.class);
        when(studentMember.getUserId()).thenReturn("student");
        when(studentMember.getRole()).thenReturn(studentRole);
        when(taMember.getUserId()).thenReturn(teachingAssistant);
        when(taMember.getRole()).thenReturn(taRole);
        when(studentRole.isAllowed(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION)).thenReturn(true);
        when(siteService.getSite(context)).thenReturn(site);
        when(siteService.siteReference(context)).thenReturn(siteRef);
        when(site.getReference()).thenReturn(siteRef);
        when(site.getUsers()).thenReturn(Set.of("student", "other-student", teachingAssistant));
        when(site.getGroups()).thenReturn(List.of(group, otherGroup));
        when(site.getGroupsWithMember(teachingAssistant)).thenReturn(List.of(group));
        when(group.getReference()).thenReturn(groupRef);
        when(group.getUsers()).thenReturn(Set.of("student", teachingAssistant));
        when(group.getMembers()).thenReturn(Set.of(studentMember, taMember));
        when(otherGroup.getReference()).thenReturn(otherGroupRef);
        when(otherGroup.getUsers()).thenReturn(Set.of("other-student"));
        when(authzGroupService.getUsersIsAllowed(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION,
                List.of(siteRef))).thenReturn(Set.of("student", "other-student"));
        when(serverConfigurationService.getStringList(AssignmentConstants.SAK_PROP_NON_SUBMITTER_PERMISSIONS,
                AssignmentConstants.SAK_PROP_NON_SUBMITTER_PERMISSIONS_DEFAULT)).thenReturn(List.of(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT));

        Assignment siteAssignment = createNewAssignment(context);
        siteAssignment.setDraft(false);
        Assignment groupAssignment = createNewAssignment(context);
        groupAssignment.setDraft(false);
        groupAssignment.setTypeOfAccess(Assignment.Access.GROUP);
        groupAssignment.setGroups(new HashSet<>(Set.of(groupRef)));
        when(sessionManager.getCurrentSessionUserId()).thenReturn(teachingAssistant);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(teachingAssistant),
                eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection())).thenReturn(Set.of(groupRef));
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, groupRef)).thenReturn(true);
        String groupAssignmentRef = AssignmentReferenceReckoner.reckoner().assignment(groupAssignment).reckon().getReference();
        String siteAssignmentRef = AssignmentReferenceReckoner.reckoner().assignment(siteAssignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, groupAssignmentRef)).thenReturn(true);

        Map<User, List<Assignment>> taAssignments = assignmentService.getAssignmentsByStudent(context, AssignmentConstants.ALL);
        Assert.assertEquals(Set.of(student), taAssignments.keySet());
        Assert.assertEquals(List.of(groupAssignment), taAssignments.get(student));
        Assert.assertEquals(taAssignments, assignmentService.getAssignmentsByStudent(context, groupRef));
        Assert.assertTrue(assignmentService.getAssignmentsByStudent(context, otherGroupRef).isEmpty());
        Assert.assertTrue(assignmentService.getAssignmentsByStudent(context, "missing-group").isEmpty());

        groupAssignment.getProperties().put(AssignmentServiceConstants.NEW_ASSIGNMENT_CHECK_ANONYMOUS_GRADING, "true");
        Assert.assertTrue(assignmentService.getAssignmentsByStudent(context, AssignmentConstants.ALL).get(student).isEmpty());
        groupAssignment.getProperties().remove(AssignmentServiceConstants.NEW_ASSIGNMENT_CHECK_ANONYMOUS_GRADING);

        when(securityService.unlock(AssignmentServiceConstants.SECURE_ALL_GROUPS, siteRef)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, siteAssignmentRef)).thenReturn(true);
        Map<User, List<Assignment>> instructorAssignments = assignmentService.getAssignmentsByStudent(context, AssignmentConstants.ALL);
        Assert.assertEquals(Set.of(student, otherStudent), instructorAssignments.keySet());
        Assert.assertEquals(Set.of(siteAssignment, groupAssignment), new HashSet<>(instructorAssignments.get(student)));
        Assert.assertEquals(List.of(siteAssignment), instructorAssignments.get(otherStudent));

        when(securityService.unlock("student", AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, siteRef)).thenReturn(true);
        Assert.assertEquals(Set.of(otherStudent), assignmentService.getAssignmentsByStudent(context, AssignmentConstants.ALL).keySet());
    }

    @Test
    public void canSubmitOnBehalfWithAssignmentGroupPermission() throws Exception {
        String context = UUID.randomUUID().toString();
        String siteRef = "/site/" + context;
        String groupRef = siteRef + "/group/assigned";
        String otherGroupRef = siteRef + "/group/other";
        String teachingAssistant = "teaching-assistant";
        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setGroups(new HashSet<>(Set.of(groupRef)));
        assignment.setDraft(false);
        assignment.setOpenDate(Instant.now().minus(1, ChronoUnit.DAYS));
        assignment.setCloseDate(Instant.now().plus(1, ChronoUnit.DAYS));

        Site site = mock(Site.class);
        Group group = mock(Group.class);
        when(siteService.getSite(context)).thenReturn(site);
        when(siteService.siteReference(context)).thenReturn(siteRef);
        when(site.getGroups()).thenReturn(List.of(group));
        when(group.getReference()).thenReturn(groupRef);
        when(sessionManager.getCurrentSessionUserId()).thenReturn(teachingAssistant);
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(teachingAssistant),
                eq(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT), anyCollection())).thenReturn(Set.of(groupRef));

        Assert.assertFalse(assignmentService.canSubmit(assignment));
        when(securityService.unlock(teachingAssistant, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, otherGroupRef)).thenReturn(true);
        Assert.assertFalse(assignmentService.canSubmit(assignment));

        when(securityService.unlock(teachingAssistant, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, groupRef)).thenReturn(true);
        Assert.assertTrue(assignmentService.canSubmit(assignment));

        assignment.setTypeOfAccess(Assignment.Access.SITE);
        Assert.assertFalse(assignmentService.canSubmit(assignment));
        when(securityService.unlock(teachingAssistant, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, siteRef)).thenReturn(true);
        Assert.assertTrue(assignmentService.canSubmit(assignment));
    }

    @Test
    public void canSubmit() {
        String context = UUID.randomUUID().toString();
        Instant now = Instant.now();
        String siteRef = "/site/" + context;
        String user1 = "user1";

        Assignment assignment = createNewAssignment(context);

        when(sessionManager.getCurrentSessionUserId()).thenReturn(user1);
        when(siteService.siteReference(context)).thenReturn(siteRef);

        // test if user has permission to submit to assignment
        Assert.assertFalse(assignmentService.canSubmit(assignment));

        when(securityService.unlock(user1, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, siteRef)).thenReturn(true);

        // test future assignment no submission
        assignment.setOpenDate(now.plus(Period.ofDays(1)));
        assignment.setCloseDate(now.plus(Period.ofDays(3)));
        Assert.assertFalse(assignmentService.canSubmit(assignment));

        // test assignment is open no submission
        assignment.setOpenDate(now.minus(Period.ofDays(1)));
        Assert.assertTrue(assignmentService.canSubmit(assignment));

        // test assignment is closed no submission
        assignment.setOpenDate(now.minus(Period.ofDays(2)));
        assignment.setCloseDate(now.minus(Period.ofDays(1)));
        Assert.assertFalse(assignmentService.canSubmit(assignment));

        try {
            // test open assignment with submission with no submission security
            assignment.setOpenDate(now.minus(Period.ofDays(1)));
            assignment.setCloseDate(now.plus(Period.ofDays(3)));
            AssignmentSubmission submission = createNewSubmission(context, user1, assignment);
            Assert.assertFalse(assignmentService.canSubmit(assignment));

            // test open assignment with submission with allowed submission security
            String reference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
            when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, reference)).thenReturn(true);
            Assert.assertTrue(assignmentService.canSubmit(assignment));

            // test assignment is closed with submission
            assignment.setOpenDate(now.minus(Period.ofDays(3)));
            assignment.setCloseDate(now.minus(Period.ofDays(1)));
            Assert.assertFalse(assignmentService.canSubmit(assignment));

            // test assignment closed, submission is never submitted and extension of 5 days in the future
            submission.setDateSubmitted(null);
            submission.setSubmitted(false);
            submission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, Long.toString(now.plus(Period.ofDays(5)).toEpochMilli()));
            assignmentService.updateSubmission(submission);
            Assert.assertTrue(assignmentService.canSubmit(assignment));

            // test assignment closed, personal resub allowed tomorrow, submission is dummy because prof wrote "no submission"
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.minus(Period.ofDays(1)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.plus(Period.ofDays(1)).toEpochMilli()));
            submission.setFeedbackComment("<p>No Submission</p>");
            submission.setFeedbackText("No Submission");
            submission.setSubmitted(true);
            submission.setDateSubmitted(null);
            submission.setUserSubmission(false);
            assignmentService.updateSubmission(submission);
            Assert.assertTrue(assignmentService.canSubmit(assignment));

            // test assignment closed, resubs allowed in the past, submission is dummy because prof wrote "no submission" and an extension
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.minus(Period.ofDays(1)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.minus(Period.ofDays(1)).toEpochMilli()));
            submission.setFeedbackComment("<p>No Submission</p>");
            submission.setFeedbackText("No Submission");
            submission.setSubmitted(true);
            submission.setDateSubmitted(null);
            submission.setUserSubmission(false);
            submission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, Long.toString(now.plus(Period.ofDays(5)).toEpochMilli()));
            assignmentService.updateSubmission(submission);
            Assert.assertTrue(assignmentService.canSubmit(assignment));

            // test assignment closed, submission is already submitted and extension of 5 days in the future
            submission.setDateSubmitted(now.minus(6, ChronoUnit.HOURS));
            submission.setSubmitted(true);
            submission.setUserSubmission(true);
            submission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, Long.toString(now.plus(Period.ofDays(5)).toEpochMilli()));
            assignmentService.updateSubmission(submission);
            Assert.assertFalse(assignmentService.canSubmit(assignment));

            // test assignment closed, both extension and resubmission in future, but extension is further out
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.plus(Period.ofDays(3)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.plus(Period.ofDays(3)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, Long.toString(now.plus(Period.ofDays(5)).toEpochMilli()));
            submission.setSubmitted(true);
            submission.setDateSubmitted(now.minus(1, ChronoUnit.DAYS)); // Has previous submission
            submission.setUserSubmission(true);
            assignmentService.updateSubmission(submission);
            Assert.assertTrue(assignmentService.canSubmit(assignment));

            // test assignment closed, extension in past, resubmission in future, no previous submission
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.plus(Period.ofDays(2)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.plus(Period.ofDays(2)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, Long.toString(now.minus(Period.ofDays(1)).toEpochMilli()));
            submission.setSubmitted(false);
            submission.setDateSubmitted(null); // No previous submission
            submission.setUserSubmission(false);
            assignmentService.updateSubmission(submission);
            // No submission so RE-submission is irrelevant
            Assert.assertFalse(assignmentService.canSubmit(assignment));

            // This student needs an extension to tomorrow to be able to submit
            submission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, Long.toString(now.plus(Period.ofDays(1)).toEpochMilli()));
            assignmentService.updateSubmission(submission);
            Assert.assertTrue(assignmentService.canSubmit(assignment));

            // malformed extension values should be ignored rather than breaking submission checks
            submission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, "not-a-long");
            assignmentService.updateSubmission(submission);
            Assert.assertFalse(assignmentService.canSubmit(assignment));

            // test assignment closed, competing extension and resubmission both in past
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.minus(Period.ofDays(1)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.minus(Period.ofDays(1)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, Long.toString(now.minus(Period.ofDays(2)).toEpochMilli()));
            submission.setSubmitted(true);
            submission.setDateSubmitted(now.minus(3, ChronoUnit.DAYS));
            submission.setUserSubmission(true);
            assignmentService.updateSubmission(submission);
            // Should not allow submission since both deadlines passed
            Assert.assertFalse(assignmentService.canSubmit(assignment));

            // test submission that is not submitted, resubmission allowed, no extension
            assignment.setOpenDate(now.minus(Period.ofDays(3)));
            assignment.setCloseDate(now.minus(Period.ofDays(1)));
            submission.setSubmitted(false);
            submission.setDateSubmitted(null);
            submission.setUserSubmission(false);
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.plus(Period.ofDays(1)).toEpochMilli()));
            submission.getProperties().remove(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME);
            assignmentService.updateSubmission(submission);
            // Should not allow submission since a resubmission is only allowed after the first submission has occurred
            Assert.assertFalse(assignmentService.canSubmit(assignment));

            // test submission that is submitted, resubmission allowed, no extension
            submission.setSubmitted(true);
            submission.setDateSubmitted(now.minus(1, ChronoUnit.DAYS));
            submission.setUserSubmission(true);
            assignmentService.updateSubmission(submission);
            // Should allow submission since both submitted=true and dateSubmitted is not null
            Assert.assertTrue(assignmentService.canSubmit(assignment));

            // test assignment closed, empty submission with both extension and resubmission in past
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            assignment.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.minus(Period.ofDays(1)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_NUMBER, Integer.toString(1));
            submission.getProperties().put(AssignmentConstants.ALLOW_RESUBMIT_CLOSETIME, Long.toString(now.minus(Period.ofDays(1)).toEpochMilli()));
            submission.getProperties().put(AssignmentConstants.ALLOW_EXTENSION_CLOSETIME, Long.toString(now.minus(Period.ofDays(2)).toEpochMilli()));
            submission.setFeedbackComment("");
            submission.setFeedbackText("");
            submission.setSubmitted(false);
            submission.setDateSubmitted(null);
            submission.setUserSubmission(false);
            assignmentService.updateSubmission(submission);
            // Should not allow submission since both deadlines passed
            Assert.assertFalse(assignmentService.canSubmit(assignment));
        } catch (Exception e) {
            Assert.fail("Could not create submission\n" + e);
        }
    }

    @Test
    public void createsTasksForNewlyAddedUser() {

        String siteId = "xyz";

        Assignment assignment = createNewAssignment(siteId);

        String assignmentRef = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();

        String studentId = "student1";
        String userReference = "/user/" + studentId;
        when(userDirectoryService.idFromReference(userReference)).thenReturn(studentId);

        // Mock up an existing Task
        Long taskId = 232L;
        Task task = mock(Task.class);
        when(task.getId()).thenReturn(taskId);;
        when(taskService.getTask(assignmentRef)).thenReturn(Optional.of(task));

        // Mock up an event, and then "fire" it
        Event event = mock(Event.class);
        when(event.getEvent()).thenReturn(SiteService.EVENT_USER_SITE_MEMBERSHIP_ADD);
        when(event.getContext()).thenReturn(siteId);
        when(event.getResource()).thenReturn(userReference);
        when(event.getModify()).thenReturn(true);
        assignmentEventObserver.update(null, event);

        // Verify that getTask is called on our taskService mock
        verify(taskService).getTask(assignmentRef);

        UserTaskAdapterBean userTaskBean = new UserTaskAdapterBean();
        userTaskBean.setTaskId(task.getId());
        userTaskBean.setUserId(studentId);
        userTaskBean.setPriority(Priorities.HIGH);

        // Verify that createUserTask is called on our taskService mock, with the correct arguments
        verify(taskService).createUserTask(task, userTaskBean);
    }

    @Test
    public void gradeFileOnlyZipDoesNotIncludePerStudentEntries() throws Exception {

        String context = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        assignment.setTitle("Grade Only Download");
        assignment.setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        assignment.setTypeOfSubmission(Assignment.SubmissionType.TEXT_AND_ATTACHMENT_ASSIGNMENT_SUBMISSION);

        String submitterId = UUID.randomUUID().toString();
        AssignmentSubmission submission = createNewSubmission(context, submitterId, assignment);
        submission.setSubmitted(true);
        submission.setUserSubmission(true);
        submission.setDateSubmitted(Instant.parse("2026-03-25T12:00:00Z"));

        User user = mock(User.class);
        when(user.getId()).thenReturn(submitterId);
        when(user.getDisplayId()).thenReturn("student1");
        when(user.getEid()).thenReturn("student1");
        when(user.getFirstName()).thenReturn("Student");
        when(user.getLastName()).thenReturn("One");
        when(user.getSortName()).thenReturn("One, Student");
        when(userDirectoryService.getUser(submitterId)).thenReturn(user);

        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        String siteReference = "/site/" + context;
        Site site = mock(Site.class);
        AuthzGroup authzGroup = mock(AuthzGroup.class);

        when(site.getReference()).thenReturn(siteReference);
        when(siteService.getSite(context)).thenReturn(site);
        when(siteService.siteReference(context)).thenReturn(siteReference);
        when(authzGroup.getUsers()).thenReturn(Collections.singleton(submitterId));
        when(authzGroupService.getAuthzGroup(siteReference)).thenReturn(authzGroup);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ALL_GROUPS, siteReference)).thenReturn(true);
        when(securityService.unlockUsers(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, assignmentReference))
                .thenReturn(Collections.singletonList(user));
        when(securityService.unlockUsers(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, contextReference))
                .thenReturn(Collections.emptyList());
        when(serverConfigurationService.getInt("zip.compression.level", 1)).thenReturn(1);
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        assignmentService.getSubmissionsZip(outputStream, assignmentReference,
                "gradeFile&gradeFileFormat=csv&contextString=" + context);

        List<String> entryNames = readZipEntryNames(outputStream.toByteArray());

        Assert.assertEquals(1, entryNames.size());
        Assert.assertTrue(entryNames.get(0).endsWith("/grades.csv"));
    }

    @Test
    public void savingRecentFeedbackDoesNotSendSubmissionNotifications() throws Exception {
        AssignmentSubmission submission = createNotificationSubmission();
        submission.setFeedbackComment("Unreleased bulk feedback");
        submission.setGraded(true);

        when(serverConfigurationService.getBoolean("assignment.submission.confirmation.email", true)).thenReturn(true);
        try {
            Mockito.clearInvocations(eventTrackingService);
            assignmentService.updateSubmission(submission, false);

            Mockito.verifyNoInteractions(userMessagingService, taskService);
            verify(eventTrackingService, Mockito.never()).newEvent(eq(AssignmentConstants.EVENT_SUBMIT_ASSIGNMENT_SUBMISSION),
                    anyString(), Mockito.isNull(), eq(true), eq(NotificationService.NOTI_OPTIONAL),
                    Mockito.any(LRS_Statement.class));
            Assert.assertEquals("Unreleased bulk feedback", assignmentService.getSubmission(submission.getId()).getFeedbackComment());
        } finally {
            when(serverConfigurationService.getBoolean("assignment.submission.confirmation.email", true)).thenReturn(false);
        }
    }

    @Test
    public void repeatedInstructorUploadsSuppressReceiptsAndStillAllowRelease() throws Exception {
        AssignmentSubmission submission = createNotificationSubmission();
        submission.setDateSubmitted(Instant.now().minusSeconds(86400));
        submission.setDateReturned(Instant.now().minusSeconds(3600));
        submission.setReturned(false);
        submission.setGraded(true);
        submission.setFeedbackComment("Uploaded feedback, release later");

        when(serverConfigurationService.getBoolean("assignment.submission.confirmation.email", true)).thenReturn(true);
        try {
            Mockito.clearInvocations(eventTrackingService);
            Instant originalSubmissionDate = submission.getDateSubmitted();
            String originalSubmissionText = submission.getSubmittedText();
            for (int upload = 0; upload < 2; upload++) {
                assignmentService.updateSubmission(submission, false);
                submission = assignmentService.getSubmission(submission.getId());
                Assert.assertFalse(submission.getReturned());
                Assert.assertEquals(originalSubmissionDate, submission.getDateSubmitted());
                Assert.assertEquals(originalSubmissionText, submission.getSubmittedText());
            }

            Mockito.verifyNoInteractions(userMessagingService, taskService);
            verify(eventTrackingService, Mockito.never()).newEvent(eq(AssignmentConstants.EVENT_SUBMIT_ASSIGNMENT_SUBMISSION),
                    anyString(), Mockito.isNull(), eq(true), eq(NotificationService.NOTI_OPTIONAL),
                    Mockito.any(LRS_Statement.class));

            submission.getAssignment().getProperties().put(AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_VALUE,
                    AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_EACH);
            submission.setReturned(true);
            submission.setGradeReleased(true);
            submission.setDateReturned(Instant.now());
            assignmentService.updateSubmission(submission, false);

            ArgumentCaptor<Message> message = ArgumentCaptor.forClass(Message.class);
            verify(userMessagingService).message(Mockito.anySet(), message.capture(),
                    eq(List.of(MessageMedium.EMAIL)), Mockito.anyMap(), eq(NotificationService.NOTI_REQUIRED));
            Assert.assertEquals("releasegrade", message.getValue().getType());
            Mockito.verifyNoInteractions(taskService);
        } finally {
            when(serverConfigurationService.getBoolean("assignment.submission.confirmation.email", true)).thenReturn(false);
        }
    }

    @Test
    public void submissionsAndResubmissionsStillSendSubmissionNotifications() throws Exception {
        AssignmentSubmission submission = createNotificationSubmission();
        when(serverConfigurationService.getBoolean("assignment.submission.confirmation.email", true)).thenReturn(true);
        try {
            assignmentService.updateSubmission(submission);

            submission.setDateSubmitted(Instant.now());
            submission.setSubmittedText("Resubmitted answer");
            assignmentService.updateSubmission(submission);

            ArgumentCaptor<Message> messages = ArgumentCaptor.forClass(Message.class);
            verify(userMessagingService, Mockito.times(2)).message(Mockito.anySet(), messages.capture(),
                    eq(List.of(MessageMedium.EMAIL)), Mockito.anyMap(), eq(NotificationService.NOTI_REQUIRED));
            Assert.assertTrue(messages.getAllValues().stream().allMatch(message -> "submission".equals(message.getType())));
        } finally {
            when(serverConfigurationService.getBoolean("assignment.submission.confirmation.email", true)).thenReturn(false);
        }
    }

    @Test
    public void instructorDraftFeedbackDoesNotPostStudentSaveEvent() throws Exception {
        AssignmentSubmission submission = createNotificationSubmission();
        submission.setSubmitted(false);
        submission.setFeedbackComment("Instructor feedback on a draft");
        Mockito.clearInvocations(eventTrackingService);

        assignmentService.updateSubmission(submission, false);

        verify(eventTrackingService, Mockito.never()).newEvent(eq(AssignmentConstants.EVENT_SAVE_ASSIGNMENT_SUBMISSION), anyString(), eq(true));
        verify(eventTrackingService).newEvent(eq(AssignmentConstants.EVENT_UPDATE_ASSIGNMENT_SUBMISSION), anyString(), eq(true));
        Mockito.verifyNoInteractions(userMessagingService, taskService);
        Assert.assertEquals("Instructor feedback on a draft", assignmentService.getSubmission(submission.getId()).getFeedbackComment());
        Assert.assertFalse(submission.getSubmitted());
    }

    @Test
    public void studentDraftSaveStillPostsStudentSaveEvent() throws Exception {
        AssignmentSubmission submission = createNotificationSubmission();
        submission.setSubmitted(false);
        Mockito.clearInvocations(eventTrackingService);

        assignmentService.updateSubmission(submission);

        verify(eventTrackingService).newEvent(eq(AssignmentConstants.EVENT_SAVE_ASSIGNMENT_SUBMISSION), anyString(), eq(true));
        Mockito.verifyNoInteractions(userMessagingService, taskService);
    }

    @Test
    public void releasingGradeOnStudentDraftSendsReleaseNotification() throws Exception {
        assertDraftReturnSendsReleaseNotification(false);
    }

    @Test
    public void releasingDraftWithEqualSubmitAndReturnTimesSendsReleaseNotification() throws Exception {
        assertDraftReturnSendsReleaseNotification(true);
    }

    private void assertDraftReturnSendsReleaseNotification(boolean matchingTimestamps) throws Exception {
        AssignmentSubmission submission = createNotificationSubmission();
        submission.getAssignment().setTypeOfGrade(Assignment.GradeType.SCORE_GRADE_TYPE);
        submission.getAssignment().setScaleFactor(100);
        submission.getAssignment().setMaxGradePoint(10000);
        configureScale(100, Locale.ENGLISH);
        submission.setSubmitted(false);
        submission.setDateSubmitted(null);
        submission.setSubmittedText("Student draft answer");
        submission.setGrade("8500");
        submission.setFeedbackComment("Instructor feedback on a student draft");
        submission.setGraded(true);
        submission.setGradeReleased(true);
        submission.setReturned(true);
        Instant returnTime = Instant.now();
        submission.setDateReturned(returnTime);
        if (matchingTimestamps) {
            submission.setDateSubmitted(returnTime);
        }
        submission.getAssignment().getProperties().put(AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_VALUE,
                AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_EACH);

        assignmentService.updateSubmission(submission, false);

        ArgumentCaptor<Message> message = ArgumentCaptor.forClass(Message.class);
        verify(userMessagingService).message(Mockito.anySet(), message.capture(),
                eq(List.of(MessageMedium.EMAIL)), Mockito.anyMap(), eq(NotificationService.NOTI_REQUIRED));
        Assert.assertEquals("releasegrade", message.getValue().getType());
        Assert.assertFalse(assignmentService.getSubmission(submission.getId()).getSubmitted());
    }

    private AssignmentSubmission createNotificationSubmission() throws Exception {
        String context = UUID.randomUUID().toString();
        String studentId = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfSubmission(Assignment.SubmissionType.TEXT_AND_ATTACHMENT_ASSIGNMENT_SUBMISSION);
        AssignmentSubmission submission = createNewSubmission(context, studentId, assignment);
        submission.setSubmitted(true);
        submission.setUserSubmission(true);
        submission.setDateSubmitted(Instant.now());
        submission.setSubmittedText("Student answer");
        submission.setReturned(false);
        submission.setDateReturned(null);
        submission.setGraded(false);
        User student = mock(User.class);
        when(student.getId()).thenReturn(studentId);
        when(student.getDisplayName()).thenReturn("Student");
        when(student.getDisplayId()).thenReturn("student");
        when(userDirectoryService.getUser(studentId)).thenReturn(student);
        when(siteService.getSite(context).getUsers()).thenReturn(Set.of(studentId));
        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        String submissionReference = AssignmentReferenceReckoner.reckoner().submission(submission).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT_SUBMISSION, submissionReference)).thenReturn(true);
        Mockito.clearInvocations(userMessagingService, taskService);
        return submission;
    }

    @Test
    public void releasedFeedbackEmailsUseRecipientPermissionsForEachSubmitter() throws Exception {
        String context = UUID.randomUUID().toString();
        String submittingStudentId = UUID.randomUUID().toString();
        String readOnlyStudentId = UUID.randomUUID().toString();
        Set<String> studentIds = Set.of(submittingStudentId, readOnlyStudentId);
        AssignmentSubmission submission = createNewGroupSubmission(context, UUID.randomUUID().toString(), studentIds);
        Assignment assignment = submission.getAssignment();
        Site site = siteService.getSite(context);
        ToolConfiguration tool = mock(ToolConfiguration.class);
        when(tool.getId()).thenReturn("assignments-tool");
        when(site.getToolForCommonId(AssignmentConstants.TOOL_ID)).thenReturn(tool);
        when(site.getUsers()).thenReturn(studentIds);
        when(serverConfigurationService.getPortalUrl()).thenReturn("https://sakai.example/portal");

        String groupReference = assignment.getGroups().iterator().next();
        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentReference)).thenReturn(true);
        for (String studentId : studentIds) {
            User student = mock(User.class);
            when(student.getId()).thenReturn(studentId);
            when(userDirectoryService.getUser(studentId)).thenReturn(student);
            when(securityService.unlock(studentId, AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, groupReference)).thenReturn(true);
        }
        when(securityService.unlock(submittingStudentId, AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, groupReference)).thenReturn(true);

        assignment.getProperties().put(AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_VALUE,
                AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_EACH);
        submission.setSubmitted(true);
        submission.setDateSubmitted(Instant.now().minusSeconds(120));
        submission.setReturned(true);
        submission.setDateReturned(Instant.now());
        submission.setGraded(false);
        submission.setFeedbackComment("Feedback for the group");
        submission.setGradeReleased(false);
        Mockito.clearInvocations(userMessagingService);

        assignmentService.updateSubmission(submission, false);
        Mockito.verifyNoInteractions(userMessagingService);

        submission.setGradeReleased(true);
        assignment.getProperties().put(AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_VALUE,
                AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_NONE);
        assignmentService.updateSubmission(submission, false);
        Mockito.verifyNoInteractions(userMessagingService);

        assignment.getProperties().put(AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_VALUE,
                AssignmentConstants.ASSIGNMENT_RELEASEGRADE_NOTIFICATION_EACH);
        assignmentService.updateSubmission(submission, false);

        ArgumentCaptor<Set<User>> recipients = ArgumentCaptor.forClass(Set.class);
        ArgumentCaptor<Map<String, Object>> replacements = ArgumentCaptor.forClass(Map.class);
        verify(userMessagingService, Mockito.times(2)).message(recipients.capture(), Mockito.any(Message.class),
                eq(List.of(MessageMedium.EMAIL)), replacements.capture(), eq(NotificationService.NOTI_REQUIRED));
        Set<String> notifiedIds = new HashSet<>();
        for (int i = 0; i < recipients.getAllValues().size(); i++) {
            Set<User> users = recipients.getAllValues().get(i);
            Assert.assertEquals(1, users.size());
            String recipientId = users.iterator().next().getId();
            notifiedIds.add(recipientId);
            String action = submittingStudentId.equals(recipientId) ? "doView_submission" : "doView_assignment_as_student";
            Assert.assertEquals("https://sakai.example/portal/directtool/assignments-tool?assignmentId="
                    + assignment.getId() + "&assignmentReference=" + assignmentReference
                    + "&panel=Main&sakai_action=" + action, replacements.getAllValues().get(i).get("url"));
        }
        Assert.assertEquals(studentIds, notifiedIds);

        Mockito.clearInvocations(userMessagingService);
        when(site.getToolForCommonId(AssignmentConstants.TOOL_ID)).thenReturn(null);
        assignmentService.updateSubmission(submission, false);
        recipients = ArgumentCaptor.forClass(Set.class);
        replacements = ArgumentCaptor.forClass(Map.class);
        verify(userMessagingService, Mockito.times(2)).message(recipients.capture(), Mockito.any(Message.class),
                eq(List.of(MessageMedium.EMAIL)), replacements.capture(), eq(NotificationService.NOTI_REQUIRED));
        for (Map<String, Object> replacement : replacements.getAllValues()) {
            Assert.assertEquals("", replacement.get("url"));
            Assert.assertNotNull(replacement.get("bundle"));
            Assert.assertEquals(assignment.getTitle(), replacement.get("title"));
        }
    }

    @Test
    public void getSelectedGroupUsers() throws Exception {
        String context = UUID.randomUUID().toString();
        String siteRef = "/site/" + context;
        String graderId = UUID.randomUUID().toString();
        Assignment assignment = createNewAssignment(context);
        String assignmentRef = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(sessionManager.getCurrentSessionUserId()).thenReturn(graderId);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION, assignmentRef)).thenReturn(true);

        String id1 = UUID.randomUUID().toString();
        String id2 = UUID.randomUUID().toString();
        String id3 = UUID.randomUUID().toString();
        String id4 = UUID.randomUUID().toString();
        User u1 = when(mock(User.class).getId()).thenReturn(id1).getMock();
        User u2 = when(mock(User.class).getId()).thenReturn(id2).getMock();
        User u3 = when(mock(User.class).getId()).thenReturn(id3).getMock();
        User u4 = when(mock(User.class).getId()).thenReturn(id4).getMock();
        for (User u : List.of(u1, u2, u3, u4)) {
            when(userDirectoryService.getUser(u.getId())).thenReturn(u);
        }

        when(userDirectoryService.getUser("missing-user")).thenThrow(new UserNotDefinedException("missing-user"));
        List<User> allowed = List.of(u1, u2, u3); // u4 may not submit

        String groupRefA = siteRef + "/group/a";
        String groupRefB = siteRef + "/group/b";
        String groupRefGhosts = siteRef + "/group/ghosts";
        String groupRefDeleted = siteRef + "/group/deleted";
        Group groupA = when(mock(Group.class).getReference()).thenReturn(groupRefA).getMock();
        Group groupB = when(mock(Group.class).getReference()).thenReturn(groupRefB).getMock();
        Group ghosts = when(mock(Group.class).getReference()).thenReturn(groupRefGhosts).getMock();
        Group deleted = when(mock(Group.class).getReference()).thenReturn(groupRefDeleted).getMock();
        when(groupA.getId()).thenReturn("a");
        when(groupB.getId()).thenReturn("b");

        // realm members; LinkedHashSet keeps the returned user order predictable
        AuthzGroup siteRealm = when(mock(AuthzGroup.class).getUsers()).thenReturn(new LinkedHashSet<>(List.of(id1, id2, id3, id4))).getMock();
        AuthzGroup realmA = when(mock(AuthzGroup.class).getUsers()).thenReturn(new LinkedHashSet<>(List.of(id1, id2))).getMock();
        AuthzGroup realmB = when(mock(AuthzGroup.class).getUsers()).thenReturn(new LinkedHashSet<>(List.of(id2, id3))).getMock();
        AuthzGroup realmGhosts = when(mock(AuthzGroup.class).getUsers()).thenReturn(new LinkedHashSet<>(List.of(id1, "missing-user"))).getMock();
        when(authzGroupService.getAuthzGroup(siteRef)).thenReturn(siteRealm);
        when(authzGroupService.getAuthzGroup(groupRefA)).thenReturn(realmA);
        when(authzGroupService.getAuthzGroup(groupRefB)).thenReturn(realmB);
        when(authzGroupService.getAuthzGroup(groupRefGhosts)).thenReturn(realmGhosts);
        when(authzGroupService.getAuthzGroup(groupRefDeleted)).thenThrow(new GroupNotDefinedException(groupRefDeleted));

        Site site = mock(Site.class);
        when(site.getReference()).thenReturn(siteRef);
        when(site.getGroups()).thenReturn(List.of(groupA, groupB, ghosts, deleted));
        when(siteService.siteReference(context)).thenReturn(siteRef);
        when(siteService.getSite(context)).thenReturn(site);

        // blank selection
        Assert.assertTrue(assignmentService.getSelectedGroupUsers(null, assignment, allowed).isEmpty());
        Assert.assertTrue(assignmentService.getSelectedGroupUsers(" ", assignment, allowed).isEmpty());

        // all, without asn.all.groups: union of gradeable groups, u2 (in both) appears once
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(graderId), eq(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION), anyCollection())).thenReturn(Set.of(groupRefA, groupRefB));
        List<User> users = assignmentService.getSelectedGroupUsers(AssignmentConstants.ALL, assignment, allowed);
        Assert.assertEquals(3, users.size());
        Assert.assertEquals(Set.of(u1, u2, u3), new HashSet<>(users));

        // undefined users and deleted groups are skipped
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(graderId), eq(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION), anyCollection())).thenReturn(Set.of(groupRefGhosts, groupRefDeleted));
        Assert.assertEquals(List.of(u1), assignmentService.getSelectedGroupUsers(AssignmentConstants.ALL, assignment, allowed));

        // single group by reference or id: only that group, and only if gradeable
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(graderId), eq(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION), anyCollection())).thenReturn(Set.of(groupRefA));
        Assert.assertEquals(List.of(u1, u2), assignmentService.getSelectedGroupUsers(groupRefA, assignment, allowed));
        Assert.assertEquals(List.of(u1, u2), assignmentService.getSelectedGroupUsers("a", assignment, allowed));
        // group B is in the site but not gradeable; unknown reference matches nothing
        Assert.assertTrue(assignmentService.getSelectedGroupUsers(groupRefB, assignment, allowed).isEmpty());
        Assert.assertTrue(assignmentService.getSelectedGroupUsers("b", assignment, allowed).isEmpty());
        Assert.assertTrue(assignmentService.getSelectedGroupUsers(siteRef + "/group/none", assignment, allowed).isEmpty());

        // with asn.all.groups: all uses site members, a single group is still just that group
        when(authzGroupService.getAuthzGroupsIsAllowed(eq(graderId), eq(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION), anyCollection())).thenReturn(Set.of(groupRefA));
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ALL_GROUPS, siteRef)).thenReturn(true);
        Assert.assertEquals(List.of(u1, u2, u3), assignmentService.getSelectedGroupUsers(AssignmentConstants.ALL, assignment, allowed));
        Assert.assertEquals(List.of(u1, u2), assignmentService.getSelectedGroupUsers(groupRefA, assignment, allowed));
    }

    private AssignmentSubmission createNewSubmission(String context, String submitterId, Assignment assignment) throws UserNotDefinedException, IdUnusedException {

        if (assignment == null) {
            assignment = createNewAssignment(context);
        }

        String addSubmissionRef = AssignmentReferenceReckoner.reckoner().context(context).subtype("s").reckon().getReference();
        Site site = mock(Site.class);
        when(site.getGroup(submitterId)).thenReturn(mock(Group.class));
        when(site.getMember(submitterId)).thenReturn(mock(Member.class));
        when(siteService.getSite(context)).thenReturn(site);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, addSubmissionRef)).thenReturn(true);
        AssignmentSubmission submission = null;
        try {
            submission = assignmentService.addSubmission(assignment.getId(), submitterId);
        } catch (PermissionException e) {
            Assert.fail(e.toString());
        }
        return submission;
    }

    private AssignmentSubmission createNewGroupSubmission(String context, String groupSubmitter, Set<String> submitters) throws IdUnusedException, PermissionException, GroupNotDefinedException {

        // Setup an Assignment for Group Submission
        Assignment assignment = createNewAssignment(context);
        assignment.setTypeOfAccess(Assignment.Access.GROUP);
        assignment.setIsGroup(true);
        assignment.setOpenDate(Instant.now().minus(Period.ofDays(1)));
        String groupRef = "/site/" + context + "/group/" + groupSubmitter;
        assignment.getGroups().add(groupRef);
        String assignmentReference = AssignmentReferenceReckoner.reckoner().assignment(assignment).reckon().getReference();
        when(siteService.siteReference(context)).thenReturn("/site/" + context);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, assignmentReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_UPDATE_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(true);

        // configure mock group objects
        Site site = mock(Site.class);
        Group group = mock(Group.class);
        when(group.getId()).thenReturn(groupSubmitter);
        when(group.getReference()).thenReturn(groupRef);
        when(group.getProperties()).thenReturn(new BaseResourceProperties());
        Collection<Group> groups = new HashSet<>();
        groups.add(group);
        when(site.getGroups()).thenReturn(groups);
        when(site.getGroup(groupRef)).thenReturn(group);
        when(site.getGroup(groupSubmitter)).thenReturn(group);
        Set<Member> members = new HashSet<>();
        submitters.forEach(s -> {
                Member member = mock(Member.class);
                when(member.getUserId()).thenReturn(s);
                when(member.isActive()).thenReturn(true);
                Role r = mock(Role.class);
                when(member.getRole()).thenReturn(r);
                when(r.isAllowed(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION)).thenReturn(true);
                when(r.isAllowed(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION)).thenReturn(false);
                members.add(member);
        });
        when(group.getMembers()).thenReturn(members);
        when(siteService.getSite(context)).thenReturn(site);
        Set<String> groupRefs = groups.stream().map(Group::getReference).collect(Collectors.toSet());

        AuthzGroup authzGroup = mock(AuthzGroup.class);
        when(authzGroupService.getAuthzGroup(groupRef)).thenReturn(authzGroup);
        assignmentService.updateAssignment(assignment);

        // pick a submitter to be the current user
        String currentUser = submitters.stream().findAny().get();
        when(sessionManager.getCurrentSessionUserId()).thenReturn(currentUser);

        // drop security to student permissions
        when(authzGroupService.getAuthzGroupsIsAllowed(currentUser, AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, groupRefs)).thenReturn(groupRefs);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, groupSubmitter)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference())).thenReturn(false);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION, groupRef)).thenReturn(true);

        try {
            return assignmentService.addSubmission(assignment.getId(), groupSubmitter);
        } catch (PermissionException e) {
            Assert.fail(e.toString());
        }
        return null;
    }

    private Member buildGroupMember(String userId) {
        Member member = mock(Member.class);
        when(member.getUserId()).thenReturn(userId);
        when(member.isActive()).thenReturn(true);
        Role role = mock(Role.class);
        when(member.getRole()).thenReturn(role);
        when(role.isAllowed(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT_SUBMISSION)).thenReturn(true);
        when(role.isAllowed(AssignmentServiceConstants.SECURE_GRADE_ASSIGNMENT_SUBMISSION)).thenReturn(false);
        return member;
    }

    private Assignment createNewFutureAssignment(String context) {
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, contextReference)).thenReturn(true);
        when(sessionManager.getCurrentSessionUserId()).thenReturn(UUID.randomUUID().toString());
        Assignment assignment = null;
        try {
            assignment = assignmentService.addAssignment(context);
            assignment.setOpenDate(Instant.now().plusSeconds(300));
            assignment.setVisibleDate(Instant.now().plusSeconds(300));
        } catch (PermissionException e) {
            Assert.fail(e.toString());
        }
        return assignment;
    }

    private Assignment createNewAssignment(String context) {
        String contextReference = AssignmentReferenceReckoner.reckoner().context(context).reckon().getReference();
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ADD_ASSIGNMENT, contextReference)).thenReturn(true);
        when(securityService.unlock(AssignmentServiceConstants.SECURE_ACCESS_ASSIGNMENT, contextReference)).thenReturn(true);
        when(sessionManager.getCurrentSessionUserId()).thenReturn(UUID.randomUUID().toString());
        Assignment assignment = null;
        try {
            assignment = assignmentService.addAssignment(context);
        } catch (PermissionException e) {
            Assert.fail(e.toString());
        }
        return assignment;
    }

    private void configureScale(int scale, Locale locale) {
        int dec = Double.valueOf(Math.log10(scale)).intValue();
        NumberFormat nf = NumberFormat.getInstance(locale);
        nf.setMaximumFractionDigits(dec);
        nf.setMinimumFractionDigits(dec);
        nf.setGroupingUsed(false);
        when(formattedText.getNumberFormat(dec, dec, false)).thenReturn(nf);
    }

    private List<String> readZipEntryNames(byte[] zipBytes) throws Exception {
        List<String> entryNames = new ArrayList<>();
        try (ZipInputStream zipInputStream = new ZipInputStream(new java.io.ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zipInputStream.getNextEntry()) != null) {
                entryNames.add(entry.getName());
            }
        }
        return entryNames;
    }

    private AssignmentSubmission duplicateSubmission(AssignmentSubmission submission) {
        // lets create some duplicate submissions by side stepping the service, nobody should ever do this its only for testing
        AssignmentSubmission duplicateSubmission = new AssignmentSubmission();
        BeanUtils.copyProperties(submission, duplicateSubmission);
        duplicateSubmission.setId(null);
        duplicateSubmission.setProperties(new HashMap<>());
        duplicateSubmission.setAttachments(new HashSet<>());
        duplicateSubmission.setFeedbackAttachments(new HashSet<>());
        duplicateSubmission.setSubmitters(new HashSet<>());
        submission.getSubmitters().forEach(s -> {
            AssignmentSubmissionSubmitter submitter = new AssignmentSubmissionSubmitter();
            BeanUtils.copyProperties(s, submitter);
            submitter.setId(null);
            submitter.setSubmission(duplicateSubmission);
            duplicateSubmission.getSubmitters().add(submitter);
        });
        duplicateSubmission.setDateCreated(Instant.now().plusSeconds(5));
        return duplicateSubmission;
    }

    private String readResourceToString(String resource) {
        InputStream is = this.getClass().getResourceAsStream(resource);
        BufferedReader br = new BufferedReader(new InputStreamReader(is));
        return br.lines().collect(Collectors.joining("\n"));
    }
}
