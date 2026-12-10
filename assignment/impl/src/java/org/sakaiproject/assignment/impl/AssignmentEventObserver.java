/**
 * Copyright (c) 2003-2020 The Apereo Foundation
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
package org.sakaiproject.assignment.impl;

import java.util.Observable;
import java.util.Observer;

import org.apache.commons.lang3.StringUtils;
import org.sakaiproject.assignment.api.AssignmentReferenceReckoner;
import org.sakaiproject.assignment.api.AssignmentService;
import org.sakaiproject.event.api.Event;
import org.sakaiproject.event.api.EventTrackingService;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.tasks.api.Priorities;
import org.sakaiproject.tasks.api.TaskService;
import org.sakaiproject.tasks.api.UserTaskAdapterBean;
import org.sakaiproject.user.api.UserDirectoryService;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class AssignmentEventObserver implements Observer {

    @Setter private AssignmentService assignmentService;
    @Setter private EventTrackingService eventTrackingService;
    @Setter private TaskService taskService;
    @Setter private UserDirectoryService userDirectoryService;

    public void init() {
        eventTrackingService.addLocalObserver(this);
    }

    public void destroy() {
        eventTrackingService.deleteObserver(this);
    }

    @Override
    public void update(Observable o, Object arg) {
        if (arg instanceof Event) {
            Event event = (Event) arg;
            if (event.getModify() && StringUtils.isNoneBlank(event.getEvent(), event.getContext())) {
                switch (event.getEvent()) {
                    case SiteService.EVENT_USER_SITE_MEMBERSHIP_ADD:

                        // A user has been added to a site. Lets make sure any current assignments
                        // for that site have a corresponding task for the new user.
                        String userId = userDirectoryService.idFromReference(event.getResource());
                        String siteId = event.getContext();
                        assignmentService.getAssignmentsForContext(siteId).forEach(ass -> {


                            String ref = AssignmentReferenceReckoner.reckoner().assignment(ass).reckon().getReference();
                            taskService.getTask(ref).ifPresent(task -> {

                                UserTaskAdapterBean userTaskBean = new UserTaskAdapterBean();
                                userTaskBean.setTaskId(task.getId());
                                userTaskBean.setUserId(userId);
                                userTaskBean.setPriority(Priorities.HIGH);

                                taskService.createUserTask(task, userTaskBean);
                            });
                        });
                    default:
                        log.debug("This observer is not interested in event [{}]", event);
                        break;
                }
            }
        }
    }
}
