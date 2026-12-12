package processors

import commons.{Configuration, HttpClient}
import models.mackerel.MackerelRequest
import services.healthcheck.MackerelService
import testutils.*

import java.time.Instant
import java.util.concurrent.atomic.AtomicReference
import scala.concurrent.Future

class HealthCheckProcessorSpec extends ServiceSpec {
  private class StubMackerelService(result: Boolean) extends MackerelService {
    val sent = AtomicReference[List[MackerelRequest]](Nil)

    def sendMeasurement(request: List[MackerelRequest]): Future[Boolean] = {
      sent.set(request)
      Future.successful(result)
    }
  }

  private def processor(mackerel: MackerelService): HealthCheckProcessor = {
    given Configuration = TestConfiguration()
    given HttpClient = StubHttpClient(url => Left(s"unexpected GET $url"))
    given MackerelService = mackerel

    HealthCheckProcessorImpl()
  }

  "run" should {
    "send one healthCheck metric with value 1, stamped now" in {
      val mackerel = StubMackerelService(result = true)
      val before = Instant.now().getEpochSecond

      processor(mackerel).run().futureValue shouldBe true

      val metric = mackerel.sent.get.loneElement
      metric.name shouldBe "healthCheck"
      metric.value shouldBe 1
      metric.time should (be >= before and be <= Instant.now().getEpochSecond)
    }

    "return false when Mackerel doesn't accept the metric" in {
      processor(StubMackerelService(result = false)).run().futureValue shouldBe false
    }
  }
}
