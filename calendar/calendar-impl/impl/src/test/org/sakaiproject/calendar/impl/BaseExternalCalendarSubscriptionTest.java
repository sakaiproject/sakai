/**
 * Copyright (c) 2003-2017 The Apereo Foundation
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
package org.sakaiproject.calendar.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.sakaiproject.calendar.api.ExternalCalendarSubscriptionService.SAK_PROP_EXTSUBSCRIPTIONS_ENABLED;
import static org.sakaiproject.calendar.api.ExternalCalendarSubscriptionService.SUBS_NAME_DELIMITER;
import static org.sakaiproject.calendar.api.ExternalCalendarSubscriptionService.TC_PROP_SUBCRIPTIONS;
import static org.sakaiproject.calendar.api.ExternalCalendarSubscriptionService.TC_PROP_SUBCRIPTIONS_WITH_TZ;
import static org.sakaiproject.calendar.impl.BaseExternalCalendarSubscriptionService.SCHEDULE_TOOL_ID;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collections;
import java.util.Date;
import java.util.Properties;
import java.util.Set;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.calendar.api.ExternalCalendarSubscriptionService;
import org.sakaiproject.calendar.api.CalendarEventEdit;
import org.sakaiproject.calendar.api.CalendarImporterService;
import org.sakaiproject.calendar.api.ExternalSubscriptionDetails;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.entity.api.EntityManager;
import org.sakaiproject.entity.api.Reference;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.ImportException;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.time.api.Time;
import org.sakaiproject.time.api.TimeRange;
import org.sakaiproject.time.api.TimeService;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.util.api.FormattedText;

import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

/**
 * EntityManager shouldn't have to be Mocked as it's simple enough to have a real instance
 * but this we aren't there yet.
 */
@RunWith(MockitoJUnitRunner.class)
public class BaseExternalCalendarSubscriptionTest {


    private BaseExternalCalendarSubscriptionService service;

    @Mock
    private SecurityService securityService;
    @Mock
    private EntityManager entityManager;
    @Mock
    private SiteService siteService;
    @Mock
    private ServerConfigurationService serverConfigurationService;
    @Mock
    private CalendarImporterService importer;
    @Mock
    private BaseCalendarService calendarService;
    @Mock
    private SessionManager sessionManager;
    @Mock
    private TimeService timeService;
    @Mock
    private FormattedText formattedText;

    private CacheManager cacheManager;


    @Before
    public void setUp() throws ImportException {
        service = new BaseExternalCalendarSubscriptionService();
        service.setSecurityService(securityService);
        service.setEntityManager(entityManager);
        service.setSiteService(siteService);
        service.setCalendarImporterService(importer);
        service.setServerConfigurationService(serverConfigurationService);
        service.setCalendarService(calendarService);
        service.setTimeService(timeService);
        service.setSessionManager(sessionManager);
        service.setClock(Clock.systemUTC());
        service.setFormattedText(formattedText);

        Time time = mock(Time.class);
        when(time.toString()).thenReturn(new Date().toString());
        when(timeService.newTime()).thenReturn(time);

        when(sessionManager.getCurrentSessionUserId()).thenReturn("currentUserId");

        // Enable the service
        when(serverConfigurationService.getBoolean(SAK_PROP_EXTSUBSCRIPTIONS_ENABLED, true)).thenReturn(true);

        cacheManager = new ConcurrentMapCacheManager();

        when(importer.getDefaultColumnMap(CalendarImporterService.ICALENDAR_IMPORT)).thenReturn(Collections.emptyMap());

        service.setCacheManager(cacheManager);
        service.init();
    }

