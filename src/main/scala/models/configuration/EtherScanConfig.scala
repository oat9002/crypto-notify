package models.configuration

import com.typesafe.config.Config

final case class EtherScanConfig(apiKey: String, address: String)

object EtherScanConfig {
  def from(config: Config): EtherScanConfig =
    EtherScanConfig(config.nonBlankString("apiKey"), config.nonBlankString("address"))
}
