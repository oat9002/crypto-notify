package services.user

import commons.Constant.MessageProvider
import models.CryptoBalance
import models.binance.{Coin, Saving, Ticker as BinanceTicker}
import models.satang.{Ticker as SatangTicker, User, Wallet}
import models.terra.Wallet as TerraWallet
import models.bitcoin.Utxo
import org.apache.pekko.actor.testkit.typed.scaladsl.ActorTestKit
import org.apache.pekko.actor.typed.ActorSystem
import org.scalatest.BeforeAndAfterAll
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.time.{Seconds, Span}
import org.scalatest.wordspec.AnyWordSpec
import services.crypto.*
import services.crypto.contracts.PancakeService

import scala.concurrent.{ExecutionContext, Future}

class UserServiceSpec extends AnyWordSpec with Matchers with ScalaFutures with BeforeAndAfterAll {
  private val testKit = ActorTestKit()
  private given ActorSystem[Nothing] = testKit.system
  private given ExecutionContext = testKit.system.executionContext
  override given patienceConfig: PatienceConfig = PatienceConfig(timeout = Span(5, Seconds))

  override def afterAll(): Unit = testKit.shutdownTestKit()

  private val gold = "🥇"
  private val silver = "🥈"
  private val bronze = "🥉"
  private val moneyEmoji = "💰"

  private def unexpected(name: String) =
    Future.failed(new IllegalStateException(s"$name should not be called"))

  private def satangTicker(symbol: String, lastPrice: BigDecimal): SatangTicker =
    SatangTicker(0, 0, 0, 0, 0, 0, 0, lastPrice, 0, 0, 0, 0, 0, 0, 0, 0, symbol, 0, 0)

  private def satangUser(wallets: (String, BigDecimal)*): User =
    User(1, "user@example.com", "level_2", wallets.map((k, v) => k -> Wallet(None, v)).toMap)

  /** Builds a UserService whose sources return the given values. */
  private def userService(
      satangUser: Option[User] = None,
      satangPrices: Option[List[SatangTicker]] = None,
      binanceBalances: Option[List[CryptoBalance]] = None,
      binancePrices: Option[List[BinanceTicker]] = None,
      bnb: Option[BigDecimal] = None,
      cake: Option[BigDecimal] = None,
      cakeStake: Option[BigDecimal] = None,
      terra: Option[List[CryptoBalance]] = None,
      bitcoin: Option[BigDecimal] = None
  ): UserService = {
    given SatangService = new SatangService {
      def getUser(userId: String): Future[Option[User]] = Future.successful(satangUser)
      def getCryptoPrice(pair: String): Future[Option[SatangTicker]] = unexpected("getCryptoPrice")
      def getCryptoPrices: Future[Option[List[SatangTicker]]] = Future.successful(satangPrices)
    }
    given BinanceService = new BinanceService {
      def getSaving: Future[Option[Saving]] = unexpected("getSaving")
      def getAccountDetail: Future[Option[List[Coin]]] = unexpected("getAccountDetail")
      def getLatestPrice: Future[Option[List[BinanceTicker]]] = Future.successful(binancePrices)
      def getAllBalance: Future[Option[List[CryptoBalance]]] = Future.successful(binanceBalances)
    }
    given EtherScanService = new EtherScanService {
      def getBnbBalance(address: String): Future[Option[BigDecimal]] = Future.successful(bnb)
      def getTokenBalance(contractAddress: String, address: String): Future[Option[BigDecimal]] =
        Future.successful(cake)
    }
    given PancakeService = (_: String) => Future.successful(cakeStake)
    given TerraService = new TerraService {
      def getWalletBalance(address: String): Future[Option[TerraWallet]] =
        unexpected("getWalletBalance")
      def getAllBalance(address: String): Future[Option[List[CryptoBalance]]] =
        Future.successful(terra)
    }
    given BitcoinService = new BitcoinService {
      def getAllUtxo(address: String): Future[Option[List[Utxo]]] = unexpected("getAllUtxo")
      def getBitcoinBalance(addresses: List[String]): Future[Option[BigDecimal]] =
        Future.successful(bitcoin)
    }

    UserServiceImpl()
  }

