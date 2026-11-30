/*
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
package org.sakaiproject.component.app.postem;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.List;

import org.hibernate.SessionFactory;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.sakaiproject.api.app.postem.data.Gradebook;
import org.sakaiproject.api.app.postem.data.GradebookManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.transaction.annotation.Transactional;

@RunWith(SpringRunner.class)
@ContextConfiguration(classes = PostemTestConfiguration.class)
@TestPropertySource(properties = {
    "hibernate.connection.url=jdbc:hsqldb:mem:postem",
    "hibernate.hbm2ddl.auto=create-drop",
    "hibernate.cache.use_second_level_cache=false",
    "hibernate.current_session_context_class=org.springframework.orm.hibernate5.SpringSessionContext"
})
@Transactional
public class GradebookManagerTest {

    @Autowired
    private GradebookManager gradebookManager;

    @Autowired
    private SessionFactory sessionFactory;

    @Test
    public void gradebookLookupsAreScopedToItsSite() {
        Gradebook gradebook = gradebookManager.createEmptyGradebook("instructor", "course-site");
        gradebook.setTitle("Practice grades");
        gradebook.setHeadings(List.of("Username", "Practice"));
        gradebookManager.createStudentGradesInGradebook("student", List.of("Complete"), gradebook);
        Gradebook persisted = (Gradebook) sessionFactory.getCurrentSession().merge(gradebook);
        Long id = persisted.getId();
        sessionFactory.getCurrentSession().flush();
        sessionFactory.getCurrentSession().clear();

        assertNull(gradebookManager.getGradebookByIdWithHeadings(id, "other-site"));
        assertNull(gradebookManager.getGradebookByIdWithHeadingsAndStudents(id, "other-site"));
        Gradebook headingsOnly = gradebookManager.getGradebookByIdWithHeadings(id, "course-site");
        assertNotNull(headingsOnly);
        assertEquals(List.of("Username", "Practice"), headingsOnly.getHeadings());
        assertEquals(1, gradebookManager.getGradebookByIdWithHeadingsAndStudents(id, "course-site").getStudents().size());
    }
}
