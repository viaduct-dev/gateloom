# Pinned Viaduct engine

Gradle resolves `com.airbnb.viaduct*` artifacts exclusively from this repository.
They include the VIADUCT-737 resolver hang fix at source commit
`96859a31727e46aba4b1910a7e3bc040cc3382df`. Docker verifies `SHA256SUMS`, and
`snapshot.json` records the source commits and artifact checksums.

The older pg-persistence artifacts and compatibility patch remain as a record of
that deployment. Current builds resolve the published pg-persistence runtime and
plugin pinned separately in `backend/gradle.properties` from Maven Central snapshots.
The library supports the pinned engine's selection API, so the app needs no local
persistence patch or alternative paging implementation.

To rebuild the Viaduct artifacts, check out the recorded source commit and run
`publishToMavenLocal -PpublishMinimal` with an isolated `-Dmaven.repo.local`.
