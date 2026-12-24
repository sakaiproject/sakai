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
package org.sakaiproject.hibernate;

import org.hibernate.dialect.Database;
import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.OracleDialect;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolver;

public class SakaiOracleDialect extends OracleDialect {

    public SakaiOracleDialect() {
        super();
    }

    public SakaiOracleDialect(DialectResolutionInfo info) {
        super(info);
    }

    @Override
    public String getQuerySequencesString() {
        // Hibernate's Oracle extractor does not retain the owner when matching sequence increments.
        return "select * from all_sequences where sequence_owner = sys_context('USERENV', 'CURRENT_SCHEMA')";
    }

    public static class Resolver implements DialectResolver {
        @Override
        public Dialect resolveDialect(DialectResolutionInfo info) {
            return Database.ORACLE.matchesResolutionInfo(info) ? new SakaiOracleDialect(info) : null;
        }
    }
}
