# Pinned Viaduct snapshot

This Maven repository contains the Kotlin artifacts needed to build Gateloom with
the VIADUCT-737 fix. Gradle resolves Viaduct and persistence exclusively here so a
remote moving snapshot cannot mix incompatible generated code and runtime APIs.
Docker verifies `SHA256SUMS` before building. `snapshot.json` records source commits.

The persistence runtime and plugin use the currently deployed library base,
`ffb6691`, plus `persistence-compatibility.patch` for the updated selection APIs.
They are published under a distinct version to preserve existing releases.
The repository is vendored temporarily until these changes have an immutable upstream release.

Rebuild Viaduct from the recorded commit with `publishToMavenLocal -PpublishMinimal`
and an isolated `-Dmaven.repo.local`. Apply the persistence patch at its recorded
base and publish `:runtime:publishToMavenLocal :plugin:publishToMavenLocal` with
`-PreleaseVersion=0.1.0-gateloom.ffb6691-viaduct737-SNAPSHOT` and
`-PviaductRepository` pointing to that same isolated repository.
