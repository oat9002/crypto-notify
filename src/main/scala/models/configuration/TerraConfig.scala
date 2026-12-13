package models.configuration

import com.typesafe.config.Config

case class TerraConfig(address: String)

object TerraConfig {
  def from(config: Config): TerraConfig = TerraConfig(config.nonBlankString("address"))
}
