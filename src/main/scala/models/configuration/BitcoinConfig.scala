package models.configuration

import com.typesafe.config.{Config, ConfigException}

case class BitcoinConfig(address: List[String])

object BitcoinConfig {
  def from(config: Config): BitcoinConfig =
    config.getString("addresses").split(",").map(_.trim).filter(_.nonEmpty).toList match {
      case Nil       => throw ConfigException.BadValue("addresses", "has no addresses")
      case addresses => BitcoinConfig(addresses)
    }
}
