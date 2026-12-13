package models.configuration

import com.typesafe.config.Config

case class TelegramConfig(botToken: String, chatId: String)

object TelegramConfig {
  def from(config: Config): TelegramConfig =
    TelegramConfig(config.nonBlankString("botToken"), config.nonBlankString("chatId"))
}
