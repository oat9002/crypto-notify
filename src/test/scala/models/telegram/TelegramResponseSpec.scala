package models.telegram

import io.circe.parser.decode
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class TelegramResponseSpec extends AnyWordSpec with Matchers {
  "The Telegram sendMessage response decoder" should {
    "read the sent message from snake_case fields" in {
      val response = """{
        "ok": true,
        "result": {
          "message_id": 99,
          "from": {"id": 1, "is_bot": true, "first_name": "Notifier", "username": "notify_bot"},
          "chat": {"id": 2, "first_name": "User", "username": "someone", "type": "private"},
          "date": 1700000000,
          "text": "hello",
          "entities": [{"offset": 0, "length": 5, "type": "bold"}]
        }
      }"""

      decode[TelegramResponse](response) shouldBe Right(
        TelegramResponse(
          ok = true,
          Message(
            99,
            From(1, isBot = true, "Notifier", "notify_bot"),
            Chat(2, "User", "private"),
            1700000000,
            "hello"
          )
        )
      )
    }
  }
}