    @Test
    public void testGetCalendarSubscription() throws Exception {
        // Doesn't actually get parsed as we mock out the parser
        String url = getClass().getResource("/simple.ics").toExternalForm();
        // Local files are allowed only for administrator-configured institutional feeds.
        when(serverConfigurationService.getStrings(ExternalCalendarSubscriptionService.SAK_PROP_EXTSUBSCRIPTIONS_URL))
            .thenReturn(new String[] {url});
        when(serverConfigurationService.getStrings(ExternalCalendarSubscriptionService.SAK_PROP_EXTSUBSCRIPTIONS_NAME))
            .thenReturn(new String[] {"Test institutional feed"});
        when(serverConfigurationService.getStrings(ExternalCalendarSubscriptionService.SAK_PROP_EXTSUBSCRIPTIONS_EVENTTYPE))
            .thenReturn(new String[] {null});
        String packedUrl = BaseExternalSubscriptionDetails.getIdFromSubscriptionUrl(url);
        String referenceString = BaseExternalSubscriptionDetails.calendarSubscriptionReference("siteId", packedUrl);
        {
            Reference ref = mock(Reference.class);
            when(ref.getContext()).thenReturn("siteId");
            when(ref.getId()).thenReturn(packedUrl);
            when(entityManager.newReference(referenceString)).thenReturn(ref);
        }
        TimeRange range = mock(TimeRange.class);
        when(range.clone()).thenReturn(range);
        Time rangeTime = mock(Time.class);
        when(range.firstTime()).thenReturn(rangeTime);
        when(range.lastTime()).thenReturn(rangeTime);
        // Reconstructing from the cache goes through TimeService rather than reusing the
        // live TimeRange/Time (see BaseExternalCalendarSubscriptionService.toLiveDetails()).
        when(timeService.newTime(anyLong())).thenReturn(rangeTime);
        when(timeService.newTimeRange(any(Time.class), any(Time.class))).thenReturn(range);
        // All the actual implementations need services to function, would be useful to have one that didn't
        CalendarEventEdit event = mock(CalendarEventEdit.class);
        when(event.getRange()).thenReturn(range);
        when(event.getDisplayName()).thenReturn("Display Name");
        when(event.getDescription()).thenReturn("Description");
        when(event.getLocation()).thenReturn("Location");

        when(importer.doImport(any(), any(), any(),any(), any())).thenAnswer(i -> Collections.singletonList(event));

        assertNotNull(service.getCalendarSubscription(referenceString));
        // This should come from the cache
        assertNotNull(service.getCalendarSubscription(referenceString));
        assertNotNull(service.getCalendarSubscription(referenceString));
        // Only parsed once.
        verify(importer, times(1)).doImport(any(), any(), any(), any(), any());
    }

    @Test
    public void testGetCalendarSubscriptionMissing() throws Exception {
        // Doesn't actually get parsed as we mock out the parser
        String url = getClass().getResource("/simple.ics").toExternalForm();
        String packedUrl = BaseExternalSubscriptionDetails.getIdFromSubscriptionUrl(url+"missing");
        String referenceString = BaseExternalSubscriptionDetails.calendarSubscriptionReference("siteId", packedUrl);
        {
            Reference ref = mock(Reference.class);
            when(ref.getContext()).thenReturn("siteId");
            when(ref.getId()).thenReturn(packedUrl);
            when(entityManager.newReference(referenceString)).thenReturn(ref);
        }

        Clock clock = Clock.fixed(Instant.now(), ZoneId.systemDefault());
        service.setClock(clock);
        assertNull(service.getCalendarSubscription(referenceString));
        assertNull(service.getCalendarSubscription(referenceString));
        // Should only cache a bad response for a short time.
        service.setClock(Clock.offset(clock, Duration.ofMinutes(2)));
        assertNull(service.getCalendarSubscription(referenceString));
    }

    @Test
    public void subscriptionListUsesLabelsWithoutLoadingEvents() throws Exception {
        String url = "https://example.org/term.ics";
        String packed = BaseExternalSubscriptionDetails.getIdFromSubscriptionUrl(url);
        String reference = BaseExternalSubscriptionDetails.calendarSubscriptionReference("other", packed);
        Reference channel = mock(Reference.class);
        when(channel.getContext()).thenReturn("other");
        when(entityManager.newReference("/calendar/other")).thenReturn(channel);
        Reference feed = mock(Reference.class);
        when(entityManager.newReference(reference)).thenReturn(feed);
        when(feed.getId()).thenReturn(packed);
        Site site = mock(Site.class);
        when(siteService.getSite("other")).thenReturn(site);
        ToolConfiguration tool = mock(ToolConfiguration.class);
        when(site.getToolForCommonId(SCHEDULE_TOOL_ID)).thenReturn(tool);
        Properties config = new Properties();
        when(tool.getConfig()).thenReturn(config);
        config.setProperty(TC_PROP_SUBCRIPTIONS, reference);
        assertEquals(url, service.getSubscriptionsForChannel("/calendar/other", false).iterator().next().getSubscriptionName());

        when(serverConfigurationService.getStrings(ExternalCalendarSubscriptionService.SAK_PROP_EXTSUBSCRIPTIONS_URL))
            .thenReturn(new String[] {"https://example.org/holidays.ics", url});
        when(serverConfigurationService.getStrings(ExternalCalendarSubscriptionService.SAK_PROP_EXTSUBSCRIPTIONS_NAME))
            .thenReturn(new String[] {"Holidays"});
        assertEquals(url, service.getSubscriptionsForChannel("/calendar/other", false).iterator().next().getSubscriptionName());
        when(serverConfigurationService.getStrings(ExternalCalendarSubscriptionService.SAK_PROP_EXTSUBSCRIPTIONS_NAME))
            .thenReturn(new String[] {"Holidays", "  "});
        assertEquals(url, service.getSubscriptionsForChannel("/calendar/other", false).iterator().next().getSubscriptionName());
        when(serverConfigurationService.getStrings(ExternalCalendarSubscriptionService.SAK_PROP_EXTSUBSCRIPTIONS_NAME))
            .thenReturn(new String[] {"Holidays", "Term dates"});
        assertEquals("Term dates", service.getSubscriptionsForChannel("/calendar/other", false).iterator().next().getSubscriptionName());

        config.clear();
        String withZone = String.join(SUBS_NAME_DELIMITER, reference, "user", "UTC");
        config.setProperty(TC_PROP_SUBCRIPTIONS_WITH_TZ, withZone);
        assertEquals("Term dates", service.getSubscriptionsForChannel("/calendar/other", false).iterator().next().getSubscriptionName());
        config.setProperty(TC_PROP_SUBCRIPTIONS_WITH_TZ, withZone + SUBS_NAME_DELIMITER + "Custom");
        assertEquals("Custom", service.getSubscriptionsForChannel("/calendar/other", false).iterator().next().getSubscriptionName());
        verify(importer, times(0)).doImport(any(), any(), any(), any(), any());
    }

