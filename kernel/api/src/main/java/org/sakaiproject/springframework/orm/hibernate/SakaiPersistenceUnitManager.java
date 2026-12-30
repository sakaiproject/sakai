/**
 * Copyright (c) 2003-2019 The Apereo Foundation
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
package org.sakaiproject.springframework.orm.hibernate;

import jakarta.persistence.spi.PersistenceUnitInfo;
import javax.sql.DataSource;

import lombok.Setter;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.dialect.OracleDialect;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.hibernate.AssignableUUIDGenerator;
import org.sakaiproject.hibernate.SakaiOracleDialect;
import org.springframework.orm.jpa.persistenceunit.DefaultPersistenceUnitManager;
import org.springframework.orm.jpa.persistenceunit.MutablePersistenceUnitInfo;

/**
 * Created by enietzel on 6/22/17.
 */
public class SakaiPersistenceUnitManager extends DefaultPersistenceUnitManager {

    private String defaultPersistenceUnitName = "sakai";
    private PersistenceUnitInfo defaultPersistenceUnitInfo;
    @Setter private DataSource dataSource;
    @Setter private DataSource jtaDataSource;
    @Setter private ServerConfigurationService serverConfigurationService;

    @Override
    public void preparePersistenceUnitInfos() {
        MutablePersistenceUnitInfo pui = new SakaiMutablePersistenceUnitInfo();
        pui.setPersistenceUnitName(defaultPersistenceUnitName);
        pui.setExcludeUnlistedClasses(true);

        if (pui.getJtaDataSource() == null) {
            pui.setJtaDataSource(jtaDataSource);
        }
        if (pui.getNonJtaDataSource() == null) {
            pui.setNonJtaDataSource(dataSource);
        }

        // override default UUIDGenerator with AssignableUUIDGenerator
        pui.addProperty("hibernate.identifier_generator_strategy_provider", SakaiIdentifierGeneratorProvider.class.getName());
        AssignableUUIDGenerator.setServerConfigurationService(serverConfigurationService);

        String dialect = serverConfigurationService.getString(AvailableSettings.DIALECT);
        if (OracleDialect.class.getName().equals(dialect) || "OracleDialect".equals(dialect)) {
            dialect = SakaiOracleDialect.class.getName();
        }
        if (StringUtils.isNotBlank(dialect)) {
            pui.addProperty(AvailableSettings.DIALECT, dialect);
        } else {
            pui.addProperty(AvailableSettings.DIALECT_RESOLVERS, SakaiOracleDialect.Resolver.class.getName());
        }

        postProcessPersistenceUnitInfo(pui);

        Boolean autoddl = serverConfigurationService.getBoolean("auto.ddl", true);
        String hbm2ddl = serverConfigurationService.getString(AvailableSettings.HBM2DDL_AUTO);
        if (autoddl) {
            // if sakai auto.ddl is on then this needs to be set to update
            hbm2ddl = "update";
        }
        pui.getProperties().setProperty(AvailableSettings.HBM2DDL_AUTO, StringUtils.defaultString(hbm2ddl));

        defaultPersistenceUnitInfo = pui;
    }

    @Override
    public PersistenceUnitInfo obtainDefaultPersistenceUnitInfo() {
        return defaultPersistenceUnitInfo;
    }
}
