package services.crypto

import commons.{Constant, Logger}
import org.web3j.abi.TypeEncoder
import org.web3j.abi.datatypes.generated.{Int128, Uint128, Uint16, Uint256, Uint48}
import org.web3j.abi.datatypes.{Address, Bool}
import services.crypto.contracts.{PancakeService, PancakeServiceImpl}
import testutils.*

import java.math.BigInteger

class PancakeServiceSpec extends ServiceSpec {
  private val user = "0x1111111111111111111111111111111111111111"
  private val cakePool = Constant.cakePoolContractAddress.toLowerCase
  private val veCakePool = Constant.veCakePoolContractAddress.toLowerCase
  private val e18 = BigInteger.TEN.pow(18)

  private def wei(cake: String): BigInteger =
    BigDecimal(cake).bigDecimal.multiply(BigDecimal(e18).bigDecimal).toBigIntegerExact

  /** CakePool.userInfo: shares, lastDepositedTime, cakeAtLastUserAction, lastUserActionTime,
    * lockStartTime, lockEndTime, userBoostedShare, locked, lockedAmount.
    */
  private def cakePoolUserInfo(shares: BigInteger, userBoostedShare: BigInteger) =
    FakeBscNode.encode(
      Uint256(shares),
      Uint256(BigInteger.ZERO),
      Uint256(BigInteger.ZERO),
      Uint256(BigInteger.ZERO),
      Uint256(BigInteger.ZERO),
      Uint256(BigInteger.ZERO),
      Uint256(userBoostedShare),
      Bool(false),
      Uint256(BigInteger.ZERO)
    )

  /** VeCakePool.getUserInfo: amount, end, cakePoolProxy, cakeAmount, lockEndTime, migrationTime,
    * cakePoolType, withdrawFlag.
    */
  private def veCakeUserInfo(amount: BigInteger) =
    FakeBscNode.encode(
      Int128(amount),
      Uint256(BigInteger.ZERO),
      Address("0x0000000000000000000000000000000000000000"),
      Uint128(BigInteger.ZERO),
      Uint48(BigInteger.ZERO),
      Uint48(BigInteger.ZERO),
      Uint16(BigInteger.ZERO),
      Uint16(BigInteger.ZERO)
    )

  private def pricePerFullShare(price: BigInteger) = FakeBscNode.encode(Uint256(price))

  private def node(
      shares: BigInteger = BigInteger.ZERO,
      userBoostedShare: BigInteger = BigInteger.ZERO,
      price: BigInteger = e18,
      veCakeAmount: BigInteger = BigInteger.ZERO
  ): PartialFunction[(String, String), Either[String, String]] = {
    case (`cakePool`, "userInfo(address)")      => Right(cakePoolUserInfo(shares, userBoostedShare))
    case (`cakePool`, "getPricePerFullShare()") => Right(pricePerFullShare(price))
    case (`veCakePool`, "getUserInfo(address)") => Right(veCakeUserInfo(veCakeAmount))
  }

  private def pancakeService(
      respond: PartialFunction[(String, String), Either[String, String]],
      notifications: RecordingNotificationService = RecordingNotificationService()
  ): (PancakeService, FakeBscNode) = {
    val bsc = FakeBscNode(respond)
    given Logger = TestLogger(notifications)

    (PancakeServiceImpl(bsc), bsc)
  }

  "getPancakeStakeBalance" should {
    "value CakePool shares at the current price, minus the boosted share" in {
      val (service, _) = pancakeService(
        node(shares = wei("2"), price = wei("1.5"), userBoostedShare = wei("0.5"))
      )

      service.getPancakeStakeBalance(user).futureValue shouldBe Some(BigDecimal("2.5"))
    }

    "read the locked amount from the veCake pool" in {
      val (service, _) = pancakeService(node(veCakeAmount = wei("10")))

      service.getPancakeStakeBalance(user).futureValue shouldBe Some(BigDecimal(10))
    }

    "add up both pools" in {
      val (service, _) = pancakeService(node(shares = wei("4"), veCakeAmount = wei("6")))

      service.getPancakeStakeBalance(user).futureValue shouldBe Some(BigDecimal(10))
    }

    "round to 6 decimal places, half up" in {
      val (service, _) = pancakeService(node(veCakeAmount = BigInteger("1234567500000000000")))

      service.getPancakeStakeBalance(user).futureValue shouldBe Some(BigDecimal("1.234568"))
    }

    "return zero for an address with nothing staked" in {
      val (service, _) = pancakeService(node())

      service.getPancakeStakeBalance(user).futureValue shouldBe Some(BigDecimal(0))
    }

    "ask both pools about the given address" in {
      val (service, bsc) = pancakeService(node())

      service.getPancakeStakeBalance(user).futureValue
      val encodedUser = TypeEncoder.encode(Address(user))

      bsc.calls.map(c => c.to -> c.arguments).toSet shouldBe Set(
        cakePool -> encodedUser,
        cakePool -> "",
        veCakePool -> encodedUser
      )
    }

    "keep the CakePool balance and report the error when the veCake pool can't be reached" in {
      val notifications = RecordingNotificationService()
      val (service, _) = pancakeService(
        {
          case (`cakePool`, "userInfo(address)") =>
            Right(cakePoolUserInfo(wei("3"), BigInteger.ZERO))
          case (`cakePool`, "getPricePerFullShare()") => Right(pricePerFullShare(e18))
        },
        notifications
      )

      service.getPancakeStakeBalance(user).futureValue shouldBe Some(BigDecimal(3))
      notifications.errors.loneElement should include("veCake")
    }

    "keep the veCake balance and report the error when CakePool can't be reached" in {
      val notifications = RecordingNotificationService()
      val (service, _) = pancakeService(
        { case (`veCakePool`, "getUserInfo(address)") => Right(veCakeUserInfo(wei("7"))) },
        notifications
      )

      service.getPancakeStakeBalance(user).futureValue shouldBe Some(BigDecimal(7))
      notifications.errors should have size 1
    }

    "return None and report the errors when the node can't be reached at all" in {
      val notifications = RecordingNotificationService()
      val (service, _) = pancakeService(PartialFunction.empty, notifications)

      service.getPancakeStakeBalance(user).futureValue shouldBe None
      notifications.errors should have size 2
    }
  }
}
