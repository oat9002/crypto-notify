package helper

import helpers.TerraHelperImpl
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

class TerraHelperSpec extends AnyWordSpec with Matchers {
  private val helper = TerraHelperImpl()

  "denomToSymbolClassic" should {
    "map Terra Classic denoms to their symbols" in {
      helper.denomToSymbolClassic("uusd") shouldBe Some("ustc")
      helper.denomToSymbolClassic("uluna") shouldBe Some("lunc")
    }
    "return None for an unknown denom" in {
      helper.denomToSymbolClassic("ukrw") shouldBe None
    }
  }

  "denomToSymbol" should {
    "map Terra 2.0 denoms to their symbols" in {
      helper.denomToSymbol("uusd") shouldBe Some("ust")
      helper.denomToSymbol("uluna") shouldBe Some("luna")
    }
    "return None for an unknown denom" in {
      helper.denomToSymbol("ukrw") shouldBe None
    }
  }

  "convertRawAmount" should {
    "divide by 10^6" in {
      helper.convertRawAmount(1234567L) shouldBe BigDecimal("1.234567")
      helper.convertRawAmount(1000000L) shouldBe BigDecimal(1)
    }
    "keep the smallest unit" in {
      helper.convertRawAmount(1L) shouldBe BigDecimal("0.000001")
    }
    "return zero for zero" in {
      helper.convertRawAmount(0L) shouldBe BigDecimal(0)
    }
  }
}
