# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with
code in this repository.

## Project Overview

This is the **Jakarta Agentic AI** specification project — a vendor-neutral
Jakarta EE API for building AI agents. It is structured as a multi-module Maven
project with five modules: `api`, `spec`, `tck`, `tck-dist`, and `examples`.

## Build Commands

```bash
# Full build (what CI runs)
mvn clean install

# Build only the TCK and its required upstream modules
mvn --projects tck --also-make verify

# Clean build of TCK and upstream
mvn --projects tck --also-make clean install

# Format all Java sources (run before committing)
mvn spotless:apply
```

Java formatting is automated with Spotless (root pom) using
palantir-java-format, imports ordered as other packages, then `java`/`javax`,
then statics, and unused imports removed. Markdown, AsciiDoc, XML, properties,
shell, Jenkinsfile and workflow YAML files are checked for trailing whitespace
and a final newline (the verbatim `EFTL.adoc` is excluded). `spotless:check`
runs in `verify`, so CI fails on unformatted code.

Line width follows the content type, across `main` and `gh-pages` (since
2026-11-29, with only the Java code width enforced). Code is 120 columns: Java
(Palantir), XML, YAML, Jenkinsfiles, shell, Python, properties, CSS,
JavaScript, application markup such as the example web UIs, and code samples in
documentation. Prose is 80 columns: javadoc and every other comment, including
comments inside code samples, AsciiDoc, Markdown and the site's HTML text.
The spec, Markdown and HTML fill their paragraphs to the width, while the TCK
guide starts every sentence on a new line and wraps only within a sentence.
Verbatim third-party text (`EFTL.adoc`, the EFSL, `CODE_OF_CONDUCT.md`,
`SECURITY.md`) is never rewrapped. A token wider than the limit on its own, such
as a URL, a file path, a Markdown table row, a placeholder attribute or the
tutorial's highlighting regex, stays on one line. So do the Jenkinsfile
`parameters` and `post` lines, whose declarative directives may not accept
joined strings. The fraud-detection sample in `README.md` is copied into the
site's `content.html`, so change both together. Do not hand-align code
into columns. The formatter owns layout. It does not reorder members, so keep
fields in the order static, `@Inject`, other instance fields within a fixture
class. Test classes place their injected fields as the TCK layout below
describes.

The TCK has the same shape as the Data and Concurrency TCKs. This repository
only builds the jar and runs none of its tests — not even the signature test,
which deploys to the implementation like every other test. Every test is
executed by an implementation from its own repository, all of them,
`Skipped: 0`. For now no implementation is assumed (Reza, 2026-12-13). Payara's
runner targets the TCK from before November, and Eclipse Conatia on GlassFish is
not yet official, so neither the guide nor anything else here names or links
one. The only thing Surefire runs here is the harness unit test in
`src/test/java`. There is no Weld, no stand-in `LargeLanguageModel`, no run
mode, no tag, no profile, no marker, no execution condition and no
`tck.implementation` property — all of that existed before an implementation did
and was removed as scaffolding. Nothing in the module may exist that an
implementation is not required to pass. Do not add tests that pass only without
an implementation, tests that reflect over fixtures instead of exercising the
implementation, or TCK-owned doubles for things the implementation provides. If
a spec-dev wants to run the deployed tests, that happens through an
implementation's runner, like every other spec.

## Architecture

### API module (`api/`)
Defines the `jakarta.ai.agent` package. Most types are annotations or
interfaces.

| Type | Purpose |
|---|---|
| `@Agent` | Declares an agent class. A CDI stereotype declaring `@WorkflowScoped` as the default scope, so agents are discovered in annotated mode and need no `bean-discovery-mode="all"`. |
| `@Trigger` | Workflow entry method invoked by CDI events. Can receive the triggering event (with optional `@Observes`). |
| `@Decision` | Method that decides whether and how the workflow should proceed. Returns `boolean`, `Result`, or a domain object. |
| `@Action` | Step within the workflow. |
| `@Outcome` | Terminal step, marking the end of the workflow. |
| `@OnException` | Exception handler within the workflow. |
| `@WorkflowScoped` | Custom CDI normal scope — one context per workflow execution. |
| `LargeLanguageModel` | Injectable LLM facade. Prompt parameters use `{}` as positional placeholders (like SLF4J). JSON Binding is used for type conversion. |
| `Result` | Built-in record for boolean + detail return from `@Decision`. |
| `LLMException` | Unchecked exception wrapping LLM service errors. |

