package models.binance

import io.circe.parser.decode
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class BinanceModelsSpec extends AnyWordSpec with Matchers {
  "The Binance price ticker decoder" should {
    "read prices sent as strings" in {
      val response =
        """[{"symbol":"BTCUSDT","price":"65000.01"},{"symbol":"ETHBTC","price":"0.04"}]"""

      decode[List[Ticker]](response) shouldBe Right(
        List(Ticker("BTCUSDT", BigDecimal("65000.01")), Ticker("ETHBTC", BigDecimal("0.04")))
      )
    }
  }

  "The Binance simple earn position decoder" should {
    "read rows and ignore fields it doesn't use" in {
      val response = """{
        "rows": [
          {
            "asset": "USDT",
            "totalAmount": "100.5",
            "collateralAmount": "0",
            "productId": "USDT001",
            "canRedeem": true
          }
        ],
        "total": 1
      }"""

      decode[Saving](response) shouldBe Right(
        Saving(List(PositionAmount("USDT", BigDecimal("100.5"), BigDecimal(0))), 1)
      )
    }
  }
}
