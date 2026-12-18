# Overview

[![GitHub Action CI](https://github.com/vitruv-tools/NeoJoin-for-Vitruvius/actions/workflows/ci.yml/badge.svg)](https://github.com/vitruv-tools/NeoJoin-for-Vitruvius/actions/workflows/ci.yml)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=vitruv-tools_NeoJoin-for-Vitruvius&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=vitruv-tools_NeoJoin-for-Vitruvius)
[![Issues](https://img.shields.io/github/issues/vitruv-tools/NeoJoin-for-Vitruvius.svg)](https://github.com/vitruv-tools/NeoJoin-for-Vitruvius/issues)
[![License](https://img.shields.io/github/license/vitruv-tools/NeoJoin-for-Vitruvius.svg)](https://raw.githubusercontent.com/vitruv-tools/NeoJoin-for-Vitruvius/main/LICENSE)

This repository contains an implementation to create Vitruvius view types using the NeoJoin language.
Other repositories of the NeoJoin project are listed under the [neojoin topic](https://github.com/topics/neojoin) on GitHub.
The implementation can be integrated into a Maven-based build to generate Java code defining view types for each NeoJoin file.
These generated view types can be used the same way as standard Vitruvius view types.
Additionally, the view types can be used as part of change propagation specifications.
The [Methodologist Template](https://github.com/vitruv-tools/Methodologist-Template) applies it, see its section [View Types with NeoJoin](https://github.com/vitruv-tools/Methodologist-Template#view-types-with-neojoin).

The generator cannot invert Xbase expressions automatically.
If inversion is needed, extend the generated view type and provide the inversion (see [Generated Code](#generated-code)).

Requirements: JDK 21+ and Maven (the repository contains the Maven wrapper `./mvnw`).
The implementation builds on Vitruvius (`tools.vitruv.framework.views` and the `tools.vitruv.change.*` artifacts); the Vitruvius version is set in the root `pom.xml`.
NeoJoin for Vitruvius has no release; it is published as snapshot, see [Build](#build).

# Structure

The implementation is split into three modules (group `tools.vitruv`, version `0.1.0-SNAPSHOT`).

The `tools.vitruv.neojoin.vitruv.generator` module (directory `generator`) contains the classes needed for integration into a build, based on xtext maven plugin, as well as the code generators.
Additionally, it contains an `AggregateEcoreGenerator` that can be used as a replacement in mwe2 workflow files.

The `tools.vitruv.neojoin.vitruv.views` module (directory `views`) defines a set of composable operations that are used to define the view types.
Aggregation (for example `group by`) is not supported.

The `tools.vitruv.neojoin.vitruv.change` module (directory `change`) defines the needed utilities to use views during change propagation.
The heart of this is the `ViewBasedChangePropagationSpecificationAdapter`, constructed using a factory, that wraps up to two views (source and target) and a change propagation specification using those views.
For example, one can define a reaction that reacts to changes in a view and modifies another view.

The architecture of the modules is described in [Development](docs/development.md).

The Java package of the modules and the namespace URI of the `view_id` model are `tools.vitruv.neojoin.vitruv` and `http://vitruv.tools/neojoin/vitruv/view_id`. Models serialized with the former namespace URI `http://vitruv.tools/compmodelcons/view_id` (Java package `tools.vitruv.compmodelcons`) cannot be loaded, and there is no migration.

# Usage in a Vitruvius Project

The `viewtype/` module of the [Methodologist Template](https://github.com/vitruv-tools/Methodologist-Template) is a working example; its [`pom.xml` of the module](https://github.com/vitruv-tools/Methodologist-Template/blob/main/viewtype/pom.xml) contains all of these steps.
To add generated view types to a Maven module of a Vitruvius project:

1. Put the NeoJoin queries (`.nj` files) into `src/main/neojoin`.
2. Add the artifacts `tools.vitruv.neojoin.vitruv.views` and `tools.vitruv.neojoin.vitruv.change` as dependencies of the module.
   They are the runtime of the generated view types.
3. Add `src/main/neojoin` and `target/generated-sources/neojoin` as source folders with the `build-helper-maven-plugin` (goal `add-source`, phase `generate-sources`).
4. Configure the `xtext-maven-plugin` with the setup `tools.vitruv.neojoin.vitruv.generator.NeoJoinVitruvBuildSetup` and the output directory `target/generated-sources/neojoin`.
   Add the artifacts `tools.vitruv.neojoin.vitruv.generator`, `...views` and `...change` and the module with the imported meta-models as dependencies of the plugin.
   Add a `projectMapping` that maps the artifact ID of the module to its directory; the generator derives the project of the generated genmodel from it.
5. Add the MWE2 workflow `workflow/generate.mwe2` that runs the `AggregateEcoreGenerator` and generates the EMF code of the view type meta-models (see the template for its content).
   The `exec-maven-plugin` of the Vitruvius parent POM `tools.vitruv:parent` runs it in the phase `generate-sources`; it requires this file name and location.
   Add the artifact `tools.vitruv.neojoin.vitruv.generator` as dependency of the `exec-maven-plugin`.
6. Add a `.project` file whose name is the artifact ID of the module.
   The workflow resolves the paths `platform:/resource/<artifactId>/...` through it.
7. Add the generated `.ecore` and `.genmodel` files as resources of the jar, as the `<resources>` block of the template does.
8. Because NeoJoin for Vitruvius is published as snapshot only, the snapshot repository `https://central.sonatype.com/repository/maven-snapshots/` must also be declared as a plugin repository, because the generator is a dependency of a plugin and Maven resolves those from plugin repositories only.

Register a generated view type like any other view type, for example with `VirtualModelBuilder.withViewType(...)`.

# Generated Code

For each query file `<name>.nj` with `export <package> to "<namespace URI>"`, the generator writes into `target/generated-sources/neojoin`:

- the view type class `neojoin.viewtypes.<package>.<Name>ViewType`, where `<Name>` is the file name in Pascal case (`example.nj` becomes `ExampleViewType`).
  The class extends `ChangeSpecificationAwareViewType` and has the constant `NAME` (`<Name>`), the name of the view type.
- the class `<Name>ViewTypeExpressions` in the same package (package-private).
  It holds one method per Xbase expression of the query.
- the meta-model of the view type as `ecore/<package>/<name>.ecore` and `ecore/<package>/<name>.genmodel`.
  The MWE2 workflow generates the EMF classes from the genmodel.

The view type meta-model has a root class that contains a reference for each non-abstract class of the view type, named after the class with a lowercase first letter and an `s` (`things` for `Thing`); see the [NeoJoin readme](https://github.com/vitruv-tools/NeoJoin#implicit-classes-and-the-root-class) for the rules of the view type meta-model.

The generator cannot invert the Xbase expressions of a query automatically.
To invert such an expression, extend the generated view type class and override the generated method `doPut_<Class>_feature_<n>`, where `<Class>` is the class of the view type and `<n>` the zero-based index of the feature in the body of its query.

For example, the query [`example2.nj`](https://github.com/vitruv-tools/Methodologist-Template/blob/main/viewtype/src/main/neojoin/example2.nj) of the Methodologist Template:

```
export example2 to "http://vitruv.tools/methodologisttemplate/example2"

import "http://vitruv.tools/methodologisttemplate/model"

from Component c
create Thing {
    name := c.name + "Suffix"
}
```

It generates `neojoin.viewtypes.example2.Example2ViewType`.
The only feature of `Thing` is computed by an Xbase expression, so the view type has the method `doPut_Thing_feature_0`, which throws an `UnsupportedOperationException` by default.
Overriding it in a subclass of `Example2ViewType` provides the inversion:

```java
@Override
protected FeatureOriginBinding doPut_Thing_feature_0(EChange<EObject> viewChange, FeatureOriginBinding feature,
        ObjectBinding subjectBinding, ValueUpdateBinding value, PutContext context) {
    Component component = (Component) subjectBinding.originObjects().getFirst();
    if (value instanceof ValueUpdateBinding.Replace(String newValue)) {
        component.setName(newValue.substring(0, newValue.length() - "Suffix".length()));
        return doGet_Thing_feature_0(subjectBinding, context);
    } else if (value instanceof ValueUpdateBinding.Unset ignore) {
        component.setName(null);
        return doGet_Thing_feature_0(subjectBinding, context);
    }
    return null;
}
```

The method receives the change in the view and the feature, subject and value that it affects, and returns the binding of the changed origin feature.
The Methodologist Template contains this class as [`Example2ViewTypeWithInversion`](https://github.com/vitruv-tools/Methodologist-Template/blob/main/viewtype/src/main/java/tools/vitruv/methodologisttemplate/viewtype/Example2ViewTypeWithInversion.java).

Limitations:

- The generator does not invert Xbase expressions automatically.
- `group by` is not supported.
  The generator does not reject it: the grouping expressions are ignored, and the generated view type does not compile ([#27](https://github.com/vitruv-tools/NeoJoin-for-Vitruvius/issues/27)).

# Integration

To integrate NeoJoin into other projects, such as a custom transpiler, the `NeoJoinStandaloneSetup` serves as a starting point.
One can create a new setup which extends that setup and then use the `xtext-maven-plugin` to integrate the setup into the build process.
To customize the behavior, overriding of the injection module is used.
Overriding the `IGenerator` allows supplying a custom generator.
A custom implementation of `QueryModelExpressionTypeConfiguration` allows customizing the type of the Java model holding the query expressions.
By default, NeoJoin creates a Java function per Xbase expression in a private `AllQueryExpressions` class.
A custom implementation of `SourceTypeRegistryInitialization` allows customizing the types used in the source type registry.
By default, NeoJoin infers the types of the source meta-model using the `SourceModelInferrer` class.
This means it creates a Java class model for each type in the source meta-model.

The `NeoJoinVitruvBuildSetup` in the `generator` module is such a setup.
It overrides the three extension points of NeoJoin (the injection module bindings of `IGenerator`, `QueryModelExpressionTypeConfiguration` and `SourceTypeRegistryInitialization`):

- `IGenerator` is bound to `NeoJoinVitruvGenerator`, which generates the view type class, its expressions class, and the Ecore and genmodel files of the view type meta-model.
- `QueryModelExpressionTypeConfiguration` is bound to `GeneratedQueryModelExpressionTypeConfiguration`, which names the class holding the Xbase expressions `<Name>ViewTypeExpressions`, makes it package-private and places it in the package of the view type.
- `SourceTypeRegistryInitialization` is bound to `GeneratorBackedSourceTypeRegistryInitialization`, which creates source types for the meta-models whose code the project can see (on its class path), for Ecore, and for the meta-models that their classes refer to through super types and feature types.
  It uses the generated EMF classes of such a meta-model as the source types if its genmodel is registered (the nsURI-to-genmodel map of `EcorePlugin`) and infers Java classes for the other meta-models.
  If a meta-model refers to one whose generated classes are not on the class path of the project, the build stops with an error that names that meta-model.
  Meta-models whose code is only on the class path of the generator, such as those of NeoJoin and Xbase themselves, get no source types.

# Build

Requirements: JDK 21+.

```sh
./mvnw verify
```

The build resolves the NeoJoin artifacts it depends on from the Maven Central snapshot repository, which the NeoJoin repository updates with every nightly build.
The nightly build deploys the snapshots of this repository (group `tools.vitruv`, artifact IDs `tools.vitruv.neojoin.vitruv` and `tools.vitruv.neojoin.vitruv.*`, version `0.1.0-SNAPSHOT`) to the same repository, `https://central.sonatype.com/repository/maven-snapshots/`. GitHub Actions also builds and tests it on Linux, macOS and Windows.
We use [SonarQube](https://sonarcloud.io/project/overview?id=vitruv-tools_NeoJoin-for-Vitruvius) to analyze our Maven projects.
The snapshot deployment and the metadata in the jars are described in [Snapshots and Jar Metadata](docs/snapshots-and-jar-metadata.md).
Architecture, conventions, tests, dependencies and the contribution workflow are described in [Development](docs/development.md).

### Code Style

The code style is checked with [Checkstyle](https://checkstyle.org/) (`checkstyle.xml`). The check is optional and part of the Maven profile `checkstyle`, which prints violations as warnings and does not fail the build:

```sh
# only the style check (fast)
./mvnw checkstyle:check@validate -P checkstyle
# or: as part of the whole build
./mvnw verify -P checkstyle
```

Add `-Dcheckstyle.severity=error` to print the violations as errors and fail the build at the first module with violations. The CI job `Checkstyle` checks all modules and fails while there are violations.

Commits that only change the formatting of the code are listed in `.git-blame-ignore-revs`, so that `git blame` skips them. GitHub applies the file automatically; locally, run `git config blame.ignoreRevsFile .git-blame-ignore-revs` once.
