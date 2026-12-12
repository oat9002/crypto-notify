package controllers

import commons.Configuration
import models.configuration.*
import org.apache.pekko.actor.typed.scaladsl.adapter.*
import org.apache.pekko.http.scaladsl.model.StatusCodes
import org.apache.pekko.http.scaladsl.model.headers.RawHeader
import org.apache.pekko.http.scaladsl.server.Route
import org.apache.pekko.http.scaladsl.testkit.ScalatestRouteTest
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import processors.NotifyProcessor

import java.util.concurrent.atomic.AtomicInteger
import scala.concurrent.Future

class NotifyControllerSpec extends AnyWordSpec with Matchers with ScalatestRouteTest {
  private val validKey = "secret-key"

  private val configuration: Configuration = new Configuration {
    lazy val appConfig: AppConfig = AppConfig(8080, Mode.development, false, validKey)
    lazy val telegramConfig: Option[TelegramConfig] = None
    lazy val satangConfig: SatangConfig = SatangConfig("key", "secret", "1")
    lazy val pekkoConfig: PekkoConfig = PekkoConfig(Quartz("Asia/Bangkok", Map.empty))
    lazy val etherScanConfig: Option[EtherScanConfig] = None
    lazy val mackerelConfig: Option[MackerelConfig] = None
    lazy val binanceConfig: Option[BinanceConfig] = None
    lazy val terraConfig: Option[TerraConfig] = None
    lazy val bitcoinConfig: Option[BitcoinConfig] = None
  }

  private class StubProcessor(result: => Future[Boolean]) extends NotifyProcessor {
    val calls = AtomicInteger(0)
    def run(): Future[Boolean] = {
      calls.incrementAndGet()
      result
    }
  }

  private def routeFor(processor: NotifyProcessor): Route =
    Route.seal(
      NotifyController(using processor, configuration)(using system.toTyped, executor).route
    )

  "GET /notify" should {
    "run the notify processor and return its result when the apiKey matches" in {
      val processor = StubProcessor(Future.successful(true))

      Get("/notify") ~> RawHeader("apiKey", validKey) ~> routeFor(processor) ~> check {
        status shouldBe StatusCodes.OK
        responseAs[String] shouldBe """{"isSuccess":true}"""
      }
      processor.calls.get shouldBe 1
    }

    "return isSuccess false when the processor reports failure" in {
      Get("/notify") ~> RawHeader("apiKey", validKey) ~> routeFor(
        StubProcessor(Future.successful(false))
      ) ~> check {
        status shouldBe StatusCodes.OK
        responseAs[String] shouldBe """{"isSuccess":false}"""
      }
    }

    "return 500 with the error message when the processor fails" in {
      Get("/notify") ~> RawHeader("apiKey", validKey) ~> routeFor(
        StubProcessor(Future.failed(RuntimeException("boom")))
      ) ~> check {
        status shouldBe StatusCodes.InternalServerError
        responseAs[String] should include("boom")
      }
    }

    "return 401 and not run the processor when the apiKey is wrong" in {
      val processor = StubProcessor(Future.successful(true))

      Get("/notify") ~> RawHeader("apiKey", "wrong-key") ~> routeFor(processor) ~> check {
        status shouldBe StatusCodes.Unauthorized
        responseAs[String] shouldBe "apiKey is invalid"
      }
      processor.calls.get shouldBe 0
    }

    "reject a key that is only a prefix of the real one" in {
      Get("/notify") ~> RawHeader("apiKey", validKey.take(3)) ~> routeFor(
        StubProcessor(Future.successful(true))
      ) ~> check {
        status shouldBe StatusCodes.Unauthorized
      }
    }

    "return 400 and not run the processor when the apiKey header is missing" in {
      val processor = StubProcessor(Future.successful(true))

      Get("/notify") ~> routeFor(processor) ~> check {
        status shouldBe StatusCodes.BadRequest
      }
      processor.calls.get shouldBe 0
    }

    "not accept other methods" in {
      Post("/notify") ~> RawHeader("apiKey", validKey) ~> routeFor(
        StubProcessor(Future.successful(true))
      ) ~> check {
        status shouldBe StatusCodes.MethodNotAllowed
      }
    }
  }

  "GET /healthCheck" should {
    "answer alive without an apiKey" in {
      val route = Route.seal(HealthCheckController()(using system.toTyped, executor).route)

      Get("/healthCheck") ~> route ~> check {
        status shouldBe StatusCodes.OK
        responseAs[String] shouldBe "alive"
      }
    }
  }
}
