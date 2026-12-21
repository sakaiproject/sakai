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
package org.sakaiproject.commons.tool.entityprovider;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.fileupload2.core.FileItem;
import org.apache.commons.lang3.StringUtils;
import org.sakaiproject.commons.api.CommonsEvents;
import org.sakaiproject.commons.api.CommonsFunctions;
import org.sakaiproject.commons.api.CommonsManager;
import org.sakaiproject.commons.api.CommonsSecurityManager;
import org.sakaiproject.commons.api.QueryBean;
import org.sakaiproject.commons.api.SakaiProxy;
import org.sakaiproject.commons.api.datamodel.Comment;
import org.sakaiproject.commons.api.datamodel.Post;
import org.sakaiproject.commons.api.datamodel.PostLike;
import org.sakaiproject.commons.api.datamodel.PostsData;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.email.api.EmailService;
import org.sakaiproject.entitybroker.EntityReference;
import org.sakaiproject.entitybroker.EntityView;
import org.sakaiproject.entitybroker.entityprovider.annotations.EntityCustomAction;
import org.sakaiproject.entitybroker.entityprovider.capabilities.ActionsExecutable;
import org.sakaiproject.entitybroker.entityprovider.capabilities.AutoRegisterEntityProvider;
import org.sakaiproject.entitybroker.entityprovider.capabilities.Describeable;
import org.sakaiproject.entitybroker.entityprovider.capabilities.Outputable;
import org.sakaiproject.entitybroker.entityprovider.capabilities.ReferenceParseable;
import org.sakaiproject.entitybroker.entityprovider.capabilities.RequestAware;
import org.sakaiproject.entitybroker.entityprovider.extension.ActionReturn;
import org.sakaiproject.entitybroker.entityprovider.extension.Formats;
import org.sakaiproject.entitybroker.entityprovider.extension.RequestGetter;
import org.sakaiproject.entitybroker.exception.EntityException;
import org.sakaiproject.entitybroker.util.AbstractEntityProvider;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserNotDefinedException;
import org.sakaiproject.util.ResourceLoader;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * @author Adrian Fish (adrian.r.fish@gmail.com)
 */
@Setter @Slf4j
public class CommonsEntityProvider extends AbstractEntityProvider implements RequestAware, AutoRegisterEntityProvider, Outputable, Describeable, ActionsExecutable, ReferenceParseable {

    public final static String ENTITY_PREFIX = "commons";

    private CommonsManager commonsManager;
    private CommonsSecurityManager commonsSecurityManager;
    private RequestGetter requestGetter;
    private SakaiProxy sakaiProxy;
    private EmailService emailService;
    private SiteService siteService;
    private UserDirectoryService userDirectoryService;
    private ServerConfigurationService serverConfigurationService;

    private static final ResourceLoader rl = new ResourceLoader("commons");

    private final static List<String> contentTypes
        = Arrays.asList("image/png", "image/jpg", "image/jpeg", "image/gif");

    public Object getSampleEntity() {
        return new Post();
    }

    public String getEntityPrefix() {
        return ENTITY_PREFIX;
    }

    public EntityReference getParsedExemplar() {
       return new EntityReference("sakai:commons");
    }

    public String[] getHandledOutputFormats() {
        return new String[] { Formats.JSON,Formats.XML };
    }

