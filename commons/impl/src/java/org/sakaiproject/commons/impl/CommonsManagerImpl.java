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
package org.sakaiproject.commons.impl;

import java.util.*;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.lang3.StringUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import org.sakaiproject.commons.api.*;
import org.sakaiproject.commons.api.datamodel.Comment;
import org.sakaiproject.commons.api.datamodel.Commons;
import org.sakaiproject.commons.api.datamodel.Post;
import org.sakaiproject.commons.api.datamodel.PostLike;
import org.sakaiproject.entity.api.Entity;
import org.sakaiproject.entity.api.Reference;
import org.sakaiproject.entity.api.ResourceProperties;
import org.sakaiproject.memory.api.Cache;
import org.sakaiproject.util.api.FormattedText;


/**
 * @author Adrian Fish (adrian.r.fish@gmail.com)
 */
@Setter @Slf4j
public class CommonsManagerImpl implements CommonsManager {

    private CommonsSecurityManager commonsSecurityManager;
    private PersistenceManager persistenceManager;
    private SakaiProxy sakaiProxy;
    private FormattedText formattedText;

    public void init() {

        log.info("Registering Commons functions ...");

        sakaiProxy.registerFunction(CommonsFunctions.POST_CREATE);
        sakaiProxy.registerFunction(CommonsFunctions.POST_READ_ANY);
        sakaiProxy.registerFunction(CommonsFunctions.POST_UPDATE_ANY);
        sakaiProxy.registerFunction(CommonsFunctions.POST_UPDATE_OWN);
        sakaiProxy.registerFunction(CommonsFunctions.POST_DELETE_ANY);
        sakaiProxy.registerFunction(CommonsFunctions.POST_DELETE_OWN);
        sakaiProxy.registerFunction(CommonsFunctions.COMMENT_CREATE);
        sakaiProxy.registerFunction(CommonsFunctions.COMMENT_READ_ANY);
        sakaiProxy.registerFunction(CommonsFunctions.COMMENT_UPDATE_ANY);
        sakaiProxy.registerFunction(CommonsFunctions.COMMENT_UPDATE_OWN);
        sakaiProxy.registerFunction(CommonsFunctions.COMMENT_DELETE_ANY);
        sakaiProxy.registerFunction(CommonsFunctions.COMMENT_DELETE_OWN);

        log.info("Registered Commons functions.");

        sakaiProxy.registerEntityProducer(this);
    }

    private List<Post> getPosts(String siteId) throws Exception {

        QueryBean query = QueryBean.builder().siteId(siteId).build();
        return commonsSecurityManager.filter(persistenceManager.getAllPost(query));
    }

    public Optional<Post> getPost(String postId, boolean loadComments) {
        return Optional.ofNullable(persistenceManager.getPost(postId, loadComments));
    }

    public List<Post> getPosts(QueryBean query) throws Exception {

        Commons commons = persistenceManager.getCommons(query.getCommonsId());
        if (commons == null) {
            return new ArrayList<>();
        }

        List<String> fromIds = new ArrayList<>(query.getFromIds());
        if (commons.isSocial() && StringUtils.isNotBlank(query.getCallerId()) && !fromIds.contains(query.getCallerId())) {
            fromIds.add(query.getCallerId());
        }
        QueryBean storedQuery = QueryBean.builder()
                .commonsId(commons.getId())
                .siteId(commons.getSiteId())
                .embedder(commons.getEmbedder())
                .userSite(commons.isSocial())
                .fromIds(fromIds)
                .callerId(query.getCallerId())
                .build();

        Cache cache = sakaiProxy.getCache(POST_CACHE);

        // Social commons caches are keyed on the owner's user id
        String key = storedQuery.isUserSite() ? storedQuery.getCallerId() : storedQuery.getCommonsId();

        List<Post> posts = (List<Post>) cache.get(key);
        if (posts == null) {
            log.debug("Cache miss or expired on id: {}", key);
            List<Post> unfilteredPosts = persistenceManager.getAllPost(storedQuery, true);
            cache.put(key, unfilteredPosts);
            return commonsSecurityManager.filter(unfilteredPosts);
        } else {
            log.debug("Cache hit on id: {}", key);
            return commonsSecurityManager.filter(posts);
        }
    }

