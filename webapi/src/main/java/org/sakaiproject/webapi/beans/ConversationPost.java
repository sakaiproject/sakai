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

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import org.sakaiproject.conversations.api.beans.PostTransferBean;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.RepresentationModel;

/** Add response links without replacing replies in the cached post tree. */
public class ConversationPost extends RepresentationModel<ConversationPost> {

    @JsonUnwrapped
    @JsonIgnoreProperties("posts")
    private final PostTransferBean post;

    public final List<ConversationPost> posts;

    public ConversationPost(PostTransferBean postBean) {
        this.post = postBean;
        this.posts = postBean.posts.stream().map(ConversationPost::new).toList();
        add(Link.of(postBean.url, "self"));
        add(Link.of("/api/sites/" + postBean.siteId + "/topics/" + postBean.topic + "/posts", "reply"));
        if (postBean.canDelete) add(Link.of(postBean.url, "delete"));
        if (postBean.canDelete) add(Link.of(postBean.url + "/restore", "restore"));
        if (postBean.canReact) add(Link.of(postBean.url + "/reactions", "react"));
        if (postBean.canReact) add(Link.of(postBean.url + "/upvote", "upvote"));
        if (postBean.canReact) add(Link.of(postBean.url + "/unupvote", "unupvote"));
        if (postBean.canModerate) add(Link.of(postBean.url + "/locked", "lock"));
        if (postBean.canModerate) add(Link.of(postBean.url + "/hidden", "hide"));
    }
}
