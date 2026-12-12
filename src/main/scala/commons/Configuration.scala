package commons

import com.typesafe.config.{Config, ConfigException, ConfigFactory}
import models.configuration.*

import scala.util.{Success, Try}

trait Configuration {
  lazy val appConfig: AppConfig
  lazy val telegramConfig: Option[TelegramConfig]
  lazy val satangConfig: SatangConfig
  lazy val pekkoConfig: PekkoConfig
  lazy val etherScanConfig: Option[EtherScanConfig]
  lazy val mackerelConfig: Option[MackerelConfig]
  lazy val binanceConfig: Option[BinanceConfig]
  lazy val terraConfig: Option[TerraConfig]
  lazy val bitcoinConfig: Option[BitcoinConfig]
}

class ConfigurationImpl(conf: Config = ConfigurationImpl.load()) extends Configuration {
  // An environment variable set to "" still overrides the setting, so treat blank as missing:
  // required settings fail, and optional sections stay off.
  private def nonBlank(path: String): String = {
    val value = conf.getString(path)
    if (value.trim.isEmpty) throw ConfigException.BadValue(path, "must not be blank")
    value
  }

  private val appSection = conf.getConfig("app")
  private val pekkoSection = conf.getConfig("pekko")
  private val mackerelSection = conf.getConfig("mackerel")
  private val bitcoinSection = conf.getConfig("bitcoin")
  lazy val appConfig: AppConfig = AppConfig(
    appSection.getInt("port"),
    if (appSection.getString("mode") == "production") Mode.production else Mode.development,
    appSection.getBoolean("useScheduler"),
    nonBlank("app.apiKey")
  )
  lazy val satangConfig: SatangConfig = SatangConfig(
    nonBlank("satang.apiKey"),
    nonBlank("satang.apiSecret"),
    nonBlank("satang.userId")
  )
  lazy val etherScanConfig: Option[EtherScanConfig] = Try(
    EtherScanConfig(
      nonBlank("etherScan.apiKey"),
      nonBlank("etherScan.address")
    )
  ) match {
    case Success(v) => Some(v)
    case _          => None
  }

  lazy val pekkoConfig: PekkoConfig = PekkoConfig(
    Quartz(
      pekkoSection.getConfig("quartz").getString("defaultTimezone"), {
        val sch = pekkoSection.getConfig("quartz").getConfig("schedules")
        val every3hours = sch.getConfig("Every3hours")
        val every1Minute = sch.getConfig("Every1Minute")
        val every10Secs = sch.getConfig("Every10Seconds")
        val notify = sch.getConfig("Notify")
        val healthCheck = sch.getConfig("HealthCheck")
        Map(
          "Every3hours" -> Schedule(
            every3hours.getString("description"),
            every3hours.getString("expression")
          ),
          "Every1Minute" -> Schedule(
            every1Minute.getString("description"),
            every1Minute.getString("expression")
          ),
          "Every10Seconds" -> Schedule(
            every10Secs.getString("description"),
            every10Secs.getString("expression")
          ),
          "Notify" -> Schedule(
            notify.getString("description"),
            nonBlank("pekko.quartz.schedules.Notify.expression")
          ),
          "HealthCheck" -> Schedule(
            healthCheck.getString("description"),
            nonBlank("pekko.quartz.schedules.HealthCheck.expression")
          )
        )
      }
    )
  )
  lazy val mackerelConfig: Option[MackerelConfig] = Try(
    MackerelConfig(
      mackerelSection.getBoolean("enabled"),
      nonBlank("mackerel.apiKey"),
      nonBlank("mackerel.serviceName")
    )
  ) match {
    case Success(v) => Some(v)
    case _          => None
  }
  lazy val binanceConfig: Option[BinanceConfig] = Try(
    BinanceConfig(
      nonBlank("binance.apiKey"),
      nonBlank("binance.secretKey")
    )
  ) match {
    case Success(v) => Some(v)
    case _          => None
  }
  lazy val terraConfig: Option[TerraConfig] = Try(
    TerraConfig(
      nonBlank("terra.address")
    )
  ) match {
    case Success(v) => Some(v)
    case _          => None
  }
  lazy val telegramConfig: Option[TelegramConfig] = Try(
    TelegramConfig(
      nonBlank("telegram.botToken"),
      nonBlank("telegram.chatId")
    )
  ) match {
    case Success(v) => Some(v)
    case _          => None
  }
  lazy val bitcoinConfig: Option[BitcoinConfig] = Try(
    BitcoinConfig(
      bitcoinSection
        .getString("addresses")
        .split(",")
        .map(_.trim)
        .filter(_.nonEmpty)
        .toList match {
        case Nil       => throw ConfigException.BadValue("bitcoin.addresses", "has no addresses")
        case addresses => addresses
      }
    )
  ) match {
    case Success(v) => Some(v)
    case _          => None
  }
}

object ConfigurationImpl {
  def load(): Config =
    ConfigFactory.load("application.local").withFallback(ConfigFactory.load())
}
