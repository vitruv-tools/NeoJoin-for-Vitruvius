# Development

This document is for contributors.
The [readme](../README.md) describes the usage and the commands that most developers need.

## Architecture

The repository has three Maven modules (artifact prefix `tools.vitruv.neojoin.vitruv`, Java package `tools.vitruv.neojoin.vitruv`).
`generator` runs at build time of a Vitruvius project, `views` and `change` are the runtime of the generated view types.

```
views/      src/main/java/.../views/{operations,bindings,conditions,impl,internal}
generator/  src/main/java/.../generator/{backend,backend/description,tools}, src/main/jte
change/     src/main/java/.../change/{correspondence,impl}, src/main/ecore, workflow/generate.mwe2
```

### Generator Pipeline

1. A user build runs the `xtext-maven-plugin` with a setup that extends `NeoJoinStandaloneSetup` from the NeoJoin repository.
   `NeoJoinVitruvBuildSetup` is that setup.
   It overrides the injection module (`Modules.override`) with three bindings: `IGenerator` to `NeoJoinVitruvGenerator`, `QueryModelExpressionTypeConfiguration` to `GeneratedQueryModelExpressionTypeConfiguration` and `SourceTypeRegistryInitialization` to `GeneratorBackedSourceTypeRegistryInitialization`.
2. `NeoJoinVitruvGenerator` parses a `.nj` file with NeoJoin's `Parser` into the AQR (the abstract query representation of NeoJoin).
   It generates the Ecore meta-model of the view type with NeoJoin's `MetaModelGenerator`, builds the genmodel itself (`createGenModel`), then generates the Java sources.
