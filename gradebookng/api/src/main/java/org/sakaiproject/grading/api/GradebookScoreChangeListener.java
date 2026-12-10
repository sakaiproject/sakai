/**
 * Copyright (c) 2003-2026 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0
 * (the "License"); you may not use this file except in compliance with the License.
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
package org.sakaiproject.grading.api;

import java.util.Set;

/**
 * Told when scores for a Gradebook item change, after the change is committed.
 *
 * <p>Register with {@link GradingService#registerScoreChangeListener}. Listeners are called for scores saved
 * through {@link GradingService#saveGradesAndComments}, which covers single-cell edits, Quick Entry, imports,
 * setting a score for empty cells and excusing a score. They are not called for scores a tool pushes into an
 * externally maintained item, or through {@link GradingService#setAssignmentScoreString}.</p>
 *
 * <p>Calls happen after Gradebook's transaction commits, on the thread that saved the scores. A listener that writes
 * to the database must start its own transaction (propagation REQUIRES_NEW): the committed transaction's resources
 * may still be bound to the thread, and work that joins them is never committed. A listener should not throw;
 * exceptions are logged and don't affect the save or other listeners.</p>
 *
 * <p>Gradebook calls each listener once per save and doesn't retry. The same scores aren't reported again until they
 * change, so a listener whose work fails must retry or reconcile it itself.</p>
 */
public interface GradebookScoreChangeListener {

    /**
     * Scores changed for some students on one Gradebook item.
     *
     * @param gradebookUid the gradebook's uid: the site id, or a group's id with gradebookng.multipleGroupInstances
     * @param siteId the site the gradebook belongs to
     * @param itemId the Gradebook item's id
     * @param studentIds the students whose score changed, including removed scores (their excused status may have
     *                   changed in the same save)
     * @param graderId the user who saved the scores
     */
    void onScoresUpdated(String gradebookUid, String siteId, Long itemId, Set<String> studentIds, String graderId);

    /**
     * Only the excused status changed for some students on one Gradebook item: their scores are as they were. A
     * student never appears in both this call and {@link #onScoresUpdated} for the same save. Does nothing by default.
     *
     * @param gradebookUid the gradebook's uid: the site id, or a group's id with gradebookng.multipleGroupInstances
     * @param siteId the site the gradebook belongs to
     * @param itemId the Gradebook item's id
     * @param studentIds the students who were excused or are no longer excused
     * @param graderId the user who saved the change
     */
    default void onExcusesUpdated(String gradebookUid, String siteId, Long itemId, Set<String> studentIds, String graderId) {
    }
}
