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
package org.sakaiproject.samigo.impl.messaging;

import java.util.List;

import org.sakaiproject.tool.assessment.facade.PublishedAssessmentFacade;
import org.sakaiproject.tool.assessment.services.assessment.PublishedAssessmentService;

/**
 * Narrow facade over {@link PublishedAssessmentService} so late-join notification code
 * can be unit-tested without mocking the heavy Samigo service class.
 */
interface PublishedAssessmentLookup {

    List<PublishedAssessmentFacade> getBasicInfoOfAllActivePublishedAssessmentsByAgentId(
            String orderBy, boolean ascending, String siteId);

    PublishedAssessmentFacade getPublishedAssessment(String publishedAssessmentId, boolean withMetaData);

    Integer getTotalSubmission(String userId, String publishedAssessmentId);

    static PublishedAssessmentLookup createDefault() {
        PublishedAssessmentService service = new PublishedAssessmentService();
        return new PublishedAssessmentLookup() {
            @Override
            public List<PublishedAssessmentFacade> getBasicInfoOfAllActivePublishedAssessmentsByAgentId(
                    String orderBy, boolean ascending, String siteId) {
                return service.getBasicInfoOfAllActivePublishedAssessmentsByAgentId(orderBy, ascending, siteId);
            }

            @Override
            public PublishedAssessmentFacade getPublishedAssessment(String publishedAssessmentId, boolean withMetaData) {
                return service.getPublishedAssessment(publishedAssessmentId, withMetaData);
            }

            @Override
            public Integer getTotalSubmission(String userId, String publishedAssessmentId) {
                return service.getTotalSubmission(userId, publishedAssessmentId);
            }
        };
    }
}
