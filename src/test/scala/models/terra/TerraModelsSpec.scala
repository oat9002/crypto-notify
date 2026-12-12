package models.terra

import io.circe.parser.decode
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class TerraModelsSpec extends AnyWordSpec with Matchers {
  "The Terra bank balance decoder" should {
    "read raw amounts sent as strings and ignore pagination" in {
      val response = """{
        "balances": [
          {"denom": "uluna", "amount": "1234567"},
          {"denom": "uusd", "amount": "1"}
        ],
        "pagination": {"next_key": null, "total": "2"}
      }"""

      decode[RawWallet](response) shouldBe Right(
        RawWallet(List(RawBalance("uluna", 1234567L), RawBalance("uusd", 1L)))
      )
    }
  }

  "The contract query result decoder" should {
    "read the payload under data" in {
      val response = """{"data": {"exchange_rate": "1.25", "aterra_supply": "1000"}}"""

      decode[QueryResult[ExchangeRate]](response) shouldBe Right(
        QueryResult(ExchangeRate(BigDecimal("1.25"), "1000"))
      )
    }
  }
}