    @EntityCustomAction(action = "posts", viewKey = EntityView.VIEW_LIST)
    public ActionReturn getPosts(EntityView view, Map<String, Object> params) {

        String userId = getCheckedUser();

        String commonsId = view.getPathSegment(2);
        String siteId = (String) params.get("siteId");
        String embedder = (String) params.get("embedder");

        if (StringUtils.isBlank(commonsId) || StringUtils.isBlank(siteId) || StringUtils.isBlank(embedder)) {
            throw new EntityException(
                "Bad request: To get the posts in a commons you need a url like '/direct/commons/posts/COMMONSID.json?siteId=siteId&embedder=SITE'"
                                            , "", HttpServletResponse.SC_BAD_REQUEST);
        }

        List<Post> posts;

        boolean isUserSite = sakaiProxy.isUserSite(siteId);

        QueryBean query = QueryBean.builder()
            .commonsId(commonsId)
            .siteId(siteId)
            .embedder(embedder)
            .userSite(isUserSite)
            .callerId(userId).build();

        try {
            posts = commonsManager.getPosts(query);

            PostsData data = new PostsData();
            data.postsTotal = posts.size();

            int page = Integer.parseInt((String) params.get("page"));

            if (page == -1) {
                // This is a hack to support the multi tool pages. Infinite scroll does not work well
                // in a frame.
                data.status = "END";
                if (posts.size() > 200) {
                    posts = posts.subList(0, 200);
                }
                data.posts = posts;
            } else {
                int pageSize = 20;
                int start  = page * pageSize;

                if (start >= data.postsTotal) {
                    data.status = "END";
                } else {
                    int end = start + pageSize;

                    log.debug("end: {}", end);

                    if (end >= data.postsTotal) {
                        end = data.postsTotal;
                        data.status = "END";
                    }

                    data.posts = posts.subList(start, end);
                }
            }

            // Expensive to fetch this via browser for each post
            data.posts.forEach(this::populateLikeCounts);

            return new ActionReturn(data);
        } catch (Exception e) {
            log.error("Caught exception whilst getting posts.", e);
            throw new EntityException("Failed to retrieve posts for site " + siteId, "", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    @EntityCustomAction(action = "post", viewKey = EntityView.VIEW_LIST)
    public ActionReturn getPost(EntityView view, Map<String, Object> params) {

        String postId = (String) params.get("postId");

        if (StringUtils.isBlank(postId)) {
            throw new EntityException("You must supply a postId" , "", HttpServletResponse.SC_BAD_REQUEST);
        }

        Post post = getReadablePost(postId, true);
        populateLikeCounts(post);
        return new ActionReturn(post);
    }

    private void populateLikeCounts(Post post) {
        post.setNumberOfLikes(commonsManager.countPostLikes(post.getId()));
        for (Comment comment : post.getComments()) {
            comment.setNumberOfLikes(commonsManager.countPostLikes(comment.getId()));
        }
    }

    @EntityCustomAction(action = "savePost", viewKey = EntityView.VIEW_NEW)
    public ActionReturn handleSavePost(Map<String, Object> params) {

        log.debug("handleSavePost");

        String userId = getCheckedUser();

        String content = (String) params.get("content");
        String siteId = (String) params.get("siteId");
        String commonsId = (String) params.get("commonsId");
        String embedder = (String) params.get("embedder");
        boolean priority = Boolean.valueOf((String) params.get("priority"));

        if (StringUtils.isBlank(content) || StringUtils.isBlank(siteId)
                || StringUtils.isBlank(commonsId) || StringUtils.isBlank(embedder)) {
            throw new EntityException("You must supply a siteId, commonsId, embedder and some content"
                                                , "", HttpServletResponse.SC_BAD_REQUEST);
        }

        String id = (String) params.get("id");

        boolean isNew = StringUtils.isBlank(id);

        Post post = new Post();

        if (!isNew) {
            post = getExistingPost(id);
            post.setContent(content);
        } else {
            post.setCreatorId(userId);
            post.setSiteId(siteId);
            post.setCommonsId(commonsId);
            post.setEmbedder(embedder);
            post.setContent(content);
            post.setPriority(priority);
        }

        Post postToSave = post;
        Post createdOrUpdatedPost = executeManagerCall(() -> commonsManager.savePost(postToSave));
        if (createdOrUpdatedPost != null) {
            if (isNew) {
                sakaiProxy.postEvent(CommonsEvents.POST_CREATED,
                                        createdOrUpdatedPost.getReference(),
                                        createdOrUpdatedPost.getSiteId());
                if(priority){   //send an email for a new priority post.
                    sendPriorityEmail(siteId, content);
                }
            } else {
                sakaiProxy.postEvent(CommonsEvents.POST_UPDATED,
                                        createdOrUpdatedPost.getReference(),
                                        createdOrUpdatedPost.getSiteId());
            }
            return new ActionReturn(createdOrUpdatedPost);
        } else {
            throw new EntityException("Failed to save post", "", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    @EntityCustomAction(action = "deletePost", viewKey = EntityView.VIEW_NEW)
    public ActionReturn handleDeletePost(Map<String, Object> params) {

        log.debug("handleDeletePost");

        getCheckedUser();

        String postId = (String) params.get("postId");
        if (StringUtils.isBlank(postId)) {
            throw new EntityException("You must supply a postId", "", HttpServletResponse.SC_BAD_REQUEST);
        }

        Optional<Post> deletedPost = executeManagerCall(() -> commonsManager.deletePost(postId));
        if (deletedPost.isPresent()) {
            Post post = deletedPost.get();
            sakaiProxy.postEvent(CommonsEvents.POST_DELETED, post.getReference(), post.getSiteId());
            return new ActionReturn("SUCCESS");
        } else {
            throw new EntityException("Failed to delete post", "", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    @EntityCustomAction(action = "likePost", viewKey = EntityView.VIEW_NEW)
    public ActionReturn handleLikePost(Map<String, Object> params){
        String userId = getCheckedUser();
        String postId = (String) params.get("postId");
        getReadableVoteParent(postId);
        commonsManager.likePost(postId, userId);
        return new ActionReturn("SUCCESS");
    }

    @EntityCustomAction(action = "countLikes", viewKey = EntityView.VIEW_LIST)
    public int countPostLikes(Map<String, Object> params){
        String postId = (String) params.get("postId");
        getReadableVoteParent(postId);
        return commonsManager.countPostLikes(postId);
    }

    @EntityCustomAction(action = "doesLike", viewKey = EntityView.VIEW_LIST)
    public int doesUserLike(Map<String, Object> params){
        String userId = getCheckedUser();
        String postId = (String) params.get("postId");
        getReadableVoteParent(postId);
        return commonsManager.doesUserLike(postId, userId);
    }

    @EntityCustomAction(action = "userLikes", viewKey = EntityView.VIEW_LIST)
    public List<PostLike> getUserLikes(Map<String, Object> params){
        String userId = getCheckedUser();
        String requestedPostIds = (String) params.get("postIds");
        if (StringUtils.isBlank(requestedPostIds)) {
            return new ArrayList<>();
        }

        List<String> postIds = Arrays.stream(requestedPostIds.split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        return commonsManager.getUserLikes(userId, postIds);
    }

    @EntityCustomAction(action = "postLikes", viewKey = EntityView.VIEW_LIST)
    public List<String> getAllPostLikes(Map<String, Object> params){
        String postId = (String) params.get("postId");
        getReadableVoteParent(postId);
        List<PostLike> allLikes = commonsManager.getAllPostLikes(postId);
        List<String> names = new ArrayList<>();
        for(PostLike like: allLikes){
            names.add(sakaiProxy.getDisplayNameForTheUser(like.getUserId()));
        }
        return names;
    }

    @EntityCustomAction(action = "deleteComment", viewKey = EntityView.VIEW_NEW)
    public ActionReturn handleDeleteComment(Map<String, Object> params) {

        log.debug("handleDeleteComment");

        getCheckedUser();

        String commentId = (String) params.get("commentId");

        if (StringUtils.isBlank(commentId)) {
            throw new EntityException("You must supply a commentId", "", HttpServletResponse.SC_BAD_REQUEST);
        }

        Optional<Comment> deletedComment = executeManagerCall(() -> commonsManager.deleteComment(commentId));
        if (deletedComment.isPresent()) {
            Comment comment = deletedComment.get();
            Post post = comment.getPost();
            String reference = CommonsManager.REFERENCE_ROOT + "/" + post.getCommonsId() + "/posts/" + post.getId() + "/comments/" + commentId;
            sakaiProxy.postEvent(CommonsEvents.COMMENT_DELETED, reference, post.getSiteId());
            return new ActionReturn("SUCCESS");
        } else {
            throw new EntityException("Failed to delete comment", "", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    @EntityCustomAction(action = "saveComment", viewKey = EntityView.VIEW_NEW)
    public ActionReturn handleSaveComment(Map<String, Object> params) {

        log.debug("handleSaveComment");

        String userId = getCheckedUser();

        String postId = (String) params.get("postId");
        String content = (String) params.get("content");

        if (StringUtils.isBlank(content) || StringUtils.isBlank(postId)) {
            throw new EntityException("You must supply a postId and some content"
                                                , "", HttpServletResponse.SC_BAD_REQUEST);
        }

        String id = (String) params.get("id");

        Comment comment = new Comment();
        comment.setId(id);
        comment.setPostId(postId);
        comment.setCreatorId(userId);
        comment.setContent(content);

        boolean isNew = StringUtils.isBlank(comment.getId());

        Comment savedComment = executeManagerCall(() -> commonsManager.saveComment(comment));
        if (savedComment != null) {
            Post post = getExistingPost(savedComment.getPostId());
            String reference = CommonsManager.REFERENCE_ROOT + "/" + post.getCommonsId() + "/posts/" + post.getId() + "/comments/" + savedComment.getId();
            if (isNew) {
                sakaiProxy.postEvent(CommonsEvents.COMMENT_CREATED, reference, post.getSiteId());
            } else {
                savedComment.setNumberOfLikes(commonsManager.countPostLikes(savedComment.getId()));
                sakaiProxy.postEvent(CommonsEvents.COMMENT_UPDATED, reference, post.getSiteId());
            }
            return new ActionReturn(savedComment);
        } else {
            throw new EntityException("Failed to save comment", "", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    @EntityCustomAction(action = "userPerms", viewKey = EntityView.VIEW_LIST)
    public Set<String> handleUserPermsGet(EntityView view, Map<String, Object> params) {

        String userId = getCheckedUser();

        String siteId = (String) params.get("siteId");
        String embedder = (String) params.get("embedder");

        if (StringUtils.isBlank(siteId) || StringUtils.isBlank(embedder)) {
            throw new EntityException("No siteId or embedder supplied", "", HttpServletResponse.SC_BAD_REQUEST);
        }

        return sakaiProxy.getSitePermissionsForCurrentUser(siteId, embedder);
    }

    @EntityCustomAction(action = "perms", viewKey = EntityView.VIEW_LIST)
    public Map<String, Set<String>> handlePermsGet(EntityView view, Map<String, Object> params) {

        String userId = getCheckedUser();

        String siteId = (String) params.get("siteId");

        if (StringUtils.isBlank(siteId)) {
            throw new EntityException("No siteId supplied", "", HttpServletResponse.SC_BAD_REQUEST);
        }

        return sakaiProxy.getSitePermissions(siteId);
    }

    @EntityCustomAction(action = "savePermissions", viewKey = EntityView.VIEW_NEW)
    public String handleSavePermissions(EntityView view, Map<String, Object> params) {

        String userId = getCheckedUser();

        String siteId = (String) params.get("siteId");

        if (sakaiProxy.setPermissionsForSite(siteId, params)) {
            return "success";
        } else {
            throw new EntityException("Failed to set perms", "", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    @EntityCustomAction(action = "uploadImage", viewKey = EntityView.VIEW_NEW)
    public String uploadImage(EntityView view, Map<String, Object> params) {

        getCheckedUser();

        String siteId = (String) params.get("siteId");
        FileItem fileItem = (FileItem) params.get("imageFile");
        if (StringUtils.isBlank(siteId) || fileItem == null) {
            throw new EntityException("You must supply a siteId and an image file.", "", HttpServletResponse.SC_BAD_REQUEST);
        }
        if (!sakaiProxy.isAllowedFunction(CommonsFunctions.POST_CREATE, siteId)) {
            throw new EntityException("You do not have permission to upload images to this site.", "", HttpServletResponse.SC_FORBIDDEN);
        }
        String contentType = fileItem.getContentType();
        if (!contentTypes.contains(contentType) || !hasValidImageContent(fileItem)) {
            throw new EntityException("Invalid image type supplied.", "", HttpServletResponse.SC_BAD_REQUEST);
        }
        String url = sakaiProxy.storeFile(fileItem, siteId);

        if (url == null) {
            throw new EntityException("Failed to save file", "", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }

        return url;
    }

    private String getCheckedUser() throws EntityException {

        String userId = sakaiProxy.getCurrentUserId();
        if (StringUtils.isBlank(userId)) {
            throw new EntityException("You must be logged in", "", HttpServletResponse.SC_UNAUTHORIZED);
        }
        return userId;
    }

    private Post getReadablePost(String postId, boolean loadComments) {

        getCheckedUser();
        if (StringUtils.isBlank(postId)) {
            throw new EntityException("You must supply a postId", "", HttpServletResponse.SC_BAD_REQUEST);
        }

        Optional<Post> post = commonsManager.getPost(postId, loadComments);
        if (post.isEmpty()) {
            throw new EntityException("No post with id '" + postId + "'", "", HttpServletResponse.SC_NOT_FOUND);
        }
        if (!commonsSecurityManager.canCurrentUserReadPost(post.get())) {
            throw new EntityException("You do not have permission to read this post", "", HttpServletResponse.SC_FORBIDDEN);
        }
        return post.get();
    }

    private Post getExistingPost(String postId) {

        return commonsManager.getPost(postId, false).orElseThrow(() ->
                new EntityException("No post with id '" + postId + "'", "", HttpServletResponse.SC_NOT_FOUND));
    }

    private Post getReadableVoteParent(String id) {

        getCheckedUser();
        if (StringUtils.isBlank(id)) {
            throw new EntityException("You must supply a postId", "", HttpServletResponse.SC_BAD_REQUEST);
        }

        Optional<Post> post = commonsManager.getPost(id, false);
        if (post.isPresent()) {
            if (!commonsSecurityManager.canCurrentUserReadPost(post.get())) {
                throw new EntityException("You do not have permission to read this post", "", HttpServletResponse.SC_FORBIDDEN);
            }
            return post.get();
        }

        Optional<Comment> comment = commonsManager.getComment(id);
        if (comment.isEmpty()) {
            throw new EntityException("No post or comment with id '" + id + "'", "", HttpServletResponse.SC_NOT_FOUND);
        }
        return getReadablePost(comment.get().getPostId(), false);
    }

    private <T> T executeManagerCall(Supplier<T> action) {

        try {
            return action.get();
        } catch (NoSuchElementException e) {
            throw new EntityException(e.getMessage(), "", HttpServletResponse.SC_NOT_FOUND);
        } catch (SecurityException e) {
            throw new EntityException(e.getMessage(), "", HttpServletResponse.SC_FORBIDDEN);
        } catch (IllegalArgumentException e) {
            throw new EntityException(e.getMessage(), "", HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    private boolean hasValidImageContent(FileItem fileItem) {

        try (InputStream input = fileItem.getInputStream()) {
            byte[] header = input.readNBytes(8);
            return switch (fileItem.getContentType()) {
                case "image/png" -> header.length == 8
                        && header[0] == (byte) 0x89 && header[1] == 0x50 && header[2] == 0x4E && header[3] == 0x47
                        && header[4] == 0x0D && header[5] == 0x0A && header[6] == 0x1A && header[7] == 0x0A;
                case "image/jpg", "image/jpeg" -> header.length >= 3
                        && header[0] == (byte) 0xFF && header[1] == (byte) 0xD8 && header[2] == (byte) 0xFF;
                case "image/gif" -> header.length >= 6 && header[0] == 0x47 && header[1] == 0x49 && header[2] == 0x46
                        && header[3] == 0x38 && (header[4] == 0x37 || header[4] == 0x39) && header[5] == 0x61;
                default -> false;
            };
        } catch (IOException e) {
            log.warn("Failed to inspect uploaded image", e);
            return false;
        }
    }

    private void sendPriorityEmail(String siteId, String postContent){
        try{
            Set<String> siteUserIds = siteService.getSite(siteId).getUsers();
            Set<User> siteUsers = new HashSet<>();  //will be list of users to email
            for(String id: siteUserIds){
                try{
                    siteUsers.add(userDirectoryService.getUser(id));
                } catch (UserNotDefinedException u){
                    log.error("No user found with ID {} while sending Commons Priority email.", id);
                }
            }
            final String serverName = serverConfigurationService.getServerName();
            final String portalURL = serverConfigurationService.getPortalUrl();
            List<String> headers = new ArrayList<>();
            headers.add("Subject: " + rl.getFormattedMessage("priority_email_subject", siteService.getSite(siteId).getTitle()));
            headers.add("From: " + "\"" + userDirectoryService.getCurrentUser().getDisplayName() + "\" <" + userDirectoryService.getCurrentUser().getEmail() + ">");
            headers.add("Reply-To: " + userDirectoryService.getCurrentUser().getEmail());
            headers.add("Content-Type: text/html");
            StringBuilder messageText = new StringBuilder();    //make message body
            messageText.append(rl.getFormattedMessage("priority_email_added", "<a href=\"" + siteService.getSite(siteId).getUrl() + "\" >" + siteService.getSite(siteId).getTitle() + "</a> "));
            messageText.append("<br><br>" + postContent);
            messageText.append("<br><br><hr><em>");
            messageText.append(rl.getFormattedMessage("priority_email_forwarded", serverName, portalURL, portalURL, "<a href=\"" + siteService.getSite(siteId).getUrl() + "\" >" + siteService.getSite(siteId).getTitle() + "</a> "));
            messageText.append("</em>");
            emailService.sendToUsers(siteUsers, headers, messageText.toString());
        } catch (IdUnusedException e){
            log.error("Cannot send email; no site with ID {}", siteId);
        }
    }
}
