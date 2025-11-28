
import io.gatling.commons.validation._
import io.gatling.core.Predef._
import io.gatling.core.session.Session
import io.gatling.http.Predef._
import io.gatling.http.protocol.HttpProtocolBuilder

import scala.concurrent.duration._
import scala.util.{Random, Try}

class TestBackendCreditosSimulation extends Simulation {

  // ============================
  // PARAMETROS VINDOS DO SCRIPT
  // ============================
  val users: Int = Integer.getInteger("users", 100) // default 100
  val ramp: Int = Integer.getInteger("ramp", 10) // default 10s
  val duration: Int = Integer.getInteger("duration", 60) // default 60s
  val targetRps: Int = Integer.getInteger("rps", users) // default ~ users

  // Distribuicao dos usuarios por tipo de operacao
  val usersDebitos = (users * 0.60).toInt
  val usersCreditos = (users * 0.30).toInt
  val usersExtratos = (users * 0.10).toInt

  // RPS alvo por tipo (proporcional)
  val rpsDebitos = (targetRps * 0.60).toInt
  val rpsCreditos = (targetRps * 0.30).toInt
  val rpsExtratos = (targetRps * 0.10).toInt

  println(s"[CONFIG] users=$users ramp=${ramp}s duration=${duration}s targetRps=$targetRps")
  println(s"[CONFIG] Debitos: users=$usersDebitos rps=$rpsDebitos")
  println(s"[CONFIG] Creditos: users=$usersCreditos rps=$rpsCreditos")
  println(s"[CONFIG] Extratos: users=$usersExtratos rps=$rpsExtratos")

  // ============================
  // FUNCOES AUXILIARES
  // ============================
  def randomClienteId(): Int = Random.between(1, 6)

  def randomValorTransacao(): Int = Random.between(1, 10001)

  def randomDescricao(): String = Random.alphanumeric.take(10).mkString

  def toInt(s: String): Option[Int] = Try(s.toInt).toOption

  val validarConsistenciaSaldoLimite: (Option[String], Session) => Validation[Option[String]] =
    (valorOpt, session) => {
      val saldo = valorOpt.flatMap(v => Try(v.toInt).toOption)
      val limite = toInt(session("limite").as[String])

      (saldo, limite) match {
        case (Some(s), Some(l)) if s < -l => Failure("Limite ultrapassado!")
        case (Some(_), Some(_)) => Success(Some("ok"))
        case _ => Failure("Erro inesperado")
      }
    }

  // ============================
  // PROTOCOLO HTTP
  // ============================
  val httpProtocol: HttpProtocolBuilder = http
    .baseUrl("http://localhost:9999")
    .contentTypeHeader("application/json")
    .userAgentHeader("Gatling - Teste de Carga")

  // ============================
  // CENARIO: DEBITOS
  // ============================
  val debitos = scenario("Debitos")
    .exec { s =>
      val cliente = randomClienteId()
      val valor = randomValorTransacao()
      val desc = randomDescricao()
      s.setAll(
        "cliente_id" -> cliente,
        "payload" -> s"""{"valor": $valor, "tipo": "d", "descricao": "$desc"}"""
      )
    }
    .exec(
      http("debito")
        .post(s => s"/clientes/${s("cliente_id").as[Int]}/transacoes")
        .body(StringBody(s => s("payload").as[String]))
        .check(status.in(200, 422).saveAs("httpStatus"))
        .check(
          checkIf(session => session("httpStatus").as[Int] == 200)(
            jsonPath("$.limite").saveAs("limite")
          )
        )
        .check(
          checkIf(session => session("httpStatus").as[Int] == 200)(
            jsonPath("$.saldo").validate("ConsistenciaSaldoLimite", validarConsistenciaSaldoLimite)
          )
        )
    )

  // ============================
  // CENARIO: CREDITOS
  // ============================
  val creditos = scenario("Creditos")
    .exec { s =>
      val cliente = randomClienteId()
      val valor = randomValorTransacao()
      val desc = randomDescricao()
      s.setAll(
        "cliente_id" -> cliente,
        "payload" -> s"""{"valor": $valor, "tipo": "c", "descricao": "$desc"}"""
      )
    }
    .exec(
      http("credito")
        .post(s => s"/clientes/${s("cliente_id").as[Int]}/transacoes")
        .body(StringBody(s => s("payload").as[String]))
        .check(
          status.is(200),
          jsonPath("$.limite").saveAs("limite"),
          jsonPath("$.saldo").validate("ConsistenciaSaldoLimite", validarConsistenciaSaldoLimite)
        )
    )

  // ============================
  // CENARIO: EXTRATOS
  // ============================
  val extratos = scenario("Extratos")
    .exec(
      http("extrato")
        .get(_ => s"/clientes/${randomClienteId()}/extrato")
        .check(jsonPath("$.saldo.limite").saveAs("limite"))
        .check(jsonPath("$.saldo.total").validate("ConsistenciaSaldoLimite", validarConsistenciaSaldoLimite))
    )

  // ============================
  // SETUP + RPS + SLA
  // ============================
  setUp(
    debitos.inject(
      rampUsers(usersDebitos).during(ramp.seconds),
      constantUsersPerSec(usersDebitos).during(duration.seconds)
    ).throttle(
      reachRps(rpsDebitos) in (ramp.seconds),
      holdFor(duration.seconds)
    ),

    creditos.inject(
      rampUsers(usersCreditos).during(ramp.seconds),
      constantUsersPerSec(usersCreditos).during(duration.seconds)
    ).throttle(
      reachRps(rpsCreditos) in (ramp.seconds),
      holdFor(duration.seconds)
    ),

    extratos.inject(
      rampUsers(usersExtratos).during(ramp.seconds),
      constantUsersPerSec(usersExtratos).during(duration.seconds)
    ).throttle(
      reachRps(rpsExtratos) in (ramp.seconds),
      holdFor(duration.seconds)
    )
  ).protocols(httpProtocol)
    .assertions(
      // SLA globais
      global.responseTime.mean.lt(500),
      global.responseTime.percentile4.lt(1000),
      global.successfulRequests.percent.gt(99.0),

      // SLA especificas por operacao
      details("debito").responseTime.mean.lt(600),
      details("credito").responseTime.mean.lt(600),
      details("extrato").responseTime.mean.lt(400)
    )
}