    public Post savePost(Post post) {

        try {
            Post postToSave = post;
            if (StringUtils.isBlank(post.getId())) {
                validateNewPostContext(post);
            } else {
                Post storedPost = persistenceManager.getPost(post.getId(), false);
                if (storedPost == null) {
                    throw new NoSuchElementException("No post with id '" + post.getId() + "'");
                }
                storedPost.setContent(post.getContent());
                storedPost.setReleaseDate(post.getReleaseDate());
                postToSave = storedPost;
            }

            if (!commonsSecurityManager.canCurrentUserEditPost(postToSave)) {
                throw new SecurityException("Current user cannot save post with id '" + postToSave.getId() + "'");
            }

            postToSave.setContent(formattedText.processFormattedText(postToSave.getContent(), null, true, false));
            Post savedPost = persistenceManager.savePost(postToSave);
            if (savedPost != null) {
                List<String> contextIds = new ArrayList();
                contextIds.add(postToSave.getCommonsId());
                removeContextIdsFromCache(contextIds);
                return savedPost;
            }
            log.error("Failed to save post with id '{}'", postToSave.getId());
        } catch (SecurityException | NoSuchElementException | IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Caught exception whilst saving post", e);
        }

        return null;
    }

    public Optional<Post> deletePost(String postId) {

        try {
            Post post = persistenceManager.getPost(postId, false);
            if (post == null) {
                throw new NoSuchElementException("No post with id '" + postId + "'");
            }
            if (!commonsSecurityManager.canCurrentUserDeletePost(post)) {
                throw new SecurityException("Current user cannot delete post with id '" + postId + "'");
            }
            if (persistenceManager.deletePost(post)) {
                List<String> contextIds = new ArrayList();
                contextIds.add(post.getCommonsId());
                removeContextIdsFromCache(contextIds);
                return Optional.of(post);
            }
        } catch (SecurityException | NoSuchElementException e) {
            throw e;
        } catch (Exception e) {
            log.error("Caught exception whilst deleting post with id '{}'", postId, e);
        }

        return Optional.empty();
    }

    public boolean likePost(String postId, String userId){
        persistenceManager.likePost(postId, userId);
        return true;
    }

    public int countPostLikes(String postId){
        return persistenceManager.countPostLikes(postId);
    }

    public int doesUserLike(String postId, String userId){
        return persistenceManager.doesUserLike(postId, userId);
    }

    public List<PostLike> getUserLikes(String userId, List<String> postIds){
        return persistenceManager.getUserLikes(userId, postIds);
    }

    public List<PostLike> getAllPostLikes(String postId){
        return persistenceManager.getAllPostLikes(postId);
    }

    public Optional<Comment> getComment(String commentId) {
        return persistenceManager.getComment(commentId);
    }

    public Comment saveComment(Comment comment) {

        try {
            Post post;
            boolean canSave;
            if (StringUtils.isBlank(comment.getId())) {
                comment.setId("");
                post = persistenceManager.getPost(comment.getPostId(), false);
                if (post == null) {
                    throw new NoSuchElementException("No post with id '" + comment.getPostId() + "'");
                }
                canSave = commonsSecurityManager.canCurrentUserCommentOnPost(post);
            } else {
                Optional<Comment> existingComment = persistenceManager.getComment(comment.getId());
                if (existingComment.isEmpty()) {
                    throw new NoSuchElementException("No comment with id '" + comment.getId() + "'");
                }
                Comment storedComment = existingComment.get();
                post = persistenceManager.getPost(storedComment.getPostId(), false);
                if (post == null) {
                    throw new NoSuchElementException("No post with id '" + storedComment.getPostId() + "'");
                }
                canSave = commonsSecurityManager.canCurrentUserUpdateComment(storedComment, post);
                comment.setPostId(storedComment.getPostId());
                comment.setCreatorId(storedComment.getCreatorId());
            }

            if (!canSave) {
                throw new SecurityException("Current user cannot save comment with id '" + comment.getId() + "'");
            }

            comment.setContent(formattedText.processFormattedText(comment.getContent(), null, FormattedText.Level.HIGH));
            Comment savedComment = persistenceManager.saveComment(comment);
            if (savedComment != null) {
                List<String> contextIds = new ArrayList();
                contextIds.add(post.getCommonsId());
                removeContextIdsFromCache(contextIds);
                return savedComment;
            }
        } catch (SecurityException | NoSuchElementException e) {
            throw e;
        } catch (Exception e) {
            log.error("Caught exception whilst saving comment", e);
        }

        return null;
    }

