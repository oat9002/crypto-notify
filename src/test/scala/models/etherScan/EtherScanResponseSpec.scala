package models.etherScan

import io.circe.parser.decode
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class EtherScanResponseSpec extends AnyWordSpec with Matchers {
  "The EtherScan response decoder" should {
    "read a successful balance response with status sent as a string" in {
      val response = """{"status":"1","message":"OK","result":"1500000000000000000"}"""

      decode[EtherScanResponse](response) shouldBe Right(
        EtherScanResponse(1, "OK", "1500000000000000000")
      )
    }

    "read an error response" in {
      val response = """{"status":"0","message":"NOTOK","result":"Invalid API Key"}"""

      decode[EtherScanResponse](response) shouldBe Right(
        EtherScanResponse(0, "NOTOK", "Invalid API Key")
      )
    }
  }
}
