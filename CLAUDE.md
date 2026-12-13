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
sbt clean coverage test coverageReport             # scoverage report in target/scala-*/scoverage-report
sbt stage && target/universal/stage/bin/crypto-notify   # run the packaged app
sbt "Docker / stage"                               # generate Dockerfile in target/docker/stage
```

- `sbt run` exits as soon as `main` returns, which takes the HTTP server down with it. To run the app locally and keep it up, use `sbt stage` and the `bin/crypto-notify` script.
- The PR workflow runs `scalafmtAll` and **pushes a formatting commit** to the PR branch if anything changed. Run it locally before pushing to avoid that extra commit.
- Releases use sbt-release (`version.sbt`, minor bump, GitHub Actions `release.yml`), which also pushes the Docker image `oat9002/crypto-notify`. Don't hand-edit `version.sbt`.

## Configuration

Everything comes from `src/main/resources/application.conf`, populated by `CRYPTO_NOTIFY_*` env vars (see `.env.sample`). An optional, git-ignored `src/main/resources/application.local.conf` takes precedence over it (`ConfigurationImpl`).

Each section is parsed by its own config class: `models/configuration/<Name>Config.scala` has a companion `from(section: Config)` that reads that section's keys. `ConfigurationImpl` only picks the section and calls it, through `required("app")(AppConfig.from)` or `optional("binance")(BinanceConfig.from)`. To add a section, add a config case class with a `from`, a field to the `Configuration` trait, and one line in `ConfigurationImpl`.

- **Required:** `app`, `satang` and `pekko`. `required` wraps any error in a `ConfigException.BadValue` naming the section, so a bad or missing setting reads like `Invalid value at 'app': ... 'port' ...`. The fields are `lazy val`s, so `app` fails at startup and `satang` on the first notify run.
- **Optional:** every other section (telegram, binance, etherScan, terra, bitcoin, mackerel). `optional` turns any error into `None`, which silently disables that source.
- **Blank values count as missing.** `nonBlankString` (in `models/configuration/ConfigReaders.scala`) treats an empty or whitespace-only value as not set: a blank required setting fails, and a blank optional setting leaves its section `None`. Empty entries in `CRYPTO_NOTIFY_BITCOIN_ADDRESSES` are skipped.
- **Cron expressions** live under `pekko.quartz.schedules`, and every schedule there is read. Only `Notify` and `HealthCheck` are scheduled. The others exist only as named schedules in `SchedulerName`.

## Architecture

**Wiring.** The app uses Scala 3 `given`/`using` throughout, not a DI framework (a `macWire` version is defined in `Dependencies.scala` but the library isn't a dependency). `di/DependencySetup.scala` builds every service as a `given`, and constructors take their dependencies as `using` parameters. To add a service, create a `trait` plus `Impl`, add a `given` in `DependencySetup`, and request it with `using` wherever it's needed.

**Startup (`Boot.scala`).** There are two actor systems: `ActorSystem[Nothing]` for HTTP and services, and `ActorSystem[Command]` whose guardian is `actors.Scheduler`. The scheduler catches exceptions a processor throws before returning its `Future`, since one escaping `onMessage` would stop the actor and every later scheduled task. When `app.useScheduler` is true, `ExecutorProcessorImpl` registers Quartz jobs that send `NotifyTask` / `HealthCheckTask` messages to the Scheduler actor, which calls the matching processor. The health-check job is scheduled only when `mackerel.enabled` is true.

**Request flow.** `controllers` (pekko-http routes) → `processors` (`run(): Future[Boolean]`) → `services`.
- `GET /` and `GET /healthCheck` are unauthenticated.
- `GET /notify` requires a non-empty `apiKey` header that matches `app.apiKey`, and has a 3-minute timeout. It runs the same `NotifyProcessor` as the cron job.

**Balance aggregation (`services/user/UserService.scala`).** This is where the core logic lives. It starts all source calls in parallel, merges balances by lowercase symbol, and prices each symbol in THB using this fallback chain:
1. Satang `<sym>_thb`
2. Binance `<sym>usdt` × Satang `usdt_thb`
3. Binance `<sym>btc` × Satang `btc_thb`

`wbeth` is a special case. Each source service returns `Future[Option[...]]`, and a failed source becomes `None`/zero rather than failing the whole message. `HttpClient` turns connection failures into `Left` after its retries, so services only handle `Either`. The message formatting is switched by `MessageProvider` (Telegram gets HTML `<b>` tags).

**Outbound HTTP.** Every REST call goes through `commons/HttpClient` (sttp3 on the pekko-http backend, circe decoding, `softwaremill.retry`). Models for each API are in `models/<source>/`.

**Smart contracts.** `src/main/scala/contracts/pancake/*.java` are **web3j-generated wrappers** (Java files in the Scala source tree), used by `PancakeService` with read-only dummy credentials against `Constant.bscRpcUrl`. Regenerate them with the web3j codegen; don't hand-edit them. They are tied to the web3j 4.x API, so a web3j major upgrade means regenerating them.

## Tests

Specs live under `src/test/scala`, mirroring the main packages. Shared test doubles are in `testutils/`:
- `ServiceSpec`: base class with an `ActorTestKit`, the `ActorSystem[Nothing]` and `ExecutionContext` givens, and `ScalaFutures`/`LoneElement`.
- `StubHttpClient`: answers GET/POST by URL with JSON that goes through the real circe decoders, and records each request.
- `RecordingNotificationService` + `TestLogger`: capture what `Logger` would send to Telegram (`errors`, `warnings`).
- `TestConfiguration`: builds a `Configuration` with only the sections a test needs.
- `FakeBscNode`: a JSON-RPC node for `PancakeService` that ABI-encodes `eth_call` results.

`ConfigurationImpl` takes a `Config`, `HttpClientImpl` an optional sttp backend and retry delay, and `PancakeServiceImpl` a `Web3jService`; each defaults to the production value. Don't use Pekko's `ScalaTestWithActorTestKit`: it is built against Scala 2.13 ScalaTest and fails at runtime with the Scala 3 one.

## Dependencies

`project/Dependencies.scala` holds all versions.
- Pekko modules use `cross CrossVersion.for3Use2_13`, because they're consumed as Scala 2.13 artifacts. `pekko-quartz-scheduler` pins Pekko to 1.1.x.
- `securityOverrides` (applied as `dependencyOverrides` in `build.sbt`) pins patched versions of vulnerable transitive dependencies pulled in by web3j (jackson, bouncycastle, vertx, netty). c3p0 is excluded from Quartz because the app uses `RAMJobStore`. Recheck these pins whenever web3j is upgraded.
- Both `slf4j-simple` and `logback-classic` are on the classpath, and SLF4J currently picks slf4j-simple, so `logback.xml` has no effect.
