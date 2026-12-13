package testutils

import org.apache.pekko.actor.testkit.typed.scaladsl.ActorTestKit
import org.apache.pekko.actor.typed.ActorSystem
import org.scalatest.{BeforeAndAfterAll, LoneElement}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.time.{Seconds, Span}
import org.scalatest.wordspec.AnyWordSpec

import scala.concurrent.ExecutionContext

abstract class ServiceSpec
    extends AnyWordSpec
    with Matchers
    with ScalaFutures
    with BeforeAndAfterAll
    with LoneElement {
  protected val testKit: ActorTestKit = ActorTestKit()
  protected given ActorSystem[Nothing] = testKit.system
  protected given ExecutionContext = testKit.system.executionContext
  override given patienceConfig: PatienceConfig = PatienceConfig(timeout = Span(5, Seconds))

  override def afterAll(): Unit = testKit.shutdownTestKit()
}
