package testutils

import org.apache.pekko.actor.testkit.typed.scaladsl.ActorTestKit
import org.apache.pekko.actor.typed.ActorSystem
import org.scalatest.{BeforeAndAfterAll, LoneElement}
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.time.{Seconds, Span}
import org.scalatest.wordspec.AnyWordSpec

import scala.concurrent.ExecutionContext

/** Base for specs of services that need an actor system and execution context in scope. */
abstract class ServiceSpec
    extends AnyWordSpec
    with Matchers
    with ScalaFutures
    with BeforeAndAfterAll
    with LoneElement {
  private val testKit = ActorTestKit()
  protected given ActorSystem[Nothing] = testKit.system
  protected given ExecutionContext = testKit.system.executionContext
  override given patienceConfig: PatienceConfig = PatienceConfig(timeout = Span(5, Seconds))

  override def afterAll(): Unit = testKit.shutdownTestKit()
}
