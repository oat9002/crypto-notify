package testutils

import commons.Constant.MessageProvider
import commons.{Configuration, HttpClient, Logger}
import io.circe.parser.decode
import io.circe.{Decoder, Encoder, Json}
import models.configuration.*
import services.notification.NotificationService

import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.Future
import scala.jdk.CollectionConverters.*

final case class Request(url: String, headers: Map[String, String]) {
  def query: Map[String, String] =
    url
      .split('?')
      .lift(1)
      .toList
      .flatMap(_.split('&'))
      .map(_.split("=", 2))
      .collect { case Array(k, v) => k -> v }
      .toMap
}

final case class PostRequest(url: String, body: Json, headers: Map[String, String])

/** Answers GET and POST requests with the JSON (Right) or error (Left) that `respond` and
  * `respondPost` return. The JSON goes through the real circe decoder, the way HttpClientImpl
  * decodes responses.
  */
class StubHttpClient(
    respond: String => Either[String, String],
    respondPost: String => Either[String, String] = url => Left(s"unexpected POST $url")
) extends HttpClient {
  private val received = ConcurrentLinkedQueue[Request]()
  private val receivedPosts = ConcurrentLinkedQueue[PostRequest]()

  def requests: List[Request] = received.asScala.toList
  def posts: List[PostRequest] = receivedPosts.asScala.toList

  def get[Res](url: String, header: Map[String, String])(using
      decoder: Decoder[Res]
  ): Future[Either[String, Res]] = {
    received.add(Request(url, header))
    Future.successful(respond(url).flatMap(decode[Res](_).left.map(_.getMessage)))
  }

  def post[Req, Res](url: String, request: Req, header: Map[String, String])(using
      encoder: Encoder[Req],
      decoder: Decoder[Res]
  ): Future[Either[String, Res]] = {
    receivedPosts.add(PostRequest(url, encoder(request), header))
    Future.successful(respondPost(url).flatMap(decode[Res](_).left.map(_.getMessage)))
  }

  def postFormData[Res](url: String, request: Map[String, String], header: Map[String, String])(
      using decoder: Decoder[Res]
  ): Future[Either[String, Res]] = Future.failed(UnsupportedOperationException("postFormData"))
}

/** Collects what Logger sends to the notification channel, e.g. "[Error] - ...". */
class RecordingNotificationService(
    result: String => Future[Boolean] = _ => Future.successful(true)
) extends NotificationService {
  private val received = ConcurrentLinkedQueue[String]()

  def messages: List[String] = received.asScala.toList
  def errors: List[String] = messages.filter(_.startsWith("[Error]"))
  def warnings: List[String] = messages.filter(_.startsWith("[Warn]"))

  def getProvider: MessageProvider = MessageProvider.Telegram
  def notify(message: String): Future[Boolean] = {
    received.add(message)
    result(message)
  }
}

object TestConfiguration {
  def apply(
      apiKey: String = "app-api-key",
      satang: SatangConfig = SatangConfig("satang-key", "satang-secret", "1"),
      telegram: Option[TelegramConfig] = None,
      binance: Option[BinanceConfig] = None,
      etherScan: Option[EtherScanConfig] = None,
      mackerel: Option[MackerelConfig] = None,
      terra: Option[TerraConfig] = None,
      bitcoin: Option[BitcoinConfig] = None,
      schedules: Map[String, Schedule] = Map.empty
  ): Configuration = new Configuration {
    lazy val appConfig: AppConfig = AppConfig(8080, Mode.development, false, apiKey)
    lazy val telegramConfig: Option[TelegramConfig] = telegram
    lazy val satangConfig: SatangConfig = satang
    lazy val pekkoConfig: PekkoConfig = PekkoConfig(Quartz("Asia/Bangkok", schedules))
    lazy val etherScanConfig: Option[EtherScanConfig] = etherScan
    lazy val mackerelConfig: Option[MackerelConfig] = mackerel
    lazy val binanceConfig: Option[BinanceConfig] = binance
    lazy val terraConfig: Option[TerraConfig] = terra
    lazy val bitcoinConfig: Option[BitcoinConfig] = bitcoin
  }
}

object TestLogger {
  def apply(notifications: RecordingNotificationService): Logger =
    Logger(using notifications)
}