  private val terraAddress = Some("terra1abc")
  private val bitcoinAddress = Some(List("bc1abc"))

  private def message(
      service: UserService,
      bscAddress: Option[String] = None,
      terraAddress: Option[String] = terraAddress,
      bitcoinAddress: Option[List[String]] = bitcoinAddress
  ): Option[String] =
    service
      .getBalanceMessage("1", bscAddress, terraAddress, bitcoinAddress, MessageProvider.Telegram)
      .futureValue

  /** The message without its leading blank line and date line, which changes every minute. */
  private def body(service: UserService, bscAddress: Option[String] = None): List[String] = {
    val lines = message(service, bscAddress).get.split("\n", -1).toList

    lines.head shouldBe ""
    lines.drop(2)
  }

  "getBalanceMessage" should {
    "return None when no source has any balance" in {
      message(userService()) shouldBe None
    }

    "return None when every balance is zero" in {
      val service = userService(
        satangUser = Some(satangUser("btc" -> 0)),
        binanceBalances = Some(List(CryptoBalance("eth", 0)))
      )

      message(service) shouldBe None
    }

    "price a coin with the Satang <sym>_thb ticker first" in {
      val service = userService(
        satangUser = Some(satangUser("btc" -> BigDecimal("0.5"))),
        satangPrices = Some(List(satangTicker("btc_thb", 2000000))),
        binancePrices = Some(List(BinanceTicker("BTCUSDT", 1)))
      )

      body(service) shouldBe List(
        "จำนวนเงินทั้งหมด: 1,000,000 บาท",
        s"$gold <b>btc</b>",
        "  |- 0.5 ",
        "  |- 1,000,000 บาท "
      )
    }

    "fall back to Binance <sym>usdt times Satang usdt_thb" in {
      val service = userService(
        binanceBalances = Some(List(CryptoBalance("sol", 2))),
        satangPrices = Some(List(satangTicker("usdt_thb", 35))),
        binancePrices = Some(List(BinanceTicker("SOLUSDT", 100), BinanceTicker("SOLBTC", 1)))
      )

      body(service) should contain("  |- 7,000 บาท ")
    }

    "fall back to Binance <sym>btc times Satang btc_thb" in {
      val service = userService(
        binanceBalances = Some(List(CryptoBalance("abc", 10))),
        satangPrices = Some(List(satangTicker("btc_thb", 2000000))),
        binancePrices = Some(List(BinanceTicker("ABCBTC", BigDecimal("0.0001"))))
      )

      body(service) should contain("  |- 2,000 บาท ")
    }

    "value a coin with no price at 0 baht and still list it" in {
      val service = userService(binanceBalances = Some(List(CryptoBalance("xyz", 3))))

      body(service) shouldBe List(
        "จำนวนเงินทั้งหมด: 0 บาท",
        s"$gold <b>xyz</b>",
        "  |- 3 ",
        "  |- 0 บาท "
      )
    }

    "ignore the Satang luna_thb ticker and use Binance instead" in {
      val service = userService(
        terra = Some(List(CryptoBalance("luna", 4))),
        satangPrices = Some(List(satangTicker("luna_thb", 1000), satangTicker("usdt_thb", 30))),
        binancePrices = Some(List(BinanceTicker("LUNAUSDT", BigDecimal("0.5"))))
      )

      body(service) should contain("  |- 60 บาท ")
    }

    "price wbeth as wbetheth times ethbtc times btc_thb" in {
      val service = userService(
        binanceBalances = Some(List(CryptoBalance("wbeth", 2))),
        satangPrices = Some(List(satangTicker("btc_thb", 2000000), satangTicker("wbeth_thb", 1))),
        binancePrices = Some(
          List(
            BinanceTicker("WBETHETH", BigDecimal("1.05")),
            BinanceTicker("ETHBTC", BigDecimal("0.04"))
          )
        )
      )

      body(service) should contain("  |- 168,000 บาท ")
    }

    "value wbeth at 0 baht when a Binance pair is missing" in {
      val service = userService(
        binanceBalances = Some(List(CryptoBalance("wbeth", 2))),
        satangPrices = Some(List(satangTicker("btc_thb", 2000000))),
        binancePrices = Some(List(BinanceTicker("ETHBTC", BigDecimal("0.04"))))
      )

      body(service) should contain("  |- 0 บาท ")
    }

    "round each THB value to 2 decimal places, half up" in {
      val service = userService(
        binanceBalances = Some(List(CryptoBalance("abc", 1))),
        satangPrices = Some(List(satangTicker("abc_thb", BigDecimal("10.005"))))
      )

      body(service) should contain("  |- 10.01 บาท ")
    }

    "add up the same coin across Satang, Binance, Terra and the external wallets" in {
      val service = userService(
        satangUser = Some(satangUser("btc" -> 1, "cake" -> 1, "bnb" -> 1, "luna" -> 1)),
        binanceBalances = Some(List(CryptoBalance("btc", 2), CryptoBalance("cake", 2))),
        terra = Some(List(CryptoBalance("luna", 2))),
        bnb = Some(3),
        cake = Some(3),
        cakeStake = Some(4),
        bitcoin = Some(3),
        satangPrices = Some(
          List(
            satangTicker("btc_thb", 1000),
            satangTicker("cake_thb", 100),
            satangTicker("bnb_thb", 10),
            satangTicker("usdt_thb", 1)
          )
        ),
        binancePrices = Some(List(BinanceTicker("LUNAUSDT", 1)))
      )

      body(service, bscAddress = Some("0xabc")) shouldBe List(
        "จำนวนเงินทั้งหมด: 7,043 บาท",
        s"$gold <b>btc</b>",
        "  |- 6 ",
        "  |- 6,000 บาท ",
        s"$silver <b>cake</b>",
        "  |- 10 ",
        "  |- 1,000 บาท ",
        s"$bronze <b>bnb</b>",
        "  |- 4 ",
        "  |- 40 บาท ",
        " <b>luna</b>",
        "  |- 3 ",
        "  |- 3 บาท "
      )
    }

    "only ask the BSC, Terra and Bitcoin sources when their address is given" in {
      val service = userService(
        bnb = Some(5),
        terra = Some(List(CryptoBalance("luna", 5))),
        bitcoin = Some(5),
        satangUser = Some(satangUser("thb" -> 1))
      )
      val withoutAddresses = message(service, None, None, None).get
      val withAddresses = message(service, Some("0xabc"), terraAddress, bitcoinAddress).get

      withoutAddresses should (not include "bnb" and not include "luna" and not include "btc")
      withAddresses should (include("<b>bnb</b>") and include("<b>luna</b>") and include(
        "<b>btc</b>"
      ))
    }

    "show the THB cash balance as a money bag line without a coin amount" in {
      val service = userService(
        satangUser = Some(satangUser("thb" -> BigDecimal("1500.5"), "btc" -> BigDecimal("0.001"))),
        satangPrices = Some(List(satangTicker("btc_thb", 2000000)))
      )

      body(service) shouldBe List(
        "จำนวนเงินทั้งหมด: 3,500.5 บาท",
        s"$gold <b>btc</b>",
        "  |- 0.001 ",
        "  |- 2,000 บาท ",
        s"$silver <b>$moneyEmoji</b>",
        "  |- 1,500.5 บาท "
      )
    }

    "treat a source that returned None as having no balance" in {
      val service = userService(
        satangUser = None,
        binanceBalances = None,
        terra = Some(List(CryptoBalance("abc", 1))),
        satangPrices = Some(List(satangTicker("abc_thb", 5)))
      )

      body(service) shouldBe List(
        "จำนวนเงินทั้งหมด: 5 บาท",
        s"$gold <b>abc</b>",
        "  |- 1 ",
        "  |- 5 บาท "
      )
    }

    "start the message with a blank line and the Thai date" in {
      val service = userService(binanceBalances = Some(List(CryptoBalance("abc", 1))))
      val lines = message(service).get.split("\n").toList

      lines.head shouldBe ""
      lines(1) should include("เวลา")
    }
  }
}
