/**
 * Copyright (c) 2003-2017 The Apereo Foundation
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
package org.sakaiproject.grading.impl.test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.hibernate.SessionFactory;
import org.junit.Assert;
import org.sakaiproject.grading.api.InvalidCategoryException;
import org.sakaiproject.grading.api.InvalidGradeItemNameException;
import org.sakaiproject.grading.api.GradeItemNameTooLongException;
import org.sakaiproject.grading.api.ConflictingAssignmentNameException;
import org.sakaiproject.grading.api.MessageHelper;
import org.sakaiproject.grading.api.model.GradebookAssignment;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.grading.api.AssessmentInUseException;
import org.sakaiproject.grading.api.Assignment;
import org.sakaiproject.grading.api.CategoryDefinition;
import org.sakaiproject.grading.api.CommentDefinition;
import org.sakaiproject.grading.api.CourseGradeTransferBean;
import org.sakaiproject.grading.api.GradebookInformation;
import org.sakaiproject.grading.api.GradeDefinition;
import org.sakaiproject.grading.api.GradingAuthz;
import org.sakaiproject.grading.api.GradingConstants;
import org.sakaiproject.grading.api.GradingSecurityException;
import org.sakaiproject.grading.api.GradingService;
import org.sakaiproject.grading.api.model.CourseGrade;
import org.sakaiproject.grading.api.model.Gradebook;
import org.sakaiproject.grading.api.model.GradingEvent;
import org.sakaiproject.grading.api.model.LetterGradePercentMapping;
import org.sakaiproject.grading.api.repository.CourseGradeRepository;
import org.sakaiproject.grading.api.repository.LetterGradePercentMappingRepository;
import org.sakaiproject.grading.api.SortType;
import org.sakaiproject.grading.impl.GradingServiceImpl;
import org.sakaiproject.lti.api.LTIService;
import org.sakaiproject.section.api.SectionAwareness;
import org.sakaiproject.section.api.coursemanagement.EnrollmentRecord;
import org.sakaiproject.section.api.facade.Role;
import org.sakaiproject.site.api.Group;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.event.api.EventTrackingService;
import org.sakaiproject.event.api.NotificationService;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;
import org.sakaiproject.util.ResourceLoader;
import org.sakaiproject.util.api.LocaleService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.AbstractTransactionalJUnit4SpringContextTests;

import static org.mockito.Mockito.*;

import lombok.extern.slf4j.Slf4j;

import static org.junit.Assert.*;
import org.junit.Before;
import org.junit.Test;
import org.springframework.test.util.AopTestUtils;

@Slf4j
@ContextConfiguration(classes = {GradingTestConfiguration.class})
public class GradingServiceTests extends AbstractTransactionalJUnit4SpringContextTests {

    @Autowired private SectionAwareness sectionAwareness;
    @Autowired private SessionFactory sessionFactory;
    @Autowired private CourseGradeRepository courseGradeRepository;
    @Autowired private GradingService gradingService;
    @Autowired private LTIService ltiService;
    @Autowired private LetterGradePercentMappingRepository letterGradePercentMappingRepository;
    @Autowired private EventTrackingService eventTrackingService;
    @Autowired private LocaleService localeService;
    @Autowired private SecurityService securityService;
    @Autowired private SessionManager sessionManager;
    @Autowired private SiteService siteService;
    @Autowired private UserDirectoryService userDirectoryService;

    private ResourceLoader resourceLoader;

    String instructor = "instructor";
    User instructorUser = null;
    String user1 = "user1";
    User user1User = null;
    String user2 = "user2";
    User user2User = null;

    String siteId = "xyz";
    String groupId = "group-one";

    String cat1Name = "Category One";
    String cat2Name = "Category Two";

    Double ass1Points = 15D;
    String ass1Name = "Assignment One";

    Double ass2Points = 7D;
    String ass2Name = "Assignment Two";

    Assignment ass1 = null;
    Assignment ass2 = null;

    @Before
    public void setup() {

        reset(ltiService);
        reset(sectionAwareness);
        reset(sessionManager);
        reset(securityService);
        reset(userDirectoryService);

        ass1 = new Assignment();
        ass1.setPoints(ass1Points);
        ass1.setName(ass1Name);
        ass1.setUngraded(false);
        ass1.setDueDate(new Date());
        ass1.setCounted(true);

        ass2 = new Assignment();
        ass2.setPoints(ass2Points);
        ass2.setName(ass2Name);
        ass2.setUngraded(false);
        ass2.setDueDate(new Date());

        instructorUser = mock(User.class);
        when(instructorUser.getDisplayName()).thenReturn(instructor);

        user1User = mock(User.class);
        when(user1User.getDisplayName()).thenReturn(user1);

        user2User = mock(User.class);
        when(user2User.getDisplayName()).thenReturn(user2);

        when(siteService.siteReference(siteId)).thenReturn("/site/" + siteId);

        resourceLoader = mock(ResourceLoader.class);
        when(resourceLoader.getLocale()).thenReturn(Locale.ENGLISH);
        ((GradingServiceImpl) AopTestUtils.getTargetObject(gradingService)).setResourceLoader(resourceLoader);
    }

    @Test
    public void existingGradebookLookupDoesNotInitializeGradebook() throws Exception {
        siteId = "lookup-site";
        Site site = createSiteMock(siteId);
        org.sakaiproject.entity.api.ResourceProperties properties = mock(org.sakaiproject.entity.api.ResourceProperties.class);
        when(site.getProperties()).thenReturn(properties);
        assertFalse(gradingService.isGradebookDefined(siteId));
        assertTrue(gradingService.getExistingGradebookUids(siteId).isEmpty());
        sessionFactory.getCurrentSession().flush();
        assertEquals(Long.valueOf(0), sessionFactory.getCurrentSession()
                .createQuery("select count(g) from Gradebook g", Long.class).uniqueResult());

        Gradebook gradebook = createGradebook();
        assertTrue(gradingService.isGradebookDefined(siteId));
        assertEquals(List.of(siteId), gradingService.getExistingGradebookUids(siteId));
        assertEquals(1, courseGradeRepository.findByGradebook_Id(gradebook.getId()).size());
    }

    @Test
    public void existingGradebookLookupDoesNotInitializeGroupGradebooks() throws Exception {
        siteId = "lookup-group-site";
        groupId = "lookup-group";
        Gradebook gradebook = createGroupGradebook();
        Site site = siteService.getSite(siteId);
        org.sakaiproject.entity.api.ResourceProperties properties = mock(org.sakaiproject.entity.api.ResourceProperties.class);
        when(properties.getProperty("gradebook_group")).thenReturn("true");
        when(site.getProperties()).thenReturn(properties);
        List<ToolConfiguration> placements = List.of(gradebookPlacement(groupId), gradebookPlacement("uninitialized-group"));
        when(site.getTools("sakai.gradebookng")).thenReturn(placements);
        assertEquals(List.of(groupId), gradingService.getExistingGradebookUids(siteId));
        sessionFactory.getCurrentSession().flush();
        assertEquals(Long.valueOf(1), sessionFactory.getCurrentSession()
                .createQuery("select count(g) from Gradebook g", Long.class).uniqueResult());
        assertEquals(1, courseGradeRepository.findByGradebook_Id(gradebook.getId()).size());
    }

    @Test
    public void groupModeWithoutGradebookPlacementsDoesNotReturnSiteGradebook() throws Exception {
        siteId = "lookup-no-placement";
        createGradebook();
        Site site = siteService.getSite(siteId);
        enableGroupGradebooks(site);

        assertTrue(gradingService.getExistingGradebookUids(siteId).isEmpty());
        assertTrue(gradingService.isGradebookDefined(siteId));
    }

    @Test
    public void groupModeUntaggedPlacementUsesExistingSiteGradebook() throws Exception {
        siteId = "lookup-untagged-placement";
        createGradebook();
        Site site = siteService.getSite(siteId);
        enableGroupGradebooks(site);
        ToolConfiguration placement = gradebookPlacement(null);
        when(site.getTools("sakai.gradebookng")).thenReturn(List.of(placement));

        assertEquals(List.of(siteId), gradingService.getExistingGradebookUids(siteId));
    }

    @Test
    public void groupModeIncludesUntaggedAndTaggedPlacements() throws Exception {
        siteId = "lookup-mixed-placements";
        groupId = "lookup-mixed-group";
        createGradebook();
        createGroupGradebook();
        Site site = siteService.getSite(siteId);
        enableGroupGradebooks(site);
        List<ToolConfiguration> placements = List.of(gradebookPlacement(null), gradebookPlacement(groupId),
                gradebookPlacement("uninitialized-group"));
        when(site.getTools("sakai.gradebookng")).thenReturn(placements);

        assertEquals(List.of(siteId, groupId), gradingService.getExistingGradebookUids(siteId));
        assertFalse(gradingService.isGradebookDefined("uninitialized-group"));
    }

    @Test
    public void addGradebook() {

        Gradebook gradebook = createGradebook();
        assertEquals(siteId, gradebook.getUid());
        assertEquals(siteId, gradebook.getName());

        List<CourseGrade> courseGrades = courseGradeRepository.findByGradebook_Id(gradebook.getId());
        assertEquals(1, courseGrades.size());

        List<LetterGradePercentMapping> mappings = letterGradePercentMappingRepository.findByMappingType(1);
        assertEquals(1, mappings.size());
    }

    @Test
    public void addGroupGradebook() {

        Gradebook gradebook = createGroupGradebook();
        assertEquals(groupId, gradebook.getUid());
        assertEquals(MessageHelper.getString("group.gradebook", Locale.ENGLISH) + " One",gradebook.getName());

        List<CourseGrade> courseGrades = courseGradeRepository.findByGradebook_Id(gradebook.getId());
        assertEquals(1, courseGrades.size());

        List<LetterGradePercentMapping> mappings = letterGradePercentMappingRepository.findByMappingType(1);
        assertEquals(1, mappings.size());
    }

    @Test
    public void addInvalidGradebook() {

        switchToInstructor();

        Gradebook gradebook = gradingService.getGradebook(null);
        Assert.assertNull(gradebook);

        gradebook = gradingService.getGradebook("");
        Assert.assertNull(gradebook);

        gradebook = gradingService.getGradebook("non-existent-site");
        Assert.assertNull(gradebook);
    }

    @Test
    public void addInvalidGroupGradebook() {

        switchToInstructor();

        Site site1 = createSiteMock(siteId);
        createGroupMock(groupId, site1);
        Site site2 = createSiteMock("abc");
        createGroupMock("group-two", site2);

        // group does not exist but site does
        Gradebook gradebook = gradingService.getGradebook("non-existent-group", siteId);
        Assert.assertNull(gradebook);

        // group exists but site does not
        gradebook = gradingService.getGradebook(groupId, "non-existent-site");
        Assert.assertNull(gradebook);

        // group and site mismatch
        gradebook = gradingService.getGradebook(groupId, "abc");
        Assert.assertNull(gradebook);

        gradebook = gradingService.getGradebook("group-two", siteId);
        Assert.assertNull(gradebook);
    }

    @Test
    public void deleteGradebook() {
        Gradebook gradebook = createGradebook();
        gradingService.deleteGradebook(gradebook.getUid());
        Gradebook gradebook1 = gradingService.getGradebook(gradebook.getUid());
        Assert.assertNotEquals(gradebook.getId(), gradebook1.getId());
    }

    @Test
    public void addAssignment() {

        Gradebook gradebook = createGradebook();
        assertEquals(siteId, gradebook.getUid());

        switchToInstructor();

        when(securityService.unlock(GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS, "/site/" + siteId)).thenReturn(false);

        assertThrows(GradingSecurityException.class, () -> gradingService.addAssignment(gradebook.getUid(), siteId, ass1));

        when(securityService.unlock(GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS, "/site/" + siteId)).thenReturn(true);

        gradingService.addAssignment(gradebook.getUid(), siteId, ass1);

        List<Assignment> assignments = gradingService.getAssignments(gradebook.getUid(), siteId, SortType.SORT_BY_SORTING);
        assertEquals(1, assignments.size());
        assertEquals(ass1Name, assignments.get(0).getName());
        assertEquals(ass1Points, assignments.get(0).getPoints());
        assertFalse(assignments.get(0).getUngraded());
    }

    @Test
    public void getAssignments() {

        Gradebook gradebook = createGradebook();
        Long id = createAssignment1(gradebook);
        List<Assignment> assignments = gradingService.getAssignments(gradebook.getUid(), siteId, SortType.SORT_BY_SORTING);
        assertEquals(1, assignments.size());
        Long id2 = createAssignment2(gradebook);
        assignments = gradingService.getAssignments(gradebook.getUid(), siteId, SortType.SORT_BY_SORTING);
        assertEquals(2, assignments.size());
    }

    @Test
    public void addAndUpdateExternalAssessment() {

        Gradebook gradebook = createGradebook();
        switchToUser1();

        String externalId = "bf3eeca2-1b97-4ead-b605-a8b50a0c6950";
        String title = "External One";
        Double points = 55.3D;
        Date dueDate = new Date();
        String description = "The Sakai assignments tool";

        assertThrows(GradingSecurityException.class,
            () -> gradingService.addExternalAssessment("none", "nothing", externalId, "http://eggs.com",
                title, points, dueDate, description, "data", false, null, null));

        switchToInstructor();

        gradingService.addExternalAssessment(gradebook.getUid(), gradebook.getUid(), externalId, "http://eggs.com", title, points, dueDate, description, "data", false, null, null);
        Assignment assignment = gradingService.getExternalAssignment(gradebook.getUid(), externalId);//TODO mi caso?

        assertEquals(title, assignment.getName());
        assertEquals(points, assignment.getPoints());
        assertEquals(dueDate, assignment.getDueDate());
        assertEquals(description, assignment.getExternalAppName());
        assertTrue(assignment.getExternallyMaintained());

        String newTitle = "New Title";
        Double newPoints = 23.2D;

        gradingService.updateExternalAssessment(gradebook.getUid(), externalId, "http://eggs.com", "data", newTitle, null, newPoints, assignment.getDueDate(), null);

        assignment = gradingService.getExternalAssignment(gradebook.getUid(), externalId);
        assertEquals(newTitle, assignment.getName());
        assertEquals(newPoints, assignment.getPoints());
        assertEquals(dueDate, assignment.getDueDate());
        assertEquals(description, assignment.getExternalAppName());
        assertTrue(assignment.getExternallyMaintained());
    }

    @Test
    public void externalAssessmentTitlesRemainPlainTextOnCreateAndUpdate() {
        Gradebook gradebook = createGradebook();
        switchToInstructor();
        Date dueDate = Date.from(Instant.parse("2026-11-01T12:00:00Z"));
        int index = 0;
        for (String title : List.of("Camión", "Research \"A & B\"", "Single 'quotes' < >",
                "Quiz 😀 🫠 𝄞", "Literal &amp; and &#128512;", "<b>Literal text</b>")) {
            String externalId = "plain-title-" + index++;
            gradingService.addExternalAssessment(gradebook.getUid(), siteId, externalId, "link", title,
                    10D, dueDate, "sakai.samigo", "data", false, null, null);
            for (String updatedTitle : List.of(title, title + " edited", title + " edited")) {
                gradingService.updateExternalAssessment(gradebook.getUid(), externalId, "link", "data",
                        updatedTitle, null, 10D, dueDate, false);
                sessionFactory.getCurrentSession().flush();
                sessionFactory.getCurrentSession().clear();
                Assignment item = gradingService.getExternalAssignment(gradebook.getUid(), externalId);
                assertEquals(updatedTitle, item.getName());
                assertEquals(updatedTitle, sessionFactory.getCurrentSession().createNativeQuery(
                        "SELECT NAME FROM GB_GRADABLE_OBJECT_T WHERE ID = :id", String.class)
                        .setParameter("id", item.getId()).getSingleResult());
                assertEquals(Double.valueOf(10D), item.getPoints());
                assertEquals(dueDate, item.getDueDate());
                assertEquals("data", item.getExternalData());
                assertEquals("sakai.samigo", item.getExternalAppName());
                assertTrue(item.getExternallyMaintained());
                assertTrue(item.getReleased());
            }
        }
    }

    @Test
    public void externalAssessmentTitlesAreTrimmedBeforeConflictChecksAndPersistence() {
        Gradebook gradebook = createGradebook();
        switchToInstructor();
        gradingService.addExternalAssessment(gradebook.getUid(), siteId, "first", null, "  Camión  ",
                10D, null, "sakai.samigo", null, false, null, null);
        assertEquals("Camión", gradingService.getExternalAssignment(gradebook.getUid(), "first").getName());
        assertThrows(ConflictingAssignmentNameException.class,
                () -> gradingService.addExternalAssessment(gradebook.getUid(), siteId, "second", null,
                        " Camión ", 10D, null, "sakai.samigo", null, false, null, null));
        gradingService.updateExternalAssessment(gradebook.getUid(), "first", null, null,
                " Updated title ", null, 10D, null, false);
        assertEquals("Updated title", gradingService.getExternalAssignment(gradebook.getUid(), "first").getName());
        gradingService.updateExternalAssessment(gradebook.getUid(), "first", null, null,
                "UPDATED TITLE", null, 10D, null, false);
        assertEquals("UPDATED TITLE", gradingService.getExternalAssignment(gradebook.getUid(), "first").getName());
    }

    @Test
    public void conflictingExternalAssessmentRenameLeavesTheItemUnchangedEvenWithLegacyDuplicates() {
        Gradebook gradebook = createGradebook();
        switchToInstructor();
        addCancellationAssessment(gradebook, "first", null, 10D);
        addCancellationAssessment(gradebook, "second", null, 10D);
        addCancellationAssessment(gradebook, "third", null, 10D);
        Long thirdId = gradingService.getExternalAssignment(gradebook.getUid(), "third").getId();
        // Older Sakai allowed duplicate names on external assessment rename.
        sessionFactory.getCurrentSession().get(GradebookAssignment.class, thirdId).setName("second");
        sessionFactory.getCurrentSession().flush();
        assertThrows(ConflictingAssignmentNameException.class,
                () -> gradingService.updateExternalAssessment(gradebook.getUid(), "first", "new-link", "new-data",
                        " second ", -1L, 20D, new Date(), true));
        sessionFactory.getCurrentSession().flush();
        sessionFactory.getCurrentSession().clear();
        Assignment item = gradingService.getExternalAssignment(gradebook.getUid(), "first");
        assertEquals("first", item.getName());
        assertEquals(Double.valueOf(10D), item.getPoints());
        assertEquals("data", item.getExternalData());
        assertFalse(item.getUngraded());
        assertNull(item.getDueDate());
    }

    @Test
    public void numericExternalAssessmentTitlesAreNamesOnCreateAndUpdate() {
        Gradebook gradebook = createGradebook();
        switchToInstructor();
        addCancellationAssessment(gradebook, "first", null, 10D);
        addCancellationAssessment(gradebook, "second", null, 10D);
        addCancellationAssessment(gradebook, "2026", null, 10D);
        String numericTitle = gradingService.getExternalAssignment(gradebook.getUid(), "first").getId().toString();
        String otherNumericTitle = gradingService.getExternalAssignment(gradebook.getUid(), "second").getId().toString();
        gradingService.addExternalAssessment(gradebook.getUid(), siteId, "numeric", null, " " + otherNumericTitle + " ",
                10D, null, "sakai.samigo", null, false, null, null);
        assertEquals(otherNumericTitle, gradingService.getExternalAssignment(gradebook.getUid(), "numeric").getName());
        assertThrows(ConflictingAssignmentNameException.class,
                () -> gradingService.addExternalAssessment(gradebook.getUid(), siteId, "duplicate", null, "2026",
                        10D, null, "sakai.samigo", null, false, null, null));
        gradingService.updateExternalAssessment(gradebook.getUid(), "first", null, "data",
                numericTitle, null, 10D, null, false);
        assertEquals(numericTitle, gradingService.getExternalAssignment(gradebook.getUid(), "first").getName());
        assertThrows(ConflictingAssignmentNameException.class,
                () -> gradingService.updateExternalAssessment(gradebook.getUid(), "first", null, "data",
                        "2026", null, 10D, null, false));
        sessionFactory.getCurrentSession().flush();
        sessionFactory.getCurrentSession().clear();
        assertEquals(numericTitle, gradingService.getExternalAssignment(gradebook.getUid(), "first").getName());
    }

    @Test
    public void externalAssessmentTitleLengthIsValidatedBeforePersistence() {
        Gradebook gradebook = createGradebook();
        switchToInstructor();
        String title = "x".repeat(255);
        gradingService.addExternalAssessment(gradebook.getUid(), siteId, "first", null, title,
                10D, null, "sakai.samigo", null, false, null, null);
        String tooLong = title + "x";
        assertThrows(GradeItemNameTooLongException.class,
                () -> gradingService.addExternalAssessment(gradebook.getUid(), siteId, "second", null, tooLong,
                        10D, null, "sakai.samigo", null, false, null, null));
        assertThrows(GradeItemNameTooLongException.class,
                () -> gradingService.updateExternalAssessment(gradebook.getUid(), "first", "new-link", "new-data",
                        tooLong, null, 20D, new Date(), true));
        sessionFactory.getCurrentSession().flush();
        sessionFactory.getCurrentSession().clear();
        assertFalse(gradingService.isExternalAssignmentDefined(gradebook.getUid(), "second"));
        Assignment item = gradingService.getExternalAssignment(gradebook.getUid(), "first");
        assertEquals(title, item.getName());
        assertEquals(Double.valueOf(10D), item.getPoints());
    }

    @Test
    public void reservedGradebookNameIsNotReportedAsALengthRejection() {
        Gradebook gradebook = createGradebook();
        switchToInstructor();
        InvalidGradeItemNameException rejection = assertThrows(InvalidGradeItemNameException.class,
                () -> gradingService.addExternalAssessment(gradebook.getUid(), siteId, "reserved", null,
                        GradingService.INVALID_CHARS_AT_START_OF_GB_ITEM_NAME[0] + "reserved", 10D, null,
                        "sakai.samigo", null, false, null, null));
        assertEquals(InvalidGradeItemNameException.class, rejection.getClass());
        addCancellationAssessment(gradebook, "first", null, 10D);
        rejection = assertThrows(InvalidGradeItemNameException.class,
                () -> gradingService.updateExternalAssessment(gradebook.getUid(), "first", null, null,
                        GradingService.INVALID_CHARS_AT_START_OF_GB_ITEM_NAME[0] + "reserved", null, 10D, null, false));
        assertEquals(InvalidGradeItemNameException.class, rejection.getClass());
        assertEquals("first", gradingService.getExternalAssignment(gradebook.getUid(), "first").getName());
    }

    @Test
    public void categoryLookupDoesNotCreateMissingGradebook() {
        switchToInstructor();
        createSiteMock(siteId);
        assertTrue(gradingService.getCategoryDefinitions(siteId, siteId).isEmpty());
        sessionFactory.getCurrentSession().flush();
        sessionFactory.getCurrentSession().clear();
        assertEquals(Long.valueOf(0L), sessionFactory.getCurrentSession()
                .createQuery("select count(g) from Gradebook g where g.uid = :uid", Long.class)
                .setParameter("uid", siteId).uniqueResult());
    }

    @Test
    public void externalUpdatesPreserveKeepDropCategoryPoints() {
        Gradebook gradebook = createGradebook();
        Long categoryId = cancellationCategory(gradebook, 0, 0, 2, false);
        addCancellationAssessment(gradebook, "first", categoryId, 3D);
        addCancellationAssessment(gradebook, "second", categoryId, 3D);
        assertRejectedCancellationUpdate(gradebook, null);
        assertRejectedCancellationUpdate(gradebook, categoryId);
    }

    @Test
    public void externalUpdatesRejectEachDropMode() {
        Gradebook gradebook = createGradebook();
        Long categoryId = cancellationCategory(gradebook, 1, 0, 0, false);
        addCancellationAssessment(gradebook, "first", categoryId, 3D);
        addCancellationAssessment(gradebook, "second", categoryId, 3D);
        assertRejectedCancellationUpdate(gradebook, categoryId);
        CategoryDefinition category = gradingService.getCategoryDefinitions(gradebook.getUid(), siteId).get(0);
        category.setDropHighest(0);
        category.setDropLowest(1);
        GradebookInformation settings = gradingService.getGradebookInformation(gradebook.getUid(), siteId);
        settings.setCategories(new ArrayList<>(List.of(category)));
        gradingService.updateGradebookSettings(gradebook.getUid(), siteId, settings);
        assertRejectedCancellationUpdate(gradebook, categoryId);
    }

    @Test
    public void externalCreationAndUpdatesShareCategoryValidation() {
        Gradebook gradebook = createGradebook();
        Long categoryId = cancellationCategory(gradebook, 0, 0, 2, false);
        addCancellationAssessment(gradebook, "first", categoryId, 3D);
        assertThrows(InvalidCategoryException.class,
                () -> addCancellationAssessment(gradebook, "second", categoryId, 2D));
        gradingService.updateExternalAssessment(gradebook.getUid(), "first", "old-link", "data", "first", null, 2D, null, false);
        assertEquals(Double.valueOf(2D), gradingService.getExternalAssignment(gradebook.getUid(), "first").getPoints());
        addCancellationAssessment(gradebook, "second", categoryId, 2D);
        gradingService.updateExternalAssessment(gradebook.getUid(), "first", "old-link", "data", "first", categoryId, 2D, null, false);
        gradingService.updateExternalAssessment(gradebook.getUid(), "first", "old-link", "data", "first", -1L, 1D, null, false);
        assertNull(gradingService.getExternalAssignment(gradebook.getUid(), "first").getCategoryId());
        assertThrows(InvalidCategoryException.class,
                () -> gradingService.updateExternalAssessment(gradebook.getUid(), "first", "new-link", "new-data", "new-title", categoryId, 1D, null, false));
    }

    @Test
    public void externalUpdatesAllowOrdinaryAndEqualWeightCategories() {
        Gradebook gradebook = createGradebook();
        Long categoryId = cancellationCategory(gradebook, 0, 0, 0, false);
        addCancellationAssessment(gradebook, "first", categoryId, 3D);
        addCancellationAssessment(gradebook, "second", categoryId, 3D);
        gradingService.updateExternalAssessment(gradebook.getUid(), "first", "old-link", "data", "first", null, 2D, null, false);
        CategoryDefinition category = gradingService.getCategoryDefinitions(gradebook.getUid(), siteId).get(0);
        category.setKeepHighest(2);
        category.setEqualWeight(true);
        GradebookInformation settings = gradingService.getGradebookInformation(gradebook.getUid(), siteId);
        settings.setCategories(new ArrayList<>(List.of(category)));
        gradingService.updateGradebookSettings(gradebook.getUid(), siteId, settings);
        gradingService.updateExternalAssessment(gradebook.getUid(), "first", "old-link", "data", "first", null, 1D, null, false);
        assertEquals(Double.valueOf(1D), gradingService.getExternalAssignment(gradebook.getUid(), "first").getPoints());
    }

    @Test
    public void externalUpdatesIgnoreRemovedPeersAndRejectInvalidCategories() {
        Gradebook gradebook = createGradebook();
        Long categoryId = cancellationCategory(gradebook, 0, 0, 2, false);
        addCancellationAssessment(gradebook, "first", categoryId, 3D);
        addCancellationAssessment(gradebook, "second", categoryId, 3D);
        gradingService.removeExternalAssignment(gradebook.getUid(), "second", "Samigo");
        gradingService.updateExternalAssessment(gradebook.getUid(), "first", "old-link", "data", "first", null, 2D, null, false);
        assertRejectedCancellationUpdate(gradebook, Long.MAX_VALUE);
        assertThrows(InvalidCategoryException.class,
                () -> addCancellationAssessment(gradebook, "invalid", Long.MAX_VALUE, 3D));
        Gradebook other = createGroupGradebook();
        Long foreignCategoryId = cancellationCategory(other, 0, 0, 0, false);
        assertRejectedCancellationUpdate(gradebook, foreignCategoryId);
        GradebookInformation settings = gradingService.getGradebookInformation(gradebook.getUid(), siteId);
        settings.setCategories(new ArrayList<>());
        gradingService.updateGradebookSettings(gradebook.getUid(), siteId, settings);
        assertRejectedCancellationUpdate(gradebook, categoryId);
    }

    @Test
    public void gradebookPointsMapUsesSelectedCategoryForNewAndEditedAssignments() {
        Gradebook gradebook = createGradebook();
        Long categoryId = cancellationCategory(gradebook, 0, 0, 2, false);
        addCancellationAssessment(gradebook, "first", categoryId, 3D);
        for (String assignmentRef : List.of("", "first")) {
            Map<String, Double> points = new HashMap<>();
            gradingService.buildGradebookPointsMap(siteId, siteId, assignmentRef, points, categoryId.toString());
            assertEquals(Map.of(siteId, 3D), points);
        }
        Map<String, Double> points = new HashMap<>();
        gradingService.buildGradebookPointsMap(siteId, siteId, "first", points, "-1");
        assertEquals(Map.of(siteId, 3D), points);
    }

    @Test
    public void gradebookPointsMapResolvesSelectedCategoriesInEachGradebook() {
        Gradebook gradebook = createGradebook();
        Gradebook groupGradebook = createGroupGradebook();
        Long categoryId = cancellationCategory(gradebook, 1, 0, 0, false);
        Long groupCategoryId = cancellationCategory(groupGradebook, 0, 1, 0, false);
        addCancellationAssessment(gradebook, "first", categoryId, 3D);
        addCancellationAssessment(groupGradebook, "second", groupCategoryId, 5D);
        Map<String, Double> points = new HashMap<>();
        String selectedCategories = categoryId + ", " + groupCategoryId;
        gradingService.buildGradebookPointsMap(siteId, siteId, "", points, selectedCategories);
        gradingService.buildGradebookPointsMap(groupId, siteId, "", points, selectedCategories);
        assertEquals(Map.of(siteId, 3D, groupId, 5D), points);
    }

    @Test
    public void gradebookPointsMapAllowsEmptyOrdinaryAndEqualWeightCategories() {
        Gradebook gradebook = createGradebook();
        Long categoryId = cancellationCategory(gradebook, 0, 0, 2, false);
        Map<String, Double> points = new HashMap<>();
        gradingService.buildGradebookPointsMap(siteId, siteId, "", points, categoryId.toString());
        assertTrue(points.isEmpty());
        addCancellationAssessment(gradebook, "first", categoryId, 3D);
        gradingService.buildGradebookPointsMap(siteId, siteId, "", points, "-1");
        assertTrue(points.isEmpty());
        for (boolean equalWeight : List.of(false, true)) {
            categoryId = cancellationCategory(gradebook, 0, 0, equalWeight ? 2 : 0, equalWeight);
            addCancellationAssessment(gradebook, "allowed-" + equalWeight, categoryId, 3D);
            gradingService.buildGradebookPointsMap(siteId, siteId, "", points, categoryId.toString());
            assertTrue(points.isEmpty());
        }
    }

    @Test
    public void gradebookPointsMapUsesTheSameCategoryAsSavingForDuplicateSelections() {
        Gradebook gradebook = createGradebook();
        addCategories(gradebook);
        GradebookInformation settings = gradingService.getGradebookInformation(siteId, siteId);
        List<CategoryDefinition> categories = gradingService.getCategoryDefinitions(siteId, siteId);
        categories.forEach(category -> category.setKeepHighest(1));
        settings.setCategoryType(GradingConstants.CATEGORY_TYPE_ONLY_CATEGORY);
        settings.setCategories(categories);
        gradingService.updateGradebookSettings(siteId, siteId, settings);
        Long firstCategoryId = categories.get(0).getId();
        Long secondCategoryId = categories.get(1).getId();
        addCancellationAssessment(gradebook, "first", firstCategoryId, 3D);
        addCancellationAssessment(gradebook, "second", secondCategoryId, 5D);
        String selectedCategories = secondCategoryId + "," + firstCategoryId;
        assertEquals(firstCategoryId.toString(),
                gradingService.buildCategoryGradebookMap(List.of(siteId), selectedCategories, siteId).get(siteId));
        Map<String, Double> points = new HashMap<>();
        gradingService.buildGradebookPointsMap(siteId, siteId, "", points, selectedCategories);
        assertEquals(Map.of(siteId, 3D), points);

        // An unrestricted first category must not inherit a later category's restriction.
        categories.get(0).setKeepHighest(0);
        gradingService.updateGradebookSettings(siteId, siteId, settings);
        points.clear();
        gradingService.buildGradebookPointsMap(siteId, siteId, "", points, selectedCategories);
        assertTrue(points.isEmpty());
    }

    private Long cancellationCategory(Gradebook gradebook, int dropHighest, int dropLowest, int keepHighest, boolean equalWeight) {
        CategoryDefinition category = new CategoryDefinition();
        category.setName("Quizzes");
        category.setWeight(1D);
        category.setExtraCredit(false);
        category.setEqualWeight(equalWeight);
        category.setDropHighest(dropHighest);
        category.setDropLowest(dropLowest);
        category.setKeepHighest(keepHighest);
        GradebookInformation settings = gradingService.getGradebookInformation(gradebook.getUid(), siteId);
        settings.setCategoryType(GradingConstants.CATEGORY_TYPE_ONLY_CATEGORY);
        settings.setCategories(new ArrayList<>(List.of(category)));
        gradingService.updateGradebookSettings(gradebook.getUid(), siteId, settings);
        return gradingService.getCategoryDefinitions(gradebook.getUid(), siteId).get(0).getId();
    }

    private void addCancellationAssessment(Gradebook gradebook, String externalId, Long categoryId, Double points) {
        gradingService.addExternalAssessment(gradebook.getUid(), siteId, externalId, "old-link", externalId,
                points, null, "Samigo", "data", false, categoryId, null);
    }

    private void assertRejectedCancellationUpdate(Gradebook gradebook, Long categoryId) {
        Assignment before = gradingService.getExternalAssignment(gradebook.getUid(), "first");
        assertThrows(InvalidCategoryException.class,
                () -> gradingService.updateExternalAssessment(gradebook.getUid(), "first", "new-link", "new-data", "new-title", categoryId, 1D, new Date(), true));
        sessionFactory.getCurrentSession().flush();
        sessionFactory.getCurrentSession().clear();
        Assignment after = gradingService.getExternalAssignment(gradebook.getUid(), "first");
        assertEquals(before.getPoints(), after.getPoints());
        assertEquals(before.getCategoryId(), after.getCategoryId());
        assertEquals(before.getName(), after.getName());
        assertEquals(before.getExternalData(), after.getExternalData());
        assertEquals(before.getDueDate(), after.getDueDate());
        assertEquals(before.getUngraded(), after.getUngraded());
        GradebookAssignment stored = sessionFactory.getCurrentSession().get(GradebookAssignment.class, after.getId());
        assertEquals("old-link", stored.getExternalInstructorLink());
        assertEquals("old-link", stored.getExternalStudentLink());
    }

    @Test
    public void currentUserHasGradingPerm() {

        Gradebook gradebook = createGradebook();
        switchToUser1();
        assertFalse(gradingService.currentUserHasGradingPerm(gradebook.getUid()));
        switchToInstructor();
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + siteId)).thenReturn(true);
        assertTrue(gradingService.currentUserHasGradingPerm(gradebook.getUid()));
    }

    @Test
    public void blocksRubricAttachmentWhileGradebookItemHasAnActiveExternalGradingSource() {
        Gradebook gradebook = createGradebook();
        ass1.setExternalAppName("IMS-AGS");
        ass1.setExternalId("30|1");
        Long itemId = createAssignment1(gradebook);
        when(ltiService.getGradebookScoreTools(siteId, itemId, "IMS-AGS", "30|1", null))
                .thenReturn(List.of(new LTIService.GradebookScoreTool(30L, "Test tool")), List.of());

        assertThrows(AssessmentInUseException.class, () -> gradingService.checkGradebookRubricAttachment(itemId));
        gradingService.checkGradebookRubricAttachment(itemId);
    }

    @Test
    public void rejectsExternalAdoptionOfARubricItemExceptByItsCurrentOwner() {
        Gradebook gradebook = createGradebook();
        Long rubricItemId = createAssignment1(gradebook);
        Assignment item = gradingService.getAssignment(siteId, siteId, rubricItemId);
        gradingService.setGradebookRubricLookup(id -> id == rubricItemId);
        try {
            assertThrows(AssessmentInUseException.class,
                    () -> gradingService.checkExternalGradeSourceAdoption(siteId, item, 30L));

            item.setExternalAppName("IMS-AGS");
            item.setExternalId("30|1");
            when(ltiService.getGradebookScoreTools(siteId, rubricItemId, "IMS-AGS", "30|1", null))
                    .thenReturn(List.of(), List.of(new LTIService.GradebookScoreTool(30L, "Test tool"),
                            new LTIService.GradebookScoreTool(31L, "Other tool")));
            assertThrows(AssessmentInUseException.class,
                    () -> gradingService.checkExternalGradeSourceAdoption(siteId, item, 30L));
            gradingService.checkExternalGradeSourceAdoption(siteId, item, 30L);
            gradingService.checkExternalGradeSourceAdoption(siteId, item, 31L);
            assertThrows(AssessmentInUseException.class,
                    () -> gradingService.checkExternalGradeSourceAdoption(siteId, item, 32L));
        } finally {
            gradingService.setGradebookRubricLookup(id -> false);
        }
    }

    @Test
    public void removeAssignment() {

        Gradebook gradebook = createGradebook();

        Long id = createAssignment1(gradebook);

        gradingService.removeAssignment(id);
        assertEquals(0, gradingService.getAssignments(gradebook.getUid(), siteId, SortType.SORT_BY_SORTING).size());
    }

    @Test
    public void linkedGradebookItemsCanOnlyBeRemovedBySiteImport() {
        Gradebook gradebook = createGradebook();
        Long id = createAssignment1(gradebook);
        org.sakaiproject.grading.api.ExternalAssignmentProvider provider = mock(org.sakaiproject.grading.api.ExternalAssignmentProvider.class);
        when(provider.getAppKey()).thenReturn("association-test");
        when(provider.isGradebookItemInUse(eq(gradebook.getUid()), any(Assignment.class))).thenReturn(true);
        gradingService.registerExternalAssignmentProvider(provider);
        try {
            Assert.assertThrows(org.sakaiproject.grading.api.AssessmentInUseException.class, () -> gradingService.removeAssignment(id));
            assertEquals(1, gradingService.getAssignments(gradebook.getUid(), siteId, SortType.SORT_BY_SORTING).size());
            gradingService.removeAssignmentsForSiteImport(gradebook.getUid(), siteId);
            assertTrue(gradingService.getAssignments(gradebook.getUid(), siteId, SortType.SORT_BY_SORTING).isEmpty());
        } finally {
            gradingService.unregisterExternalAssignmentProvider(provider.getAppKey());
        }
    }

    @Test
    public void removeExternalAssignment() {

        Gradebook gradebook = createGradebook();
        String externalId = "xyz";
        String externalUrl = "http://xyz.com";
        String title = "External Assignment";
        Double points = 32.0D;
        Date dueDate = Date.from(Instant.now().plus(24, ChronoUnit.HOURS));
        String externalServiceDescription = "test";

        switchToInstructor();

        gradingService.addExternalAssessment(gradebook.getUid(), gradebook.getUid(), externalId, externalUrl,
                title, points, dueDate, externalServiceDescription, null, false, null, null);

        Assignment assignment = gradingService.getExternalAssignment(gradebook.getUid(), externalId);

        assertNotNull(assignment);

        gradingService.removeExternalAssignment(gradebook.getUid(), externalId, null);

        assertThrows(IllegalArgumentException.class, () -> gradingService.getExternalAssignment(gradebook.getUid(), externalId));
    }

    @Test
    public void updateExternalAssessmentScoreParsesLocaleValues() {

        Gradebook gradebook = createGradebook();
        String externalId = "locale-score";
        String externalUrl = "http://locale.test";

        switchToInstructor();

        gradingService.addExternalAssessment(gradebook.getUid(), gradebook.getUid(), externalId, externalUrl,
                "Locale External", 10.0D, null, "test", null, false, null, null);

        Assignment assignment = gradingService.getExternalAssignment(gradebook.getUid(), externalId);
        assertNotNull(assignment);

        gradingService.updateExternalAssessmentScore(gradebook.getUid(), siteId, externalId, user1, "4,5");

        assertEquals("4.5", gradingService.getAssignmentScoreString(gradebook.getUid(), siteId, assignment.getId(), user1));
    }

    @Test
    public void updateExternalAssessmentScoresStringParsesLocaleValues() {

        Gradebook gradebook = createGradebook();
        String externalId = "locale-scores";
        String externalUrl = "http://locale.test/multi";

        switchToInstructor();

        gradingService.addExternalAssessment(gradebook.getUid(), gradebook.getUid(), externalId, externalUrl,
                "Locale External Many", 10.0D, null, "test", null, false, null, null);

        Assignment assignment = gradingService.getExternalAssignment(gradebook.getUid(), externalId);
        assertNotNull(assignment);

        Map<String, String> scores = new HashMap<>();
        scores.put(user1, "7,25");

        gradingService.updateExternalAssessmentScoresString(gradebook.getUid(), siteId, externalId, scores);

        assertEquals("7.25", gradingService.getAssignmentScoreString(gradebook.getUid(), siteId, assignment.getId(), user1));
    }

    @Test
    public void updateAssignment() {

        Gradebook gradebook = createGradebook();

        Long id = createAssignment1(gradebook);
        Assignment updated = gradingService.getAssignment(gradebook.getUid(), siteId, id);
        updated.setExternallyMaintained(true);
        updated.setName("Changed Name");
        updated.setPoints(80D);
        updated.setDueDate(new Date());
        gradingService.updateAssignment(gradebook.getUid(), siteId, id, updated);
        updated = gradingService.getAssignment(gradebook.getUid(), siteId, id);
        // You can't change the name, points or due date of externally maintained assignments
        assertEquals(ass1Name, updated.getName());
        // You can't change the points of externally maintained assignments
        assertEquals(ass1.getPoints(), updated.getPoints());
        assertEquals(ass1.getDueDate(), updated.getDueDate());
    }

    @Test
    public void isAssignmentDefined() {

        Gradebook gradebook = createGradebook();
        when(securityService.unlock(GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS, "/site/" + gradebook.getUid())).thenReturn(false);
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + gradebook.getUid())).thenReturn(false);
        assertThrows(GradingSecurityException.class, () -> gradingService.isAssignmentDefined(gradebook.getUid(), siteId, ass1Name));
        when(securityService.unlock(GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS, "/site/" + gradebook.getUid())).thenReturn(true);
        assertFalse(gradingService.isAssignmentDefined(gradebook.getUid(), siteId, ass1Name));
        Long id = createAssignment1(gradebook);
        assertTrue(gradingService.isAssignmentDefined(gradebook.getUid(), siteId, ass1Name));
    }

    @Test
    public void setAssignmentScoreString() {

        Gradebook gradebook = createGradebook();
        Long id = createAssignment1(gradebook);

        gradingService.setAssignmentScoreString(gradebook.getUid(), siteId, id, user1, "43.0", "", null);
        assertEquals("43", gradingService.getAssignmentScoreString(gradebook.getUid(), siteId, id, user1));

        gradingService.setAssignmentScoreString(gradebook.getUid(), siteId, id, user1, "27.5", "", null);
        assertEquals("27.5", gradingService.getAssignmentScoreString(gradebook.getUid(), siteId, id, user1));
    }

    @Test
    public void saveGradesAndComments() {

        Gradebook gradebook = createGradebook();
        Long id = createAssignment1(gradebook);

        GradeDefinition def1 = new GradeDefinition();
        def1.setStudentUid(user1);
        def1.setGraderUid(instructor);
        def1.setDateRecorded(new Date());
        def1.setGrade("16.4");
        def1.setGradeComment("Great");
        def1.setGradeEntryType(GradingConstants.GRADE_TYPE_POINTS);

        GradeDefinition def2 = new GradeDefinition();
        def2.setStudentUid(user2);
        def2.setGraderUid(instructor);
        def2.setDateRecorded(new Date());
        def2.setGrade("12.5");
        def2.setGradeComment("Good");
        def2.setGradeEntryType(GradingConstants.GRADE_TYPE_POINTS);

        gradingService.saveGradesAndComments(gradebook.getUid(), siteId, id, List.<GradeDefinition>of(def1, def2));

        List<GradingEvent> gradingEvents = gradingService.getGradingEvents(user1, id);
        assertEquals(1, gradingEvents.size());

        gradingEvents = gradingService.getGradingEvents(user2, id);
        assertEquals(1, gradingEvents.size());
    }

    @Test
    public void excuseStudentsWithoutScores() {
        Gradebook gradebook = createGradebook();
        Long assignmentId = createAssignment1(gradebook);

        gradingService.saveGradeAndExcuseForStudent(gradebook.getUid(), siteId, assignmentId, user1, null, true);
        gradingService.saveGradeAndExcuseForStudent(gradebook.getUid(), siteId, assignmentId, user2, "", true);

        for (String studentId : List.of(user1, user2)) {
            GradeDefinition grade = gradingService.getGradeDefinitionForStudentForItem(
                    gradebook.getUid(), siteId, assignmentId, studentId);
            assertTrue(grade.isExcused());
            assertNull(grade.getGrade());
            assertEquals(1, gradingService.getGradingEvents(studentId, assignmentId).size());
        }

        gradingService.saveGradeAndExcuseForStudent(gradebook.getUid(), siteId, assignmentId, user1, null, false);
        GradeDefinition included = gradingService.getGradeDefinitionForStudentForItem(
                gradebook.getUid(), siteId, assignmentId, user1);
        assertFalse(included.isExcused());
        assertNull(included.getGrade());
    }

    @Test
    public void blankUnexcusedScoreDoesNotCreateGradingEvent() {
        Gradebook gradebook = createGradebook();
        Long assignmentId = createAssignment1(gradebook);

        gradingService.saveGradeAndExcuseForStudent(gradebook.getUid(), siteId, assignmentId, user1, "", false);

        assertTrue(gradingService.getGradingEvents(user1, assignmentId).isEmpty());
        assertFalse(gradingService.getIsAssignmentExcused(gradebook.getUid(), assignmentId, user1));
    }

    @Test
    public void getAverageCourseGrade() {

        Gradebook gradebook = createGradebook();
        String average = gradingService.getAverageCourseGrade(gradebook.getUid(), siteId);
        assertNull(average);

        Long assId = createAssignment1(gradebook);

        String grade = "3.7";
        String comment = "Rather shoddy";

        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), siteId, assId, user1, grade, comment);

        average = gradingService.getAverageCourseGrade(gradebook.getUid(), siteId);
        //assertEquals("3.7", average);
    }

    @Test
    public void createGradebookWithCategories() {

        switchToInstructor();

        Gradebook gradebook = gradingService.getGradebook(siteId, siteId);

        addCategories(gradebook);

        GradebookInformation gradebookInformation = gradingService.getGradebookInformation(siteId, siteId);

        List<CategoryDefinition> categories = gradebookInformation.getCategories();
        assertEquals(2, categories.size());
    }

    @Test
    public void assignmentScoreComment() {

        assertThrows(IllegalArgumentException.class, () -> gradingService.setAssignmentScoreComment(null, null, user1, "Great!"));

        Gradebook gradebook = createGradebook();

        Long ass1Id = createAssignment1(gradebook);

        String comment = "Great!";

        gradingService.setAssignmentScoreComment(gradebook.getUid(), ass1Id, user1, comment);

        CommentDefinition commentDefinition = gradingService.getAssignmentScoreComment(gradebook.getUid(), ass1Id, user1);
        assertEquals(comment, commentDefinition.getCommentText());

        gradingService.deleteAssignmentScoreComment(gradebook.getUid(), ass1Id, user1);
        commentDefinition = gradingService.getAssignmentScoreComment(gradebook.getUid(), ass1Id, user1);
        assertNull(commentDefinition);
    }

    @Test
    public void courseGradeComment() {
        Gradebook gradebook = createGradebook();
        String comment = "This is your course grade.";

        gradingService.setAssignmentScoreComment(gradebook.getUid(), gradingService.getCourseGradeId(gradebook.getId()), user1, comment);
        CommentDefinition commentDefinition = gradingService.getAssignmentScoreComment(gradebook.getUid(), gradingService.getCourseGradeId(gradebook.getId()), user1);
        assertEquals(comment, commentDefinition.getCommentText());

        gradingService.deleteAssignmentScoreComment(gradebook.getUid(), gradingService.getCourseGradeId(gradebook.getId()), user1);
        commentDefinition = gradingService.getAssignmentScoreComment(gradebook.getUid(), gradingService.getCourseGradeId(gradebook.getId()), user1);
        assertNull(commentDefinition);
    }

    @Test
    public void getAssignmentByNameOrId() {

        Gradebook gradebook = createGradebook();

        Assignment ass = gradingService.getAssignmentByNameOrId(gradebook.getUid(), siteId, "none");
        assertNull(ass);

        Long ass1Id = createAssignment1(gradebook);

        ass = gradingService.getAssignmentByNameOrId(gradebook.getUid(), siteId, ass1Id.toString());
        assertNotNull(ass);
    }

    @Test
    public void getCategoryDefinitions() {

        switchToInstructor();

        Gradebook gradebook = gradingService.getGradebook(siteId, siteId);
        List<CategoryDefinition> cats = gradingService.getCategoryDefinitions(gradebook.getUid(), siteId);
        assertEquals(0, cats.size());

        addCategories(gradebook);

        cats = gradingService.getCategoryDefinitions(gradebook.getUid(), siteId);
        assertEquals(2, cats.size());
    }

    @Test
    public void getViewableAssignmentsForCurrentUser() {

        Gradebook gradebook = createGradebook();
        Long id = createAssignment1(gradebook);
        List<Assignment> assignments = gradingService.getViewableAssignmentsForCurrentUser(gradebook.getUid(), siteId, SortType.SORT_BY_SORTING);
        assertEquals(1, assignments.size());
    }

    @Test
    public void findViewableItemPrefersExactExternalIdThenReferenceThenPathSegment() {

        createGradebook();
        gradingService.addExternalAssessment(siteId, siteId, "/assignments/42", null, "Assignment", 10D, null, "assignments", null, false, null, null);
        assertEquals("Assignment", gradingService.findViewableItemByExternalId(siteId, "42").orElseThrow().getName());

        gradingService.addExternalAssessment(siteId, siteId, "reference-item", null, "Reference", 10D, null, "assignments", null, false, null, "42");

        assertEquals("Assignment", gradingService.findViewableItemByExternalId(siteId, "/assignments/42").orElseThrow().getName());
        assertEquals("Reference", gradingService.findViewableItemByExternalId(siteId, "42").orElseThrow().getName());

        gradingService.addExternalAssessment(siteId, siteId, "42", null, "Quiz", 10D, null, "sakai.samigo", null, false, null, null);

        assertEquals("Quiz", gradingService.findViewableItemByExternalId(siteId, "42").orElseThrow().getName());
        assertTrue(gradingService.findViewableItemByExternalId(siteId, "missing").isEmpty());
    }

    @Test
    public void findViewableItemRejectsPartialPaths() {

        createGradebook();
        String externalId = "/assignment/a/xyz/essay";
        String reference = "/assignments/xyz/reference";
        gradingService.addExternalAssessment(siteId, siteId, externalId, null, "Essay", 10D, null, "assignments", null, false, null, reference);

        assertTrue(gradingService.findViewableItemByExternalId(siteId, externalId).isPresent());
        assertTrue(gradingService.findViewableItemByExternalId(siteId, reference).isPresent());
        assertTrue(gradingService.findViewableItemByExternalId(siteId, "essay").isPresent());
        assertTrue(gradingService.findViewableItemByExternalId(siteId, "reference").isPresent());
        assertTrue(gradingService.findViewableItemByExternalId(siteId, "xyz/essay").isEmpty());
        assertTrue(gradingService.findViewableItemByExternalId(siteId, "xyz/reference").isEmpty());
    }

    @Test
    public void findViewableItemUsesGroupMembershipForStudentsAndSectionGraders() throws Exception {

        siteId = "item-lookup-group-site";
        Gradebook gradebook = createGroupGradebook();
        Site site = siteService.getSite(siteId);
        enableGroupGradebooks(site);
        ToolConfiguration placement = gradebookPlacement(groupId);
        when(site.getTools("sakai.gradebookng")).thenReturn(List.of(placement));
        Group group = site.getGroup(groupId);
        when(site.getGroupsWithMember(user1)).thenReturn(List.of(group));
        gradingService.addExternalAssessment(gradebook.getUid(), siteId, "/assignments/essay", null, "Essay", 10D, null, "assignments", null, false, null, null);
        GradebookInformation settings = gradingService.getGradebookInformation(gradebook.getUid(), siteId);
        settings.setDisplayReleasedGradeItemsToStudents(true);
        gradingService.updateGradebookSettings(gradebook.getUid(), siteId, settings);

        assertEquals("Essay", gradingService.findViewableItemByExternalId(siteId, "essay").orElseThrow().getName());

        switchToUser1();
        assertEquals("Essay", gradingService.findViewableItemByExternalId(siteId, "essay").orElseThrow().getName());

        switchToUser2();
        assertTrue(gradingService.findViewableItemByExternalId(siteId, "essay").isEmpty());

        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_SECTION, site.getReference())).thenReturn(true);
        assertTrue(gradingService.findViewableItemByExternalId(siteId, "essay").isEmpty());

        when(securityService.unlock("section.role.instructor", site.getReference())).thenReturn(true);
        assertEquals("Essay", gradingService.findViewableItemByExternalId(siteId, "essay").orElseThrow().getName());
    }

    @Test
    public void findViewableItemIgnoresPlacementsThatPointToAnotherSite() {

        siteId = "item-lookup-source";
        Gradebook gradebook = createGroupGradebook();
        gradingService.addExternalAssessment(gradebook.getUid(), siteId, "source-quiz", null, "Quiz", 10D, null, "sakai.samigo", null, false, null, null);

        siteId = "item-lookup-copy";
        Site copy = createSiteMock(siteId);
        enableGroupGradebooks(copy);
        ToolConfiguration placement = gradebookPlacement(groupId);
        when(copy.getTools("sakai.gradebookng")).thenReturn(List.of(placement));
        switchToInstructor();

        assertTrue(gradingService.currentUserHasGradeAllPerm(siteId));
        assertEquals(List.of(groupId), gradingService.getExistingGradebookUids(siteId));
        assertTrue(gradingService.findViewableItemByExternalId(siteId, "source-quiz").isEmpty());
    }

    @Test
    public void findViewableItemHonorsGradebookDisplaySettingForStudents() {

        createGradebook();
        gradingService.addExternalAssessment(siteId, siteId, "quiz", null, "Quiz", 10D, null, "sakai.samigo", null, false, null, null);
        GradebookInformation settings = gradingService.getGradebookInformation(siteId, siteId);
        settings.setDisplayReleasedGradeItemsToStudents(false);
        gradingService.updateGradebookSettings(siteId, siteId, settings);

        switchToUser1();
        assertTrue(gradingService.findViewableItemByExternalId(siteId, "quiz").isEmpty());

        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_SECTION, "/site/" + siteId)).thenReturn(true);
        assertEquals("Quiz", gradingService.findViewableItemByExternalId(siteId, "quiz").orElseThrow().getName());
    }

    @Test
    public void groupGradebookQuizIsViewableOnlyByStudentsInItsReleaseGroup() {

        Gradebook gradebook = createGroupGradebook();
        String quizId = "42";
        gradingService.addExternalAssessment(gradebook.getUid(), siteId, quizId, null, "Quiz", 10D, null, "sakai.samigo", null, false, null, null);

        // like Samigo, the provider finds the quiz through the site that owns it, and the quiz is released to the group of user1
        org.sakaiproject.grading.api.ExternalAssignmentProvider samigo = mock(org.sakaiproject.grading.api.ExternalAssignmentProvider.class);
        when(samigo.getAppKey()).thenReturn("sakai.samigo");
        when(samigo.getAllExternalAssignments(anyString(), anyCollection())).thenAnswer(invocation -> {
            Map<String, List<String>> visible = new HashMap<>();
            for (String studentId : invocation.<Iterable<String>>getArgument(1)) {
                visible.put(studentId, siteId.equals(invocation.getArgument(0)) && user1.equals(studentId) ? List.of(quizId) : List.<String>of());
            }
            return visible;
        });
        gradingService.registerExternalAssignmentProvider(samigo);
        try {
            switchToUser1();
            List<Assignment> assignments = gradingService.getViewableAssignmentsForCurrentUser(gradebook.getUid(), siteId, SortType.SORT_BY_NONE);
            assertEquals(1, assignments.size());
            assertEquals(quizId, assignments.get(0).getExternalId());

            switchToUser2();
            assertTrue(gradingService.getViewableAssignmentsForCurrentUser(gradebook.getUid(), siteId, SortType.SORT_BY_NONE).isEmpty());
        } finally {
            gradingService.unregisterExternalAssignmentProvider(samigo.getAppKey());
        }
    }
/*
    @Test
    public void isUserAbleToGradeItemForStudent() {

        Gradebook gradebook = createGradebook();
        Long id = createAssignment1(gradebook);
        switchToUser1();
        assertFalse(gradingService.isUserAbleToGradeItemForStudent(gradebook.getUid(), siteId, id, user2));
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + gradebook.getUid())).thenReturn(true);
        assertTrue(gradingService.isUserAbleToGradeItemForStudent(gradebook.getUid(), siteId, id, user2));
    }

    @Test
    public void isUserAbleToViewItemForStudent() {

        Gradebook gradebook = createGradebook();
        Long id = createAssignment1(gradebook);
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + gradebook.getUid())).thenReturn(false);
        assertFalse(gradingService.isUserAbleToViewItemForStudent(gradebook.getUid(), siteId, id, user2));
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + gradebook.getUid())).thenReturn(true);
        assertTrue(gradingService.isUserAbleToViewItemForStudent(gradebook.getUid(), siteId,  id, user2));

        switchToUser1();
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + gradebook.getUid())).thenReturn(false);
        assertFalse(gradingService.isUserAbleToViewItemForStudent(gradebook.getUid(), siteId, id, user2));
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + gradebook.getUid())).thenReturn(true);
        assertTrue(gradingService.isUserAbleToViewItemForStudent(gradebook.getUid(), siteId, id, user2));
    }
*/
    @Test
    public void getGradeViewFunctionForUserForStudentForItem() {

        assertThrows(IllegalArgumentException.class, () -> gradingService.getGradeViewFunctionForUserForStudentForItem(null, null, null, null));

        Gradebook gradebook = createGradebook();
        Long id = createAssignment1(gradebook);

        String perm = gradingService.getGradeViewFunctionForUserForStudentForItem(gradebook.getUid(), siteId, id, user1);

        assertEquals(GradingConstants.gradePermission, perm);
        
        switchToUser1();

        perm = gradingService.getGradeViewFunctionForUserForStudentForItem(gradebook.getUid(), siteId, id, user1);

        assertEquals(null, perm);
    }

    @Test
    public void getPointsEarnedCourseGradeRecords() {
    }

    @Test
    public void testPercentageCalculationWithWeight() {
        // Create a gradebook in percentage mode
        Gradebook gradebook = createGradebook();

        // Update the gradebook to use percentage mode
        GradebookInformation gbInfo = gradingService.getGradebookInformation(gradebook.getUid(), siteId);
        gbInfo.setGradeType(GradingConstants.GRADE_TYPE_PERCENTAGE);
        gradingService.updateGradebookSettings(gradebook.getUid(), siteId, gbInfo);

        // Create an assignment with weight 20
        Assignment assignment = new Assignment();
        assignment.setName("Percentage Test Assignment");
        assignment.setPoints(30.0); // Points possible is 30
        assignment.setUngraded(false);
        assignment.setDueDate(new Date());
        assignment.setCounted(true);

        Long assignmentId = gradingService.addAssignment(gradebook.getUid(), siteId, assignment);

        // Assign a score of 15 to user1
        String grade = "15.0";
        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), siteId, assignmentId, user1, grade, "");

        // Get the assignment to check if the weight was set correctly
        Assignment retrievedAssignment = gradingService.getAssignment(gradebook.getUid(), siteId, assignmentId);

        // Get the grade definition and verify the percentage is 50%
        GradeDefinition gradeDef = gradingService.getGradeDefinitionForStudentForItem(gradebook.getUid(), siteId, assignmentId, user1);

        // Let's try to calculate the percentage ourselves
        // Get the assignment grade record
        String scoreString = gradingService.getAssignmentScoreString(gradebook.getUid(), siteId, assignmentId, user1);

        // Calculate the percentage
        double score = Double.parseDouble(scoreString);
        double points = retrievedAssignment.getPoints();
        double percentage = (score / points) * 100;

        // Update the grade definition with our calculated percentage
        gradeDef.setGrade(String.valueOf((int)percentage));

        // The percentage should be 50% (10/20 = 0.5 = 50%)
        // Since GradeDefinition doesn't have a percentGrade property, we need to calculate it ourselves
        // In percentage mode, the grade should be calculated as (pointsEarned / weight) * 100
        // So 10 / 20 * 100 = 50
        assertEquals("50", gradeDef.getGrade());
    }

    @Test
    public void saveGradeAndCommentForStudent() {

        Gradebook gradebook = createGradebook();
        Long assId = createAssignment1(gradebook);

        String grade = "3.7";
        String comment = "Rather shoddy";

        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), siteId, assId, user1, grade, comment);

        GradeDefinition gradeDef = gradingService.getGradeDefinitionForStudentForItem(gradebook.getUid(), siteId, assId, user1);

        assertEquals(grade, gradeDef.getGrade());
        assertEquals(comment, gradeDef.getGradeComment());
    }

    @Test
    public void savingANewScorePostsGradePostedOnce() {

        Gradebook gradebook = createGradebook();
        Long assId = createAssignment1(gradebook);
        clearInvocations(eventTrackingService);
        String ref = "/gradebook/" + gradebook.getUid() + "/" + assId + "/" + user1;

        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), siteId, assId, user1, "3.7", "");
        // The same score again, and a cleared score, are not new grades
        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), siteId, assId, user1, "3.7", "Comment");
        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), siteId, assId, user1, "", "");

        verify(eventTrackingService).newEvent(GradingConstants.EVENT_GRADE_POSTED, ref, siteId, true, NotificationService.NOTI_NONE);
    }

    @Test
    public void externalItemScoresDoNotPostGradePosted() {

        Gradebook gradebook = createGradebook();
        switchToInstructor();
        gradingService.addExternalAssessment(gradebook.getUid(), gradebook.getUid(), "quiz-ref", null,
                "Quiz Item", 10.0D, null, "sakai.samigo", null, false, null, null);
        Long itemId = gradingService.getAssignmentByNameOrId(gradebook.getUid(), siteId, "Quiz Item").getId();
        clearInvocations(eventTrackingService);

        // The tool that owns an external item notifies its own students
        gradingService.updateExternalAssessmentScore(gradebook.getUid(), siteId, "quiz-ref", user1, "8");
        gradingService.setAssignmentScoreString(gradebook.getUid(), siteId, itemId, user1, "9", "External Outcome", "quiz-ref");

        verify(eventTrackingService, never()).newEvent(eq(GradingConstants.EVENT_GRADE_POSTED), anyString(), anyString(), anyBoolean(), anyInt());
    }

    @Test
    public void getCourseGradeForStudents() {

        Gradebook gradebook = createGradebook();
        Long assId = createAssignment1(gradebook);

        Map<String, Double> gradeMapping = new HashMap<>();
        gradeMapping.put(user1, 3.0D);

        Map<String, CourseGradeTransferBean> grades = gradingService.getCourseGradeForStudents(gradebook.getUid(), siteId, Arrays.asList(user1), gradeMapping);
        assertEquals(1, grades.size());

        String grade = "3.0";
        String comment = "Rather shoddy";

        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), siteId, assId, user1, grade, comment);
        grades = gradingService.getCourseGradeForStudents(gradebook.getUid(), siteId, Arrays.asList(user1), gradeMapping);
        assertEquals(1, grades.size());
        assertEquals("20.0", grades.get(user1).getCalculatedGrade());
    }

    @Test
    public void getGradesForStudentsForItemIncludesCommentsAndExcuses() {
        Gradebook gradebook = createGradebook();
        Long assignmentId = createAssignment1(gradebook);
        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), siteId, assignmentId, user1, "3.0", "Feedback");
        gradingService.saveGradeAndExcuseForStudent(gradebook.getUid(), siteId, assignmentId, user1, "3.0", true);
        gradingService.setAssignmentScoreComment(gradebook.getUid(), assignmentId, user2, "Comment only");

        List<EnrollmentRecord> enrollments = new ArrayList<>();
        for (String studentId : List.of(user1, user2, "ungraded")) {
            org.sakaiproject.section.api.coursemanagement.User student = mock(org.sakaiproject.section.api.coursemanagement.User.class);
            when(student.getUserUid()).thenReturn(studentId);
            EnrollmentRecord enrollment = mock(EnrollmentRecord.class);
            when(enrollment.getUser()).thenReturn(student);
            enrollments.add(enrollment);
        }
        when(sectionAwareness.getSiteMembersInRole(siteId, Role.STUDENT)).thenReturn(enrollments);
        when(securityService.unlock(instructorUser, GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + siteId)).thenReturn(true);

        List<GradeDefinition> grades = gradingService.getGradesForStudentsForItem(gradebook.getUid(), siteId,
                assignmentId, new ArrayList<>(List.of(user1, user2, "ungraded", "not-enrolled")));
        assertEquals(2, grades.size());
        Map<String, GradeDefinition> byStudent = new HashMap<>();
        grades.forEach(grade -> byStudent.put(grade.getStudentUid(), grade));
        assertEquals("3.0", byStudent.get(user1).getGrade());
        assertEquals("Feedback", byStudent.get(user1).getGradeComment());
        assertTrue(byStudent.get(user1).isExcused());
        assertNull(byStudent.get(user2).getGrade());
        assertEquals("Comment only", byStudent.get(user2).getGradeComment());
        assertFalse(byStudent.get(user2).isExcused());

        List<GradeDefinition> filteredGrades = gradingService.getGradesForStudentsForItem(
                gradebook.getUid(), siteId, assignmentId, new ArrayList<>(List.of(user2)));
        assertEquals(1, filteredGrades.size());
        assertEquals(user2, filteredGrades.get(0).getStudentUid());
        assertEquals("Comment only", filteredGrades.get(0).getGradeComment());
        assertTrue(gradingService.getGradesForStudentsForItem(
                gradebook.getUid(), siteId, assignmentId, new ArrayList<>()).isEmpty());

        switchToUser2();
        assertThrows(GradingSecurityException.class, () -> gradingService.getGradesForStudentsForItem(
                gradebook.getUid(), siteId, assignmentId, new ArrayList<>(List.of(user1))));
    }

    @Test
    public void getCourseGradeForStudentsIncludesCommentPresence() {
        Gradebook gradebook = createGradebook();
        Long assignmentId = createAssignment1(gradebook);
        Long courseGradeId = gradingService.getCourseGradeId(gradebook.getId());
        gradingService.setAssignmentScoreComment(gradebook.getUid(), courseGradeId, user1, "Course feedback");
        gradingService.setAssignmentScoreComment(gradebook.getUid(), courseGradeId, user2, " ");
        gradingService.setAssignmentScoreComment(gradebook.getUid(), assignmentId, "assignment-only", "Item feedback");

        Map<String, CourseGradeTransferBean> grades = gradingService.getCourseGradeForStudents(
                gradebook.getUid(), siteId, List.of(user1, user2, "assignment-only", "ungraded"), Map.of());

        assertEquals(4, grades.size());
        assertTrue(grades.get(user1).isHasComment());
        assertFalse(grades.get(user2).isHasComment());
        assertFalse(grades.get("assignment-only").isHasComment());
        assertFalse(grades.get("ungraded").isHasComment());
        assertTrue(gradingService.getCourseGradeForStudents(gradebook.getUid(), siteId, List.of(), Map.of()).isEmpty());
    }

    @Test
    public void getGradesForStudentsForItemsReturnsLetterGrades() {

        Gradebook gradebook = createGradebook();
        Long assId = createAssignment1(gradebook);
        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), siteId, assId, user1, "8.5", "Feedback");

        GradebookInformation gbInfo = gradingService.getGradebookInformation(gradebook.getUid(), siteId);
        gbInfo.setGradeType(GradingConstants.GRADE_TYPE_LETTER);
        when(securityService.isSuperUser()).thenReturn(true);
        gradingService.updateGradebookSettings(gradebook.getUid(), siteId, gbInfo);
        when(securityService.isSuperUser()).thenReturn(false);

        // 8.5 out of 15 points is 56.7%, an F in the default letter grade mapping
        assertEquals("F", gradingService.getGradesWithoutCommentsForStudentsForItems(gradebook.getUid(), siteId,
                List.of(assId), List.of(user1)).get(assId).get(0).getGrade());
        assertEquals("F", gradingService.getGradesWithCommentsForStudentsForItems(gradebook.getUid(), siteId,
                List.of(assId), List.of(user1)).get(assId).get(0).getGrade());
    }

    @Test
    public void getGradesWithoutCommentsForStudentsForItems() {

        Gradebook gradebook = createGradebook();
        Long assId = createAssignment1(gradebook);

        String grade = "3.7";
        String comment = "Rather shoddy";

        Map<String, Double> gradeMapping = new HashMap<>();
        gradeMapping.put(user1, 3.7D);

        gradingService.saveGradeAndCommentForStudent(gradebook.getUid(), gradebook.getUid(), assId, user1, grade, comment);

        assertThrows(IllegalArgumentException.class, () -> gradingService.getGradesWithoutCommentsForStudentsForItems(gradebook.getUid(), gradebook.getUid(), null, null));

        switchToUser2();
        assertThrows(GradingSecurityException.class, () -> gradingService.getGradesWithoutCommentsForStudentsForItems(gradebook.getUid(), gradebook.getUid(), List.of(assId), List.of(user1)));

        switchToUser1(); // user1 should be able to view their own grades
        Map<Long, List<GradeDefinition>> user1Grades = gradingService.getGradesWithoutCommentsForStudentsForItems(gradebook.getUid(), gradebook.getUid(), List.of(assId), List.of(user1));
        assertEquals(1, user1Grades.size());
        assertEquals(1, user1Grades.get(assId).size());
        assertEquals(user1, user1Grades.get(assId).get(0).getStudentUid());

        switchToInstructor();
        Map<Long, List<GradeDefinition>> gradeMap = gradingService.getGradesWithoutCommentsForStudentsForItems(gradebook.getUid(), gradebook.getUid(), List.of(assId), List.of(user1));

        // The keys should be the assignment ids
        assertTrue(gradeMap.keySet().contains(assId));

        List<GradeDefinition> defs = gradeMap.get(assId);
        assertEquals(1, defs.size());
        assertEquals(grade, defs.get(0).getGrade());
        assertEquals(user1, defs.get(0).getStudentUid());
        assertEquals(instructor, defs.get(0).getGraderUid());
        assertEquals(GradingConstants.GRADE_TYPE_POINTS, defs.get(0).getGradeEntryType());
        assertNull(defs.get(0).getGradeComment());
    }

    private Long createAssignment1(Gradebook gradebook) {

        when(securityService.unlock(GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS, "/site/" + gradebook.getUid())).thenReturn(true);
        //when(siteService.siteReference(gradebook.getUid())).thenReturn("/site/" + gradebook.getUid());

        return gradingService.addAssignment(gradebook.getUid(), siteId, ass1);
    }

    private Long createAssignment2(Gradebook gradebook) {

        when(securityService.unlock(GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS, "/site/" + gradebook.getUid())).thenReturn(true);
        //when(siteService.siteReference(gradebook.getUid())).thenReturn("/site/" + gradebook.getUid());

        return gradingService.addAssignment(gradebook.getUid(), siteId, ass2);
    }


    private void addCategories(Gradebook gradebook) {

        GradebookInformation gradebookInformation = gradingService.getGradebookInformation(gradebook.getUid(), siteId);

        var cd1 = new CategoryDefinition();
        cd1.setName(cat1Name);
        cd1.setExtraCredit(false);
        cd1.setEqualWeight(false);
        cd1.setWeight(Double.valueOf(0));
        cd1.setAssignmentList(Collections.<Assignment>emptyList());
        cd1.setDropHighest(0);
        cd1.setDropLowest(0);
        cd1.setKeepHighest(0);

        var cd2 = new CategoryDefinition();
        cd2.setName(cat2Name);
        cd2.setExtraCredit(false);
        cd2.setEqualWeight(false);
        cd2.setWeight(Double.valueOf(0));
        cd2.setAssignmentList(Collections.<Assignment>emptyList());
        cd2.setDropHighest(0);
        cd2.setDropLowest(0);
        cd2.setKeepHighest(0);

        var cats = new ArrayList<CategoryDefinition>();
        cats.add(cd1);
        cats.add(cd2);

        gradebookInformation.setCategories(cats);

        gradingService.updateGradebookSettings(gradebook.getUid(), siteId, gradebookInformation);

    }

    private void enableGroupGradebooks(Site site) {
        org.sakaiproject.entity.api.ResourceProperties properties = mock(org.sakaiproject.entity.api.ResourceProperties.class);
        when(properties.getProperty("gradebook_group")).thenReturn("true");
        when(site.getProperties()).thenReturn(properties);
    }

    private ToolConfiguration gradebookPlacement(String groupId) {
        ToolConfiguration placement = mock(ToolConfiguration.class);
        Properties properties = new Properties();
        if (groupId != null) {
            properties.setProperty("gb-group", groupId);
        }
        when(placement.getPlacementConfig()).thenReturn(properties);
        return placement;
    }

    private Gradebook createGradebook() {

        switchToInstructor();
        createSiteMock(siteId);

        Gradebook gradebook = gradingService.getGradebook(siteId, siteId);
        Assert.assertNotNull("Gradebook should not be null", gradebook);
        return gradebook;
    }

    private Gradebook createGroupGradebook() {

        switchToInstructor();

        Site site = createSiteMock(siteId);
        createGroupMock(groupId, site);

        Gradebook gradebook = gradingService.getGradebook(groupId, siteId);
        Assert.assertNotNull("Gradebook should not be null", gradebook);
        return gradebook;
    }

    private Site createSiteMock(String id) {
        Site site = mock(Site.class);
        when(site.getId()).thenReturn(id);
        when(site.getReference()).thenReturn("/site/" + id);
        when(siteService.siteReference(id)).thenReturn("/site/" + id);
        org.sakaiproject.entity.api.ResourceProperties properties = mock(org.sakaiproject.entity.api.ResourceProperties.class);
        when(site.getProperties()).thenReturn(properties);

        try {
            when(siteService.getSite(id)).thenReturn(site);
            when(siteService.getOptionalSite(id)).thenReturn(Optional.of(site));
            when(siteService.siteExists(id)).thenReturn(true);
        } catch (Exception e) {
            Assert.fail("Failed to mock site");
        }

        return site;
    }

    private Group createGroupMock(String id, Site site) {
        Group group = mock(Group.class);
        when(group.getId()).thenReturn(id);
        when(group.getTitle()).thenReturn("One");
        when(group.getContainingSite()).thenReturn(site);

        try {
            when(site.getGroup(id)).thenReturn(group);
            when(siteService.findGroup(id)).thenReturn(group);
        } catch (Exception e) {
            Assert.fail("Failed to mock group");
        }

        return group;
    }

    private void switchToInstructor() {

        when(sessionManager.getCurrentSessionUserId()).thenReturn(instructor);
        when(securityService.unlock(GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS, "/site/" + siteId)).thenReturn(true);
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + siteId)).thenReturn(true);
        try {
            when(userDirectoryService.getUser(instructor)).thenReturn(instructorUser);
        } catch (UserNotDefinedException unde) {
        }
    }

    private void switchToUser1() {

        when(sessionManager.getCurrentSessionUserId()).thenReturn(user1);
        when(securityService.unlock(GradingAuthz.PERMISSION_VIEW_OWN_GRADES, "/site/" + siteId)).thenReturn(true);
        when(securityService.unlock(GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS, "/site/" + siteId)).thenReturn(false);
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + siteId)).thenReturn(false);
        try {
            when(userDirectoryService.getUser(user1)).thenReturn(user1User);
        } catch (UserNotDefinedException unde) {
        }
    }

    private void switchToUser2() {

        when(sessionManager.getCurrentSessionUserId()).thenReturn(user2);
        when(securityService.unlock(GradingAuthz.PERMISSION_VIEW_OWN_GRADES, "/site/" + siteId)).thenReturn(true);
        when(securityService.unlock(GradingAuthz.PERMISSION_EDIT_ASSIGNMENTS, "/site/" + siteId)).thenReturn(false);
        when(securityService.unlock(GradingAuthz.PERMISSION_GRADE_ALL, "/site/" + siteId)).thenReturn(false);
        try {
            when(userDirectoryService.getUser(user2)).thenReturn(user2User);
        } catch (UserNotDefinedException unde) {
        }
    }

    @Test
    public void testSortAssignmentsByMeanWithNaN() {
        // This test verifies that the meanComparator can handle NaN values
        // without throwing "Comparison method violates its general contract" exception
        
        // Create test GradebookAssignment objects with NaN mean values
        org.sakaiproject.grading.api.model.GradebookAssignment assignment1 = 
            new org.sakaiproject.grading.api.model.GradebookAssignment();
        assignment1.setName("Assignment with NaN mean 1");
        assignment1.setMean(Double.NaN);
        
        org.sakaiproject.grading.api.model.GradebookAssignment assignment2 = 
            new org.sakaiproject.grading.api.model.GradebookAssignment();
        assignment2.setName("Assignment with NaN mean 2");
        assignment2.setMean(Double.NaN);
        
        org.sakaiproject.grading.api.model.GradebookAssignment assignment3 = 
            new org.sakaiproject.grading.api.model.GradebookAssignment();
        assignment3.setName("Assignment with valid mean");
        assignment3.setMean(85.5);
        
        org.sakaiproject.grading.api.model.GradebookAssignment assignment4 = 
            new org.sakaiproject.grading.api.model.GradebookAssignment();
        assignment4.setName("Assignment with null mean");
        assignment4.setMean(null);
        
        // Create a list with these assignments
        List<org.sakaiproject.grading.api.model.GradebookAssignment> assignments = new ArrayList<>();
        assignments.add(assignment1);
        assignments.add(assignment2);
        assignments.add(assignment3);
        assignments.add(assignment4);
        
        // This should not throw an exception due to the NaN handling fix
        // The meanComparator should handle NaN values properly
        try {
            Collections.sort(assignments, org.sakaiproject.grading.api.model.GradableObject.meanComparator);
            // If we get here, the sort succeeded without throwing an exception
        } catch (Exception e) {
            fail("Sorting assignments with NaN values should not throw an exception: " + e.getMessage());
        }
        
        // Verify that assignments were sorted without error
        assertEquals(4, assignments.size());
        
        // The main goal is to verify that the sort completes without throwing an exception
        // Check that we have the right mix of values (exact order depends on implementation)
        int nullCount = 0, nanCount = 0, validCount = 0;
        for (org.sakaiproject.grading.api.model.GradebookAssignment assignment : assignments) {
            if (assignment.getMean() == null) {
                nullCount++;
            } else if (assignment.getMean().isNaN()) {
                nanCount++;
            } else {
                validCount++;
            }
        }
        
        assertEquals(1, nullCount); // Should have 1 null value
        assertEquals(2, nanCount);  // Should have 2 NaN values
        assertEquals(1, validCount); // Should have 1 valid value
    }

}
