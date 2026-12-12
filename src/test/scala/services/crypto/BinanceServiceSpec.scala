package services.crypto

import commons.Constant.EncryptionAlgorithm
import commons.{Configuration, HttpClient, Logger, Util}
import models.CryptoBalance
import models.configuration.BinanceConfig
import testutils.*

class BinanceServiceSpec extends ServiceSpec {
  private def coin(symbol: String, free: String) = s"""{
    "coin": "$symbol", "depositAllEnable": true, "free": "$free", "freeze": "0",
    "ipoable": "0", "ipoing": "0", "isLegalMoney": false, "locked": "0",
    "networkList": [], "storage": "0", "trading": true, "withdrawAllEnable": true,
    "withdrawing": "0"
  }"""

  private def saving(rows: (String, String)*) = {
    val json = rows.map { (asset, amount) =>
      s"""{"asset": "$asset", "totalAmount": "$amount", "collateralAmount": "0"}"""
    }
    s"""{"rows": [${json.mkString(",")}], "total": ${rows.size}}"""
  }

  private val savingPath = "/sapi/v1/simple-earn/flexible/position"
  private val accountPath = "/sapi/v1/capital/config/getall"

  /** A BinanceService whose HTTP client answers by URL path. Unlisted paths fail. */
  private def binanceService(
      responses: Map[String, Either[String, String]],
      notifications: RecordingNotificationService = RecordingNotificationService()
  ): (BinanceService, StubHttpClient) = {
    val http = StubHttpClient { url =>
      val path = url.stripPrefix("https://api.binance.com").takeWhile(_ != '?')
      responses.getOrElse(path, Left(s"unexpected request $url"))
    }
    given HttpClient = http
    given Logger = TestLogger(notifications)
    given Configuration =
      TestConfiguration(binance = Some(BinanceConfig("binance-key", "binance-secret")))

    (BinanceServiceImpl(), http)
  }

  /** Checks that a request is signed the way Binance's SIGNED endpoints expect. */
  private def assertSigned(request: Request) = {
    val query = request.url.split('?')(1)
    val signedPart = query.substring(0, query.indexOf("&signature="))

    request.headers shouldBe Map("X-MBX-APIKEY" -> "binance-key")
    request.query("recvWindow") shouldBe "10000"
    request.query("timestamp").toLong shouldBe System.currentTimeMillis() +- 60000L
    request.query("signature") shouldBe
      Util.generateHMAC(signedPart, "binance-secret", EncryptionAlgorithm.HmacSHA256)
  }

  "getLatestPrice" should {
    "read every symbol's price without signing" in {
      val (service, http) = binanceService(
        Map("/api/v3/ticker/price" -> Right("""[{"symbol":"BTCUSDT","price":"65000.5"}]"""))
      )

      service.getLatestPrice.futureValue.map(_.map(t => t.symbol -> t.price)) shouldBe
        Some(List("BTCUSDT" -> BigDecimal("65000.5")))
      http.requests.loneElement.headers shouldBe empty
    }

    "return None and report the error when the request fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) = binanceService(Map.empty, notifications)

      service.getLatestPrice.futureValue shouldBe None
      notifications.errors should have size 1
    }
  }

  "getSaving" should {
    "send a signed request and read the earn positions" in {
      val (service, http) = binanceService(Map(savingPath -> Right(saving("USDT" -> "100.5"))))

      service.getSaving.futureValue.map(_.rows.map(r => r.asset -> r.totalAmount)) shouldBe
        Some(List("USDT" -> BigDecimal("100.5")))
      assertSigned(http.requests.loneElement)
    }
  }

  "getAccountDetail" should {
    "send a signed request and read the coins" in {
      val (service, http) = binanceService(Map(accountPath -> Right(s"[${coin("BTC", "0.25")}]")))

      service.getAccountDetail.futureValue.map(_.map(c => c.coin -> c.free)) shouldBe
        Some(List("BTC" -> BigDecimal("0.25")))
      assertSigned(http.requests.loneElement)
    }
  }

  "getAllBalance" should {
    "add earn positions to free spot balances by lowercase symbol" in {
      val (service, _) = binanceService(
        Map(
          savingPath -> Right(saving("USDT" -> "100", "BTC" -> "0.5")),
          accountPath -> Right(s"[${coin("BTC", "0.25")}, ${coin("ETH", "2")}]")
        )
      )

      service.getAllBalance.futureValue.map(_.toSet) shouldBe Some(
        Set(
          CryptoBalance("usdt", 100),
          CryptoBalance("btc", BigDecimal("0.75")),
          CryptoBalance("eth", 2)
        )
      )
    }

    "leave out spot coins with no free balance" in {
      val (service, _) = binanceService(
        Map(
          savingPath -> Right(saving()),
          accountPath -> Right(s"[${coin("BTC", "0")}, ${coin("ETH", "1")}]")
        )
      )

      service.getAllBalance.futureValue shouldBe Some(List(CryptoBalance("eth", 1)))
    }

    "keep the spot balances when the earn request fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) =
        binanceService(Map(accountPath -> Right(s"[${coin("ETH", "1")}]")), notifications)

      service.getAllBalance.futureValue shouldBe Some(List(CryptoBalance("eth", 1)))
      notifications.errors.loneElement should include("getSaving")
    }

    "keep the earn positions when the spot request fails" in {
      val (service, _) = binanceService(Map(savingPath -> Right(saving("USDT" -> "5"))))

      service.getAllBalance.futureValue shouldBe Some(List(CryptoBalance("usdt", 5)))
    }

    "return None when there is nothing to report" in {
      val (service, _) =
        binanceService(Map(savingPath -> Right(saving()), accountPath -> Right("[]")))

      service.getAllBalance.futureValue shouldBe None
    }

    "return None when both requests fail" in {
      val (service, _) = binanceService(Map.empty)

      service.getAllBalance.futureValue shouldBe None
    }
  }
}
