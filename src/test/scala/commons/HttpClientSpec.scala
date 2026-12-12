package commons

import io.circe.parser.parse
import models.mackerel.{MackerelRequest, MackerelResponse}
import sttp.client3.testing.SttpBackendStub
import sttp.client3.{MultipartBody, Request, Response, StringBody}
import sttp.model.StatusCode
import testutils.ServiceSpec

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import scala.concurrent.Future
import scala.concurrent.duration.DurationInt
import scala.jdk.CollectionConverters.*

class HttpClientSpec extends ServiceSpec {
  private val url = "https://api.example.com/resource"

  /** A client whose backend answers the n-th request (from 0) with `respond(n)`. */
  private def client(respond: Int => Future[Response[String]]) = {
    val attempts = AtomicInteger(0)
    val requests = ConcurrentLinkedQueue[Request[?, ?]]()
    val backend = SttpBackendStub.asynchronousFuture.whenAnyRequest.thenRespondF { request =>
      requests.add(request)
      respond(attempts.getAndIncrement())
    }

    (HttpClientImpl(Some(backend), retryDelay = 10.millis), attempts, requests)
  }

  private def respond(body: String, code: StatusCode = StatusCode.Ok) =
    Future.successful(Response(body, code))

  "get" should {
    "send the headers and decode a 200 response" in {
      val (http, attempts, requests) = client(_ => respond("""{"success": true}"""))

      http.get[MackerelResponse](url, Map("X-Api-Key" -> "key")).futureValue shouldBe
        Right(MackerelResponse(true))

      val request = requests.asScala.loneElement
      request.method.method shouldBe "GET"
      request.uri.toString shouldBe url
      request.header("X-Api-Key") shouldBe Some("key")
      attempts.get shouldBe 1
    }

    "keep query parameters that are already URL-encoded" in {
      val (http, _, requests) = client(_ => respond("""{"success": true}"""))

      http
        .get[MackerelResponse](s"$url?text=%E0%B8%9A%E0%B8%B2%E0%B8%97+%26+%3Cb%3E&x=1")
        .futureValue

      val uri = requests.asScala.loneElement.uri
      uri.paramsMap shouldBe Map("text" -> "บาท & <b>", "x" -> "1")
    }

    "return Left without retrying when the body doesn't match the model" in {
      val (http, attempts, _) = client(_ => respond("""{"unexpected": 1}"""))

      http.get[MackerelResponse](url).futureValue.isLeft shouldBe true
      attempts.get shouldBe 1
    }

    "not retry client errors" in {
      for (
        code <- List(
          StatusCode.BadRequest,
          StatusCode.Unauthorized,
          StatusCode.Forbidden,
          StatusCode.NotFound
        )
      ) {
        val (http, attempts, _) = client(_ => respond("""{"error": "no"}""", code))

        http
          .get[MackerelResponse](url)
          .futureValue
          .left
          .map(_.contains(code.code.toString)) shouldBe
          Left(true)
        attempts.get shouldBe 1
      }
    }

    "retry a server error and return the response that succeeds" in {
      val (http, attempts, _) = client {
        case 0 => respond("down", StatusCode.ServiceUnavailable)
        case _ => respond("""{"success": true}""")
      }

      http.get[MackerelResponse](url).futureValue shouldBe Right(MackerelResponse(true))
      attempts.get shouldBe 2
    }

    "retry rate limiting 3 times, then return Left" in {
      val (http, attempts, _) = client(_ => respond("slow down", StatusCode.TooManyRequests))

      http.get[MackerelResponse](url).futureValue.isLeft shouldBe true
      attempts.get shouldBe 4
    }

    "retry a connection failure 3 times, then return Left instead of failing" in {
      val (http, attempts, _) =
        client(_ => Future.failed(java.net.ConnectException("Connection refused")))

      val result = http.get[MackerelResponse](url).futureValue

      result.left.map(_.contains("Connection refused")) shouldBe Left(true)
      attempts.get shouldBe 4
    }
  }

  "post" should {
    "send the request as JSON and decode the response" in {
      val (http, _, requests) = client(_ => respond("""{"success": true}"""))

      http
        .post[List[MackerelRequest], MackerelResponse](
          url,
          List(MackerelRequest("metric", 1700000000L, 1)),
          Map("X-Api-Key" -> "key")
        )
        .futureValue shouldBe Right(MackerelResponse(true))

      val request = requests.asScala.loneElement
      request.method.method shouldBe "POST"
      request.header("X-Api-Key") shouldBe Some("key")
      request.header("Content-Type").map(_.toLowerCase) shouldBe Some("application/json")
      request.body match {
        case StringBody(body, _, _) =>
          parse(body) shouldBe parse("""[{"name":"metric","time":1700000000,"value":1}]""")
        case other => fail(s"expected a JSON string body, got $other")
      }
    }
  }

  "a connection failure" should {
    "return Left from post and postFormData too" in {
      val (http, _, _) = client(_ => Future.failed(java.net.ConnectException("Connection refused")))

      http
        .post[List[MackerelRequest], MackerelResponse](url, Nil)
        .futureValue
        .isLeft shouldBe true
      http.postFormData[MackerelResponse](url, Map("a" -> "b")).futureValue.isLeft shouldBe true
    }
  }

  "postFormData" should {
    "send each field as a multipart part" in {
      val (http, _, requests) = client(_ => respond("""{"success": true}"""))

      http
        .postFormData[MackerelResponse](url, Map("chat_id" -> "1", "text" -> "hi"))
        .futureValue shouldBe Right(MackerelResponse(true))

      requests.asScala.loneElement.body match {
        case MultipartBody(parts) => parts.map(_.name).toSet shouldBe Set("chat_id", "text")
        case other                => fail(s"expected a multipart body, got $other")
      }
    }
  }
}