### TCK module (`tck/`)

TCK tests live in `src/main/java` (not `src/test/java`) and are compiled to
classes that implementors run against their implementation. Only the internal
framework unit tests live in `src/test/java`.

**Layout (since 2026-11-09):** one test class per specification section, all in
the root package `ee.jakarta.tck.ai.agent` — `InterceptorsTests` (named
`CdiBeanTests` until 2026-11-29, although interception was all it tested),
`AgentScopesTests`, `EventObservationTests`, `ConcurrencyTests`,
`ParameterResolutionTests`, `ExecutionOrderTests`, `WorkflowTerminationTests`,
`WorkflowContextTests` (a workflow started by an event fired from inside
another keeps its own context, added 2026-11-29), `OnExceptionTests`,
`ValidationTests`, `InheritedMethodsTests`,
`LargeLanguageModelTests`, the eleven one-archive deployment-error classes, and
`SignatureTests` (with the generated `.sig` beside it). Fixtures (agents,
events, recorders) are `public static` nested classes and records inside the
test class that uses them (since 2026-11-23, for readability). Before that they
lived in `agents.<testclass>` packages. Injected fields used across the class,
such as `trace` or `lifecycle`, sit right after `@Deployment`, followed by the
class-wide fixtures. Every other fixture sits immediately before the test or
group of tests that uses it, and an injected field that only that test or group
uses, typically its `Event<…>`, opens the group ahead of its fixtures (since
2026-11-29). Private helper methods do not follow that rule. They follow the
ordinary Java step-down convention instead and sit at the end of the class,
after every test, in the order they are first called (since 2026-11-29). Until
then most sat before their callers like fixtures, and only `SignatureTests` had
them at the end. Within an agent, `@OnException` handlers come after the
`@Outcome`, as in the spec's samples, the API javadoc and the examples (six TCK
agents had it the other way round until 2026-11-29), and a `@PreDestroy` method
comes last, after the handlers, while `@PostConstruct` stays before the phases.
There are no section-divider comments (the `// -- topic --` dividers were
removed on 2026-11-23 as cryptic). Each test's javadoc already says what it
verifies and cites its spec section. No fixture is shared between test classes.
The few that were (the deployment-error classes' trigger event, the domain
exception) are now one-line copies in each class. In the deployment-error
classes that event is named for its role, `TriggerEvent` (`FirstTriggerEvent`
and `SecondTriggerEvent` where there are two), because it is never fired and
exists only to give the trigger a type (`DeploymentErrorEvent` until
2026-11-29). The `@Deployment` still lists the nested classes
explicitly, although ShrinkWrap's `addClass` adds member classes and Arquillian
puts the test class in every testable archive, so a test class's nested fixtures
are always deployed with it. A `@ShouldThrowException` deployment is not
testable. Arquillian adds no test class to it and runs no
`ApplicationArchiveProcessor` on it (`DeploymentGenerator` skips non-testable
deployments), so `TckArchiveProcessor` cannot help either, and each
deployment-error class's deployment therefore lists its own test class first.
Without the enclosing class, Weld cannot load a nested agent, skips it with
WELD-000119 and the deployment succeeds, which is how all nine deployment-error
tests failed on GlassFish (issue #100). #101 added the test class in
`TckArchiveProcessor`, which never runs for these archives, and PR #102 by Ivar
Grimstad replaced it with the explicit `addClasses` on 2026-11-29. Each
deployment-error class is named after the spec section of the rule it breaks and
the case its agent shows, so it sorts beside that section:
`AgentScopesUnsupportedScopeTests`,
`EventObservationWorkflowScopedObserverTests`,
`ExecutionOrderMixedOrderingTests`, `ExecutionOrderMixedPriorityTests`,
`OnePhasePerMethodTests`, `TriggerCardinalityZeroTests`,
`TriggerCardinalityTwoTests`, `TriggerInvocationTwoEventsTests` and
`OutcomeCardinalityTwoTests` (all `DeploymentError…Tests` until 2026-11-29),
plus `TriggerCardinalityInheritedTests` and `OutcomeCardinalityInheritedTests`
(added 2026-11-29, an inherited phase method plus a declared one). The
`@ShouldThrowException` on the deployment and the `…IsRejected` method name mark
them. They stay separate classes rather than joining their section class. A
broken agent nested in a section class would be deployed in that class's valid
archive, because `addClass` brings member classes along. Folding them in would
take `managed = false` deployments, a `Deployer`, `@RunAsClient` tests and
non-nested broken agents, which Reza declined on 2026-11-29. The only harness
unit test, `src/test/java/.../framework/ConcurrencyCoordinatorTests`, tests
`framework.ConcurrencyCoordinator` (nested in `ConcurrencyTests` until
2026-11-29). `framework` is flat: `TckArchiveProcessor`, `TckLoadableExtension`,
`TckPrompts`, `ExecutionTraceRecorder`, `LifecycleRecorder`,
`ConcurrencyCoordinator`, `Causes`. Generic test utilities belong there rather
than as private helpers in a test class. Agent-specific fixtures stay nested.
Before this there were 26 classes grouped by TCK-invented concerns ("topology
flex", "tie-break", "context injection"), which spread Parameter Resolution over
seven classes and carried 14 duplicate or vestigial tests. Do not regroup by
concern, and name any new test class after the spec section it covers.

**Annotations:** test classes carry plain
`@ExtendWith(ArquillianExtension.class)` and test methods plain `@Test`, as in
the Transactions and Enterprise Beans TCKs. There is no `@Assertion`,
`@Deployed`, `@Standalone`, JUnit tag or logging extension. The ids mapped to
nothing outside the TCK, nothing consumed the structured form, and with one
category of test nothing selects by tag. What a test verifies and the spec
subsection whose assertions it verifies are the method's javadoc
(`Specification section {@code execution-order}`). Every subsection heading in
the spec carries an explicit `[[kebab-case]]` anchor for this (added 2026-11-09,
repeated sub-headings prefixed by their parent, e.g. `trigger-cardinality`), so
cite the most specific one. "Assertion" is the TCK Process's word for a testable
statement of the specification — tests *verify* assertions. Never call the tests
themselves assertions. A challenge names a test by class and method and quotes
the assertion at issue. There are no reflection-based structural tests. The
strict signature file already covers targets, retention, members and
meta-annotations, and Data/Concurrency have no such layer either. Nor are there
tests of what CDI guarantees for any managed bean (constructor injection,
`@PostConstruct` once per instance, a stereotype's default scope). The CDI TCK
covers those. A CDI-related test belongs here only if it fails when the
implementation does something wrong, such as invoking phases on the raw instance
so interceptors are bypassed, or not ending a `@WorkflowScoped` context when the
workflow ends. Removed on 2026-11-23 as holdovers from before `@Agent` was a
stereotype: `defaultScopeIsWorkflowScoped`,
`constructorInjectedAgentIsDiscoveredAndManaged`,
`workflowScopedAgentPostConstructCalledOnce`.

**Test infrastructure** (not specification tests):
- The TCK deploys **no** `LargeLanguageModel`. The implementation's own facade
  is injected and verified. Determinism comes from how the model behind it is
  set up, defined by the constants in `framework/TckPrompts` (named `TckModel`
  until 2026-11-29, which read as a TCK-owned model) and the guide's "Setting up
  the model" in the runner chapter, as Concurrency describes the server
  configuration its run needs in its runner chapter. It is setup, not an
  additional certification requirement (Reza, 2026-12-13). A run passes only if
  the model answers as specified, so the results already show it, whereas the
  TCK Process's example of an additional requirement is information a result
  cannot show. The guide therefore has no "Additional Certification
  Requirements" section, and the request template's matching field says to
  enter None. Earlier on 2026-12-13 the guide still had that section, and the
  definition then briefly sat under "TCK Test Requirements" with a statement
  asked for in the request. A rendered prompt containing `TckPrompts.FAIL` fails
  (→ `LLMException`), a prompt equal to `TckPrompts.HISTORY` returns the
  conversation's prior rendered prompts one per line, anything else is echoed
  verbatim, followed by a newline and the structured-context parameter's text
  when one was passed. That last part dates from 2026-11-29, so the TCK verifies
  that the context reaches the model. Before, the echo left it out and an
  implementation could drop it. Tests derive decisions and observations from the
  echo. `LargeLanguageModelTests` exercises the facade from inside an agent
  phase, as applications use it. Reza does not want the TCK to encourage calling
  it outside an agent (2026-11-29), so do not move the stateless tests to direct
  calls although they would pass. A test passes the call as a lambda to
  `callInsideAgent`, which fires an `LlmCallEvent` that `LlmCallAgent` runs in
  its trigger (`probe`, `LlmProbeEvent` and `LlmProbeAgent` until 2026-11-29).
  The event carries a `Function` rather than call data because the tests target
  exact overloads, including deliberately null arguments, which data could not
  tell apart. The one exception is `facadeIsUsableOutsideAgent`
  (`facadeIsUsableOutsideWorkflowContext` until 2026-11-29), which calls it from
  the test method to verify that the facade works outside an agent, where the
  spec leaves conversational state undefined (added 2026-11-22). Never use
  `TckPrompts.HISTORY` outside a workflow. Do not reintroduce a TCK-owned
  `LargeLanguageModel` anywhere — it would test the TCK instead of the
  implementation.
- `ExecutionTraceRecorder` — `@ApplicationScoped` CDI bean. Records lifecycle
  phase calls (`TRIGGER`, `DECISION`, `ACTION`, `OUTCOME`, `ON_EXCEPTION`).
  Tests assert ordering with `assertEquals(List.of(...), trace.phases())`. Query
  it with `methodNames()`, `entries(Phase)`, `entry(Phase)` (the first entry of
  a phase, failing with the recorded phases if there is none) `entry(String)`
  (the first entry of a method name, for when several agents record the same
  phase) and `argsAt(int)` (the argument at one position of every entry, such as
  the id of the instance serving each phase) rather than picking entries by
  position in the test. There is deliberately no accessor for the whole trace
  (an unused `entries()` was removed on 2026-11-29), so tests cannot stream over
  it. A method that is not a phase, such as a general observer, records with
  `record(methodName, args...)`. Its entry has no phase, appears in
  `methodNames()` and is left out of `phases()` (added 2026-11-29). Before, the
  general observer in `EventObservationTests` recorded under `TRIGGER`.
- `LifecycleRecorder` — `@ApplicationScoped` CDI bean, a generic utility rather
  than a fixture (moved out of `AgentScopesTests` on 2026-11-23). A bean calls
  `postConstruct(Its.class)` from `@PostConstruct` and keeps the returned id,
  and passes that id to `preDestroy(Its.class, id)` from `@PreDestroy`. Records
  are per bean class, so tests reset only the class they exercise with
  `reset(Its.class)`. That is what lets an `@ApplicationScoped` agent use it
  too, since nothing resets its record. Tests compare `constructed(...)` with
  `destroyed(...)` to verify which instance was destroyed, alongside an explicit
  count, because two empty lists are equal.
- `ConcurrencyCoordinator` — `@ApplicationScoped` CDI bean, a generic utility
  (moved out of `ConcurrencyTests` and generalised on 2026-11-29).
  `run(n, start)` starts `n` workflows from their own threads, passing each a
  name (`wf-0`, `wf-1`, …) to put in its triggering event. A phase calls
  `awaitAll()` so every workflow is in progress at once, and later
  `record(name, observation)` with any object. Tests read
  `observations(Its.class)` back, keyed and sorted by name, and compare each
  with its workflow, and assert `failures()` is empty (a timed-out rendezvous,
  which is what sequential dispatch produces, or a workflow recording twice).
  What an observation holds is the test's business, a nested record such as
  `ConcurrencyTests.Observation`.
- `Causes.first(thrown, types...)` returns the first exception in a cause chain
  that is an instance of any of the types, or `null`. Implementations may wrap
  an agent's exception, so tests look for the expected exception anywhere in the
  chain, typically as
  `assertInstanceOf(X.class, Causes.first(thrown, X.class))`.
- `TckArchiveProcessor` adds both recorders, `ConcurrencyCoordinator` and
  `Causes` to every testable archive, so no `@Deployment` lists them. It never
  runs for a `@ShouldThrowException` deployment, which needs neither.
- `SignatureTests` — a deployed test like every other. Its `@Deployment` carries
  the `.sig` signature file and the Jakarta TCK signature engine
  (`jakarta.tck:sigtest-maven-plugin`, a compile dependency with the Maven layer
  excluded, of which only `com/sun/tdk/` and `META-INF/sigtest*` are repackaged
  into the archive, the latter being the engine's bundled Java SE API data) and
  runs the engine inside the implementation against the `jakarta.ai.agent` the
  application loads, strict in both directions, JDK types pinned to Java SE 17
  via `-BootCP`. That API may come from the runtime or from the deployment, as
  with an implementation bundled in `WEB-INF/lib`. A location with no file
  system path, such as WildFly's `vfs:` URL for a jar in the deployment, is
  copied entry by entry into a temporary jar for the engine (PR #107 by
  Emmanuel Hugonnet, 2026-12-18). Before, the test demanded a file system
  location, which forced a WildFly implementation shipped inside the
  application to install the API as a server module. Do not remove the copy as
  redundant. Data and Concurrency deploy their signature tests too. A
  client-side run would only verify whatever API jar the runner itself put on
  its class path. Do not move it back to the client and do not reintroduce a
  plugin-only `strictcheck` execution as the sole check.
- The `.sig` signature file is **not committed**. "Baseline" was the term from
  the committed-file era, and the tool and Concurrency say "signature file". The
  `tck` build generates it from the API (sigtest `generate` goal, default
  `process-classes` phase) into `target/classes`, so it ships in the jar and can
  never disagree with the API. Data and Concurrency commit theirs and regenerate
  by hand. Reza removed that step on 2026-11-09 ("why does this regeneration
  even need to be a separate thing") — the API surface is reviewed as source in
  the PR, and the file's only consumer is an implementation's run. `tck-dist`
  copies the reference `.sig` from `tck/target/classes`. Two traps, verified the
  same day: the plugin's `check` goal is not strict (it passes when a public
  method is *added*, which the `-Static` engine run rejects), and generation is
  not byte-stable across JDKs (class order differs under 21 vs 17 with no API
  change), so never compare `.sig` files textually or commit one expecting a
  clean diff.

**Conventions that follow the Data/Concurrency TCKs:** tests use plain JUnit
`Assertions`, never AssertJ, because deployed tests run inside the container and
a third-party assertion library would not be in the archive on a real server.
AssertJ is not a dependency at all. Vendors run the TCK jar through Surefire
`dependenciesToScan`, and the starter in `tck-dist` shows the shape.

### TCK distribution module (`tck-dist/`)

Assembles the certifiable TCK zip required by the Jakarta EE TCK Process:
`LICENSE` is the EFTL (`src/main/EFTL.adoc`, verbatim Eclipse text — do not
edit), plus the TCK jar and sources, the parent pom, the `.sig` signature file,
the AsciiDoc Reference Guide rendered to HTML and PDF, and the `starter/` runner
project. The guide includes fragments of `starter/pom.xml` by `tag::` markers,
so keep those markers when editing the starter. The starter fileSet is filtered
so `${project.version}` becomes the released TCK version. The module is
`pom`-packaged and never published to Maven Central (`maven.deploy.skip` and
`skipPublishing` both set). Every release's zip, milestones included, goes to
`download.eclipse.org/agentic-ai/<version>/` with a SHA-256, copied there by
the staging Jenkins job (`ci/staging/Jenkinsfile`) after it attaches the same
files to the GitHub release (final releases only until 2026-12-13, as
Persistence and Validation publish milestones). It is published at staging
because the release review and the certification request cite the staged zip
there while the API waits in staging for the ballot. Until 2026-12-22 the
release job copied it, alongside the Central promotion, so a final release could
not be staged as the review requires. The release job now only checks that the
zip there matches the GitHub release's checksum. The snapshot job
(`ci/snapshot-publish/Jenkinsfile`) also copies each snapshot zip to
`<version>-SNAPSHOT/` there, replacing the last, and the release job deletes
that directory when the final release of its version is published. Only the
Platform TCK publishes snapshot zips too. Reza chose to on 2026-12-13 so
implementations can try the distribution itself before a release. The
project's download area is `/agentic-ai/`. The jobs first targeted
`ee4j/agentic-ai/`, where `genie.agentic-ai` may not create directories.
Challenges and certification requests use the
`.github/ISSUE_TEMPLATE/tck-challenge.yml` and `certification.yml` templates
(labels `challenge` and `certification`).

### Key design constraints

- In plain CDI-only execution, the `@Trigger` phase is invoked by CDI events.
  The `@Decision`, `@Action`, and `@Outcome` phases require a compatible
  implementation to dispatch them, which is why the deployed tests only run
  against one.
- `LargeLanguageModel` implementations must maintain per-workflow conversational
  state (isolated across concurrent workflows even for `@ApplicationScoped`
  agents). The facade is also usable outside a workflow, where conversational
  state is undefined.
- Serialization uses Jakarta JSON Binding (not Jackson or other libs).
- Java SE 17 and Jakarta EE 10 are the baseline, declared once in the root pom:
  `maven.compiler.release` for the language level (enforced by
  `maven-enforcer-plugin`) and `jakarta.ee.version` for the platform.
- The minimum target runtime is Jakarta EE 10 or higher in the Core Profile with
  Jakarta Validation, the Web Profile or the Platform (decided 2026-12-18).
  Validation is a standalone spec a Core Profile runtime can add, and the
  runtime validates phase parameters with a plain `Validator`. The spec uses no
  CDI Full-only feature, so CDI Lite suffices. Validation is required, never
  optional. Jakarta Messaging is planned as a trigger source and may well be
  optional, which would keep the floor. How the TCK would cover an optional
  feature, given the no-tags rule above, is deferred until Messaging arrives
  (Reza, 2026-12-18). "Full Platform" is not an official name, so write "the
  Platform".
- `api` and `tck` compile against that floor, the **Core Profile umbrella**
  `jakarta.platform:jakarta.jakartaee-core-api` (`tck` also declares
  `jakarta.validation:jakarta.validation-api`), so nothing outside it can creep
  in. They used the Platform umbrella until 2026-12-18. The examples are
  applications and keep `jakarta.platform:jakarta.jakartaee-api`. Declare each
  with no `<version>` and no `<scope>` — both come from the root
  `dependencyManagement` (`provided`, Validation at `jakarta.validation.version`,
  the version Jakarta EE 10 includes). Validation is the only individual Jakarta
  API declared. CDI, JSON-P and JSON-B arrive through the umbrella, so do not
  add `cdi-api`, `json-api` or `json.bind-api` as direct dependencies. The Core
  Profile umbrella carries the whole `cdi-api` jar, as there is no CDI Lite jar,
  so the compiler cannot keep CDI Full-only types out. Nor can anything catch a
  CDI Full-only `beans.xml`, so the TCK keeps to CDI Lite by hand. Its
  interceptors are enabled with `@Priority`, never with `<interceptors>` in
  `beans.xml`, which only CDI Full supports, and every deployment's `beans.xml`
  is empty. `InterceptorsTests` enabled its interceptor in `beans.xml`, and so
  failed on a Core Profile runtime, until PR #110 by Emmanuel Hugonnet
  (2026-12-31).
- Do not swap the umbrella for an import of
  `jakarta.platform:jakarta.jakartaee-bom`. Its `cdi-api` entry has a wildcard
  `<exclusion>` that strips the transitive CDI modules and breaks
  `requires jakarta.cdi` in `module-info.java`.
- The umbrella jars have no `module-info` and no `Automatic-Module-Name`, so
  maven-compiler-plugin puts them on the classpath while the modular API jars
  (including `cdi-api`) go on the module path. That is why
  `requires jakarta.cdi` in `api` still resolves even though `cdi-api` is no
  longer declared directly.
- `api` and `tck` are published, while `spec`, `tck-dist`, `examples` and the
  aggregator (beyond its pom) are not. A module that should not be published
  needs three things: the `maven.deploy.skip` and `skipPublishing` properties
  (plain deploys and snapshot publishing), **and** a `stage-release` profile
  that configures `maven-deploy-plugin` with `<skip>true</skip>` — the EE4J
  parent's `stage-release` profile sets `<skip>snapshots</skip>` explicitly, and
  an explicit plugin configuration overrides the property, so without the
  profile a release build stages the module (verified with `help:effective-pom`,
  and `tck-dist` lacked it until 2026-11-09). `skipPublishing` needs no such
  override because the parent never configures it explicitly. Pom-packaged
  modules need no javadoc skip: `javadoc:jar` declines non-classpath packagings
  itself. `examples` keeps one because its children are wars. The parent pom is
  published because `api` and `tck` declare it as their parent. This matches
  other Jakarta specs (`jakarta.data-parent`, `jakarta.enterprise.cdi-parent`).
- CycloneDX SBOMs are generated for the published modules only: `cyclonedx.skip`
  is `true` in the root pom and `false` in `api` and `tck`. The aggregator's own
  BOM would otherwise describe unpublished modules and GAVs that never reach a
  repository.
- Do not reintroduce a `stage-release` javadoc `<skip>` in `tck`: Maven Central
  rejects a release without a javadoc jar.

## Project site (`gh-pages` branch)

The site at https://jakartaee.github.io/agentic-ai/ is **not** built from
`main`. It lives on the `gh-pages` branch, which shares no history with `main`
and is not a Maven module.

- Editable sources are `content.html` (home page body), `tutorial/index.html` (a
  standalone self-styled page with none of the jakarta.ee chrome) and `assets/`.
- `index.html` is **generated and not committed**. `.github/workflows/pages.yml`
  fetches https://jakarta.ee/specifications/agentic-ai/1.0/ on every push to the
  branch, and `build-site.py` wraps `content.html` in the Eclipse toolbar,
  mega-menu and Solstice footer sliced out of it. It is `.gitignore`d. Never
  hand-edit it.
- Because the shell is fetched live, a jakarta.ee redesign reaches the site with
  no commit here.
- The deploy **fails rather than falling back** if the fetch or the slice fails.
  That is deliberate: `deploy-pages` only replaces the live site on success, so
  a failure leaves the previous deployment serving and costs a re-run, whereas a
  fallback would publish stale chrome behind a green tick.
- A slice failure means jakarta.ee restructured and the line-matching patterns
  in `build-site.py` no longer locate the header or footer. Fix the patterns.
- The home page hero copy (`TITLE`, `SUMMARY` and the jumbotron markup) is in
  `build-site.py`, not `content.html`.
- To preview locally:
  `curl -s -L https://jakarta.ee/specifications/agentic-ai/1.0/ -o /tmp/shell.html && python3 build-site.py /tmp/shell.html index.html content.html`.
- GitHub Pages is configured with `build_type: workflow`, so the branch is what
  CI builds from rather than what is served directly. The `source.branch` value
  in the Pages config is vestigial. The `github-pages` environment's deployment
  branch policy is what actually gates deploys.
- `upload-pages-artifact` excludes `.git`, `.github` and dotfiles. The workflow
  additionally deletes `build-site.py` and `content.html` from the runner
  workspace right before upload, since both are build-time inputs consumed by
  the assemble step and nothing at runtime references them. The published
  artifact is `index.html`, `assets/` and `tutorial/`. Jekyll never runs, which
  is why the branch carries no `.nojekyll`.
