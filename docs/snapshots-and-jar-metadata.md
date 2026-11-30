# Snapshots and Jar Metadata

The CI job `deploy-snapshot` deploys the snapshots with `./mvnw clean deploy -P snapshot -DskipTests` (nightly and for manual runs of the workflow on `main`). The job runs after the build jobs of all platforms succeeded, so `-DskipTests` avoids running the tests a second time. The repository and the signing of the artifacts come from the parent POM `tools.vitruv:parent`; the repository secrets `CENTRAL_USERNAME`, `CENTRAL_PASSWORD`, `OSSRH_GPG_SECRET_KEY` and `OSSRH_GPG_SECRET_KEY_PASSWORD` are needed.

Every jar contains the license of this project (EPL-2.0, as in the other NeoJoin repositories) as `META-INF/LICENSE` and the manifest entry `Automatic-Module-Name` (the artifact ID). The POMs have a name and a description for the project and each module.

The jar of the `change` module is also an OSGi bundle. The EMF generator (`change/workflow/generate.mwe2`, run by the `exec-maven-plugin` in the phase `generate-sources`) writes `change/META-INF/MANIFEST.MF`, `change/plugin.properties`, `change/build.properties` and `change/plugin.xml` for the `view_id` model. The parent POM copies `MANIFEST.MF`, `plugin.properties` and `plugin.xml` into the jar; `build.properties` stays out of it.

- `change/build.properties` and `change/plugin.xml` are git-ignored, because they are regenerated in every build.
- `change/META-INF/MANIFEST.MF` and `change/plugin.properties` are tracked, because the generator keeps edited values: they contain the bundle name, the vendor (`Vitruvius Tools`), the execution environment `JavaSE-21` and the bundle version `0.1.0.qualifier`. The bundle version is not derived from the Maven version: edit it by hand when the version changes.
- `change/.project` must stay tracked: the workflow resolves the project path (`/tools.vitruv.neojoin.vitruv.change/...`) through it, and the build fails in a fresh checkout without it. The IDE rewrites the file (tabs, a `filteredResources` entry), which does not follow `.editorconfig`.

The generated `plugin.xml` registers the package of the `view_id` model (namespace URI `http://vitruv.tools/neojoin/vitruv/view_id`) in the extension point `org.eclipse.emf.ecore.generated_package`. `NeoJoinVitruvBuildSetup` registers the package from this file at runtime (`EcorePlugin.ExtensionProcessor`). The genmodel `view_id.genmodel` has the compliance level 21 (the Java version of the build).
