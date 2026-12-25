# Sakai Kernel

Contains the basic services that are used throughout Sakai.

## API

All the kernel's services [API](https://en.wikipedia.org/wiki/API) / SPI are located here

## Implementation

Contains the implementations to the kernel's API and their associated spring wiring:
* Alias [implementation](kernel-impl/src/main/java/org/sakaiproject/alias/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/alias-components.xml)
* Antivirus [implementation](kernel-impl/src/main/java/org/sakaiproject/antivirus/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/antivirus-components.xml)
* Authz [implementation](kernel-impl/src/main/java/org/sakaiproject/authz/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/authz-components.xml)
* Cluster [implementation](kernel-impl/src/main/java/org/sakaiproject/cluster/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/cluster-components.xml)
* Component [implementation](kernel-impl/src/main/java/org/sakaiproject/component/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/component-components.xml)
* ConfigStore [implementation](kernel-impl/src/main/java/org/sakaiproject/config/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/configstore-components.xml)
* Content [implementation](kernel-impl/src/main/java/org/sakaiproject/content/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/content-components.xml)
* DB [implementation](kernel-impl/src/main/java/org/sakaiproject/db/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/db-components.xml)
* Email [implementation](kernel-impl/src/main/java/org/sakaiproject/email/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/email-components.xml)
* Entity [implementation](kernel-impl/src/main/java/org/sakaiproject/entity/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/entity-components.xml)
* Event [implementation](kernel-impl/src/main/java/org/sakaiproject/event/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/event-components.xml)
* Ignite [implementation](kernel-impl/src/main/java/org/sakaiproject/ignite) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/ignite-components.xml)
* Memory [implementation](kernel-impl/src/main/java/org/sakaiproject/memory/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/memory-components.xml)
* MessageBundle [implementation](kernel-impl/src/main/java/org/sakaiproject/messagebundle/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/messagebundle-components.xml)
* Messaging [implementation](kernel-impl/src/main/java/org/sakaiproject/messaging/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/messaging-components.xml)
* Site [implementation](kernel-impl/src/main/java/org/sakaiproject/site/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/site-components.xml)
* Tasks [implementation](kernel-impl/src/main/java/org/sakaiproject/tasks/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/tasks-components.xml)
* Time [implementation](kernel-impl/src/main/java/org/sakaiproject/time/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/time-components.xml)
* Tool [implementation](kernel-impl/src/main/java/org/sakaiproject/tool/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/tool-components.xml)
* User [implementation](kernel-impl/src/main/java/org/sakaiproject/user/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/user-components.xml)
* Util [implementation](kernel-impl/src/main/java/org/sakaiproject/util/impl) | [components.xml](kernel-impl/src/main/webapp/WEB-INF/util-components.xml)

## Component Manager

Responsible for configuring and wiring the implementations of the services.
Spring is used to create the Sakai Application Context which is the parent Spring context used in Sakai.

## Util

Contains common utility classes that are used throughout Sakai, one such example is [FormattedText](api/src/main/java/org/sakaiproject/util/api/FormattedText.java). 

## Private

Contains utilities that are specific to the kernel, and it's operation such as Hibernate and Spring utility classes.

## Storage

Contains storage/persistence classes that are used by traditional Sakai services.
Much of the newer services use Hibernate for persistence and has replaced the need for these.


## Spring cache invalidation

Spring caches default to Ignite. Only names in `localCacheNames` in
`ignite-components.xml` use local Caffeine. Set `cache.<cacheName>.mode`
to `local` or `distributed` on every node to override that choice.
Hibernate second-level caching is unchanged.

Before opting in, check that values are safe to share and that every write
evicts stale entries. Caffeine returns the same object to multiple callers.
Use immutable values or copy snapshots before editing them.

* On a miss, populate with `put`, `putIfAbsent` or `get(key, loader)`. These
  operations stay local by default so that two readers can warm both nodes.
* When the data changes, explicitly `evict` each affected key, even when the
  writing node has no entry. Include old identifiers, removed members, cached
  misses and derived lists. Use `clear` when every key is affected. Evictions
  and clears reach peers through Ignite messaging. After eviction, optionally
  warm the local entry with the saved value.
* A Spring `@CachePut` alone cannot signal a change. For a legacy writer that
  still relies on puts, set `cache.<cacheName>.invalidateOnPut=true` on all
  nodes until the writer explicitly evicts. The global default is
  `cache.l1.invalidateOnPut=false`.
* Keep authoritative shared state in Ignite. Invalidation messages are
  asynchronous and do not provide transactional consistency.

### Authorization changes

`AuthorizationCache` defines the eviction rules for the six caches.
`DbAuthzGroupService` applies realm changes locally before other observers
read membership. The origin schedules a one-way Ignite message on a local worker.
The caller waits for neither the network send nor a reply. Peers apply the
same eviction rules without rebroadcasting.

* A realm change evicts that realm's grants and locks, and group queries that
  include it. This covers cached misses and users who have just left the realm.
* Site and content decisions can depend on inherited permissions or a swapped
  role, so a realm change clears both decision caches. Only a change to
  `/site/!admin` clears superuser decisions for a single realm event.
* Provider refreshes spanning multiple realms clear all six caches.

A peer can still serve a revoked grant until it receives the message or
replays the event. If both are missed, the old entry can survive until
expiry or another eviction. Send failures are logged on the origin.

Database replay is best effort. By default the origin flushes queued events
and peers poll every five seconds. A peer evicts locally without rebroadcasting.
A failed batch write discards the batch, and a reader advances its cursor
before observer delivery. Waiting another poll interval cannot guarantee recovery.
Nodes discard cached authorization data on cluster membership changes and
client reconnects.

### Administration and deployment

Administrator resets use synchronous Ignite compute jobs. Each node lists or
clears its own caches, including caches that the requesting node has never used.
If a local job fails after the Ignite reset, EntityBroker returns HTTP 503.
The cache list can still return Ignite names
with the header `X-Sakai-Cache-Inventory: ignite-only`. For a name shared by
both providers, metrics describe Ignite and a named reset clears both.

Deploy all nodes together with empty caches. Older nodes do not send local
cache invalidations. Use the same cache modes on every node.

### Local cache inventory

| Cache family | How entries become fresh |
| --- | --- |
| Sites, tools, pages, groups, user sites and accessible site IDs | Site writes evict before warming. Membership changes include removed users. Index lookups resolve against the current site. |
| User snapshots and ID mappings | Account changes evict affected keys, including the previous EID on rename. |
| Locale, time zone and message bundles | Preference changes and bundle resets evict affected entries. Callers share read-only message maps. |
| Permission decisions, content permissions, superuser status, grants, locks and group queries | The six authorization caches follow the rules above. |
