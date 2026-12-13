package commons

import com.typesafe.config.{Config, ConfigException, ConfigFactory, ConfigResolveOptions}
import models.configuration.*
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import scala.jdk.CollectionConverters.*

class ConfigurationSpec extends AnyWordSpec with Matchers {
  private val required = Map(
    "CRYPTO_NOTIFY_PORT" -> "8080",
    "CRYPTO_NOTIFY_API_KEY" -> "app-key",
    "CRYPTO_NOTIFY_SATANG_API_KEY" -> "satang-key",
    "CRYPTO_NOTIFY_SATANG_API_SECRET" -> "satang-secret",
    "CRYPTO_NOTIFY_SATANG_API_USER_ID" -> "42"
  )

  /** Loads the real application.conf as if these were the only environment variables set. */
  private def withEnv(env: Map[String, String]): Configuration = {
    ConfigurationImpl(load(ConfigFactory.empty(), env))
  }

  /** `${?VAR}` substitutions look the variable up from the root of the config, so putting `env` at
    * the root stands in for the environment.
    */
  private def load(overrides: Config, env: Map[String, String]): Config =
    overrides
      .withFallback(ConfigFactory.parseResources("application.conf"))
      .withFallback(ConfigFactory.parseMap(env.asJava))
      .resolve(ConfigResolveOptions.defaults().setUseSystemEnvironment(false))

  "application.conf with only the required variables" should {
    val configuration = withEnv(required)

    "read the app and Satang settings" in {
      configuration.appConfig shouldBe AppConfig(8080, Mode.production, true, "app-key")
      configuration.satangConfig shouldBe SatangConfig("satang-key", "satang-secret", "42")
    }

    "leave every optional source turned off" in {
      configuration.telegramConfig shouldBe None
      configuration.binanceConfig shouldBe None
      configuration.etherScanConfig shouldBe None
      configuration.terraConfig shouldBe None
      configuration.bitcoinConfig shouldBe None
      configuration.mackerelConfig shouldBe None
    }

    "use the default cron schedules" in {
      val schedules = configuration.pekkoConfig.quartz.schedules

      configuration.pekkoConfig.quartz.defaultTimezone shouldBe "Asia/Bangkok"
      schedules("Notify").expression shouldBe "0 0 9,12,18,23 * * ? *"
      schedules("HealthCheck").expression shouldBe "0 */30 * * * ? *"
      schedules.keySet shouldBe Set(
        "Every3hours",
        "Every1Minute",
        "Every10Seconds",
        "Notify",
        "HealthCheck"
      )
    }
  }

  "application.conf with every variable set" should {
    val configuration = withEnv(
      required ++ Map(
        "CRYPTO_NOTIFY_TELEGRAM_BOT_TOKEN" -> "bot-token",
        "CRYPTO_NOTIFY_TELEGRAM_CHAT_ID" -> "-100123",
        "CRYPTO_NOTIFY_ETHERSCAN_API_KEY" -> "etherscan-key",
        "CRYPTO_NOTIFY_BSC_ADDRESS" -> "0xabc",
        "CRYPTO_NOTIFY_BINANCE_API_KEY" -> "binance-key",
        "CRYPTO_NOTIFY_BINANCE_SECRET_KEY" -> "binance-secret",
        "CRYPTO_NOTIFY_TERRA_ADDRESS" -> "terra1abc",
        "CRYPTO_NOTIFY_BITCOIN_ADDRESSES" -> "bc1abc, bc1def ,bc1ghi",
        "CRYPTO_NOTIFY_MACKEREL_ENABLED" -> "true",
        "CRYPTO_NOTIFY_MACKEREL_API_KEY" -> "mackerel-key",
        "CRYPTO_NOTIFY_MACKEREL_SERVICE_NAME" -> "my-service",
        "CRYPTO_NOTIFY_NOTIFY_CRON" -> "0 0 8 * * ? *",
        "CRYPTO_NOTIFY_HEALTHCHECK_CRON" -> "0 */5 * * * ? *"
      )
    )

    "turn on every optional source" in {
      configuration.telegramConfig shouldBe Some(TelegramConfig("bot-token", "-100123"))
      configuration.etherScanConfig shouldBe Some(EtherScanConfig("etherscan-key", "0xabc"))
      configuration.binanceConfig shouldBe Some(BinanceConfig("binance-key", "binance-secret"))
      configuration.terraConfig shouldBe Some(TerraConfig("terra1abc"))
      configuration.mackerelConfig shouldBe Some(MackerelConfig(true, "mackerel-key", "my-service"))
    }

    "split the Bitcoin addresses on commas and trim them" in {
      configuration.bitcoinConfig shouldBe Some(BitcoinConfig(List("bc1abc", "bc1def", "bc1ghi")))
    }

    "let the variables override the cron schedules" in {
      val schedules = configuration.pekkoConfig.quartz.schedules

      schedules("Notify").expression shouldBe "0 0 8 * * ? *"
      schedules("HealthCheck").expression shouldBe "0 */5 * * * ? *"
    }
  }

