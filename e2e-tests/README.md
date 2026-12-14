# Sakai Playwright Java E2E

Java/JUnit Playwright tests for Sakai UI flows.

#### Run these commands from the repository root.

### Developers can run tests with:
```bash
mvn -P e2e test
```

### Run tests against a running Sakai instance:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PLAYWRIGHT_BASE_URL=https://sakai.example
mvn -P e2e test
```

### Run headed (watch browser) against a running Sakai instance:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PLAYWRIGHT_BASE_URL=https://sakai.example
export PLAYWRIGHT_HEADLESS=false
mvn -P e2e test
```

### Run a single class:

```bash
mvn -P e2e -Dtest=AssignmentTest test
```

### Run a single test method:

```bash
mvn -P e2e -Dtest=AssignmentTest#canCreatePointsAssignment test
```

### Run the roster card-game test

Use these Sakai settings for the uploaded-photo fixtures in `RosterCardGameTest`.
Restart the test server after changing them. CI applies the same settings.

```properties
cardgame.showOfficialPhoto=false
cardgame.skipNoImageUsers=true
profile2.picture.change.enabled=true
profile2.picture.type=upload
```

### Run the Resources ZIP download test

`ResourcesZipTest` downloads a ZIP as a student, which needs ZIP download enabled.
Set these Sakai properties and pass `-Dresources.test.zipDownload=true`. CI applies both.

```properties
content.zip.download.maxindividualfilesize=10485760
content.zip.download.maxtotalsize=104857600
```

### Optional browser override:

```bash
export PLAYWRIGHT_BROWSER=chromium  # default, or firefox/webkit
```

CI runs four separate test processes against the same Sakai server. Each process reuses
one browser across classes, with a fresh browser context for every test. Methods within
each class remain sequential. To use the same parallelism locally:

```bash
mvn -Pe2e -Dsakai.test.forks=4 test
```

CI skips scheduler-dependent Samigo checks because its Sakai scheduler is disabled.
To require those checks locally, run against a server with the scheduler enabled and
pass `-Dsakai.test.samigoScheduler=true`.

CI uses Ubuntu 24.04 and installs only Chromium's headless shell and its system
dependencies. PR builds restore the shared Maven repository cache from `master`,
independent of POM changes, operating system, and CPU architecture. Maven downloads
missing dependencies during each build. Only pushes to `master` save the cache,
seeding it when no reusable cache exists.

Browser recording is disabled entirely: no traces, DOM snapshots, screenshots, or
video are collected. CI retains Surefire reports, test output, and Tomcat logs.
Browser actions and navigation waits are capped at 15 seconds.

### Search tests

Raise the index wait for search tests, since the index updates only every 60s:

```bash
export PLAYWRIGHT_SEARCH_TIMEOUT_MS=180000
```

## Test helpers

Shared helpers live in `src/test/java/org/sakaiproject/e2e/support`:

- `SakaiUiTestBase`: browser/context lifecycle and 15-second wait limits.
- `SakaiHelper`: request-based login/navigation/tool actions/site creation/date selection.
- `SakaiEnvironment`: base URL, browser/headless flags.

## Adding tests

- Add new `*Test.java` under `src/test/java/org/sakaiproject/e2e/tests`.
- Extend `SakaiUiTestBase`.
- For tool tests, use `sakai.loginForTool(username)` followed by the tool's `open(siteUrl)` helper
  or `sakai.openTool(siteUrl, toolId)`. This skips Home and leaves the browser on a blank page.
  Direct navigation resets the first matching placement. Assert the expected tool content after opening it.
- Use `sakai.login(username)` when you need Home, and `sakai.toolClick(label)` when testing the site
  menu or selecting a specific named placement. Use `sakai.createCourse(...)` for course fixtures.
- Routine sites are copied from an empty wizard-created template using SakaiScript,
  retaining the demo roster and roles. Each process has its own templates and site cache.
- Use `sakai.createSiteThroughUi(...)` when the site creation wizard is the flow under test.
- Prefer stable selectors; add `data-*` hooks in server templates when UI selectors are ambiguous.

### Samigo pool-tag regression (SAK-52380)

On a deployed server with `samigo.author.usetags=true`, give the instructor
`tagservice.manage` in the test site's role. Run the opt-in regression with:

```bash
mvn -Pe2e -pl e2e-tests -Dsakai.test.samigoTags=true \
  '-Dtest=SamigoTest#canLoadAndSavePoolTagsAndFilterFromFreshAssessmentSession' test
```

This verifies tag loading on pool creation/editing, tag persistence, and filtering
when entering Question Pools directly from a new assessment in a fresh session.
It checks the actual tag API URL and HTTP response without mocking requests.

### Samigo question-tag regression

Enable `tagservice.enabled=true` and `samigo.author.usetags=true` on the test server.
Run `SamigoTest#canSaveClearAndSubmitQuestionTagSearch` with
`-Dsakai.test.samigoQuestionTags=true`. CI enables these settings and runs the test.
It covers loading multiple real tag-search pages with a reduced page size, saving
existing tags when the picker initialization script is blocked, and clearing tags.
To also verify submitting a tag search, enable
`samigo.question.show.showSearchQuestion=true` on the server and pass
`-Dsakai.test.samigoQuestionSearch=true` alongside the question-tag test setting.
This mode asserts that the search option is present before using it.
CI leaves this mode off because it does not provide the search index.

## Samigo group-access regression (SAK-52287)

`SamigoGroupAccessTest` uses a prepared site because the default demo course does
not provide a TA, controlled group membership, or submissions in distinct states.
It is opt-in and does not change memberships, permissions, or grades.

Prepare an English-language site with Tests & Quizzes and these members:

- An instructor with `assessment.all.groups`, also a member of Group A.
- A TA with grading permission but without `assessment.all.groups`, in Group A
  and an empty Group C, but not Group B.
- Two students in Group A and two different students in Group B.

Publish these assessments, with availability dates that keep them active:

| Exact title | Release to | Student activity |
| --- | --- | --- |
| SAK-52287 Site | Entire site | One submission and one in-progress attempt per group |
| SAK-52287 Both Groups | A and B | One submission and one in-progress attempt per group |
| SAK-52287 Own Group | A | One submission and one in-progress attempt |
| SAK-52287 Other Group | B | One submission and one in-progress attempt |
| SAK-52287 Empty Group | C | None |

Use the demo-account password configured by `SakaiHelper`. Run against a server
with the fix deployed:

```bash
PLAYWRIGHT_BASE_URL=https://sakai.example mvn -P e2e test \
  -Dtest=SamigoGroupAccessTest \
  -Dsamigo.groupAccess.siteUrl=https://sakai.example/portal/site/SITE_ID \
  -Dsamigo.groupAccess.instructor=instructor1 \
  -Dsamigo.groupAccess.ta=ta1
```

The tests check instructor access, hidden unrelated group quizzes, both displayed
counts for site and group releases, empty-group visibility, and a TA page reload.
