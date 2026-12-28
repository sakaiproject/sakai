/**
 * Copyright (c) 2003-2026 The Apereo Foundation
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
package org.sakaiproject.tool.assessment.shared.api.assessment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class SecureDeliveryServiceAPITest {

    private static final String DECORATION = "(Safe Exam Browser)";

    @Test
    public void removesTheTrailingDecoration() {
        assertEquals("Exam", SecureDeliveryServiceAPI.removeTitleDecoration("Exam (Safe Exam Browser)", DECORATION));
    }

    @Test
    public void keepsTheDecorationTextTypedByTheAuthor() {
        assertEquals("Exam (Safe Exam Browser)",
                SecureDeliveryServiceAPI.removeTitleDecoration("Exam (Safe Exam Browser) (Safe Exam Browser)", DECORATION));
        assertEquals("Exam (Safe Exam Browser) final",
                SecureDeliveryServiceAPI.removeTitleDecoration("Exam (Safe Exam Browser) final", DECORATION));
    }

    @Test
    public void keepsTheTitleWithoutADecoration() {
        assertEquals("Exam", SecureDeliveryServiceAPI.removeTitleDecoration("Exam", null));
        assertEquals("Exam", SecureDeliveryServiceAPI.removeTitleDecoration("Exam", ""));
        assertEquals("Exam NONE", SecureDeliveryServiceAPI.removeTitleDecoration("Exam NONE", "NONE"));
        assertNull(SecureDeliveryServiceAPI.removeTitleDecoration(null, DECORATION));
    }
}
