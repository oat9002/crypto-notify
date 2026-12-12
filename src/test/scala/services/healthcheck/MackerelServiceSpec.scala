package services.healthcheck

import commons.{Configuration, HttpClient, Logger}
import io.circe.Json
import models.configuration.MackerelConfig
import models.mackerel.MackerelRequest
import testutils.*

class MackerelServiceSpec extends ServiceSpec {
  private val metrics = List(MackerelRequest("healthCheck", 1700000000L, 1))

  private def mackerelService(
      respond: String => Either[String, String],
      notifications: RecordingNotificationService = RecordingNotificationService()
  ): (MackerelService, StubHttpClient) = {
    val http = StubHttpClient(url => Left(s"unexpected GET $url"), respond)
    given HttpClient = http
    given Logger = TestLogger(notifications)
    given Configuration = TestConfiguration(
      mackerel = Some(MackerelConfig(enabled = true, "mackerel-key", "crypto-notify"))
    )

    (MackerelServiceImpl(), http)
  }

  "sendMeasurement" should {
    "POST the metrics to the service's tsdb endpoint with the API key" in {
      val (service, http) = mackerelService(_ => Right("""{"success": true}"""))

      service.sendMeasurement(metrics).futureValue shouldBe true

      val request = http.posts.loneElement
      request.url shouldBe "https://api.mackerelio.com/api/v0/services/crypto-notify/tsdb"
      request.headers shouldBe Map("X-Api-Key" -> "mackerel-key")
      request.body shouldBe Json.arr(
        Json.obj(
          "name" -> Json.fromString("healthCheck"),
          "time" -> Json.fromLong(1700000000L),
          "value" -> Json.fromInt(1)
        )
      )
    }

    "return false when Mackerel answers success: false" in {
      val (service, _) = mackerelService(_ => Right("""{"success": false}"""))

      service.sendMeasurement(metrics).futureValue shouldBe false
    }

    "return false and report the error with the metrics when the request fails" in {
      val notifications = RecordingNotificationService()
      val (service, _) = mackerelService(_ => Left("401 Unauthorized"), notifications)

      service.sendMeasurement(metrics).futureValue shouldBe false
      notifications.errors.loneElement should (include("401 Unauthorized") and include(
        "healthCheck"
      ))
    }
  }
}
