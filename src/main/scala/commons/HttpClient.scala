package commons

import org.apache.pekko.actor.typed.ActorSystem
import io.circe.*
import sttp.*
import sttp.client3.*
import sttp.client3.circe.asJson
import sttp.client3.pekkohttp.PekkoHttpBackend
import sttp.model.StatusCode

import scala.concurrent.duration.{DurationInt, FiniteDuration}
import scala.concurrent.{ExecutionContext, Future}

trait HttpClient {
  def get[Res](url: String, header: Map[String, String] = Map())(using
      decoder: Decoder[Res]
  ): Future[Either[String, Res]]
  def post[Req, Res](
      url: String,
      request: Req,
      header: Map[String, String] = Map()
  )(using
      encoder: Encoder[Req],
      decoder: Decoder[Res]
  ): Future[Either[String, Res]]
  def postFormData[Res](
      url: String,
      request: Map[String, String],
      header: Map[String, String] = Map()
  )(using
      decoder: Decoder[Res]
  ): Future[Either[String, Res]]
}

class HttpClientImpl(
    backendOverride: Option[SttpBackend[Future, Any]] = None,
    retryDelay: FiniteDuration = 1.second
)(using
    system: ActorSystem[Nothing],
    ec: ExecutionContext
) extends HttpClient {
  val backend: SttpBackend[Future, Any] =
    backendOverride.getOrElse(PekkoHttpBackend.usingActorSystem(system.classicSystem))
  override def get[Res](url: String, header: Map[String, String])(using
      decoder: Decoder[Res]
  ): Future[Either[String, Res]] = {

    val response = retryHttpCall(
      basicRequest
        .contentType("application/json")
        .headers(header)
        .get(uri"$url")
        .response(asJson[Res])
        .send(backend)
    )

    toEither(response)
  }

  override def post[Req, Res](
      url: String,
      request: Req,
      header: Map[String, String] = Map()
  )(using
      encoder: Encoder[Req],
      decoder: Decoder[Res]
  ): Future[Either[String, Res]] = {

    val response = retryHttpCall(
      basicRequest
        .contentType("application/json")
        .body(encoder(request).spaces2)
        .headers(header)
        .post(uri"$url")
        .response(asJson[Res])
        .send(backend)
    )

    toEither(response)
  }

  override def postFormData[Res](
      url: String,
      request: Map[String, String],
      header: Map[String, String] = Map()
  )(using
      decoder: Decoder[Res]
  ): Future[Either[String, Res]] = {

    val body = request.map(x => multipart(x._1, x._2)).to(Seq)
    val response = retryHttpCall(
      basicRequest
        .multipartBody(body)
        .headers(header)
        .post(uri"$url")
        .response(asJson[Res])
        .send(backend)
    )

    toEither(response)
  }

  // A request that never got a response (connection refused, timeout, DNS) fails the Future;
  // turn it into Left like any other error so callers only have to handle Either.
  private def toEither[Res](
      response: Future[Response[Either[ResponseException[String, Error], Res]]]
  ): Future[Either[String, Res]] =
    response
      .map(_.body.left.map(_.getMessage))
      .recover { case ex: Exception =>
        val cause = Option(ex.getCause).map(c => s" (${c.getMessage})").getOrElse("")
        Left(s"${ex.getClass.getSimpleName}: ${ex.getMessage}$cause")
      }

  private def retryHttpCall[Res](
      f: => Future[Response[Either[ResponseException[String, Error], Res]]]
  ): Future[Response[Either[ResponseException[String, Error], Res]]] = {
    val successPolicy = (res: Response[Either[ResponseException[String, Error], Res]]) =>
      res.code match
        case StatusCode.Ok           => true
        case StatusCode.BadRequest   => true
        case StatusCode.Unauthorized => true
        case StatusCode.Forbidden    => true
        case StatusCode.NotFound     => true
        case _                       => false

    given retry.Success[Response[Either[ResponseException[String, Error], Res]]] =
      retry.Success[Response[Either[ResponseException[String, Error], Res]]](successPolicy)

    retry.Backoff(3, retryDelay).apply(f)
  }
}
