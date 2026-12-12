package services.crypto

import commons.{Configuration, Logger}
import testutils.*

class BitcoinServiceSpec extends ServiceSpec {
  private val confirmed = """{
    "confirmed": true,
    "block_height": 800000,
    "block_hash": "000000000000000000012345",
    "block_time": 1700000000
  }"""
  private val unconfirmed = """{"confirmed": false}"""

  private def utxo(txid: String, status: String, value: Long) =
    s"""{"txid": "$txid", "vout": 0, "status": $status, "value": $value}"""

  /** A BitcoinService whose HTTP client answers each address's /utxo URL with the given JSON. */
  private def bitcoinService(
      responses: Map[String, String],
      notifications: RecordingNotificationService = RecordingNotificationService()
  ): (BitcoinService, StubHttpClient) = {
    val http = StubHttpClient { url =>
      val address = url.stripSuffix("/utxo").split('/').last
      responses.get(address).toRight(s"no response for $address")
    }
    given StubHttpClient = http
    given Logger = TestLogger(notifications)
    given Configuration = TestConfiguration()

    (BitcoinServiceImpl(), http)
  }

  "getAllUtxo" should {
    "ask Blockstream for the address's UTXOs" in {
      val (service, http) = bitcoinService(Map("bc1abc" -> "[]"))

      service.getAllUtxo("bc1abc").futureValue shouldBe Some(Nil)
      http.requests.map(_.url) shouldBe List("https://blockstream.info/api/address/bc1abc/utxo")
    }
  }

  "getBitcoinBalance" should {
    "count unconfirmed UTXOs together with confirmed ones" in {
      val notifications = RecordingNotificationService()
      val (service, _) = bitcoinService(
        Map(
          "bc1abc" -> s"[${utxo("a", confirmed, 500000)}, ${utxo("b", unconfirmed, 300000)}]"
        ),
        notifications
      )

      service.getBitcoinBalance(List("bc1abc")).futureValue shouldBe Some(BigDecimal("0.008"))
      notifications.messages shouldBe empty
    }

    "add up the UTXOs of every address" in {
      val (service, _) = bitcoinService(
        Map(
          "bc1abc" -> s"[${utxo("a", confirmed, 100000000)}]",
          "bc1def" -> s"[${utxo("b", unconfirmed, 50000000)}, ${utxo("c", confirmed, 25000000)}]"
        )
      )

      service.getBitcoinBalance(List("bc1abc", "bc1def")).futureValue shouldBe
        Some(BigDecimal("1.75"))
    }

    "return zero for an address with no UTXOs" in {
      val (service, _) = bitcoinService(Map("bc1abc" -> "[]"))

      service.getBitcoinBalance(List("bc1abc")).futureValue shouldBe Some(BigDecimal(0))
    }

    "skip an address whose request fails, report it, and keep the others" in {
      val notifications = RecordingNotificationService()
      val (service, _) =
        bitcoinService(Map("bc1abc" -> s"[${utxo("a", confirmed, 100000)}]"), notifications)

      service.getBitcoinBalance(List("bc1abc", "bc1missing")).futureValue shouldBe
        Some(BigDecimal("0.001"))
      notifications.errors.map(_.contains("bc1missing")) shouldBe List(true)
    }
  }
}
