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
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.hibernate.SessionFactory;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.sakaiproject.api.app.postem.data.Gradebook;
import org.sakaiproject.api.app.postem.data.GradebookManager;
import org.sakaiproject.api.app.postem.data.StudentGrades;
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
public class GradebookManagerTest {

    @Autowired
    private GradebookManager gradebookManager;

    @Autowired
    private SessionFactory sessionFactory;

    @Test
    @Transactional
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

    @Test
    public void replacementKeepsTheOriginalOnFailureAndUpdatesItInPlaceOnSuccess() {
        String site = "replacement-site";
        Gradebook original = gradebookManager.createEmptyGradebook("instructor", site);
        original.setTitle("Original");
        original.setHeadings(List.of("Username", "Original grade"));
        gradebookManager.createStudentGradesInGradebook("retained", List.of("Old"), original);
        gradebookManager.createStudentGradesInGradebook("removed", List.of("Old"), original);
        gradebookManager.saveGradebook(original);
        Long id = gradebookManager.getGradebookByTitleAndContext("Original", site).getId();

        Gradebook upload = gradebookManager.createEmptyGradebook("instructor", site);
        upload.setId(id);
        upload.setTitle("Replacement");
        upload.setHeadings(List.of("Username", "New grade"));
        upload.setRelease(true);
        gradebookManager.createStudentGradesInGradebook("retained", List.of("Updated"), upload);
        StudentGrades added = gradebookManager.createStudentGradesInGradebook("added", List.of("x".repeat(2001)), upload);

        assertThrows(RuntimeException.class, () -> gradebookManager.replaceGradebook(upload));
        Gradebook afterFailure = gradebookManager.getGradebookByIdWithHeadingsAndStudents(id, site);
        assertEquals("Original", afterFailure.getTitle());
        assertEquals(List.of("Username", "Original grade"), afterFailure.getHeadings());
        assertEquals(List.of("Old"), afterFailure.studentGrades("retained").getGrades());
        assertNotNull(afterFailure.studentGrades("removed"));
        assertNull(afterFailure.studentGrades("added"));

        added.setGrades(List.of("New"));
        assertTrue(gradebookManager.replaceGradebook(upload));
        Gradebook afterSuccess = gradebookManager.getGradebookByIdWithHeadingsAndStudents(id, site);
        assertEquals("Replacement", afterSuccess.getTitle());
        assertEquals(List.of("Username", "New grade"), afterSuccess.getHeadings());
        assertTrue(afterSuccess.getRelease());
        assertEquals(List.of("Updated"), afterSuccess.studentGrades("retained").getGrades());
        assertEquals(List.of("New"), afterSuccess.studentGrades("added").getGrades());
        assertNull(afterSuccess.studentGrades("removed"));
    }
}
