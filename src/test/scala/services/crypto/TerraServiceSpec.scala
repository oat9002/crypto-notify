package services.crypto

import commons.{Configuration, HttpClient, Logger}
import helpers.{TerraHelper, TerraHelperImpl}
import models.CryptoBalance
import models.terra.{Balance, Wallet}
import testutils.*

class TerraServiceSpec extends ServiceSpec {
  private val address = "terra1abc"
  private val classicUrl =
    s"https://terra-classic-lcd.publicnode.com/cosmos/bank/v1beta1/balances/$address"
  private val twoPointOUrl =
    s"https://terra-lcd.publicnode.com/cosmos/bank/v1beta1/balances/$address"

  private def balances(entries: (String, Long)*) = {
    val json = entries.map((denom, amount) => s"""{"denom": "$denom", "amount": "$amount"}""")
    s"""{"balances": [${json.mkString(",")}], "pagination": {"next_key": null, "total": "0"}}"""
  }

  private def terraService(
      classic: Either[String, String],
      twoPointO: Either[String, String],
      notifications: RecordingNotificationService = RecordingNotificationService()
  ): (TerraService, StubHttpClient) = {
    val http = StubHttpClient {
      case `classicUrl`   => classic
      case `twoPointOUrl` => twoPointO
      case url            => Left(s"unexpected request $url")
    }
    given HttpClient = http
    given TerraHelper = TerraHelperImpl()
    given Logger = TestLogger(notifications)
    given Configuration = TestConfiguration()

    (TerraServiceImpl(), http)
  }

  "getWalletBalance" should {
    "combine Terra Classic and Terra 2.0 balances under their own symbols" in {
      val (service, http) = terraService(
        Right(balances("uluna" -> 1500000L, "uusd" -> 2000000L)),
        Right(balances("uluna" -> 3000000L))
      )

      service.getWalletBalance(address).futureValue shouldBe Some(
        Wallet(
          List(
            Balance("lunc", BigDecimal("1.5")),
            Balance("ustc", BigDecimal(2)),
            Balance("luna", BigDecimal(3))
          )
        )
      )
      http.requests.map(_.url).toSet shouldBe Set(classicUrl, twoPointOUrl)
    }

    "drop denoms it doesn't know and warn about them" in {
      val notifications = RecordingNotificationService()
      val (service, _) = terraService(
        Right(balances("uluna" -> 1000000L, "ukrw" -> 5000000L)),
        Right(balances("ibc/ABC" -> 7000000L)),
        notifications
      )

      service.getWalletBalance(address).futureValue shouldBe
        Some(Wallet(List(Balance("lunc", BigDecimal(1)))))
      notifications.warnings should have size 2
      notifications.errors shouldBe empty
    }

    "return an empty wallet when both chains have no balances" in {
      val (service, _) = terraService(Right(balances()), Right(balances()))

      service.getWalletBalance(address).futureValue shouldBe Some(Wallet(Nil))
    }

    "return None and report the error when Terra Classic fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) =
        terraService(Left("classic down"), Right(balances("uluna" -> 1L)), notifications)

      service.getWalletBalance(address).futureValue shouldBe None
      notifications.errors.loneElement should include("classic down")
    }

    "return None and report the error when Terra 2.0 fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) =
        terraService(Right(balances("uluna" -> 1L)), Left("2.0 down"), notifications)

      service.getWalletBalance(address).futureValue shouldBe None
      notifications.errors.loneElement should include("2.0 down")
    }

    "report both errors in one message when both chains fail" in {
      val notifications = RecordingNotificationService()
      val (service, _) = terraService(Left("classic down"), Left("2.0 down"), notifications)

      service.getWalletBalance(address).futureValue shouldBe None
      notifications.errors.loneElement should (include("classic down") and include("2.0 down"))
    }
  }

  "getAllBalance" should {
    "turn the wallet into crypto balances" in {
      val (service, _) =
        terraService(Right(balances("uusd" -> 250000L)), Right(balances("uluna" -> 1000000L)))

      service.getAllBalance(address).futureValue shouldBe Some(
        List(CryptoBalance("ustc", BigDecimal("0.25")), CryptoBalance("luna", BigDecimal(1)))
      )
    }

    "return None when the wallet can't be read" in {
      val (service, _) = terraService(Left("down"), Left("down"))

      service.getAllBalance(address).futureValue shouldBe None
    }
  }
}
