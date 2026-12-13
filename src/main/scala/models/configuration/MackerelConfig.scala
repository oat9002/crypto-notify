package models.configuration

import com.typesafe.config.Config

final case class MackerelConfig(
    enabled: Boolean,
    apiKey: String,
    serviceName: String
)

object MackerelConfig {
  def from(config: Config): MackerelConfig = MackerelConfig(
    config.getBoolean("enabled"),
    config.nonBlankString("apiKey"),
    config.nonBlankString("serviceName")
  )
}
