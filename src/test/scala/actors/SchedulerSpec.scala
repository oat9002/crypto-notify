package actors

import org.apache.pekko.actor.testkit.typed.scaladsl.TestProbe
import processors.{HealthCheckProcessor, NotifyProcessor}
import testutils.ServiceSpec

import scala.concurrent.Future

class SchedulerSpec extends ServiceSpec {
  private def processors(probe: TestProbe[String]): (NotifyProcessor, HealthCheckProcessor) = (
    () => {
      probe.ref ! "notify"
      Future.successful(true)
    },
    () => {
      probe.ref ! "healthCheck"
      Future.successful(true)
    }
  )

  private def spawnScheduler(probe: TestProbe[String]) = {
    val (notify, healthCheck) = processors(probe)
    testKit.spawn(Scheduler(notify, healthCheck))
  }

  "Scheduler" should {
    "run the notify processor on NotifyTask" in {
      val probe = testKit.createTestProbe[String]()

      spawnScheduler(probe) ! NotifyTask

      probe.expectMessage("notify")
      probe.expectNoMessage()
    }

    "run the health check processor on HealthCheckTask" in {
      val probe = testKit.createTestProbe[String]()

      spawnScheduler(probe) ! HealthCheckTask

      probe.expectMessage("healthCheck")
      probe.expectNoMessage()
    }

    "keep handling tasks after a processor's run fails" in {
      val probe = testKit.createTestProbe[String]()
      val failing: NotifyProcessor = () => {
        probe.ref ! "notify"
        Future.failed(RuntimeException("boom"))
      }
      val scheduler = testKit.spawn(Scheduler(failing, processors(probe)._2))

      scheduler ! NotifyTask
      scheduler ! NotifyTask

      probe.expectMessage("notify")
      probe.expectMessage("notify")
    }

    "keep handling tasks after a processor throws instead of returning a Future" in {
      val probe = testKit.createTestProbe[String]()
      val throwing: NotifyProcessor = () => {
        probe.ref ! "notify"
        throw IllegalStateException("satang.apiKey must not be blank")
      }
      val scheduler = testKit.spawn(Scheduler(throwing, processors(probe)._2))

      scheduler ! NotifyTask
      scheduler ! HealthCheckTask
      scheduler ! NotifyTask

      probe.expectMessage("notify")
      probe.expectMessage("healthCheck")
      probe.expectMessage("notify")
    }

    "ignore commands it doesn't know and keep running" in {
      val probe = testKit.createTestProbe[String]()
      val scheduler = spawnScheduler(probe)

      scheduler ! new Command {}
      scheduler ! NotifyTask

      probe.expectMessage("notify")
    }
  }
}
