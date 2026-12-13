package models.configuration

import com.typesafe.config.Config

final case class SatangConfig(
    apiKey: String,
    apiSecret: String,
    userId: String
)

object SatangConfig {
  def from(config: Config): SatangConfig = SatangConfig(
    config.nonBlankString("apiKey"),
    config.nonBlankString("apiSecret"),
    config.nonBlankString("userId")
  )
}