  "An optional section" should {
    "stay off when only some of its settings are present" in {
      val configuration = withEnv(
        required ++ Map(
          "CRYPTO_NOTIFY_BINANCE_API_KEY" -> "binance-key",
          "CRYPTO_NOTIFY_TELEGRAM_BOT_TOKEN" -> "bot-token",
          "CRYPTO_NOTIFY_ETHERSCAN_API_KEY" -> "etherscan-key"
        )
      )

      configuration.binanceConfig shouldBe None
      configuration.telegramConfig shouldBe None
      configuration.etherScanConfig shouldBe None
    }

    "keep Mackerel off unless it is enabled" in {
      withEnv(required + ("CRYPTO_NOTIFY_MACKEREL_API_KEY" -> "key")).mackerelConfig shouldBe
        Some(MackerelConfig(false, "key", "crypto-notify"))
    }
  }

  "An optional variable set to an empty or blank string" should {
    val configuration = withEnv(
      required ++ Map(
        "CRYPTO_NOTIFY_TELEGRAM_BOT_TOKEN" -> "",
        "CRYPTO_NOTIFY_TELEGRAM_CHAT_ID" -> "",
        "CRYPTO_NOTIFY_ETHERSCAN_API_KEY" -> "",
        "CRYPTO_NOTIFY_BSC_ADDRESS" -> " ",
        "CRYPTO_NOTIFY_BINANCE_API_KEY" -> "",
        "CRYPTO_NOTIFY_BINANCE_SECRET_KEY" -> "",
        "CRYPTO_NOTIFY_TERRA_ADDRESS" -> "",
        "CRYPTO_NOTIFY_BITCOIN_ADDRESSES" -> "",
        "CRYPTO_NOTIFY_MACKEREL_API_KEY" -> ""
      )
    )

    "leave its source off, as if it weren't set" in {
      configuration.telegramConfig shouldBe None
      configuration.etherScanConfig shouldBe None
      configuration.binanceConfig shouldBe None
      configuration.terraConfig shouldBe None
      configuration.bitcoinConfig shouldBe None
      configuration.mackerelConfig shouldBe None
    }

    "leave a section off when only one of its settings is blank" in {
      withEnv(
        required ++ Map(
          "CRYPTO_NOTIFY_TELEGRAM_BOT_TOKEN" -> "bot-token",
          "CRYPTO_NOTIFY_TELEGRAM_CHAT_ID" -> ""
        )
      ).telegramConfig shouldBe None
    }

    "turn Mackerel off when the service name is blank" in {
      withEnv(
        required ++ Map(
          "CRYPTO_NOTIFY_MACKEREL_API_KEY" -> "key",
          "CRYPTO_NOTIFY_MACKEREL_SERVICE_NAME" -> ""
        )
      ).mackerelConfig shouldBe None
    }
  }

  "The Bitcoin address list" should {
    "skip empty entries" in {
      withEnv(
        required + ("CRYPTO_NOTIFY_BITCOIN_ADDRESSES" -> "bc1abc,, ,bc1def,")
      ).bitcoinConfig shouldBe
        Some(BitcoinConfig(List("bc1abc", "bc1def")))
    }

    "be off when it has only separators" in {
      withEnv(required + ("CRYPTO_NOTIFY_BITCOIN_ADDRESSES" -> " , ,")).bitcoinConfig shouldBe None
    }
  }

  "A required setting" should {
    "fail, naming the section and the setting, when the app API key is blank" in {
      val error = the[ConfigException.BadValue] thrownBy
        withEnv(required + ("CRYPTO_NOTIFY_API_KEY" -> "")).appConfig

      error.getMessage should (include("'app'") and include("'apiKey'") and include("blank"))
    }

    "fail when a Satang setting is blank" in {
      for (
        key <- List(
          "CRYPTO_NOTIFY_SATANG_API_KEY",
          "CRYPTO_NOTIFY_SATANG_API_SECRET",
          "CRYPTO_NOTIFY_SATANG_API_USER_ID"
        )
      ) {
        a[ConfigException.BadValue] should be thrownBy withEnv(required + (key -> " ")).satangConfig
      }
    }

    "fail when a cron override is blank" in {
      a[ConfigException.BadValue] should be thrownBy
        withEnv(required + ("CRYPTO_NOTIFY_NOTIFY_CRON" -> "")).pekkoConfig
    }

    "fail, naming the section and the setting, when the port is missing" in {
      val error = the[ConfigException.BadValue] thrownBy
        withEnv(required - "CRYPTO_NOTIFY_PORT").appConfig

      error.getMessage should (include("'app'") and include("'port'"))
      error.getCause shouldBe a[ConfigException.Missing]
    }

    "fail when the port isn't a number" in {
      val error = the[ConfigException.BadValue] thrownBy
        withEnv(required + ("CRYPTO_NOTIFY_PORT" -> "eighty")).appConfig

      error.getCause shouldBe a[ConfigException.WrongType]
    }

    "fail, naming the section and the setting, when a Satang setting is missing" in {
      val error = the[ConfigException.BadValue] thrownBy
        withEnv(required - "CRYPTO_NOTIFY_SATANG_API_SECRET").satangConfig

      error.getMessage should (include("'satang'") and include("'apiSecret'"))
    }
  }

  "app.mode" should {
    "be development for anything other than production" in {
      val conf = load(ConfigFactory.parseString("""app { mode = "staging" }"""), required)

      ConfigurationImpl(conf).appConfig.mode shouldBe Mode.development
    }
  }
}
