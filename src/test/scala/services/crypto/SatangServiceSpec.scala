package services.crypto

import commons.Constant.EncryptionAlgorithm
import commons.{Configuration, HttpClient, Logger, Util}
import models.configuration.SatangConfig
import testutils.*

class SatangServiceSpec extends ServiceSpec {
  private val userJson = """{
    "id": 42,
    "email": "user@example.com",
    "identity_verification_level": "level_2",
    "wallets": {"btc": {"addresses": null, "available_balance": "0.5"}}
  }"""

  private def ticker(symbol: String, lastPrice: String) = s"""{
    "symbol": "$symbol", "priceChange": "0", "priceChangePercent": "0",
    "weightedAvgPrice": "0", "prevClosePrice": "0", "lastPrice": "$lastPrice",
    "lastQty": "0", "bidPrice": "0", "askPrice": "0", "openPrice": "0",
    "highPrice": "0", "lowPrice": "0", "volume": "0", "quoteVolume": "0",
    "openTime": 0, "closeTime": 0, "firstId": 0, "lastId": 0, "count": 0
  }"""

  private def satangService(
      respond: String => Either[String, String],
      notifications: RecordingNotificationService = RecordingNotificationService()
  ): (SatangService, StubHttpClient) = {
    val http = StubHttpClient(respond)
    given HttpClient = http
    given Logger = TestLogger(notifications)
    given Configuration =
      TestConfiguration(satang = SatangConfig("satang-key", "satang-secret", "42"))

    (SatangServiceImpl(), http)
  }

  "getUser" should {
    "call /users/me with the TDAX-API key and an HMAC-SHA512 signature" in {
      val (service, http) = satangService(_ => Right(userJson))

      service.getUser("42").futureValue.map(_.wallets("btc").availableBalance) shouldBe
        Some(BigDecimal("0.5"))

      val request = http.requests.loneElement
      request.url shouldBe "https://www.orbixtrade.com/api/users/me"
      request.headers shouldBe Map(
        "Authorization" -> "TDAX-API satang-key",
        "Signature" -> Util.generateHMAC("", "satang-secret", EncryptionAlgorithm.HmacSHA512)
      )
    }

    "return None and report the error when the request fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) = satangService(_ => Left("401 Unauthorized"), notifications)

      service.getUser("42").futureValue shouldBe None
      notifications.errors.loneElement should include("401 Unauthorized")
    }

    "return None when the response doesn't match the model" in {
      val (service, _) = satangService(_ => Right("""{"error": "maintenance"}"""))

      service.getUser("42").futureValue shouldBe None
    }
  }

  "getCryptoPrices" should {
    "read every 24hr ticker" in {
      val (service, http) =
        satangService(_ => Right(s"[${ticker("btc_thb", "2000000")}, ${ticker("usdt_thb", "35")}]"))

      service.getCryptoPrices.futureValue.map(_.map(t => t.symbol -> t.lastPrice)) shouldBe
        Some(List("btc_thb" -> BigDecimal(2000000), "usdt_thb" -> BigDecimal(35)))
      http.requests.loneElement.url shouldBe "https://www.orbixtrade.com/api/v3/ticker/24hr"
    }

    "return None and report the error when the request fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) = satangService(_ => Left("503"), notifications)

      service.getCryptoPrices.futureValue shouldBe None
      notifications.errors should have size 1
    }
  }

  "getCryptoPrice" should {
    "ask for one pair's ticker" in {
      val (service, http) = satangService(_ => Right(ticker("btc_thb", "2000000")))

      service.getCryptoPrice("btc_thb").futureValue.map(_.lastPrice) shouldBe
        Some(BigDecimal(2000000))
      http.requests.loneElement.url shouldBe
        "https://www.orbixtrade.com/api/v3/ticker/24hr?symbol=btc_thb"
    }

    "return None and report the error when the request fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) = satangService(_ => Left("503"), notifications)

      service.getCryptoPrice("btc_thb").futureValue shouldBe None
      notifications.errors should have size 1
    }
  }
}
