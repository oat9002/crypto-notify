package services.crypto

import commons.Constant.MessageProvider
import commons.{Configuration, HttpClient, Logger}
import io.circe.{Decoder, Encoder}
import io.circe.parser.decode
import org.apache.pekko.actor.testkit.typed.scaladsl.ActorTestKit
import org.apache.pekko.actor.typed.ActorSystem
import org.scalatest.BeforeAndAfterAll
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.time.{Seconds, Span}
import org.scalatest.wordspec.AnyWordSpec
import services.notification.NotificationService

import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.{ExecutionContext, Future}
import scala.jdk.CollectionConverters.*

class BitcoinServiceSpec
    extends AnyWordSpec
    with Matchers
    with ScalaFutures
    with BeforeAndAfterAll {
  private val testKit = ActorTestKit()
  private given ActorSystem[Nothing] = testKit.system
  private given ExecutionContext = testKit.system.executionContext
  override given patienceConfig: PatienceConfig = PatienceConfig(timeout = Span(5, Seconds))

  override def afterAll(): Unit = testKit.shutdownTestKit()

  private val confirmed = """{
    "confirmed": true,
    "block_height": 800000,
    "block_hash": "000000000000000000012345",
    "block_time": 1700000000
  }"""
  private val unconfirmed = """{"confirmed": false}"""

  private def utxo(txid: String, status: String, value: Long) =
    s"""{"txid": "$txid", "vout": 0, "status": $status, "value": $value}"""

  /** Builds a BitcoinService whose HTTP client answers each address with the given JSON. */
  private def bitcoinService(
      responses: Map[String, String],
      errors: ConcurrentLinkedQueue[String] = ConcurrentLinkedQueue()
  ): BitcoinService = {
    given HttpClient = new HttpClient {
      def get[Res](url: String, header: Map[String, String])(using
          decoder: Decoder[Res]
      ): Future[Either[String, Res]] = {
        val address = url.stripSuffix("/utxo").split('/').last
        Future.successful(
          responses
            .get(address)
            .toRight(s"no response for $address")
            .flatMap(decode[Res](_).left.map(_.getMessage))
        )
      }
      def post[Req, Res](url: String, request: Req, header: Map[String, String])(using
          encoder: Encoder[Req],
          decoder: Decoder[Res]
      ): Future[Either[String, Res]] = Future.failed(UnsupportedOperationException())
      def postFormData[Res](url: String, request: Map[String, String], header: Map[String, String])(
          using decoder: Decoder[Res]
      ): Future[Either[String, Res]] = Future.failed(UnsupportedOperationException())
    }
    given NotificationService = new NotificationService {
      def getProvider: MessageProvider = MessageProvider.Telegram
      def notify(message: String): Future[Boolean] = {
        errors.add(message)
        Future.successful(true)
      }
    }
    given Logger = Logger()
    given Configuration = null // BitcoinServiceImpl does not read configuration

    BitcoinServiceImpl()
  }

  "getBitcoinBalance" should {
    "count unconfirmed UTXOs together with confirmed ones" in {
      val errors = ConcurrentLinkedQueue[String]()
      val service = bitcoinService(
        Map(
          "bc1abc" -> s"[${utxo("a", confirmed, 500000)}, ${utxo("b", unconfirmed, 300000)}]"
        ),
        errors
      )

      service.getBitcoinBalance(List("bc1abc")).futureValue shouldBe Some(BigDecimal("0.008"))
      errors.asScala shouldBe empty
    }

    "add up the UTXOs of every address" in {
      val service = bitcoinService(
        Map(
          "bc1abc" -> s"[${utxo("a", confirmed, 100000000)}]",
          "bc1def" -> s"[${utxo("b", unconfirmed, 50000000)}, ${utxo("c", confirmed, 25000000)}]"
        )
      )

      service.getBitcoinBalance(List("bc1abc", "bc1def")).futureValue shouldBe
        Some(BigDecimal("1.75"))
    }

    "return zero for an address with no UTXOs" in {
      val service = bitcoinService(Map("bc1abc" -> "[]"))

      service.getBitcoinBalance(List("bc1abc")).futureValue shouldBe Some(BigDecimal(0))
    }

    "skip an address whose request fails, report it, and keep the others" in {
      val errors = ConcurrentLinkedQueue[String]()
      val service = bitcoinService(Map("bc1abc" -> s"[${utxo("a", confirmed, 100000)}]"), errors)

      service.getBitcoinBalance(List("bc1abc", "bc1missing")).futureValue shouldBe
        Some(BigDecimal("0.001"))
      errors.asScala.toList.map(_.contains("bc1missing")) shouldBe List(true)
    }
  }
}