    public Optional<Comment> deleteComment(String commentId) {

        try {
            Optional<Comment> existingComment = persistenceManager.getComment(commentId);
            if (existingComment.isEmpty()) {
                throw new NoSuchElementException("No comment with id '" + commentId + "'");
            }

            Comment comment = existingComment.get();
            Post post = persistenceManager.getPost(comment.getPostId(), false);
            if (post == null) {
                throw new NoSuchElementException("No post with id '" + comment.getPostId() + "'");
            }
            if (!commonsSecurityManager.canCurrentUserDeleteComment(comment, post)) {
                throw new SecurityException("Current user cannot delete comment with id '" + commentId + "'");
            }
            comment.setPost(post);
            if (persistenceManager.deleteComment(commentId)) {
                List<String> contextIds = new ArrayList();
                contextIds.add(post.getCommonsId());
                removeContextIdsFromCache(contextIds);
                return Optional.of(comment);
            }
        } catch (SecurityException | NoSuchElementException e) {
            throw e;
        } catch (Exception e) {
            log.error("Caught exception whilst deleting comment.", e);
        }

        return Optional.empty();
    }

    private void validateNewPostContext(Post post) {

        Commons commons = persistenceManager.getCommons(post.getCommonsId());
        if (commons == null) {
            if (CommonsConstants.SITE.equals(post.getEmbedder()) && Objects.equals(post.getCommonsId(), post.getSiteId())) {
                return;
            }
            if (CommonsConstants.SOCIAL.equals(post.getEmbedder())
                    && CommonsConstants.SOCIAL.equals(post.getCommonsId())
                    && sakaiProxy.isUserSite(post.getSiteId())) {
                return;
            }
            throw new IllegalArgumentException("Invalid Commons context for new post");
        }

        if (!commons.getEmbedder().equals(post.getEmbedder())) {
            throw new IllegalArgumentException("Post embedder does not match stored Commons");
        }
        if (commons.isSocial()) {
            if (!sakaiProxy.isUserSite(post.getSiteId())) {
                throw new IllegalArgumentException("Social posts must use a user site");
            }
        } else if (!commons.getSiteId().equals(post.getSiteId())) {
            throw new IllegalArgumentException("Post site does not match stored Commons");
        }
    }

    private String serviceName() {
        return CommonsManager.class.getName();
    }

    public String archive(String siteId, Document doc, Stack stack, String archivePath, List attachments) {

        log.debug("archive(siteId:{}, archivePath:{})", siteId, archivePath);

        StringBuilder results = new StringBuilder();

        results.append(getLabel() + ": Started.\n");

        int postCount = 0;

        try {
            // start with an element with our very own (service) name
            Element element = doc.createElement(serviceName());
            element.setAttribute("version", "11.x");
            ((Element) stack.peek()).appendChild(element);
            stack.push(element);

            Element commons = doc.createElement("commons");
            List<Post> posts = getPosts(siteId);
            if (posts != null && posts.size() > 0) {
                for (Post post : posts) {
                    Element postElement = post.toXml(doc, stack);
                    commons.appendChild(postElement);
                    postCount++;
                }
            }

            ((Element) stack.peek()).appendChild(commons);
            stack.push(commons);

            stack.pop();

            results.append(getLabel() + ": Finished. " + postCount + " post(s) archived.\n");
        } catch (Exception any) {
            results.append(getLabel() + ": exception caught. Message: " + any.getMessage());
            log.warn(getLabel() + " exception caught. Message: " + any.getMessage());
        }

        stack.pop();

        return results.toString();
    }

