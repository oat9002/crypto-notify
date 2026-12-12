package models.satang

import io.circe.parser.decode
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class SatangModelsSpec extends AnyWordSpec with Matchers {
  "The Satang user decoder" should {
    "read wallets keyed by symbol from snake_case fields" in {
      val response = """{
        "id": 42,
        "email": "user@example.com",
        "identity_verification_level": "level_2",
        "wallets": {
          "btc": {
            "addresses": [{"address": "bc1abc", "tag": "", "network": "BTC"}],
            "available_balance": "0.5"
          },
          "thb": {"addresses": null, "available_balance": "1000.25"}
        }
      }"""

      val user = decode[User](response).toTry.get

      user.id shouldBe 42
      user.identityVerificationLevel shouldBe "level_2"
      user.wallets("btc").availableBalance shouldBe BigDecimal("0.5")
      user.wallets("btc").addresses shouldBe Some(List(Address("bc1abc", "", "BTC")))
      user.wallets("thb") shouldBe Wallet(None, BigDecimal("1000.25"))
    }
  }

  "The Satang ticker decoder" should {
    "read a 24hr ticker" in {
      val response = """[{
        "symbol": "btc_thb",
        "priceChange": "-1000",
        "priceChangePercent": "-0.05",
        "weightedAvgPrice": "2000000",
        "prevClosePrice": "2001000",
        "lastPrice": "2000000.5",
        "lastQty": "0.01",
        "bidPrice": "1999999",
        "askPrice": "2000001",
        "openPrice": "2001000",
        "highPrice": "2010000",
        "lowPrice": "1990000",
        "volume": "12.5",
        "quoteVolume": "25000000",
        "openTime": 1700000000000,
        "closeTime": 1700086400000,
        "firstId": 1,
        "lastId": 1000,
        "count": 1000
      }]"""

      decode[List[Ticker]](response).map(_.map(t => (t.symbol, t.lastPrice))) shouldBe
        Right(List(("btc_thb", BigDecimal("2000000.5"))))
    }
  }
}
