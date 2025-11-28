
import scala.concurrent.duration._
import scala.util.Random
import scala.util.Try

import io.gatling.commons.validation._
import io.gatling.core.Predef._
import io.gatling.core.session.Session
import io.gatling.http.Predef._

class TestBackendTurboSimulation extends Simulation {

  // ============================================
  // Funções auxiliares
  // ============================================
  def randomClienteId() = Random.between(1, 6)
  def randomValor() = Random.between(1, 10001)
  def randomDescricao() = Random.alphanumeric.take(10).mkString

  def toInt(s: String): Option[Int] =
    Try(s.toInt).toOption

  // Validação customizada: saldo >= -limite
  val validarConsistenciaSaldo = (saldo: Option[String], session: Session) => {
    val s = saldo.flatMap(v => Try(v.toInt).toOption)
    val l = session("limite").asOption[String].flatMap(v => Try(v.toInt).toOption)

    (s, l) match {
      case (Some(saldoAtual), Some(limiteAtual)) =>
        if (saldoAtual >= (-limiteAtual)) Success("ok")
        else Failure("Limite ultrapassado! saldo=" + saldoAtual + " limite=" + limiteAtual)

      case _ =>
        Failure("Valores inválidos para validação")
    }
  }

  def validarSaldoExec() = exec { session =>
    val saldoStr = session("saldoRetorno").asOption[String]
    validarConsistenciaSaldo(saldoStr, session) match {
      case Success(_) => session
      case Failure(msg) =>
        println("[ERRO CONSISTÊNCIA] " + msg)
        session.markAsFailed
    }
  }

  // ============================================
  // HTTP protocol
  // ============================================
  val httpProtocol = http
    .baseUrl("http://localhost:9999")
    .userAgentHeader("Gatling Rinha Turbo 2024/Q3")

  // ============================================
  // Cenário Débitos
  // ============================================
  val debitos = scenario("Débitos")
    .exec { s =>
      val cliente = randomClienteId()
      val valor = randomValor()
      val desc = randomDescricao()
      val payload = s"""{"valor":$valor,"tipo":"d","descricao":"$desc"}"""

      s.setAll(
        "cliente_id" -> cliente,
        "payload" -> payload
      )
    }
    .exec(
      http("Débito")
        .post(s => s"/clientes/${s("cliente_id").as[String]}/transacoes")
        .header("content-type", "application/json")
        .body(StringBody(s => s("payload").as[String]))
        .check(status.in(200, 422).saveAs("httpStatus"))
        .checkIf(s => s("httpStatus").as[Int] == 200)(
          jmesPath("limite").saveAs("limite")
        )
        .checkIf(s => s("httpStatus").as[Int] == 200)(
          jmesPath("saldo").saveAs("saldoRetorno")
        )
    )
    .exec { session =>
      if (session("httpStatus").as[Int] == 200)
        session
      else
        session.remove("saldoRetorno") // evita erro
    }
    .doIf(session => session.contains("saldoRetorno")) {
      validarSaldoExec()
    }

  // ============================================
  // Cenário Créditos
  // ============================================
  val creditos = scenario("Créditos")
    .exec { s =>
      val cliente = randomClienteId()
      val valor = randomValor()
      val desc = randomDescricao()
      val payload = s"""{"valor":$valor,"tipo":"c","descricao":"$desc"}"""

      s.setAll(
        "cliente_id" -> cliente,
        "payload" -> payload
      )
    }
    .exec(
      http("Crédito")
        .post(s => s"/clientes/${s("cliente_id").as[String]}/transacoes")
        .header("content-type", "application/json")
        .body(StringBody(s => s("payload").as[String]))
        .check(status.is(200))
        .check(jmesPath("limite").saveAs("limite"))
        .check(jmesPath("saldo").saveAs("saldoRetorno"))
    )
    .exec(validarSaldoExec())

  // ============================================
  // Cenário Extratos
  // ============================================
  val extratos = scenario("Extratos")
    .exec(
      http("Extrato")
        .get(_ => s"/clientes/${randomClienteId()}/extrato")
        .check(
          jmesPath("saldo.limite").saveAs("limite"),
          jmesPath("saldo.total").saveAs("saldoRetorno")
        )
    )
    .exec(validarSaldoExec())

  // ============================================
  // Cliente inexistente
  // ============================================
  val clienteNaoExiste = scenario("Cliente 404")
    .exec(
      http("Cliente 404")
        .get("/clientes/999/extrato")
        .check(status.is(404))
    )

  // ============================================
  // Concorrência simples
  // ============================================
  val concorrenciaDebitos = scenario("Concorrência Débito")
    .exec(
      http("Conc Débito")
        .post("/clientes/1/transacoes")
        .header("content-type", "application/json")
        .body(StringBody("""{"valor":1,"tipo":"d","descricao":"conc-debito"}"""))
        .check(status.is(200))
    )

  val concorrenciaCreditos = scenario("Concorrência Crédito")
    .exec(
      http("Conc Crédito")
        .post("/clientes/1/transacoes")
        .header("content-type", "application/json")
        .body(StringBody("""{"valor":1,"tipo":"c","descricao":"conc-credito"}"""))
        .check(status.is(200))
    )

  // ============================================
  // Setup final
  // ============================================
  setUp(
    clienteNaoExiste.inject(atOnceUsers(1)),

    concorrenciaDebitos.inject(atOnceUsers(25)),
    concorrenciaCreditos.inject(atOnceUsers(25)),

    debitos.inject(
      rampUsersPerSec(1).to(220).during(2.minutes),
      constantUsersPerSec(220).during(2.minutes)
    ),

    creditos.inject(
      rampUsersPerSec(1).to(110).during(2.minutes),
      constantUsersPerSec(110).during(2.minutes)
    ),

    extratos.inject(
      rampUsersPerSec(1).to(10).during(2.minutes),
      constantUsersPerSec(10).during(2.minutes)
    )

  ).protocols(httpProtocol)
}
