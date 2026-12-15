# Code review rules

The `code-reviewer` agent (run through `/review-changes`) and human reviewers both use these rules. Do three passes, in order. Report a finding only if you can point to the line and describe a concrete failure.

## Pass 1: Correctness

- **One failing source must not break the message.** Every source service (`services/crypto/*`, `PancakeService`) returns `Future[Option[...]]`. An HTTP error, a decoding error or a thrown exception must end as `logger.error(...)` plus `None`, never as a failed Future. Look for new code paths without `.recover`, `.get` on Options, `Future.sequence` over calls that can fail, and `throw`.
- **Parallelism in `UserService`.** Source Futures must be created before the `for` comprehension. A call created inside the `for` runs sequentially.
- **Money.** Amounts and prices are `BigDecimal`. No `Double`/`Float`, and no `toDouble` along the way. THB values are rounded once, at the end, with `setScale(2, HALF_UP)`.
- **Symbols.** Merged and looked up in lowercase. A source that returns `"BTC"` won't merge with `"btc"` or find its price.
- **Pricing fallback** stays Satang `<sym>_thb` → Binance `<sym>usdt` × `usdt_thb` → Binance `<sym>btc` × `btc_thb`. `wbeth` and `luna_thb` are the only special cases. A coin with no price shows at 0 baht rather than disappearing.
- **Config.** New sections are read by a `<Name>Config.from(config)` and registered with `optional(...)`, so a missing section gives `None`. Only `app`, `satang` and `pekko` use `required(...)`. String settings use `nonBlankString`, so a blank env var counts as missing. A new field in the `Configuration` trait must also be added to `TestConfiguration`.
- **Wiring.** A new service needs its `given` in `DependencySetup`. Watch the order: a `given` that is used before its definition in the class body is `null` at runtime.
- **Tests.** Behavior changes come with tests. Bug fixes come with a test that fails without the fix. Flag deleted, `ignore`d or loosened assertions.

## Pass 2: Security

- No API keys, secrets, signatures or signed URLs in logs, exceptions, Telegram messages or HTTP responses. `Logger.error` forwards to Telegram, so a logged secret is a sent secret.
- `/notify` keeps `validateApiKey` and its constant-time comparison. Any new route that triggers work or reveals balances needs it too. `/` and `/healthCheck` stay free of data.
- No secrets in committed files. `application.conf` only reads `${?CRYPTO_NOTIFY_*}`. Real values live in `.env` and `application.local.conf`, which git ignores.
- Request signing (Satang, Binance) reuses `Util.generateHMAC`. No hand-rolled crypto.
- New dependencies: check that they are maintained, and that they don't pull in vulnerable versions of what `securityOverrides` already pins.

## Pass 3: Project rules

- `version.sbt` and `src/main/scala/contracts/pancake/*.java` are not edited by hand.
- User-facing message text stays in Thai, and Telegram formatting goes through `MessageProvider`.
- Dependencies come in through `using`/`given`, not `new` inside services or globals.
- No new comments in Scala code. Names, named values and small functions carry the meaning; the reasoning goes in the commit message or PR description. Flag added comments, and existing comments the change has made wrong.
- `CLAUDE.md` is updated when a change alters the commands, config, architecture or a gotcha it documents. Flag statements in it that the change makes stale.

## Skip

- Formatting and import order (scalafmt and CI handle them).
- Anything inside `src/main/scala/contracts/pancake/` beyond "was it regenerated rather than hand-edited".
- Style preferences that don't change behavior.

## Severity

- **Important:** a wrong balance or price, a lost source, a message that isn't sent, a crash, an exposed secret, an auth bypass, or changed behavior without a test.
- **Nit:** anything else worth saying. At most 5 per review.
