# Building

Requirements: JDK 17 and **Apache Maven 3.9.x** (Tycho 4.x does not run on Maven 3.10+; Tycho 5 needs JDK 21).

    mvn -B clean verify
    tools/check-bytecode.sh        # all class files must be major version <= 61 (Java 17)

The p2 repository is created in `VerticalTabsRepository/target/repository`
(Eclipse: Help > Install New Software > Add > Local...).

Target platform: `VerticalTabsTarget/VerticalTabs.target` (Eclipse 2022-09, 4.25; see "Eclipse base" below).

## Tests

`VerticalTabs.tests` (fragment of `com.abapblog.verticaltabs`, packaging `eclipse-test-plugin`) is a module of the root pom and runs
with tycho-surefire during `mvn -B verify`: 111 JUnit 5 unit tests covering the model and persistence logic
(groups, sorting, tab status, state codec). There is no UI test harness.

## Bytecode check

After `mvn -B verify`, run `tools/check-bytecode.sh` (optional argument: root dir). It fails if any class file under `target/`
(or inside built jars) has a major version above 61 (`MAX_MAJOR`, Java 17) and reports, without failing, source constructs that need Java 18+.

## Versions

- JDK 17, Maven 3.9.x, Tycho 4.0.13 (`tycho.version` in the root pom), `java.release` 17.
- Target platform: Eclipse 2022-09 (4.25), the oldest release that requires Java 17 (see "Eclipse base" below).
- If `JAVA_HOME` points to another JDK, set it first, e.g. `JAVA_HOME=/path/to/jdk-17 mvn -B clean verify`.

## Eclipse base

The plugin is compiled against Eclipse 2022-09 (4.25), the first simultaneous release that requires Java 17, with JUnit 5.8.2 from
the matching Orbit release (`https://download.eclipse.org/tools/orbit/downloads/2022-09/`; the `orbit-aggregation` repositories only
exist from 2023-09 on, and use different JUnit bundle ids than older Orbit drops, hence the `org.junit.jupiter.*` /
`org.junit.platform.*` bundle ids in the test fragment). Compiling against the oldest Java 17 release means the code cannot
accidentally use platform APIs newer than the target product's base.

Designer 11.1's exact Eclipse base is unconfirmed; the plugin is compiled against 2022-09. `Require-Bundle` entries have no minimum
versions, so it installs on newer bases. It has not been run on any Eclipse base in this environment.

## Installing the local build in Eclipse

1. Build with `mvn -B clean verify`.
2. Help > Install New Software... > Add... > Local... and select `VerticalTabsRepository/target/repository`.
3. Untick "Group items by category" and, if needed, "Contact all update sites during install to find required software", then install and restart.

## Working in the Eclipse IDE (PDE)

File > Import > Existing Projects into Workspace works for the plugin projects. Set up the target platform first: open
`VerticalTabsTarget/VerticalTabs.target` and click "Set as Target Platform", or use Eclipse 2022-09 or newer running on Java 17.

## Known limitations

Nothing was verified in a live Eclipse workbench in this environment; the unit tests cover model/persistence logic only.

Support for editors that are not workspace file editors (project resolution through adapters, reopening through persisted `IPersistableElement` data, tab qualifiers, *Copy Tab Diagnostics*) is based on standard Eclipse mechanisms and has not been verified against webMethods Designer or any other specific product.
