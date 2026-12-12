# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

A Scala 3 service that adds up a user's crypto balances across several sources (Satang Pro, Binance, BSC via EtherScan/PancakeSwap contracts, Terra, Bitcoin mainnet), converts them to THB, and sends a summary message to Telegram. It runs on a Quartz cron schedule and is also triggered over HTTP. The messages are in Thai.

## Commands

Requires JDK 25 and sbt (versions in `project/build.properties`).

```bash
sbt compile
sbt test
sbt "testOnly models.binance.CoinSpec"            # single spec
sbt "testOnly *CoinSpec -- -z \"no name\""         # single test by name substring
sbt scalafmtAll                                    # format (scalafmt 3, maxColumn 100)
sbt clean coverage test coverageReport             # coverage; fails under the floor in build.sbt (CI runs this)
sbt stage && target/universal/stage/bin/crypto-notify   # run the packaged app
scripts/smoke-test.sh                              # stage, boot with dummy keys, check the HTTP routes (CI runs this)
sbt "Docker / stage"                               # generate Dockerfile in target/docker/stage
```

A healthy `sbt test` ends with `Tests: succeeded N, failed 0` and `All tests passed.` ERROR log lines in the output are expected: the failure-path tests log on purpose. A healthy smoke test ends with `SMOKE TEST PASSED`.

- `sbt run` exits as soon as `main` returns, which takes the HTTP server down with it. To run the app locally and keep it up, use `sbt stage` and the `bin/crypto-notify` script.
- The PR workflow runs `scalafmtAll` and **pushes a formatting commit** to the PR branch if anything changed. Run it locally before pushing to avoid that extra commit.
- Releases use sbt-release (`version.sbt`, minor bump, GitHub Actions `release.yml`), which also pushes the Docker image `oat9002/crypto-notify`. Don't hand-edit `version.sbt`.

## Configuration

Everything comes from `src/main/resources/application.conf`, populated by `CRYPTO_NOTIFY_*` env vars (see `.env.sample`). An optional, git-ignored `src/main/resources/application.local.conf` takes precedence over it (`ConfigurationImpl`).

- **Required, or startup fails:** `app.port`, `app.apiKey`, and `satang.{apiKey,apiSecret,userId}`. In `Configuration.scala` these are plain `getString`/`getInt` calls.
- **Optional:** every other section (telegram, binance, etherScan, terra, bitcoin, mackerel) is wrapped in `Try` and exposed as an `Option[...Config]`. A missing optional section silently disables that source.
- **Cron expressions** live under `pekko.quartz.schedules`. Only `Notify` and `HealthCheck` are scheduled. The others exist only as named schedules in `SchedulerName`.

## Architecture

