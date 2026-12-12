import commons.Util.*
import commons.Constant.EncryptionAlgorithm
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class UtilsSpec extends AnyWordSpec with Matchers {
  "Utils" when {
    "FormatNumberAnyVal" should {
      "should format correctly" in {
        val result = 1.format

        result shouldBe "1"
      }
    }

    "FormatBigDecimal" should {
      "format correctly" in {
        val result = BigDecimal(1).format

        result shouldBe "1"
      }
    }

    "generateHMAC" should {
      "return correct result for Hmac512" in {
        val result = generateHMAC("test", "test", EncryptionAlgorithm.HmacSHA512)

        result shouldBe "9ba1f63365a6caf66e46348f43cdef956015bea997adeb06e69007ee3ff517df10fc5eb860da3d43b82c2a040c931119d2dfc6d08e253742293a868cc2d82015"
      }
      "return correct result for Hmac256" in {
        val result = generateHMAC("test", "test", EncryptionAlgorithm.HmacSHA256)

        result shouldBe "88cd2108b5347d973cf39cdf9053d7dd42704876d8c9a9bd8e2d168259d3ddf7"
      }
    }

    "base64encode" should {
      "encode correctly" in {
        val result = base64Encode("{\"test\":1}")

        result shouldBe "eyJ0ZXN0IjoxfQ=="
      }
    }

    "getFormattedNowDate" should {
      "return something" in {
        val result = getFormattedNowDate()

        result should not be ""
      }
    }
  }
}
