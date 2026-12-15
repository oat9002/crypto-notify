---
name: add-crypto-source
description: Checklist for adding a new balance source (an exchange, wallet, chain or contract) to crypto-notify, or for adding a new optional config section. Use when asked to support a new exchange, wallet, blockchain, token contract or API that contributes balances to the Telegram message.
---

# Add a crypto balance source

A source is anything that returns balances which `UserService` merges into the message. Follow every step. A missing step usually compiles but silently drops the source at runtime.

## 1. Model the API (`src/main/scala/models/<source>/`)
- Case classes for the response, with circe decoders as `given` in the companion object: `given Decoder[X] = deriveDecoder[X]`, or `Decoder.forProductN(...)` to map snake_case fields (see `models/telegram/TelegramResponse.scala`).
- Amounts are `BigDecimal`, never `Double`. Parse string amounts with `BigDecimal(str)`.

## 2. Config (only if the source needs keys or addresses)
- `models/configuration/<Source>Config.scala`: a case class with a companion `from(config: Config)` that reads the section's keys, like `TerraConfig`. Read strings with `config.nonBlankString("key")` (from `ConfigReaders.scala`) so a blank env var counts as not set.
- `commons/Configuration.scala`:
  - add `lazy val <source>Config: Option[<Source>Config]` to the trait
  - in `ConfigurationImpl`, add one line: `lazy val <source>Config: Option[<Source>Config] = optional("<source>")(<Source>Config.from)`
  - new sources are **optional**. Never use `required(...)`, which makes startup or the first notify fail when the env var is missing.
- `src/main/resources/application.conf`: a `<source> { key = ${?CRYPTO_NOTIFY_<SOURCE>_<KEY>} }` section.
- `.env.sample`: add each `CRYPTO_NOTIFY_*` var with `# optional`.
- `src/test/scala/testutils/TestDoubles.scala`: add a `<source>: Option[<Source>Config] = None` parameter to `TestConfiguration` and pass it to the new field, or every spec stops compiling.
- Tests: add the section to `src/test/scala/models/configuration/ConfigSectionsSpec.scala` (reads it, blank value fails) and to `src/test/scala/commons/ConfigurationSpec.scala` (missing section gives `None`).

## 3. Service (`src/main/scala/services/crypto/<Source>Service.scala`)
- `trait <Source>Service` plus `class <Source>ServiceImpl(using configuration: Configuration, httpClient: HttpClient, logger: Logger)(using system: ActorSystem[Nothing], context: ExecutionContext)`.
- Use the URL constant in `commons/Constant.scala`. All REST goes through `HttpClient`; don't create another client. `HttpClient` already turns connection failures into `Left` after its retries, so the service maps `Either`.
- Return `Future[Option[List[CryptoBalance]]]` (or `Future[Option[BigDecimal]]` for one coin).
- **Failure contract:** an HTTP error, decoding error or thrown exception must become `logger.error(...)` and `None`. The returned Future must never fail. Add `.recover { case ex => logger.error(...); None }` where an exception can escape (see `PancakeService`, `BitcoinService`).
- Symbols are lowercase (`"btc"`, not `"BTC"`), so they merge with the other sources.
- Never log API keys, signatures or full signed URLs.

## 4. Wire it
- `di/DependencySetup.scala`: `given <source>Service: <Source>Service = <Source>ServiceImpl()`.
- `services/user/UserService.scala`:
  - add `<source>Service: <Source>Service` to the `using` list
  - start its Future **before** the `for` comprehension, alongside the others (they run in parallel)
  - add it to the `for`, then `++ x.getOrElse(Nil)` into the merged list
  - if it needs an address, add a parameter to `getBalanceMessage` and pass it from `processors/NotifyProcessor.scala`
- Pricing: if the coin has no Satang `<sym>_thb`, Binance `<sym>usdt` or `<sym>btc` pair, it is valued at 0. Add a special case in `getCryptoPriceInThb` (like `wbeth`) only if needed.
- `README.md`: add the source to "Supported Source".

## 5. Tests
- `src/test/scala/models/<source>/<Source>ModelsSpec.scala`: decode a real sample response.
- `src/test/scala/services/crypto/<Source>ServiceSpec.scala`: extend `testutils.ServiceSpec`, stub HTTP with `StubHttpClient`, log with `TestLogger(RecordingNotificationService())`. Cover the success path, an HTTP error (returns `None` and records an `[Error]`), and a malformed body.
- `UserServiceSpec`: update the stub constructor; add a case that the new source's balances merge and price.

## 6. Done
`sbt scalafmtAll`, `sbt test`. Then ask the `verifier` agent to boot the app.
