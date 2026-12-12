package models.bitcoin

import io.circe.parser.decode
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class UtxoSpec extends AnyWordSpec with Matchers {
  "The Blockstream UTXO decoder" should {
    "read confirmed UTXOs with snake_case status fields" in {
      val response = """[{
        "txid": "abc123",
        "vout": 1,
        "status": {
          "confirmed": true,
          "block_height": 800000,
          "block_hash": "000000000000000000012345",
          "block_time": 1700000000
        },
        "value": 800000
      }]"""

      decode[List[Utxo]](response) shouldBe Right(
        List(
          Utxo("abc123", 1, Status(true, 800000, "000000000000000000012345", 1700000000), 800000)
        )
      )
    }
  }
}
