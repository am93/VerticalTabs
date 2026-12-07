# Building

Requirements: JDK 17 and **Apache Maven 3.9.x** (Tycho 4.x does not run on Maven 3.10+; Tycho 5 needs JDK 21).

    mvn -B clean verify
    tools/check-bytecode.sh        # all class files must be major version <= 61 (Java 17)

The p2 repository is created in `VerticalTabsRepository/target/repository`
(Eclipse: Help > Install New Software > Add > Local...).

Target platform: `VerticalTabsTarget/VerticalTabs.target` (Eclipse 2024-12, 4.34; 2025-03 needs JavaSE-21 bundles).
ABAP modules need the SAP ADT update site: `mvn -B verify -Pabap` (not built by default).

## Tests

`VerticalTabs.tests` (fragment of `com.abapblog.verticaltabs`, packaging `eclipse-test-plugin`) is a module of the root pom and runs
with tycho-surefire during `mvn -B verify`: 111 JUnit 5 unit tests covering the model and persistence logic
(groups, sorting, tab status, state codec). There is no UI test harness.

## Bytecode check

After `mvn -B verify`, run `tools/check-bytecode.sh` (optional argument: root dir). It fails if any class file under `target/`
(or inside built jars) has a major version above 61 (`MAX_MAJOR`, Java 17) and reports, without failing, source constructs that need Java 18+.

## Versions

- JDK 17, Maven 3.9.x, Tycho 4.0.13 (`tycho.version` in the root pom), `java.release` 17.
- Target platform: Eclipse 2024-12 (4.34), the last release resolvable on Java 17; 2025-03 needs JavaSE-21 bundles.
- If `JAVA_HOME` points to another JDK, set it first, e.g. `JAVA_HOME=/path/to/jdk-17 mvn -B clean verify`.
- The ABAP modules are off by default (`-Pabap`, needs the SAP ADT update site) and were NOT compiled in this environment.

## Installing the local build in Eclipse

1. Build with `mvn -B clean verify`.
2. Help > Install New Software... > Add... > Local... and select `VerticalTabsRepository/target/repository`.
3. Untick "Group items by category" and, if needed, "Contact all update sites during install to find required software", then install and restart.

## Working in the Eclipse IDE (PDE)

File > Import > Existing Projects into Workspace works for the plugin projects. Set up the target platform first: open
`VerticalTabsTarget/VerticalTabs.target` and click "Set as Target Platform", or use Eclipse 2024-12 or older running on Java 17.

## Known limitations

Nothing was verified in a live Eclipse workbench in this environment; the unit tests cover model/persistence logic only.
The ABAP bundle is uncompiled.
