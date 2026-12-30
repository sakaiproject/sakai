/*
 * Copyright (c) 2026 The Apereo Foundation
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
package org.sakaiproject.event.impl;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.sakaiproject.db.api.SqlService;
import org.sakaiproject.entity.api.EntityManager;
import org.sakaiproject.event.api.UsageSession;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.tool.api.ToolManager;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ClusterEventTrackingTest {

	@Test
	public void pollingAndShutdownFlushPendingEventsOnce() throws SQLException {
		ClusterEventTracking tracking = new ClusterEventTracking();
		SqlService sqlService = mock(SqlService.class);
		Connection connection = mock(Connection.class);
		when(sqlService.borrowConnection()).thenReturn(connection);

		tracking.setSqlService(sqlService);
		tracking.setEntityManager(mock(EntityManager.class));
		tracking.setToolManager(mock(ToolManager.class));
		tracking.setSessionManager(mock(SessionManager.class));
		tracking.setDatabaseBeans(Map.of("default", new ClusterEventTrackingServiceSqlDefault()));
		tracking.setClusterEventTrackingServiceSql("default");

		UsageSession session = mock(UsageSession.class);
		when(session.getId()).thenReturn("session-1");

		List<List<String>> batches = new ArrayList<>();
		when(sqlService.dbWriteBatch(eq(connection), anyString(), anyList())).thenAnswer(invocation -> {
			List<Object[]> rows = invocation.getArgument(2);
			batches.add(rows.stream().map(row -> (String) row[1]).toList());
			if (batches.size() == 1) {
				tracking.post(tracking.newEvent("second", "/res/2", false), session);
				tracking.post(tracking.newEvent("third", "/res/3", false), session);
			}
			return true;
		});

		tracking.post(tracking.newEvent("first", "/res/1", false), session);
		tracking.run();
		tracking.run();
		tracking.run();

		assertEquals(List.of(List.of("first"), List.of("second", "third")), batches);

		tracking.post(tracking.newEvent("last", "/res/4", false), session);
		tracking.destroy();

		assertEquals(List.of(List.of("first"), List.of("second", "third"), List.of("last")), batches);
	}
}
