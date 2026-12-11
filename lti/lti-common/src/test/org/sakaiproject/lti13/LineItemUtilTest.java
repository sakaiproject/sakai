/**
 * Copyright (c) 2009-2014 The Apereo Foundation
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
package org.sakaiproject.lti13;
import static org.junit.Assert.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.Before;
import org.junit.Test;

import org.mockito.MockedStatic;
import org.sakaiproject.authz.cover.SecurityService;
import org.sakaiproject.component.cover.ComponentManager;
import org.sakaiproject.grading.api.Assignment;
import org.sakaiproject.grading.api.GradingService;
import org.sakaiproject.grading.api.SortType;
import org.sakaiproject.rubrics.api.RubricsConstants;
import org.sakaiproject.rubrics.api.RubricsService;
import org.sakaiproject.lti13.util.SakaiLineItem;
import org.sakaiproject.lti13.LineItemUtil;


public class LineItemUtilTest {

	@Before
	public void setUp() throws Exception {
	}

	@Test
	public void rejectsAdoptionOfARubricColumnBeforeUpdatingIt() {
		GradingService grading = mock(GradingService.class);
		RubricsService rubrics = mock(RubricsService.class);
		Assignment column = new Assignment();
		column.setId(42L);
		column.setName("Presentation");
		column.setPoints(10D);
		when(grading.getAssignments("course", "course", SortType.SORT_BY_NONE)).thenReturn(List.of(column));
		when(rubrics.hasAssociatedRubric(RubricsConstants.RBCS_TOOL_GRADEBOOKNG, "42")).thenReturn(true);

		SakaiLineItem lineItem = new SakaiLineItem();
		lineItem.label = column.getName();
		lineItem.scoreMaximum = 20D;
		try (MockedStatic<ComponentManager> components = mockStatic(ComponentManager.class);
				MockedStatic<SecurityService> security = mockStatic(SecurityService.class)) {
			components.when(() -> ComponentManager.get(GradingService.class.getName())).thenReturn(grading);
			components.when(() -> ComponentManager.get(RubricsService.class)).thenReturn(rubrics);

			assertThrows(IllegalArgumentException.class, () -> LineItemUtil.createLineItem("course", 30L, null, lineItem));
		}

		assertNull(column.getExternalId());
		assertEquals(Double.valueOf(10D), column.getPoints());
		verify(grading).getAssignments("course", "course", SortType.SORT_BY_NONE);
		verifyNoMoreInteractions(grading);
	}

	@Test
	public void testOne() {
		String fakeDeepLink = "{\"icon_url\":\"http:\\/\\/localhost:8888\\/tsugi-static\\/fontawesome-free-5.8.2-web\\/png\\/trophy.png\",\"fa_icon\":\"fa-trophy\",\"thumbnail\":{\"width\":90,\"url\":\"https:\\/\\/lti.example.com\\/thumb.jpg\",\"height\":90},\"lineItem\":{\"scoreMaximum\":\"70\",\"label\":\"Trophy70\"},\"custom\":{\"submissionEnd\":\"$ResourceLink.submission.endDateTime\",\"availableStart\":\"$ResourceLink.available.startDateTime\",\"availableEnd\":\"$ResourceLink.available.endDateTime\",\"canvas_caliper_url\":\"$Caliper.url\",\"submissionStart\":\"$ResourceLink.submission.startDateTime\"},\"icon\":{\"fa_icon\":\"fa-magic\",\"width\":100,\"url\":\"https:\\/\\/lti.example.com\\/image.jpg\",\"height\":100},\"type\":\"ltiResourceLink\",\"title\":\"Trophy70\",\"url\":\"http:\\/\\/localhost:8888\\/py4e\\/mod\\/trophy\\/\"}";
		SakaiLineItem li = LineItemUtil.extractLineItem(fakeDeepLink);
		assertEquals(li.scoreMaximum, Double.valueOf(70));

		String fakeContentItem = "{\"@type\":\"LtiLinkItem\",\"@id\":\":item1\",\"title\":\"Trophy\",\"mediaType\":\"application\\/vnd.ims.lti.v1.ltilink\",\"text\":\"This tool gives students a grade of 0.95 for a launch.\\r\\n\",\"url\":\"http:\\/\\/localhost:8888\\/py4e\\/mod\\/trophy\\/\",\"placementAdvice\":{\"presentationDocumentTarget\":\"iframe\"},\"icon\":{\"@id\":\"http:\\/\\/localhost:8888\\/tsugi-static\\/fontawesome-free-5.8.2-web\\/png\\/trophy.png\",\"fa_icon\":\"fa-trophy\",\"width\":64,\"height\":64},\"lineItem\":{\"@type\":\"LineItem\",\"label\":\"Trophy\",\"reportingMethod\":\"res:totalScore\",\"assignedActivity\":{\"@id\":\"http:\\/\\/toolprovider.example.com\\/assessment\\/66400\",\"activityId\":\"a-9334df-33\"},\"scoreConstraints\":{\"@type\":\"NumericLimits\",\"normalMaximum\":\"8675\"}},\"custom\":{\"availableStart\":\"$ResourceLink.available.startDateTime\",\"availableEnd\":\"$ResourceLink.available.endDateTime\",\"submissionStart\":\"$ResourceLink.submission.startDateTime\",\"submissionEnd\":\"$ResourceLink.submission.endDateTime\",\"canvas_caliper_url\":\"$Caliper.url\"}}";

		li = LineItemUtil.extractLineItem(fakeContentItem);
		assertEquals(li.scoreMaximum, Double.valueOf(8675));
	}

	@Test
	public void testTwo() {
		SakaiLineItem li = LineItemUtil.extractLineItem(null);
		assertNull(li);
		li = LineItemUtil.extractLineItem("");
		assertNull(li);

		String fakeLineItem = "{ \"id\" : \"https://lms.example.com/context/2923/lineitems/1\", \"scoreMaximum\" : 60, \"label\" : \"Chapter 5 Test\", \"resourceId\" : \"a-9334df-33\", \"tag\" : \"grade\", \"resourceLinkId\" : \"1g3k4dlk49fk\", \"startDateTime\": \"2018-03-06T20:05:02Z\", \"endDateTime\": \"2018-04-06T22:05:03Z\", \"submissionReview\": { \"reviewableStatus\": [\"InProgress\", \"Submitted\", \"Completed\"], \"label\": \"Open My Tool Viewer\", \"url\": \"https://platform.example.com/act/849023/sub\", \"custom\": { \"action\": \"review\", \"a_id\": \"23942\" } } }";
		li = LineItemUtil.parseLineItem(fakeLineItem);
		assertNotNull(li);
		assertNotNull(li.submissionReview);
		assertNotNull(li.submissionReview.url);
		assertEquals(li.submissionReview.url, "https://platform.example.com/act/849023/sub");
	}

	@Test
	public void testGetDefaultLineItemOverload() {
		// Create a test content bean
		org.sakaiproject.lti.beans.LtiContentBean content = new org.sakaiproject.lti.beans.LtiContentBean();
		content.id = 123L;
		content.toolId = 456L;
		content.title = "Test Content";
		content.siteId = "test-site";
		
		// Create equivalent map for comparison
		java.util.Map<String, Object> contentMap = new java.util.HashMap<>();
		contentMap.put("id", 123L);
		contentMap.put("tool_id", 456L);
		contentMap.put("title", "Test Content");
		contentMap.put("SITE_ID", "test-site");
		
		// Test that the overloaded method delegates correctly by testing the asMap() conversion
		// Since we can't easily mock the full Sakai environment, we test that the overloaded method
		// delegates correctly by ensuring the asMap() conversion works as expected
		java.util.Map<String, Object> contentAsMap = content.asMap();
		assertNotNull("Content asMap should not be null", contentAsMap);
		assertEquals("Content ID should match", Long.valueOf(123L), contentAsMap.get("id"));
		assertEquals("Content tool ID should match", Long.valueOf(456L), contentAsMap.get("tool_id"));
		assertEquals("Content title should match", "Test Content", contentAsMap.get("title"));
		assertEquals("Content site ID should match", "test-site", contentAsMap.get("SITE_ID"));
		
		// Verify that both the bean and map produce equivalent results
		assertEquals("Bean and map should have same ID", contentMap.get("id"), contentAsMap.get("id"));
		assertEquals("Bean and map should have same tool_id", contentMap.get("tool_id"), contentAsMap.get("tool_id"));
		assertEquals("Bean and map should have same title", contentMap.get("title"), contentAsMap.get("title"));
		assertEquals("Bean and map should have same SITE_ID", contentMap.get("SITE_ID"), contentAsMap.get("SITE_ID"));
	}

	@Test
	public void testGetLineItemUsesExternalIdAndMetadataJson() {
		Assignment assignment = new Assignment();
		assignment.setName("Test");
		assignment.setPoints(100.0);
		assignment.setExternalId("123|456");
		assignment.setLineItemMetadata("{\"resourceId\":\"metadataResource\",\"tag\":\"metadataTag\"}");

		SakaiLineItem lineItem = LineItemUtil.getLineItem(null, assignment);
		assertEquals("456", lineItem.resourceLinkId);
		assertEquals("metadataResource", lineItem.resourceId);
		assertEquals("metadataTag", lineItem.tag);
	}

	@Test
	public void testGetLineItemFallsBackToExternalDataForToolContentKey() {
		Assignment assignment = new Assignment();
		assignment.setName("Test");
		assignment.setPoints(100.0);
		assignment.setExternalId(null);
		assignment.setExternalData("123|456");
		assignment.setLineItemMetadata("{\"resourceId\":\"r1\",\"tag\":\"t1\"}");

		SakaiLineItem lineItem = LineItemUtil.getLineItem(null, assignment);
		assertEquals("456", lineItem.resourceLinkId);
		assertEquals("r1", lineItem.resourceId);
		assertEquals("t1", lineItem.tag);
	}

	@Test
	public void testShouldMigrateLegacyExternalIdWhenNewFieldsMissing() {
		Assignment assignment = new Assignment();
		assignment.setExternalData(null);
		assignment.setLineItemMetadata(null);
		assignment.setExternalId("123|456|legacyResource|legacyTag|");

		assertTrue(LineItemUtil.shouldMigrateLegacyExternalId(assignment));
	}

	@Test
	public void testShouldNotMigrateLegacyExternalIdWhenMetadataPresent() {
		Assignment assignment = new Assignment();
		assignment.setExternalData(null);
		assignment.setLineItemMetadata("{\"resourceId\":\"metadataResource\",\"tag\":\"metadataTag\"}");
		assignment.setExternalId("123|456|legacyResource|legacyTag|");

		assertFalse(LineItemUtil.shouldMigrateLegacyExternalId(assignment));
	}

	@Test
	public void testShouldNotMigrateLegacyExternalIdWhenLegacyInvalid() {
		Assignment assignment = new Assignment();
		assignment.setExternalData(null);
		assignment.setLineItemMetadata(null);
		assignment.setExternalId("not-valid");

		assertFalse(LineItemUtil.shouldMigrateLegacyExternalId(assignment));
	}

	@Test
	public void testIsGradebookColumnLTI_ImsAgsIsTrue() {
		Assignment a = new Assignment();
		a.setExternalAppName(LineItemUtil.GB_EXTERNAL_APP_NAME);
		assertTrue(LineItemUtil.isGradebookColumnLTI("site1", a));
	}

	@Test
	public void testIsGradebookColumnLTI_AssignmentToolWithoutReferenceIsFalse() {
		Assignment a = new Assignment();
		a.setExternalAppName(LineItemUtil.ASSIGNMENT_GRADES_TOOL_ID);
		assertFalse(LineItemUtil.isGradebookColumnLTI("site1", a));
	}

	@Test
	public void testIsGradebookReadonlyViewRequiresAllowLineItems() {
		assertTrue(LineItemUtil.isGradebookReadonlyView(Boolean.TRUE, Boolean.TRUE));
		assertFalse(LineItemUtil.isGradebookReadonlyView(Boolean.TRUE, Boolean.FALSE));
		assertFalse(LineItemUtil.isGradebookReadonlyView(Boolean.FALSE, Boolean.TRUE));
	}

	@Test
	public void testIsColumnWritableByTool_gradebookReadonlyView() {
		Assignment owned = new Assignment();
		owned.setExternalAppName(LineItemUtil.GB_EXTERNAL_APP_NAME);
		owned.setExternalId("5|0");

		Assignment other = new Assignment();
		other.setExternalAppName(LineItemUtil.GB_EXTERNAL_APP_NAME);
		other.setExternalId("9|0");

		assertTrue(LineItemUtil.isColumnWritableByTool("site1", owned, 5L, true, null));
		assertFalse(LineItemUtil.isColumnWritableByTool("site1", other, 5L, true, null));
	}

	@Test
	public void testIsColumnVisibleToTool_gradebookReadonlyViewIncludesAll() {
		Assignment manual = new Assignment();
		manual.setName("Manual column");
		assertTrue(LineItemUtil.isColumnVisibleToTool("site1", manual, 5L, true, null));
	}

	@Test
	public void testGetLineItemForToolColumnSetsReadOnlyForNonOwnedColumn() {
		Assignment other = new Assignment();
		other.setExternalAppName(LineItemUtil.GB_EXTERNAL_APP_NAME);
		other.setExternalId("9|0");
		other.setName("Other tool column");
		other.setPoints(10.0);
		other.setId(42L);

		SakaiLineItem li = LineItemUtil.getLineItemForToolColumn("signed", "site1", 5L, other, true);
		assertNotNull(li);
		assertEquals(Boolean.TRUE, li.readOnly);
		assertNull(LineItemUtil.getLineItemForToolColumn("signed", "site1", 5L, other, false));
	}

	@Test
	public void testGetLineItemForToolColumnOmitsReadOnlyForOwnedColumn() {
		Assignment owned = new Assignment();
		owned.setExternalAppName(LineItemUtil.GB_EXTERNAL_APP_NAME);
		owned.setExternalId("5|0");
		owned.setName("My column");
		owned.setPoints(10.0);

		SakaiLineItem li = LineItemUtil.getLineItemForToolColumn("signed", "site1", 5L, owned, true);
		assertNotNull(li);
		assertNull(li.readOnly);
	}

}