    /**
     * From EntityProducer
     */
    public String merge(String siteId, Element root, String archivePath, String fromSiteId, Map attachmentNames, Map userIdTrans, Set userListAllowImport) {

        log.debug("merge(siteId:{},root tagName:{},archivePath:{},fromSiteId:{})", siteId, root.getTagName(), archivePath, fromSiteId);

        StringBuilder results = new StringBuilder();

        int postCount = 0;

        NodeList postNodes = root.getElementsByTagName(XmlDefs.POST);
        final int numberPosts = postNodes.getLength();

        for (int i = 0; i < numberPosts; i++) {
            Node child = postNodes.item(i);
            if (child.getNodeType() != Node.ELEMENT_NODE) {
                log.error("Post nodes should be elements. Skipping ...");
                continue;
            }

            Element postElement = (Element) child;

            Post post = new Post();
            post.fromXml(postElement);
            post.setCommonsId(siteId);
            post.setSiteId(siteId);
            post.setEmbedder(CommonsConstants.SITE);

            Post savedPost = savePost(post);
            if (savedPost == null) {
                continue;
            }

            for (Comment comment : post.getComments()) {
                comment.setPostId(savedPost.getId());
                saveComment(comment);
            }

            postCount++;
        }

        results.append("Stored " + postCount + " posts.");

        return results.toString();
    }

    /**
     * From EntityProducer
     */
    public Entity getEntity(Reference ref) {

        log.debug("getEntity(Ref ID:{})", ref.getId());

        Entity rv = null;

        try {
            String reference = ref.getReference();

            String[] parts = reference.split(Entity.SEPARATOR);

            if (parts.length == 5) {
                String postId = parts[4];
                rv = persistenceManager.getPost(postId, true);
            }
        } catch (Exception e) {
            log.warn("getEntity(): " + e);
        }

        return rv;
    }

    /**
     * From EntityProducer
     */
    public Collection getEntityAuthzGroups(Reference ref, String userId) {

        log.debug("getEntityAuthzGroups(Ref ID:{},{})", ref.getId(), userId);

        List ids = new ArrayList();
        ids.add("/site/" + ref.getContext());
        return ids;
    }

    public ResourceProperties getEntityResourceProperties(Reference ref) {

        try {
            String reference = ref.getReference();

            int lastIndex = reference.lastIndexOf(Entity.SEPARATOR);
            String postId = reference.substring(lastIndex, reference.length() - lastIndex);
            Entity entity = persistenceManager.getPost(postId, false);
            return entity.getProperties();
        } catch (Exception e) {
            log.warn("getEntity(): " + e);
            return null;
        }
    }

    @Override
    public String getEntityUrl(Reference ref) {
        return getEntity(ref).getUrl();
    }

    @Override
    public String getLabel() {
        return "commons";
    }

    /**
     * From EntityProducer
     */
    public boolean parseEntityReference(String referenceString, Reference reference) {

        String[] parts = referenceString.split(Entity.SEPARATOR);

        if (parts.length < 2 || !parts[1].equals("commons")) // Leading slash adds
                                                          // an empty element
            return false;

        if (parts.length == 2) {
            reference.set("sakai:commons", "", "", null, "");
            return true;
        }

        String siteId = parts[2];
        String subType = parts[3];

        return false;
    }

    public boolean willArchiveMerge() {
        return true;
    }

    public String getEntityPrefix() {
        return CommonsManager.ENTITY_PREFIX;
    }

    public boolean entityExists(String id) {

        String postId = id.substring(id.lastIndexOf(Entity.SEPARATOR));

        try {
            if (persistenceManager.postExists(postId))
                return true;
        } catch (Exception e) {
            log.error("entityExists threw an exception", e);
        }

        return false;
    }

    private void removeContextIdsFromCache(List<String> contextIds) {

        Cache cache = sakaiProxy.getCache(POST_CACHE);
        contextIds.forEach(contextId -> cache.remove(contextId));
    }
}
