package services.notification

import commons.Constant.MessageProvider
import commons.{Configuration, HttpClient}
import models.configuration.TelegramConfig
import testutils.*

import java.net.URLDecoder
import java.nio.charset.StandardCharsets.UTF_8

class TelegramServiceSpec extends ServiceSpec {
  private def sent(ok: Boolean) = s"""{
    "ok": $ok,
    "result": {
      "message_id": 1,
      "from": {"id": 1, "is_bot": true, "first_name": "Notifier", "username": "notify_bot"},
      "chat": {"id": 2, "first_name": "User", "type": "private"},
      "date": 1700000000,
      "text": "hello"
    }
  }"""

  private def telegramService(
      respond: String => Either[String, String]
  ): (TelegramService, StubHttpClient) = {
    val http = StubHttpClient(respond)
    given HttpClient = http
    given Configuration =
      TestConfiguration(telegram = Some(TelegramConfig("123:bot-token", "-1001234")))

    (TelegramServiceImpl(), http)
  }

  private def decodedQuery(request: Request): Map[String, String] =
    request.query.view.mapValues(URLDecoder.decode(_, UTF_8)).toMap

  "notify" should {
    "call sendMessage with the bot token, chat id and HTML parse mode" in {
      val (service, http) = telegramService(_ => Right(sent(ok = true)))

      service.notify("hello").futureValue shouldBe true

      val request = http.requests.loneElement
      request.url should startWith("https://api.telegram.org/bot123:bot-token/sendMessage?")
      decodedQuery(request) shouldBe Map(
        "text" -> "hello",
        "chat_id" -> "-1001234",
        "parse_mode" -> "HTML"
      )
    }

    "URL-encode Thai text, line breaks, HTML tags and characters that would split the query" in {
      val message = "\nจำนวนเงินทั้งหมด: 1,000 บาท\n🥇 <b>btc</b> & more = 100% #1 ?"
      val (service, http) = telegramService(_ => Right(sent(ok = true)))

      service.notify(message).futureValue

      val request = http.requests.loneElement
      request.query.keySet shouldBe Set("text", "chat_id", "parse_mode")
      decodedQuery(request)("text") shouldBe message
    }

    "return false when Telegram answers ok: false" in {
      val (service, _) = telegramService(_ => Right(sent(ok = false)))

      service.notify("hello").futureValue shouldBe false
    }

    "return false when the request fails" in {
      val (service, _) = telegramService(_ => Left("403 Forbidden: bot was blocked by the user"))

      service.notify("hello").futureValue shouldBe false
    }
  }

  "getProvider" should {
    "be Telegram" in {
      telegramService(_ => Left("unused"))._1.getProvider shouldBe MessageProvider.Telegram
    }
  }
}
