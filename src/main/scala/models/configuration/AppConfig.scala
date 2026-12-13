package models.configuration

import com.typesafe.config.Config

final case class AppConfig(port: Int, mode: Mode, useScheduler: Boolean, apiKey: String)

object AppConfig {
  def from(config: Config): AppConfig = AppConfig(
    config.getInt("port"),
    if (config.getString("mode") == "production") Mode.production else Mode.development,
    config.getBoolean("useScheduler"),
    config.nonBlankString("apiKey")
  )
}

enum Mode:
  case development, production
