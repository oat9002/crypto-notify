package actors

import org.apache.pekko.actor.typed.Behavior
import org.apache.pekko.actor.typed.scaladsl.{AbstractBehavior, ActorContext, Behaviors}
import commons.LocalLogger
import processors.{BaseProcessor, HealthCheckProcessor, NotifyProcessor}

import scala.util.control.NonFatal

class Scheduler(using notifyProcessor: NotifyProcessor, healthCheckProcessor: HealthCheckProcessor)(
    using actorContext: ActorContext[Command]
) extends AbstractBehavior[Command](actorContext)
    with LocalLogger {

  override def onMessage(msg: Command): Behavior[Command] = {
    msg match {
      case NotifyTask      => run("notify", notifyProcessor)
      case HealthCheckTask => run("health check", healthCheckProcessor)
      case _               => ()
    }

    this
  }

  // An exception thrown here would stop the actor, and with it every later scheduled task
  private def run(name: String, processor: BaseProcessor): Unit =
    try processor.run()
    catch case NonFatal(ex) => logger.error(s"$name task failed to start", ex)
}

object Scheduler {
  def apply(
      notifyProcessor: NotifyProcessor,
      healthCheckProcessor: HealthCheckProcessor
  ): Behavior[Command] =
    Behaviors.setup(context => {
      given ActorContext[Command] = context
      given NotifyProcessor = notifyProcessor
      given HealthCheckProcessor = healthCheckProcessor

      new Scheduler()
    })
}
