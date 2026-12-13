---
name: upgrade-dependencies
description: Safely upgrade library, sbt plugin, Scala, sbt or JDK versions in crypto-notify, and fix vulnerable transitive dependencies. Use when asked to bump or upgrade dependencies, fix a CVE or Dependabot/security alert, or update Scala, sbt, Pekko, web3j or the JDK.
---

# Upgrade dependencies

All versions are in `project/Dependencies.scala`; plugins in `project/plugins.sbt`; sbt in `project/build.properties`; Scala in `build.sbt`; JDK in `.github/workflows/*.yml` and `dockerBaseImage` in `build.sbt`.

## Constraints that break silently
- **Pekko core is pinned to 1.1.x** by `pekko-quartz-scheduler` (`1.3.0-pekko-1.1.x`). Don't move `pekko` to 1.2+ unless the quartz scheduler has a matching release. `pekko-http` is versioned separately.
- Pekko, pekko-http and sttp use `cross CrossVersion.for3Use2_13`. Keep it when bumping.
- **web3j 4.x → 5.x** is a major API change: the wrappers in `src/main/scala/contracts/pancake/` must be regenerated (use the `regenerate-web3j-wrappers` skill) and `PancakeService` rechecked.
- `securityOverrides` (applied as `dependencyOverrides`) pins jackson, bouncycastle, vertx and netty, which web3j pulls in. After any web3j bump, check whether web3j now brings newer versions than the pins; drop a pin when it is no longer needed rather than downgrading.
- `jackson-annotations` uses only the major.minor of `jackson`; that's intentional.
- c3p0 stays excluded from Quartz (the app uses `RAMJobStore`).
- Don't touch `version.sbt` (sbt-release owns it).

## Steps
1. Change one group at a time (e.g. Pekko, then circe, then web3j), so a failure points at one cause.
2. `sbt compile` and `sbt test` after each group.
3. To check what actually resolves: `sbt "evicted"` and `sbt "dependencyTree"` (`dependencyTree` is built in; `whatDependsOn` needs `addDependencyTreePlugin` in `project/plugins.sbt`).
4. For a CVE: find which top-level dependency brings the vulnerable artifact, prefer upgrading that, and only add a pin to `securityOverrides` when no upstream fix exists. Explain the pin (CVE id, which dependency pulls it in) in the commit message and PR description, not in a code comment.
5. Run the `verifier` agent: compile and tests aren't enough for Pekko or sttp upgrades, because routing and the HTTP backend are only exercised at runtime.
6. In the PR description, list each version change and why.