**Wiring.** The app uses Scala 3 `given`/`using` throughout, not a DI framework (a `macWire` version is defined in `Dependencies.scala` but the library isn't a dependency). `di/DependencySetup.scala` builds every service as a `given`, and constructors take their dependencies as `using` parameters. To add a service, create a `trait` plus `Impl`, add a `given` in `DependencySetup`, and request it with `using` wherever it's needed.

**Startup (`Boot.scala`).** There are two actor systems: `ActorSystem[Nothing]` for HTTP and services, and `ActorSystem[Command]` whose guardian is `actors.Scheduler`. When `app.useScheduler` is true, `ExecutorProcessorImpl` registers Quartz jobs that send `NotifyTask` / `HealthCheckTask` messages to the Scheduler actor, which calls the matching processor. The health-check job is scheduled only when `mackerel.enabled` is true.

**Request flow.** `controllers` (pekko-http routes) → `processors` (`run(): Future[Boolean]`) → `services`.
- `GET /` and `GET /healthCheck` are unauthenticated.
- `GET /notify` requires an `apiKey` header that matches `app.apiKey`, and has a 3-minute timeout. It runs the same `NotifyProcessor` as the cron job.

**Balance aggregation (`services/user/UserService.scala`).** This is where the core logic lives. It starts all source calls in parallel, merges balances by lowercase symbol, and prices each symbol in THB using this fallback chain:
1. Satang `<sym>_thb`
2. Binance `<sym>usdt` × Satang `usdt_thb`
3. Binance `<sym>btc` × Satang `btc_thb`

`wbeth` is a special case. Each source service returns `Future[Option[...]]`, and a failed source becomes `None`/zero rather than failing the whole message. The message formatting is switched by `MessageProvider` (Telegram gets HTML `<b>` tags).

**Outbound HTTP.** Every REST call goes through `commons/HttpClient` (sttp3 on the pekko-http backend, circe decoding, `softwaremill.retry`). Models for each API are in `models/<source>/`.

**Smart contracts.** `src/main/scala/contracts/pancake/*.java` are **web3j-generated wrappers** (Java files in the Scala source tree), used by `PancakeService` with read-only dummy credentials against `Constant.bscRpcUrl`. Regenerate them with the web3j codegen; don't hand-edit them. They are tied to the web3j 4.x API, so a web3j major upgrade means regenerating them.

## Dependencies

`project/Dependencies.scala` holds all versions.
- Pekko modules use `cross CrossVersion.for3Use2_13`, because they're consumed as Scala 2.13 artifacts. `pekko-quartz-scheduler` pins Pekko to 1.1.x.
- `securityOverrides` (applied as `dependencyOverrides` in `build.sbt`) pins patched versions of vulnerable transitive dependencies pulled in by web3j (jackson, bouncycastle, vertx, netty). c3p0 is excluded from Quartz because the app uses `RAMJobStore`. Recheck these pins whenever web3j is upgraded.
- Both `slf4j-simple` and `logback-classic` are on the classpath, and SLF4J currently picks slf4j-simple, so `logback.xml` has no effect.

## How to work here

- **Bigger changes:** if a change touches more than a couple of files or adds a source, start in plan mode. The plan names the files that change, the order of work, the risks, and the tests that prove it. For a large feature, commit it as `docs/changes/<name>/plan.md` and keep it in sync when the implementation diverges.
- **Bug fixes:** write a test that reproduces the bug and see it fail for the expected reason. Then fix the code without changing that test.
- **Definition of done.** Don't call a change finished until all of these hold, and paste the evidence:
  1. `sbt scalafmtAll` leaves no diff.
  2. `sbt test` passes, with no test deleted, `ignore`d or weakened to make it pass.
  3. If `src/main` changed, `scripts/smoke-test.sh` passes (the `verifier` agent runs steps 1–3 for you).
  4. `/review-changes` has no unresolved Important findings, and `CLAUDE.md` is updated if a command, config key or gotcha changed.

## Things Claude gets wrong

Add a line here when the same mistake happens twice.

- Adding a field to the `Configuration` trait without adding it to `TestConfiguration` in `src/test/scala/testutils/TestDoubles.scala`, which breaks compilation of every spec.
- Letting a source's Future fail instead of returning `None`. One broken API must not stop the whole message (see `REVIEW.md`).
- Logging something sensitive with `Logger.error`/`warn`: it is **also sent to Telegram**, not just the console.
- Assuming BSC balances are in the message: `NotifyProcessor` currently passes `None` as the BSC address, so EtherScan and PancakeSwap balances are not fetched even when `etherScan` is configured.
- Reaching for real credentials to "check it works". Use the unit-test stubs (`StubHttpClient`, `FakeBscNode`) or `scripts/smoke-test.sh`; never call `/notify` with a real key.

## Claude Code setup (`.claude/`)

- **Hooks** (`settings.json`):
  - `protect-files.sh` blocks reading or writing `.env` and `application.local.conf`, and editing `version.sbt` or the generated `contracts/pancake/*.java`.
  - `protect-secrets-bash.sh` blocks shell commands that read those secret files.
  - `format-scala.sh` runs scalafmt on each edited `.scala`/`.sbt` file. It needs the scalafmt CLI (`cs install scalafmt`); without it, run `sbt scalafmtAll` yourself.
- **Skills:** `add-crypto-source`, `upgrade-dependencies`, `regenerate-web3j-wrappers`, and `/review-changes` (local code review against `REVIEW.md`).
- **Agents:** `verifier` (format, tests and smoke test; reports, never fixes) and `code-reviewer` (read-only review against `REVIEW.md`).
