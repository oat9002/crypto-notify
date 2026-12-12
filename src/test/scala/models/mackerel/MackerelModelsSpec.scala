package models.mackerel

import io.circe.parser.decode
import io.circe.syntax.*
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.time.Instant

class MackerelModelsSpec extends AnyWordSpec with Matchers {
  "MackerelRequest" should {
    "stamp the current Unix time in seconds" in {
      val before = Instant.now().getEpochSecond
      val request = MackerelRequest("crypto-notify.health", 1)
      val after = Instant.now().getEpochSecond

      request.name shouldBe "crypto-notify.health"
      request.value shouldBe 1
      request.time should (be >= before and be <= after)
    }

    "encode to the metric JSON Mackerel expects" in {
      MackerelRequest("metric", 1700000000L, 1).asJson.noSpaces shouldBe
        """{"name":"metric","time":1700000000,"value":1}"""
    }
  }

  "The Mackerel response decoder" should {
    "read success" in {
      decode[MackerelResponse]("""{"success":true}""") shouldBe Right(MackerelResponse(true))
    }
  }
}
