import sbt.*

object Dependencies {
  val pekko = "1.1.5"
  val pekkoHttp = "1.3.0"
  val pekkoHttpCircie = "3.6.0"
  val typesafeConfig = "1.4.10"
  val pekkoQuartz = "1.3.0-pekko-1.1.x"
  val macWire = "2.5.8"
  val scalaLogging = "3.9.6"
  val slf4j = "2.0.20"
  val logback = "1.5.38"
  val scalaTest = "3.2.20"
  val sttp = "3.11.0"
  val web3j = "4.14.0"
  val circe = "0.14.17"
  val retry = "0.3.6"
  val jackson = "2.22.4"
  val bouncyCastle = "1.87"
  val vertx = "4.5.36"
  val netty = "4.1.141.Final"

  lazy val dependencies: Seq[ModuleID] = Seq(
    "org.apache.pekko" %% "pekko-actor-typed" % pekko cross CrossVersion.for3Use2_13 excludeAll
      (ExclusionRule(organization = "org.slf4j"), ExclusionRule("com.typesafe", "config")),
    "org.apache.pekko" %% "pekko-stream" % pekko cross CrossVersion.for3Use2_13,
    "org.apache.pekko" %% "pekko-http" % pekkoHttp cross CrossVersion.for3Use2_13,
    "com.github.pjfanning" %% "pekko-http-circe" % pekkoHttpCircie cross CrossVersion.for3Use2_13 excludeAll ExclusionRule(
      organization = "io.circe"
    ),
    "io.github.samueleresca" % "pekko-quartz-scheduler" % pekkoQuartz cross CrossVersion.for3Use2_13 excludeAll (
      ExclusionRule(organization = "org.slf4j"),
      // c3p0 is only used by Quartz's JDBC job store; we use the in-memory RAMJobStore
      ExclusionRule(organization = "com.mchange")
    ),
    "com.typesafe" % "config" % typesafeConfig,
    "io.circe" %% "circe-core" % circe,
    "io.circe" %% "circe-generic" % circe,
    "io.circe" %% "circe-parser" % circe,
    "org.slf4j" % "slf4j-simple" % slf4j,
    "com.typesafe.scala-logging" %% "scala-logging" % scalaLogging excludeAll
      ExclusionRule(organization = "org.slf4j"),
    "ch.qos.logback" % "logback-classic" % logback,
    "com.softwaremill.sttp.client3" %% "core" % sttp cross CrossVersion.for3Use2_13,
    "com.softwaremill.sttp.client3" % "pekko-http-backend" % sttp cross CrossVersion.for3Use2_13,
    "com.softwaremill.sttp.client3" %% "circe" % sttp cross CrossVersion.for3Use2_13 excludeAll
      ExclusionRule(organization = "io.circe"),
    "org.web3j" % "core" % web3j excludeAll
      ExclusionRule(organization = "org.slf4j"),
    "com.softwaremill.retry" %% "retry" % retry
  )

  lazy val testDependencies: Seq[ModuleID] = Seq(
    "org.scalatest" %% "scalatest" % scalaTest % "test",
    "org.scalatest" %% "scalatest-shouldmatchers" % scalaTest % "test",
    "org.apache.pekko" %% "pekko-actor-testkit-typed" % pekko % "test" cross CrossVersion.for3Use2_13,
    "org.apache.pekko" %% "pekko-stream-testkit" % pekko % "test" cross CrossVersion.for3Use2_13,
    "org.apache.pekko" %% "pekko-http-testkit" % pekkoHttp % "test" cross CrossVersion.for3Use2_13
  )

  private val nettyModules = Seq(
    "netty-buffer",
    "netty-codec",
    "netty-codec-dns",
    "netty-codec-http",
    "netty-codec-http2",
    "netty-codec-socks",
    "netty-common",
    "netty-handler",
    "netty-handler-proxy",
    "netty-resolver",
    "netty-resolver-dns",
    "netty-transport",
    "netty-transport-classes-epoll",
    "netty-transport-native-unix-common"
  )

  // Pin patched versions of vulnerable transitive dependencies (pulled in by web3j)
  lazy val securityOverrides: Seq[ModuleID] = nettyModules.map("io.netty" % _ % netty) ++ Seq(
    "io.vertx" % "vertx-core" % vertx,
    "com.fasterxml.jackson.core" % "jackson-core" % jackson,
    "com.fasterxml.jackson.core" % "jackson-databind" % jackson,
    "com.fasterxml.jackson.core" % "jackson-annotations" % jackson.split('.').take(2).mkString("."),
    "org.bouncycastle" % "bcprov-jdk18on" % bouncyCastle
  )

  lazy val allDependencies: Seq[ModuleID] = dependencies ++ testDependencies
}
