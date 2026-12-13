package processors

import actors.{Command, HealthCheckTask, NotifyTask}
import commons.Configuration
import models.configuration.{MackerelConfig, Schedule}
import org.apache.pekko.actor.typed.scaladsl.Behaviors
import org.apache.pekko.actor.typed.{ActorRef, ActorSystem}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import services.scheduler.QuartzService
import services.scheduler.SchedulerName
import services.scheduler.SchedulerName.SchedulerName
import testutils.TestConfiguration

import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.ExecutionContext
import scala.jdk.CollectionConverters.*

class ExecuteProcessorSpec
    extends AnyWordSpec
    with Matchers
    with ScalaFutures
    with BeforeAndAfterAll {
  private given system: ActorSystem[Command] =
    ActorSystem(Behaviors.ignore[Command], "ExecuteProcessorSpec")
  private given ExecutionContext = system.executionContext

  override def afterAll(): Unit = system.terminate()

  private class RecordingQuartzService extends QuartzService[Command] {
    private val scheduled = ConcurrentLinkedQueue[(SchedulerName, ActorRef[Command], Command)]()

    def jobs: List[(SchedulerName, ActorRef[Command], Command)] = scheduled.asScala.toList

    def schedule(name: SchedulerName, receiver: ActorRef[Command], msg: Command): Unit =
      scheduled.add((name, receiver, msg))
  }

  private val schedules = Map(
    "Notify" -> Schedule("Notify cron job", "0 0 9,12,18,23 * * ? *"),
    "HealthCheck" -> Schedule("HealthCheck cron job", "0 */30 * * * ? *")
  )

  private def run(
      mackerel: Option[MackerelConfig]
  ): (Boolean, List[(SchedulerName, ActorRef[Command], Command)]) = {
    val quartz = RecordingQuartzService()
    given QuartzService[Command] = quartz
    given Configuration = TestConfiguration(mackerel = mackerel, schedules = schedules)

    (ExecutorProcessorImpl().run().futureValue, quartz.jobs)
  }

  "run" should {
    "schedule only the notify job, sent to the scheduler actor, when Mackerel isn't configured" in {
      run(None) shouldBe (true, List((SchedulerName.Notify, system, NotifyTask)))
    }

    "not schedule the health check when Mackerel is disabled" in {
      run(Some(MackerelConfig(enabled = false, "key", "crypto-notify")))._2.map(_._1) shouldBe
        List(SchedulerName.Notify)
    }

    "also schedule the health check when Mackerel is enabled" in {
      run(Some(MackerelConfig(enabled = true, "key", "crypto-notify")))._2 shouldBe List(
        (SchedulerName.Notify, system, NotifyTask),
        (SchedulerName.HealthCheck, system, HealthCheckTask)
      )
    }
  }
}
