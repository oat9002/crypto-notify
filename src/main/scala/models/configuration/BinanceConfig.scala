package models.configuration

import com.typesafe.config.Config

case class BinanceConfig(apiKey: String, secretKey: String)

object BinanceConfig {
  def from(config: Config): BinanceConfig =
    BinanceConfig(config.nonBlankString("apiKey"), config.nonBlankString("secretKey"))
}