    @Test
    public void testGetCalendarSubscriptionChannelsForChannels() throws IdUnusedException {
        {
            Reference ref = mock(Reference.class);
            when(entityManager.newReference("/calendar/primary")).thenReturn(ref);
            when(ref.getContext()).thenReturn("primary");
        }

        when(siteService.isUserSite("primary")).thenReturn(false);

        {
            Reference ref = mock(Reference.class);
            when(entityManager.newReference("/calendar/other")).thenReturn(ref);
            when(ref.getContext()).thenReturn("other");
        }
        
        String urlTest = "https://test/url";
        String subscription = "/calendar/other/"+BaseExternalSubscriptionDetails.getIdFromSubscriptionUrl(urlTest);
        {
            Reference ref = mock(Reference.class);
            when(entityManager.newReference(subscription)).thenReturn(ref);
            when(ref.getId()).thenReturn(BaseExternalSubscriptionDetails.getIdFromSubscriptionUrl(urlTest));
        }

        {
            Site site = mock(Site.class);
            when(siteService.getSite("other")).thenReturn(site);
            ToolConfiguration configuration = mock(ToolConfiguration.class);
            when(site.getToolForCommonId(SCHEDULE_TOOL_ID)).thenReturn(configuration);
            Properties props = new Properties();
            props.setProperty(TC_PROP_SUBCRIPTIONS, subscription+SUBS_NAME_DELIMITER+"calName");
            when(configuration.getConfig()).thenReturn(props);
        }
        
        Set<ExternalSubscriptionDetails> subs = service.getCalendarSubscriptionChannelsForChannels("/calendar/primary", Collections.singleton("/calendar/other"));
        assertEquals(1, subs.size());
        
        ExternalSubscriptionDetails esd = subs.iterator().next();
        assertEquals(urlTest, esd.getSubscriptionUrl());
        assertEquals("other", esd.getContext());
    }
    
    @Test
    public void testGetCalendarSubscriptionChannelsForChannelsWithTZ() throws IdUnusedException {
        {
            Reference ref = mock(Reference.class);
            when(entityManager.newReference("/calendar/primary")).thenReturn(ref);
            when(ref.getContext()).thenReturn("primary");
        }

        when(siteService.isUserSite("primary")).thenReturn(false);

        {
            Reference ref = mock(Reference.class);
            when(entityManager.newReference("/calendar/other")).thenReturn(ref);
            when(ref.getContext()).thenReturn("other");
        }
        
        String urlTest = "https://test/url";
        String subscription = "/calendar/other/"+BaseExternalSubscriptionDetails.getIdFromSubscriptionUrl(urlTest);
        {
            Reference ref = mock(Reference.class);
            when(entityManager.newReference(subscription)).thenReturn(ref);
            when(ref.getId()).thenReturn(BaseExternalSubscriptionDetails.getIdFromSubscriptionUrl(urlTest));
        }

        {
            Site site = mock(Site.class);
            when(siteService.getSite("other")).thenReturn(site);
            ToolConfiguration configuration = mock(ToolConfiguration.class);
            when(site.getToolForCommonId(SCHEDULE_TOOL_ID)).thenReturn(configuration);
            Properties props = new Properties();
            props.setProperty(TC_PROP_SUBCRIPTIONS_WITH_TZ, subscription+SUBS_NAME_DELIMITER+"userId"+SUBS_NAME_DELIMITER+"userTimeZone"+SUBS_NAME_DELIMITER+"calName");
            when(configuration.getConfig()).thenReturn(props);
        }
        
        Set<ExternalSubscriptionDetails> subs = service.getCalendarSubscriptionChannelsForChannels("/calendar/primary", Collections.singleton("/calendar/other"));
        assertEquals(1, subs.size());
        
        ExternalSubscriptionDetails esd = subs.iterator().next();
        assertEquals(urlTest, esd.getSubscriptionUrl());
        assertEquals("other", esd.getContext());
        assertEquals("userId", esd.getUserId());
        assertEquals("userTimeZone", esd.getTzid());
    }
    
}
