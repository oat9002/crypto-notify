package models.configuration

import com.typesafe.config.Config

import scala.jdk.CollectionConverters.*

final case class PekkoConfig(quartz: Quartz)

object PekkoConfig {
  def from(config: Config): PekkoConfig = PekkoConfig(Quartz.from(config.getConfig("quartz")))
}

final case class Quartz(
    defaultTimezone: String,
    schedules: Map[String, Schedule]
)

object Quartz {
  def from(config: Config): Quartz = {
    val schedules = config.getConfig("schedules")

    Quartz(
      config.getString("defaultTimezone"),
      schedules.root.keySet.asScala
        .map(name => name -> Schedule.from(schedules.getConfig(name)))
        .toMap
    )
  }
}

final case class Schedule(description: String, expression: String)

object Schedule {
  def from(config: Config): Schedule =
    Schedule(config.getString("description"), config.nonBlankString("expression"))
}