3. `ViewTypeExpressionSourceGenerator` generates the source of the class that holds the Xbase expressions of the query (one method per expression, compiled by Xtext's `JvmModelGenerator`).
   It implements `ExpressionResolver`, which maps an expression to its method name and to the Ecore feature that it accesses.
4. `ViewTypeSourceGenerator` builds a description object (`backend/description/*Description`, for example `JoinDescription`) for each operation from the AQR.
   It renders them with the jte templates in `generator/src/main/jte` (`ViewType.jte`, `Root.jte`, `Project.jte`, `Declaration.jte` and so on) into the view type class.
   The jte-maven-plugin compiles the templates in the phase `generate-sources`.
5. The generated classes use the operations of the `views` module.
   `AggregateEcoreGenerator` replaces the MWE2 `EcoreGenerator` in the workflow of a user module, because the meta-models that the workflow has to generate code for are not known when the workflow is written: it runs one `EcoreGenerator` for each genmodel in a folder.

`GeneratorBackedSourceTypeRegistryInitialization` creates the source types (the Java types that Xbase type-checks the query expressions against) only for the packages whose code the project can see, for Ecore, and for the packages that their classes refer to through super types and feature types (`EMFUtils.getReferencedRootPackages` of NeoJoin).
A generated package counts as visible if the class of its registered instance (the generated package implementation) is on the class path of the project, and a dynamic package always.
The genmodel is not used for this decision, because `Metamodel.load` names the package interface of a sub package without the base package of its genmodel (the names of the classes are right).
The package registry of the build is the global one, which also holds NeoJoin's own grammar package and the Xbase, Xtype, JavaVMTypes and GenModel packages.
Their code is on the class path of the `xtext-maven-plugin` but not necessarily on that of the project, so creating types for them made the build depend on which libraries the project happened to have ([#34](https://github.com/vitruv-tools/NeoJoin-for-Vitruvius/issues/34)).
Selecting the packages by the imports of the queries does not work: the registry is shared by all queries of a resource set and built once, when the `xtext-maven-plugin` has loaded only the first query.

Do not edit generated files (`target/generated-sources/**`, the classes of the `view_id` model).
Change the jte templates or `view_id.ecore` and `view_id.genmodel` and rebuild.

### Views Module

The module defines the operations that a generated view type is composed of, and `OperationBasedViewType`, a Vitruvius `ViewType` that executes them.
`Root` is the root of the structure and manages the root elements of a view.
The origin operations select the origin objects: `Source` (all objects of a class), `Filter` (a condition), `Join` (inner or left join with another origin operation).
`Project` turns the result of an origin operation into view objects of a class.
The feature operations do the same for the features of a view class: `FeatureSource` (a feature path of an origin object), `FeatureTransform` (an arbitrary function, used for Xbase expressions) and `FeatureProject` (the view feature).
`bindings/` hold the values that flow between the operations, `conditions/` the filter conditions, and `internal/` the views and resource access that the operations use.
The generated `doGet_...` methods compute a feature value, and the `doPut_...` methods propagate a change of the view back (see "Generated Code" in the readme).

There are two interfaces named `ViewCorrespondences`: `views/ViewCorrespondences` (and `EditableViewCorrespondences`, implemented in `views/impl`) offers the correspondences of a view to the operations, and `change/correspondence/ViewCorrespondences` is used for change propagation.

### Change Module

`ViewBasedChangePropagationSpecificationAdapter` wraps a change propagation specification (for example generated from Reactions) that is written against view types, so that Vitruvius can use it on the origin models.
`ViewChangePropagationSpecificationAdapterFactory` creates it for a source view type, a target view type, or both.
`ChangeSpecificationAwareViewType` is the base class of the generated view types.
`ConformingMetamodelChangePropagationSpecification` is a change propagation specification between meta-models that conform.

A change propagation specification stores correspondences between view objects, but views are temporary, so their objects must not end up in the persistent correspondence model.
The adapter therefore translates the correspondences with a `CorrespondenceTranslationStrategy`, selected by `CorrespondenceTranslation` (default `VIEW_ID`):

| Strategy                                                                 | What the persistent correspondences refer to                                                                                                                                      |
| ------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `VIEW_ID` (`ViewIdCorrespondenceTranslationStrategyImpl`)                | `ViewId` elements of the `view_id` model. Each element holds the hierarchical ID of a view object. The model is stored as consistency metadata (`views/<view type name>.viewid`). |
| `ORIGIN_ELEMENTS` (`OriginElementCorrespondenceTranslationStrategyImpl`) | The origin objects of the view objects. Needs access to the elements of the V-SUM, hence "internal".                                                                              |
| `NONE` (`PassthroughCorrespondenceTranslationStrategyImpl`)              | The view objects themselves. Needed when specifications are nested.                                                                                                               |

The `view_id` model (`change/src/main/ecore/view_id.ecore`, namespace URI `http://vitruv.tools/neojoin/vitruv/view_id`) has the classes `ViewIdModel` (contains the `ViewId` elements) and `ViewId` (attribute `hierarchicalId`).
The `exec-maven-plugin` runs `change/workflow/generate.mwe2` in the phase `generate-sources` to generate its EMF code; see [Snapshots and Jar Metadata](snapshots-and-jar-metadata.md) for the generated files.

## Build

Requirements: JDK 21 or later (`maven.compiler.release` in the root `pom.xml`).

```sh
./mvnw verify                                     # build and test all modules
./mvnw verify -P coverage                         # also writes the JaCoCo reports
./mvnw test -pl views -Dtest=JoinTest             # a single test class in one module
./mvnw test -pl generator -am -Dtest=ViewTypeSourceGeneratorTest -Dsurefire.failIfNoSpecifiedTests=false
```

The build resolves Vitruvius from Maven Central and the NeoJoin `0.1.0-SNAPSHOT` artifacts from the Maven Central snapshot repository, which the parent POM declares with snapshots enabled.
When a module is built alone with `-pl`, its sibling modules must be installed first (`./mvnw install -DskipTests`), or add `-am` so that Maven builds them from the working tree; otherwise their SNAPSHOT jars are not found.

### Building Against an Unpublished NeoJoin Change

The NeoJoin snapshots on Maven Central are the nightly state of the NeoJoin `main` branch.
To build against a NeoJoin change that is not published, run `./mvnw install -DskipTests` in the NeoJoin repository and then build here.
Use a separate local Maven repository (`-Dmaven.repo.local=<directory>` for both builds) so that the installed snapshot does not hide the published ones in `~/.m2`.

The extension points of NeoJoin that this repository uses (`NeoJoinStandaloneSetup`, `QueryModelExpressionTypeConfiguration`, `SourceTypeRegistryInitialization`, `Parser`, `ExpressionHelper`, `MetaModelGenerator` and the AQR records) belong to the NeoJoin repository.
A change that needs a different NeoJoin API is made there.

## Conventions

- Formatting is set in `.editorconfig` and `checkstyle.xml`: 4 spaces (2 for YAML and `pom.xml`), line length 120, UTF-8, final newline, no trailing whitespace, no wildcard imports (also no static ones).
- The code was formatted once with `google-java-format --aosp` (4 spaces, continuation 8, wraps at 100).
  Run it on changed files if your IDE has no formatter set up.
  It indents continuation lines of `switch` and lambdas by 8 where Checkstyle expects 4; adjust these by hand, otherwise Checkstyle reports Indentation warnings.
- Checkstyle is optional in the build; see "Code Style" in the readme for the commands.
  `checkstyle.xml` is an identical copy of the configuration of the other NeoJoin repositories.
  A declaration that cannot be moved without changing behavior carries a comment `// CHECKSTYLE.SUPPRESS: <Check> for +N lines` that suppresses the check for the next N lines.
  Javadoc is not required.
- Null-safety annotations come from JSpecify (`@NonNull`, as in `NeoJoinVitruvBuildSetup`).
- Interfaces have their implementations in `impl/` packages; internal API is in `internal/`.
- Plugin versions (surefire, dependency, jte, enforcer) are managed in the root POM; the POMs of the modules have no plugin versions.
- Commits that only change the formatting are listed in `.git-blame-ignore-revs`, see the readme.

## Testing

Every behavior change needs tests in the affected module (JUnit Jupiter assertions and Mockito). 
Not every operation has a test class of its own.

- `views`: one test class per operation under `operations/` that extends `AbstractOperationTest` (`SourceTest`, `RootTest`, `ProjectTest`, `FilterTest`, `JoinTest`, `FeatureSourceTest`, `FeatureProjectTest`), `IntegratedOperationsTest` for operations used together, `OperationBasedViewTypeTest` and `EditableViewCorrespondencesImplTest`.
- `generator`: `ViewTypeSourceGeneratorTest` (extends `AbstractGeneratorTest`) parses a query against the restaurant and review page test meta-models, generates the view type source and compiles it with `javax.tools.JavaCompiler`.
  `NeoJoinVitruvGeneratorTest` runs the generator that a Maven build uses (`NeoJoinVitruvGenerator`) on a query over a source meta-model with generated Java classes and compiles the result, because the expression methods that NeoJoin infers (for example their parameters) must fit the generated view type.
- `change`: `ViewBasedChangePropagationSpecificationAdapterTest` and `ViewBasedChangePropagationSpecificationAdapterFactoryTest`.

## CI and Snapshots

The workflow `.github/workflows/ci.yml` builds and tests on Linux, macOS and Windows, checks the code style and runs the SonarQube analysis.
This repository has no release, only snapshots on the Maven Central snapshot repository, which removes snapshots after 90 days without an update; the nightly run prevents that by deploying the snapshots of this repository after the builds of all platforms succeeded. [Snapshots and Jar Metadata](snapshots-and-jar-metadata.md) describes the deployment and the jar metadata.

## Dependencies

Dependabot proposes Maven and GitHub Actions updates daily (`.github/dependabot.yml`); it does not propose an ignored update again, so whoever changes the trigger of an ignore rule revisits the rule. The Vitruvius versions are `vitruv.version` and `vitruv-change.version` in the root `pom.xml`, the NeoJoin artifacts have the version `neojoin.version` (the nightly snapshot of NeoJoin `main`, so the build can change without a change here).

The root `pom.xml` imports the BOM of NeoJoin (`tools.vitruv.neojoin.bom` in `neojoin.version`) for the libraries that this repository shares with NeoJoin, for example Xtext, EMF, Guava and JUnit; the full list is in `bom/pom.xml` of NeoJoin. Modules declare them without a version, and Dependabot proposes their updates only in the NeoJoin repository. A new version reaches this build with the next nightly snapshot of NeoJoin, without a pull request here.

| Dependency                                            | Rule                                                       | Reason                                                                                | Update trigger                                                                                                                            |
| ----------------------------------------------------- | ---------------------------------------------------------- | ------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------- |
| `org.eclipse.xtext:org.eclipse.xtext.xtext.generator` | ignored in `dependabot.yml`, managed in the root `pom.xml` | The same version as the Xtext libraries of the NeoJoin BOM.                           | The NeoJoin BOM raises Xtext: change it here, run `./mvnw verify` and raise the MWE2 and Eclipse platform pins that the enforcer reports. |
| Eclipse platform (`core.*`, `org.eclipse.text`)       | managed in the root `pom.xml`                              | `requireUpperBoundDeps`: the Xtext and Vitruvius dependencies ask for these versions. | Raised with Xtext or the Vitruvius version, as the enforcer reports.                                                                      |

* **Versions:** the enforcer rule `requireUpperBoundDeps` fails the build when Maven picks a lower version (the nearest in the tree) than another dependency asks for: manage the version in the root `pom.xml`. A library of the NeoJoin BOM is raised there, not here (for example `org.eclipse.osgi` and `org.eclipse.equinox.common`, which `org.eclipse.core.resources` asks for); the Eclipse platform pins follow the Vitruvius version.
* **Order of declarations:** the `<dependencies>` of a module are in groups, separated by an empty line, production before test dependencies, each with one of these header comments: `modules of this repository`, `NeoJoin dependencies`, `Vitruvius dependencies`, `p2 wrapper dependencies`, `external dependencies`, and for tests `Vitruvius test dependencies` and `external test dependencies`. A module has only the groups it needs. In the `<dependencyManagement>` of the root `pom.xml`, the import of the BOM is the first entry: of several imported BOMs that manage the same library, the first one wins (an entry of the POM itself wins regardless of its position).
* **Declaring dependencies:** every module declares the libraries whose classes its code uses, also when another dependency brings them, and no others. When only the tests use a library but the main code needs it at run time through another dependency, the declaration keeps the compile scope and has a comment: a direct declaration with `test` scope demotes the transitive compile dependency in that module and removes it from the run-time class path. `./mvnw dependency:analyze` reports `tools.vitruv.framework.p2wrappers.*` as unused, because the same classes are in `tools.vitruv.change.p2wrappers.*`, and it does not see dependencies that are only needed at run time. The reasons for declarations that look odd are in the POM comments.

## Issues and Pull Requests

The scheme is the same as in the NeoJoin repository, without its component areas.

- Issue types: Bug, Feature or Task (issues only).
- Labels: `area: build`, `area: docs` or `area: tests` where they fit (work in the repository's own single area needs no area label), `refactoring`, `breaking change`, `dependencies` (Dependabot sets it), `status: blocked` or `status: needs discussion` for open items, and `good first issue`.
  The release notes (`.github/release.yml`) list pull requests with `breaking change` and `dependencies` separately.
  Labels are not used for what the issue type or the close reason says (bug, feature, duplicate, not planned).
- Milestones go on issues only. A pull request that closes an issue gets none, because the milestone would count the same change twice.
- Pull requests use `.github/PULL_REQUEST_TEMPLATE.md`.
  They are squash-merged, so the pull request title becomes the commit subject: a short imperative subject, with `(#NNN)` appended on merge.
