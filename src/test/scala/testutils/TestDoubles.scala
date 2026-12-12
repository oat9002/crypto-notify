package testutils

import commons.Constant.MessageProvider
import commons.{Configuration, HttpClient, Logger}
import io.circe.parser.decode
import io.circe.{Decoder, Encoder}
import models.configuration.*
import services.notification.NotificationService

import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.Future
import scala.jdk.CollectionConverters.*

/** A GET request the stub HTTP client received. */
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

/** Answers GET requests with the JSON (Right) or error (Left) that `respond` returns for the URL.
  * The JSON goes through the real circe decoder, the way HttpClientImpl decodes responses.
  */
class StubHttpClient(respond: String => Either[String, String]) extends HttpClient {
  private val received = ConcurrentLinkedQueue[Request]()

  def requests: List[Request] = received.asScala.toList

  def get[Res](url: String, header: Map[String, String])(using
      decoder: Decoder[Res]
  ): Future[Either[String, Res]] = {
    received.add(Request(url, header))
    Future.successful(respond(url).flatMap(decode[Res](_).left.map(_.getMessage)))
  }

  def post[Req, Res](url: String, request: Req, header: Map[String, String])(using
      encoder: Encoder[Req],
      decoder: Decoder[Res]
  ): Future[Either[String, Res]] = Future.failed(UnsupportedOperationException("post"))

  def postFormData[Res](url: String, request: Map[String, String], header: Map[String, String])(
      using decoder: Decoder[Res]
  ): Future[Either[String, Res]] = Future.failed(UnsupportedOperationException("postFormData"))
}

/** Collects what Logger sends to the notification channel, e.g. "[Error] - ...". */
class RecordingNotificationService extends NotificationService {
  private val received = ConcurrentLinkedQueue[String]()

  def messages: List[String] = received.asScala.toList
  def errors: List[String] = messages.filter(_.startsWith("[Error]"))
  def warnings: List[String] = messages.filter(_.startsWith("[Warn]"))

  def getProvider: MessageProvider = MessageProvider.Telegram
  def notify(message: String): Future[Boolean] = {
    received.add(message)
    Future.successful(true)
  }
}

object TestConfiguration {
  def apply(
      apiKey: String = "app-api-key",
      satang: SatangConfig = SatangConfig("satang-key", "satang-secret", "1"),
      binance: Option[BinanceConfig] = None,
      etherScan: Option[EtherScanConfig] = None
  ): Configuration = new Configuration {
    lazy val appConfig: AppConfig = AppConfig(8080, Mode.development, false, apiKey)
    lazy val telegramConfig: Option[TelegramConfig] = None
    lazy val satangConfig: SatangConfig = satang
    lazy val pekkoConfig: PekkoConfig = PekkoConfig(Quartz("Asia/Bangkok", Map.empty))
    lazy val etherScanConfig: Option[EtherScanConfig] = etherScan
    lazy val mackerelConfig: Option[MackerelConfig] = None
    lazy val binanceConfig: Option[BinanceConfig] = binance
    lazy val terraConfig: Option[TerraConfig] = None
    lazy val bitcoinConfig: Option[BitcoinConfig] = None
  }
}

/** Builds a Logger that reports to the given RecordingNotificationService. */
object TestLogger {
  def apply(notifications: RecordingNotificationService): Logger =
    Logger(using notifications)
}
