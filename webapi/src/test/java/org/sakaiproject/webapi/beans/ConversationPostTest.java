/******************************************************************************
 * Copyright 2015 sakaiproject.org Licensed under the Educational
 * Community License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License at
 *
 * http://opensource.org/licenses/ECL-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 ******************************************************************************/
package org.sakaiproject.webapi.beans;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;
import org.sakaiproject.conversations.api.beans.PostTransferBean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ConversationPostTest {

    @Test
    public void repeatedResponsesKeepNestedRepliesAndLinks() throws Exception {
        PostTransferBean thread = new PostTransferBean();
        thread.url = "/thread";
        PostTransferBean reply = new PostTransferBean();
        reply.url = "/reply";
        reply.message = "Nested reply";
        reply.canReact = true;
        thread.posts.add(reply);

        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        for (int read = 0; read < 2; read++) {
            ConversationPost response = new ConversationPost(thread);
            JsonNode json = mapper.readTree(mapper.writeValueAsBytes(response));
            assertEquals("Nested reply", json.at("/posts/0/message").asText());
            assertEquals("/reply", json.at("/posts/0/url").asText());
            assertTrue(json.at("/posts/0/links").size() > 0);
            assertEquals("/reply/upvote", response.posts.get(0).getRequiredLink("upvote").getHref());
            assertSame(reply, thread.posts.get(0));
        }
    }
}
