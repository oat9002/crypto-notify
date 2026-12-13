package models.configuration

import com.typesafe.config.{Config, ConfigException, ConfigFactory}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class ConfigSectionsSpec extends AnyWordSpec with Matchers {
  private def section(hocon: String): Config = ConfigFactory.parseString(hocon)

  "nonBlankString" should {
    "return the value" in {
      section("""key = "value"""").nonBlankString("key") shouldBe "value"
    }

    "reject empty and whitespace-only values, naming the key" in {
      for (blank <- List("\"\"", "\" \"", "\"\\t\"")) {
        val error =
          the[ConfigException.BadValue] thrownBy section(s"key = $blank").nonBlankString("key")

        error.getMessage should include("'key'")
      }
    }

    "report a missing key as missing" in {
      a[ConfigException.Missing] should be thrownBy section("").nonBlankString("key")
    }
  }

  "AppConfig.from" should {
    "read every setting" in {
      AppConfig.from(
        section("""port = 8080, mode = "production", useScheduler = true, apiKey = "key"""")
      ) shouldBe AppConfig(8080, Mode.production, true, "key")
    }

    "treat any mode other than production as development" in {
      AppConfig
        .from(section("""port = 1, mode = "dev", useScheduler = false, apiKey = "key""""))
        .mode shouldBe Mode.development
    }

    "reject a blank API key" in {
      a[ConfigException.BadValue] should be thrownBy AppConfig.from(
        section("""port = 1, mode = "production", useScheduler = true, apiKey = """"")
      )
    }

    "reject a port that isn't a number" in {
      a[ConfigException.WrongType] should be thrownBy AppConfig.from(
        section("""port = "eighty", mode = "production", useScheduler = true, apiKey = "key"""")
      )
    }
  }

  "SatangConfig.from" should {
    "read the key, secret and user id" in {
      SatangConfig.from(section("""apiKey = "k", apiSecret = "s", userId = "42"""")) shouldBe
        SatangConfig("k", "s", "42")
    }

    "reject any blank setting" in {
      for (blank <- List("apiKey", "apiSecret", "userId")) {
        val hocon = List("apiKey", "apiSecret", "userId")
          .map(k => if (k == blank) s"""$k = " """" else s"""$k = "x"""")
          .mkString(", ")

        a[ConfigException.BadValue] should be thrownBy SatangConfig.from(section(hocon))
      }
    }
  }

  "The two-setting sections" should {
    "read their settings" in {
      BinanceConfig.from(section("""apiKey = "k", secretKey = "s"""")) shouldBe BinanceConfig(
        "k",
        "s"
      )
      EtherScanConfig.from(section("""apiKey = "k", address = "0xabc"""")) shouldBe
        EtherScanConfig("k", "0xabc")
      TelegramConfig.from(section("""botToken = "t", chatId = "-100"""")) shouldBe
        TelegramConfig("t", "-100")
      TerraConfig.from(section("""address = "terra1abc"""")) shouldBe TerraConfig("terra1abc")
    }

    "fail when a setting is missing or blank" in {
      a[ConfigException.Missing] should be thrownBy BinanceConfig.from(section("""apiKey = "k""""))
      a[ConfigException.BadValue] should be thrownBy
        EtherScanConfig.from(section("""apiKey = "k", address = """""))
      a[ConfigException.BadValue] should be thrownBy
        TelegramConfig.from(section("""botToken = "", chatId = "-100""""))
      a[ConfigException.BadValue] should be thrownBy TerraConfig.from(section("""address = " """"))
    }
  }

  "MackerelConfig.from" should {
    "read enabled, the API key and the service name" in {
      MackerelConfig.from(section("""enabled = true, apiKey = "k", serviceName = "svc"""")) shouldBe
        MackerelConfig(true, "k", "svc")
    }

    "fail when the service name is blank" in {
      a[ConfigException.BadValue] should be thrownBy
        MackerelConfig.from(section("""enabled = true, apiKey = "k", serviceName = """""))
    }
  }

  "BitcoinConfig.from" should {
    "split on commas, trim and skip empty entries" in {
      BitcoinConfig.from(section("""addresses = " bc1abc,, bc1def ,"""")) shouldBe
        BitcoinConfig(List("bc1abc", "bc1def"))
    }

    "fail when there are no addresses" in {
      for (value <- List("\"\"", "\" , ,\"")) {
        a[ConfigException.BadValue] should be thrownBy BitcoinConfig.from(
          section(s"addresses = $value")
        )
      }
    }
  }

  "PekkoConfig.from" should {
    "read the time zone and every schedule under quartz.schedules" in {
      PekkoConfig.from(section("""
        quartz {
          defaultTimezone = "Asia/Bangkok"
          schedules {
            Notify { description = "notify", expression = "0 0 9 * * ? *" }
            Custom { description = "custom", expression = "0 0 * * * ? *" }
          }
        }
      """)) shouldBe PekkoConfig(
        Quartz(
          "Asia/Bangkok",
          Map(
            "Notify" -> Schedule("notify", "0 0 9 * * ? *"),
            "Custom" -> Schedule("custom", "0 0 * * * ? *")
          )
        )
      )
    }

    "reject a blank cron expression" in {
      a[ConfigException.BadValue] should be thrownBy
        Schedule.from(section("""description = "d", expression = """""))
    }
  }
}
