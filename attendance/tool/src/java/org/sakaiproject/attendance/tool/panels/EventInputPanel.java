/*
 *  Copyright (c) 2017, University of Dayton
 *
 *  Licensed under the Educational Community License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *              http://opensource.org/licenses/ecl2
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package org.sakaiproject.attendance.tool.panels;

import lombok.extern.slf4j.Slf4j;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.markup.html.form.AjaxSubmitLink;
import org.apache.wicket.extensions.markup.html.form.datetime.LocalDateTimeTextField;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.TextField;
import org.apache.wicket.markup.html.panel.FeedbackPanel;
import java.time.Instant;
import java.time.LocalDateTime;

import org.apache.wicket.model.IModel;
import org.apache.wicket.model.StringResourceModel;
import org.sakaiproject.attendance.model.AttendanceEvent;
import org.sakaiproject.attendance.tool.pages.EventView;
import org.sakaiproject.attendance.tool.util.AttendanceFeedbackPanel;

/**
 * Edit an existing attendance item.
 *
 * @author Leonardo Canessa [lcanessa1 (at) udayton (dot) edu]
 * @author David Bauer [dbauer1 (at) udayton (dot) edu]
 */
@Slf4j
public class EventInputPanel extends BasePanel {
    private static final long serialVersionUID = 1L;

    public EventInputPanel(String id, IModel<AttendanceEvent> event) {
        super(id, event);
        Form<AttendanceEvent> eventForm = new Form<>("event", event);
        eventForm.add(new AttendanceFeedbackPanel("addEditItemFeedback"));
        eventForm.add(new AjaxSubmitLink("submit", eventForm) {
            @Override
            protected void onSubmit(AjaxRequestTarget target) {
                processSave(target, eventForm);
            }

            @Override
            public boolean isEnabled() {
                return !attendanceLogic.getCurrentAttendanceSite().getIsSyncing();
            }

            @Override
            protected void onError(AjaxRequestTarget target) {
                target.addChildren(eventForm, FeedbackPanel.class);
            }
        });
        createValues(eventForm);
        add(eventForm);
    }

    private void processSave(AjaxRequestTarget target, Form<AttendanceEvent> form) {
        AttendanceEvent e = form.getModelObject();
        e.setAttendanceSite(attendanceLogic.getCurrentAttendanceSite());
        boolean result;
        try {
            result = attendanceLogic.updateAttendanceEvent(e);
        } catch (org.springframework.dao.DataAccessException | jakarta.persistence.PersistenceException failure) {
            log.warn("Unable to save attendance event {}", e.getId(), failure);
            result = false;
        }

        if(result){
            StringResourceModel temp = new StringResourceModel("attendance.add.success", this);
            temp.setParameters(e.getName());
            getSession().success(temp.getString());
        } else {
            error(new StringResourceModel("attendance.add.failure", this).setParameters(e.getName()).getString());
            target.addChildren(form, FeedbackPanel.class);
            return;
        }

        if (getPage() instanceof EventView view) {
            setResponsePage(new EventView(e, view.getReturnPage()));
        } else {
            setResponsePage(getPage().getPageClass());
        }
    }

    private void createValues(Form<AttendanceEvent> event) {
        final TextField<String> name = new TextField<>("name");
        name.setRequired(true);

        final IModel<LocalDateTime> startDateModel = new IModel<LocalDateTime>() {
            private static final long serialVersionUID = 1L;

            @Override
            public LocalDateTime getObject() {
                Instant start = event.getModelObject().getStartDateTime();
                return start != null ? LocalDateTime.ofInstant(start, sakaiProxy.getZoneId()) : null;
            }

            @Override
            public void setObject(LocalDateTime object) {
                event.getModelObject().setStartDateTime(object != null ? object.atZone(sakaiProxy.getZoneId()).toInstant() : null);
            }
        };

        final LocalDateTimeTextField startDateTime = new LocalDateTimeTextField("startDateTime", startDateModel, "yyyy-MM-dd'T'HH:mm") {
            @Override
            protected String[] getInputTypes() {
                return new String[] { "datetime-local" };
            }
        };

        event.add(name);
        event.add(startDateTime);
    }
}
