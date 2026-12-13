package commons

import com.typesafe.config.{Config, ConfigException, ConfigFactory}
import models.configuration.*

import scala.util.Try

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
  lazy val appConfig: AppConfig = required("app")(AppConfig.from)
  lazy val satangConfig: SatangConfig = required("satang")(SatangConfig.from)
  lazy val pekkoConfig: PekkoConfig = required("pekko")(PekkoConfig.from)
  lazy val telegramConfig: Option[TelegramConfig] = optional("telegram")(TelegramConfig.from)
  lazy val etherScanConfig: Option[EtherScanConfig] = optional("etherScan")(EtherScanConfig.from)
  lazy val mackerelConfig: Option[MackerelConfig] = optional("mackerel")(MackerelConfig.from)
  lazy val binanceConfig: Option[BinanceConfig] = optional("binance")(BinanceConfig.from)
  lazy val terraConfig: Option[TerraConfig] = optional("terra")(TerraConfig.from)
  lazy val bitcoinConfig: Option[BitcoinConfig] = optional("bitcoin")(BitcoinConfig.from)

  // A section only knows its own keys, so name the section in the error
  private def required[T](section: String)(from: Config => T): T =
    try from(conf.getConfig(section))
    catch case ex: ConfigException => throw ConfigException.BadValue(section, ex.getMessage, ex)

  private def optional[T](section: String)(from: Config => T): Option[T] =
    Try(from(conf.getConfig(section))).toOption
}

object ConfigurationImpl {
  def load(): Config =
    ConfigFactory.load("application.local").withFallback(ConfigFactory.load())
}
