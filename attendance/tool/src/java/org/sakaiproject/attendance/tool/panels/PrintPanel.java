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

import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.form.DropDownChoice;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.IChoiceRenderer;
import org.apache.wicket.markup.html.form.Radio;
import org.apache.wicket.markup.html.form.RadioGroup;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.Model;
import org.apache.wicket.request.handler.resource.ResourceStreamRequestHandler;
import org.apache.wicket.util.resource.AbstractResourceStreamWriter;
import org.sakaiproject.attendance.model.AttendanceEvent;
import org.sakaiproject.user.api.User;

import java.io.IOException;
import java.io.OutputStream;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Print a sign-in or attendance sheet for an attendance item.
 *
 * @author David Bauer [dbauer1 (at) udayton (dot) edu]
 */
public class PrintPanel extends BasePanel {
	private static final long serialVersionUID = 1L;
	private IModel<AttendanceEvent> eventModel;
	private DropDownChoice<String> groupChoice;
	private transient List<User> userList;
	private String groupOrSiteTitle;

	public PrintPanel(String id, IModel<AttendanceEvent> event) {
		super(id, event);
		this.eventModel = event;

		add(createPrintForm());
	}

	private Form<?> createPrintForm() {

		IModel<Boolean> signIn = Model.of(true);
		final Form<?> printForm = new Form<Void>("print-form") {

			@Override
			protected void onSubmit() {

				if (groupChoice.getModelObject() == null) {
					userList = sakaiProxy.getCurrentSiteMembership();
					groupOrSiteTitle = sakaiProxy.getCurrentSiteTitle();
				} else {
					userList = sakaiProxy.getGroupMembershipForCurrentSite(groupChoice.getModelObject());
					groupOrSiteTitle = sakaiProxy.getGroupTitleForCurrentSite(groupChoice.getModelObject());
				}

				final boolean isSignIn = signIn.getObject();
				String filename = eventModel.getObject().getName().trim().replaceAll("\\s+", "")
						+ (isSignIn ? "-signin.pdf" : "-attendance.pdf");

				AbstractResourceStreamWriter rstream = new AbstractResourceStreamWriter() {
					@Override
					public void write(OutputStream outputStream) throws IOException {
						if (isSignIn) {
							pdfExporter.createSignInPdf(eventModel.getObject(), outputStream, userList,
									groupOrSiteTitle);
						} else {
							pdfExporter.createAttendanceSheetPdf(eventModel.getObject(), outputStream, userList,
									groupOrSiteTitle);
						}
					}
				};

				ResourceStreamRequestHandler handler = new ResourceStreamRequestHandler(rstream, filename);
				getRequestCycle().scheduleRequestHandlerAfterCurrent(handler);
			}
		};

		printForm.add(new Label("event-name", eventModel.getObject().getName()));
		Instant start = eventModel.getObject().getStartDateTime();
		printForm.add(new Label("event-date", sakaiProxy.formatDateTime(start)).setVisible(start != null));

		List<String> groupIds = sakaiProxy.getAvailableGroupsForCurrentSite();
		Collections.sort(groupIds, new Comparator<String>() {
			@Override
			public int compare(String o1, String o2) {
				return sakaiProxy.getGroupTitleForCurrentSite(o1).compareTo(sakaiProxy.getGroupTitleForCurrentSite(o2));
			}
		});
		groupChoice = new DropDownChoice<String>("group-choice", new Model<String>(), groupIds,
				new IChoiceRenderer<String>() {
					@Override
					public Object getDisplayValue(String s) {
						return sakaiProxy.getGroupTitleForCurrentSite(s);
					}

					@Override
					public String getIdValue(String s, int i) {
						return s;
					}

					@Override
					public String getObject(String id, IModel<? extends List<? extends String>> choices) {
						return choices.getObject().stream()
								.filter(choice -> choice.equals(id))
								.findFirst()
								.orElse(null);
					}
				});
		groupChoice.setNullValid(true);
		printForm.add(groupChoice);

		RadioGroup<Boolean> printFormat = new RadioGroup<>("print-format", signIn);
		printFormat.add(new Radio<>("sign-in", Model.of(true)));
		printFormat.add(new Radio<>("attendance", Model.of(false)));
		printForm.add(printFormat);

		return printForm;
	}
}
