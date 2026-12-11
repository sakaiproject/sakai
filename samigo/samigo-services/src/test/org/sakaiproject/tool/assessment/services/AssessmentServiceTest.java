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

import java.io.InputStream;

import org.junit.Test;

import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.component.cover.ComponentManager;
import org.sakaiproject.content.api.ContentHostingService;
import org.sakaiproject.content.api.ContentResource;
import org.sakaiproject.entity.api.ResourceProperties;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.OverQuotaException;
import org.sakaiproject.tool.api.Tool;
import org.sakaiproject.tool.api.ToolManager;
import org.sakaiproject.tool.assessment.services.assessment.AssessmentService;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class AssessmentServiceTest {

    @Test
    public void copiesLaterAttachmentsAfterFailureAndRewritesOnlyTheirUrlAttributes() throws Exception {
        ContentHostingService contentHosting = mock(ContentHostingService.class);
        ToolManager toolManager = mock(ToolManager.class);
        Tool tool = mock(Tool.class);
        when(toolManager.getTool("sakai.samigo")).thenReturn(tool);
        when(tool.getTitle()).thenReturn("Tests & Quizzes");

        String failedResource = "/attachment/source/Samigo/original/Unavailable.pdf";
        String guideResource = "/attachment/destination-other/Samigo/original/My Guide.pdf";
        String guideUrl = "/access/content/attachment/destination-other/Samigo/original/My%20Guide.pdf";
        String copiedGuideUrl = "/access/content/attachment/destination/Samigo/copied/My%20Guide.pdf";
        ContentResource failed = mock(ContentResource.class);
        InputStream failedSource = mock(InputStream.class);
        InputStream alternateFailedSource = mock(InputStream.class);
        when(failed.streamContent()).thenReturn(failedSource, alternateFailedSource);
        when(contentHosting.getResource(failedResource)).thenReturn(failed);
        ContentResource guide = mock(ContentResource.class);
        InputStream guideSource = mock(InputStream.class);
        when(guide.streamContent()).thenReturn(guideSource);
        when(contentHosting.getResource(guideResource)).thenReturn(guide);
        when(contentHosting.getResource(guideResource + ".old")).thenThrow(new IdUnusedException(guideResource + ".old"));

        when(contentHosting.addAttachmentResource(eq("Unavailable.pdf"), eq("destination"), eq("Tests & Quizzes"),
                nullable(String.class), nullable(InputStream.class), nullable(ResourceProperties.class)))
                .thenThrow(new OverQuotaException("/attachment/destination"));

        ContentResource copy = mock(ContentResource.class);
        when(copy.getUrl(true)).thenReturn(copiedGuideUrl);
        when(contentHosting.addAttachmentResource(eq("My Guide.pdf"), eq("destination"), eq("Tests & Quizzes"),
                nullable(String.class), nullable(InputStream.class), nullable(ResourceProperties.class))).thenReturn(copy);

        String failedLinks = "<a href=\"/access/content" + failedResource + "\">Unavailable</a>"
                + "<a href=\"/access/content" + failedResource + "#page=2\">Also unavailable</a>";
        String malformedLink = "<a href='/access/content/attachment/source/bad%ZZ.pdf'>Malformed</a>";
        String missingLink = "<a href='" + guideUrl + ".old'>Old guide</a>";
        String targetResource = "/group/destination/shared.pdf";
        String targetAttachment = "/attachment/destination/Samigo/original/existing.pdf";
        String targetDropbox = "/group-user/destination/user/draft.pdf";
        String targetLinks = "<a href=\"/access/content" + targetResource + "#page=2\">Shared</a>"
                + "<a href=\"/access/content" + targetAttachment + "\">Existing attachment</a>"
                + "<a href=\"/access/content" + targetDropbox + "\">Draft</a>";
        String suffix = "?download=1&amp;preview=1#page=2";
        String html = targetLinks + failedLinks + malformedLink + "<a href=\"" + guideUrl + suffix + "\">Guide</a>"
                + "<img src=\"" + guideUrl + "#figure\">" + missingLink + "<p>" + guideUrl + "</p>";
        String expected = targetLinks + failedLinks + malformedLink + "<a href=\"" + copiedGuideUrl + suffix + "\">Guide</a>"
                + "<img src=\"" + copiedGuideUrl + "#figure\">" + missingLink + "<p>" + guideUrl + "</p>";

        ComponentManager.testingMode = true;
        ContentHostingService previousContentHosting = ComponentManager.get(ContentHostingService.class);
        ToolManager previousToolManager = ComponentManager.get(ToolManager.class);
        ComponentManager.loadComponent(ContentHostingService.class, contentHosting);
        ComponentManager.loadComponent(ToolManager.class, toolManager);
        try {
            AssessmentService assessmentService = new AssessmentService(null, mock(SecurityService.class));

            assertEquals(expected, assessmentService.copyDescriptionAttachments(html, "destination"));
            verify(contentHosting, never()).getResource(targetResource);
            verify(contentHosting, never()).getResource(targetAttachment);
            verify(contentHosting, never()).getResource(targetDropbox);
            verify(guide).streamContent();
            verify(guideSource).close();
            verify(failedSource).close();
            verify(alternateFailedSource).close();
        } finally {
            ComponentManager.loadComponent(ContentHostingService.class, previousContentHosting);
            ComponentManager.loadComponent(ToolManager.class, previousToolManager);
        }
    }
}
