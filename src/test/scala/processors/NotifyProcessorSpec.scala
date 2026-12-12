package processors

import commons.Constant.MessageProvider
import commons.{Configuration, Logger}
import models.configuration.{BitcoinConfig, EtherScanConfig, SatangConfig, TerraConfig}
import services.notification.NotificationService
import services.user.UserService
import testutils.*

import java.util.concurrent.atomic.AtomicReference
import scala.concurrent.Future

class NotifyProcessorSpec extends ServiceSpec {
  private final case class BalanceRequest(
      userId: String,
      bscAddress: Option[String],
      terraAddress: Option[String],
      bitcoinAddress: Option[List[String]],
      messageProvider: MessageProvider
  )

  private class StubUserService(result: => Future[Option[String]]) extends UserService {
    val lastRequest = AtomicReference[Option[BalanceRequest]](None)

    def getBalanceMessage(
        userId: String,
        bscAddress: Option[String],
        terraAddress: Option[String],
        bitcoinAddress: Option[List[String]],
        messageProvider: MessageProvider
    ): Future[Option[String]] = {
      lastRequest.set(
        Some(BalanceRequest(userId, bscAddress, terraAddress, bitcoinAddress, messageProvider))
      )
      result
    }
  }

  private val fullConfiguration = TestConfiguration(
    satang = SatangConfig("key", "secret", "user-42"),
    etherScan = Some(EtherScanConfig("etherscan-key", "0xabc")),
    terra = Some(TerraConfig("terra1abc")),
    bitcoin = Some(BitcoinConfig(List("bc1abc", "bc1def")))
  )

  private def processor(
      userService: UserService,
      notifications: RecordingNotificationService,
      configuration: Configuration = fullConfiguration
  ): NotifyProcessor = {
    given Configuration = configuration
    given UserService = userService
    given NotificationService = notifications
    given Logger = TestLogger(notifications)

    NotifyProcessorImpl()
  }

  "run" should {
    "ask for the balance with the configured Satang user, Terra and Bitcoin addresses" in {
      val userService = StubUserService(Future.successful(Some("balance")))

      processor(userService, RecordingNotificationService()).run().futureValue

      userService.lastRequest.get shouldBe Some(
        BalanceRequest(
          "user-42",
          None,
          Some("terra1abc"),
          Some(List("bc1abc", "bc1def")),
          MessageProvider.Telegram
        )
      )
    }

    "not pass the BSC address, even when EtherScan is configured" in {
      val userService = StubUserService(Future.successful(Some("balance")))

      processor(userService, RecordingNotificationService()).run().futureValue

      userService.lastRequest.get.flatMap(_.bscAddress) shouldBe None
    }

    "pass no Terra or Bitcoin address when they aren't configured" in {
      val userService = StubUserService(Future.successful(Some("balance")))

      processor(userService, RecordingNotificationService(), TestConfiguration()).run().futureValue

      userService.lastRequest.get.map(r => (r.terraAddress, r.bitcoinAddress)) shouldBe
        Some((None, None))
    }

    "send the balance message and return true when it is delivered" in {
      val notifications = RecordingNotificationService()

      processor(StubUserService(Future.successful(Some("balance"))), notifications)
        .run()
        .futureValue shouldBe true
      notifications.messages shouldBe List("balance")
    }

    "return false when the message isn't delivered" in {
      val notifications = RecordingNotificationService(_ => Future.successful(false))

      processor(StubUserService(Future.successful(Some("balance"))), notifications)
        .run()
        .futureValue shouldBe false
    }

    "report an error and return false when there is no message to send" in {
      val notifications = RecordingNotificationService()

      processor(StubUserService(Future.successful(None)), notifications)
        .run()
        .futureValue shouldBe false
      notifications.messages.loneElement should startWith("[Error]")
    }

    "report an error and return false when getting the balance fails" in {
      val notifications = RecordingNotificationService()

      processor(StubUserService(Future.failed(RuntimeException("boom"))), notifications)
        .run()
        .futureValue shouldBe false
      notifications.errors should have size 1
    }

    "return false when sending the message fails" in {
      val notifications = RecordingNotificationService(_ => Future.failed(RuntimeException("down")))

      processor(StubUserService(Future.successful(Some("balance"))), notifications)
        .run()
        .futureValue shouldBe false
    }
  }
}
