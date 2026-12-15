/******************************************************************************
 * Copyright (c) 2021 Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/ecl2
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 ******************************************************************************/

package org.sakaiproject.postem.controller;

import java.text.MessageFormat;
import java.util.Locale;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.fileupload2.core.FileItem;
import org.apache.commons.lang3.StringUtils;

import org.sakaiproject.api.app.postem.data.Gradebook;
import org.sakaiproject.api.app.postem.data.StudentGrades;
import org.sakaiproject.postem.constants.PostemToolConstants;
import org.sakaiproject.postem.form.GradebookForm;
import org.sakaiproject.postem.service.PostemSakaiService;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.tool.api.ToolSession;
import org.sakaiproject.tool.api.ToolManager;
import org.sakaiproject.user.api.PreferencesService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Controller
public class UploadController {

    @Autowired
    private PostemSakaiService postemSakaiService;

    @Autowired
    private SessionManager sessionManager;

    @Autowired
    private ToolManager toolManager;

    @Autowired
    private MessageSource messageSource;

    @Autowired
    private PreferencesService preferencesService;

    private static final int TITLE_MAX_LENGTH = 255;
    private static final int HEADING_MAX_LENGTH = 500;

    @PostMapping(value = "/uploadFile")
    public ResponseEntity<String> uploadFile(@RequestAttribute(name = "file", required = false) FileItem<?> file,
            @RequestAttribute(name = "upload.status", required = false) String uploadStatus) {
        log.debug("uploadFile");
        if (!postemSakaiService.canUpdateSite()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        String userId = sessionManager.getCurrentSessionUserId();
        final Locale locale = preferencesService.getLocale(userId);
        String result;
        if ("size_limit_exceeded".equals(uploadStatus)) {
            result = PostemToolConstants.FILE_TOO_BIG;
        } else if ("exception".equals(uploadStatus)) {
            result = PostemToolConstants.GENERIC_UPLOAD_ERROR;
        } else {
            result = postemSakaiService.doDragDropUpload(file);
        }
        if (!result.equals(PostemToolConstants.RESULT_OK)) {
            return new ResponseEntity<>(messageSource.getMessage(result, null, locale), HttpStatus.INTERNAL_SERVER_ERROR);
        }
        return new ResponseEntity<>(result, HttpStatus.OK);
    }

    @PostMapping(value = "/create_gradebook")
    public String createGradebook(@ModelAttribute("gradebookForm") GradebookForm gradebookForm, Model model) {
        log.debug("createGradebook");

        String userId = sessionManager.getCurrentSessionUserId();
        boolean isGradebookUpdate = gradebookForm.isGradebookUpdate();
        if (!postemSakaiService.canUpdateSite()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        model.addAttribute("visible", "true");
        final Locale locale = preferencesService.getLocale(userId);
        ToolSession toolSession = sessionManager.getCurrentToolSession();
        toolSession.setAttribute("currentGradebook", null);
        String siteId = toolManager.getCurrentPlacement().getContext();
        Gradebook currentGradebook = postemSakaiService.createEmptyGradebook(userId, siteId);

        String literalErrorMessage;

        String fileId = (String) toolSession.getAttribute("attachmentId");
        if (null == fileId || StringUtils.isEmpty(fileId)) {
            model.addAttribute("errorMessage", PostemToolConstants.MISSING_CSV);
            return PostemToolConstants.ADD_ITEM;
        }
        String[] parts = fileId.split("/");
        String partFileReference = "";
        if (parts.length > 0) {
            partFileReference = parts[parts.length - 1];
            gradebookForm.setFileReference(partFileReference);
            model.addAttribute("fileReference", partFileReference);
        }

        currentGradebook.setRelease(gradebookForm.isReleased());
        currentGradebook.setTitle(gradebookForm.getTitle());
        currentGradebook.setFileReference(fileId);
        currentGradebook.setId(gradebookForm.getId());

        String result = postemSakaiService.processCreate(currentGradebook, isGradebookUpdate);
        switch (result) {
            case PostemToolConstants.PERMISSION_ERROR:
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            case PostemToolConstants.HAS_DUPLICATE_USERNAME:
                literalErrorMessage = MessageFormat.format(messageSource.getMessage(result, null, locale),
                    postemSakaiService.getDuplicateUserNames());
                model.addAttribute("literalErrorMessage", literalErrorMessage);
                return PostemToolConstants.ADD_ITEM;
            case PostemToolConstants.TITLE_TOO_LONG:
                literalErrorMessage = MessageFormat.format(messageSource.getMessage(result, null, locale),
                    Integer.valueOf(currentGradebook.getTitle().trim().length()), TITLE_MAX_LENGTH);
                model.addAttribute("literalErrorMessage", literalErrorMessage);
                return PostemToolConstants.ADD_ITEM;
            case PostemToolConstants.INVALID_EXT:
                literalErrorMessage = MessageFormat.format(messageSource.getMessage(result, null, locale),
                    partFileReference, TITLE_MAX_LENGTH);
                model.addAttribute("literalErrorMessage", literalErrorMessage);
                return PostemToolConstants.ADD_ITEM;
            case PostemToolConstants.HEADING_TOO_LONG:
                literalErrorMessage = MessageFormat.format(messageSource.getMessage(result, null, locale),
                    Integer.valueOf(HEADING_MAX_LENGTH));
                model.addAttribute("literalErrorMessage", literalErrorMessage);
                return PostemToolConstants.ADD_ITEM;
            case PostemToolConstants.RESULT_OK:
                break;
            default:
                model.addAttribute("errorMessage", result);
                return PostemToolConstants.ADD_ITEM;
        }

        //to populate verify view
        String hasStudents = MessageFormat.format(messageSource.getMessage(PostemToolConstants.HAS_STUDENTS, null, locale),
                Integer.valueOf(currentGradebook.getStudents().size()));
        model.addAttribute("has_students", hasStudents);
        StudentGrades studentGrades = currentGradebook.studentGrades(currentGradebook.getFirstUploadedUsername());
        model.addAttribute("studentGrades", studentGrades);
        model.addAttribute("currentGradebook", currentGradebook);
        model.addAttribute("gradebookForm", gradebookForm);
        toolSession.setAttribute("currentGradebook", currentGradebook);

        return PostemToolConstants.VERIFY;
   }

    @PostMapping(value = "/create_gradebook_ok")
    public String createGradebookOk(Model model) {
        log.debug("createGradebookOk");

        if (!postemSakaiService.canUpdateSite()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        ToolSession toolSession = sessionManager.getCurrentToolSession();
        Gradebook gradebook = (Gradebook) toolSession.getAttribute("currentGradebook");
        if (gradebook == null) {
            Locale locale = preferencesService.getLocale(sessionManager.getCurrentSessionUserId());
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                messageSource.getMessage("preview_expired", null, locale));
        }

        String result = postemSakaiService.processCreateOk(gradebook);
        if (PostemToolConstants.PERMISSION_ERROR.equals(result)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (PostemToolConstants.RESULT_KO.equals(result)) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
        toolSession.setAttribute("currentGradebook", null);
        toolSession.setAttribute("attachmentId", "");
        return PostemToolConstants.REDIRECT_MAIN_TEMPLATE;
    }

}

