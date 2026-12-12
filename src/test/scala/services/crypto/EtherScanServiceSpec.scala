package services.crypto

import commons.{Configuration, HttpClient, Logger}
import models.configuration.EtherScanConfig
import testutils.*

class EtherScanServiceSpec extends ServiceSpec {
  private def ok(wei: String) = s"""{"status":"1","message":"OK","result":"$wei"}"""
  private val address = "0x1111111111111111111111111111111111111111"
  private val cake = "0x0e09fabb73bd3ade0a17ecc321fd13a19e81ce82"

  private def etherScanService(
      respond: String => Either[String, String],
      notifications: RecordingNotificationService = RecordingNotificationService()
  ): (EtherScanService, StubHttpClient) = {
    val http = StubHttpClient(respond)
    given HttpClient = http
    given Logger = TestLogger(notifications)
    given Configuration =
      TestConfiguration(etherScan = Some(EtherScanConfig("etherscan-key", address)))

    (EtherScanServiceImpl(), http)
  }

  "getBnbBalance" should {
    "ask for the BSC native balance and convert wei to BNB" in {
      val (service, http) = etherScanService(_ => Right(ok("1500000000000000000")))

      service.getBnbBalance(address).futureValue shouldBe Some(BigDecimal("1.5"))

      val request = http.requests.loneElement
      request.url should startWith("https://api.etherscan.io/v2/api?")
      request.query shouldBe Map(
        "chainId" -> "56",
        "module" -> "account",
        "action" -> "balance",
        "address" -> address,
        "apikey" -> "etherscan-key"
      )
    }

    "round to 6 decimal places, half up" in {
      val (service, _) = etherScanService(_ => Right(ok("1234567500000000000")))

      service.getBnbBalance(address).futureValue shouldBe Some(BigDecimal("1.234568"))
    }

    "handle balances above Long.MaxValue wei" in {
      val (service, _) = etherScanService(_ => Right(ok("12345678901234567890123")))

      service.getBnbBalance(address).futureValue shouldBe Some(BigDecimal("12345.678901"))
    }

    "return zero for an empty wallet" in {
      val (service, _) = etherScanService(_ => Right(ok("0")))

      service.getBnbBalance(address).futureValue shouldBe Some(BigDecimal(0))
    }

    "return None and report EtherScan's message when the call is rejected" in {
      val notifications = RecordingNotificationService()
      val (service, _) = etherScanService(
        _ => Right("""{"status":"0","message":"NOTOK","result":"Invalid API Key"}"""),
        notifications
      )

      service.getBnbBalance(address).futureValue shouldBe None
      notifications.errors.loneElement should include("Invalid API Key")
    }

    "return None and report the error when the request fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) = etherScanService(_ => Left("timeout"), notifications)

      service.getBnbBalance(address).futureValue shouldBe None
      notifications.errors.loneElement should include("timeout")
    }
  }

  "getTokenBalance" should {
    "ask for the token balance at the latest block and convert from 18 decimals" in {
      val (service, http) = etherScanService(_ => Right(ok("2500000000000000000")))

      service.getTokenBalance(cake, address).futureValue shouldBe Some(BigDecimal("2.5"))
      http.requests.loneElement.query shouldBe Map(
        "chainId" -> "56",
        "module" -> "account",
        "action" -> "tokenbalance",
        "contractaddress" -> cake,
        "address" -> address,
        "tag" -> "latest",
        "apikey" -> "etherscan-key"
      )
    }

    "return None and report EtherScan's message when the call is rejected" in {
      val notifications = RecordingNotificationService()
      val (service, _) = etherScanService(
        _ => Right("""{"status":"0","message":"NOTOK","result":"Max rate limit reached"}"""),
        notifications
      )

      service.getTokenBalance(cake, address).futureValue shouldBe None
      notifications.errors.loneElement should include("Max rate limit reached")
    }

    "return None and report the error when the request fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) = etherScanService(_ => Left("timeout"), notifications)

      service.getTokenBalance(cake, address).futureValue shouldBe None
      notifications.errors.loneElement should include("timeout")
    }
  }
}
