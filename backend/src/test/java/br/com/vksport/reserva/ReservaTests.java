package br.com.vksport.reserva;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.vksport.PainelAutenticado;
import br.com.vksport.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

@Import({TestcontainersConfiguration.class, PainelAutenticado.class})
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ReservaTests {

  private static final String TODOS_OS_DIAS = "{1,2,3,4,5,6,7}";
  private static final LocalDate TERCA =
      LocalDate.now().plusMonths(1).with(TemporalAdjusters.next(DayOfWeek.TUESDAY));

  private record Arena(UUID id, String slug) {}

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbcClient;
  @Autowired private TransactionTemplate transacao;

  @Value("${vksport.painel.espaco-id}")
  private UUID espacoDoPainel;

  /** Atrasado em uma hora, para não se confundir com o relógio do sistema nem com o do banco. */
  @TestBean private Clock relogio;

  static Clock relogio() {
    return Clock.offset(Clock.systemUTC(), Duration.ofHours(-1));
  }

  @Test
  void reservaNasceAguardandoPagamentoEJaOcupaOIntervalo() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");

    MvcTestResult primeira = reservar(arena, TERCA, item(quadra, horario));
    MvcTestResult segunda = reservar(arena, TERCA, item(quadra, horario));

    assertThat(primeira).hasStatus(HttpStatus.CREATED);
    assertThat(primeira).bodyJson().extractingPath("$.status").isEqualTo("AGUARDANDO_PAGAMENTO");
    assertThat(segunda).hasStatus(HttpStatus.CONFLICT);
  }

  @Test
  void doisPedidosSimultaneosParaOMesmoHorarioDao201E409() throws Exception {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    CountDownLatch largada = new CountDownLatch(1);
    Callable<Integer> pedido =
        () -> {
          largada.await();
          return reservar(arena, TERCA, item(quadra, horario)).getResponse().getStatus();
        };

    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      Future<Integer> primeiro = executor.submit(pedido);
      Future<Integer> segundo = executor.submit(pedido);
      largada.countDown();

      assertThat(List.of(primeiro.get(), segundo.get())).containsExactlyInAnyOrder(201, 409);
    } finally {
      executor.shutdown();
    }
  }

  @Test
  void mesmoDiaEHoraEmFusosDiferentesGravamInstantesUtcDiferentes() {
    MvcTestResult saoPaulo = reservarDasDezenoveAsVinte(criarArena("America/Sao_Paulo"));
    MvcTestResult boaVista = reservarDasDezenoveAsVinte(criarArena("America/Boa_Vista"));

    assertThat(saoPaulo)
        .bodyJson()
        .extractingPath("$.itens[0].inicio")
        .isEqualTo(TERCA + "T22:00:00Z");
    assertThat(boaVista)
        .bodyJson()
        .extractingPath("$.itens[0].inicio")
        .isEqualTo(TERCA + "T23:00:00Z");
  }

  @Test
  void recusaHorariosNaoSeguidos() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID dezenove = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID vinteUma = criarHorario(arena, quadra, TODOS_OS_DIAS, "21:00", "22:00", "100.00");

    assertThat(reservar(arena, TERCA, item(quadra, dezenove, vinteUma)))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void aceitaHorariosSeguidosESomaOValorGravadoNaCriacao() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID dezenove = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID vinte = criarHorario(arena, quadra, TODOS_OS_DIAS, "20:00", "21:00", "120.00");

    MvcTestResult resposta = reservar(arena, TERCA, item(quadra, dezenove, vinte));
    jdbcClient
        .sql("UPDATE horario SET preco = 999 WHERE ambiente_id = :id")
        .param("id", quadra)
        .update();

    assertThat(resposta).hasStatus(HttpStatus.CREATED);
    assertThat(resposta).bodyJson().extractingPath("$.valor").isEqualTo(220.0);
    BigDecimal gravado =
        jdbcClient
            .sql("SELECT valor FROM reserva WHERE espaco_id = :id")
            .param("id", arena.id())
            .query(BigDecimal.class)
            .single();
    assertThat(gravado).isEqualByComparingTo("220.00");
  }

  @Test
  void recusaHorarioDesativado() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    jdbcClient.sql("UPDATE horario SET ativo = false WHERE id = :id").param("id", horario).update();

    assertThat(reservar(arena, TERCA, item(quadra, horario)))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void recusaHorarioQueNaoValeParaODiaDaSemana() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID soDeQuarta = criarHorario(arena, quadra, "{3}", "19:00", "20:00", "100.00");

    assertThat(reservar(arena, TERCA, item(quadra, soDeQuarta)))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void recusaHorarioDeOutroEspaco() {
    Arena arena = criarArena("America/Sao_Paulo");
    Arena outra = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horarioDaOutra =
        criarHorario(outra, criarQuadra(outra), TODOS_OS_DIAS, "19:00", "20:00", "100.00");

    assertThat(reservar(arena, TERCA, item(quadra, horarioDaOutra)))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void recusaDataNoPassado() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");

    assertThat(reservar(arena, LocalDate.now().minusDays(2), item(quadra, horario)))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void reservaComDoisItensDesfazTudoQuandoOSegundoEstaOcupado() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadraA = criarQuadra(arena);
    UUID quadraB = criarQuadra(arena);
    UUID horarioA = criarHorario(arena, quadraA, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID horarioB = criarHorario(arena, quadraB, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    assertThat(reservar(arena, TERCA, item(quadraB, horarioB))).hasStatus(HttpStatus.CREATED);

    MvcTestResult resposta =
        reservar(arena, TERCA, item(quadraA, horarioA) + "," + item(quadraB, horarioB));

    assertThat(resposta).hasStatus(HttpStatus.CONFLICT);
    assertThat(contar("ocupacao WHERE ambiente_id = '" + quadraA + "'")).isZero();
    assertThat(contar("reserva WHERE espaco_id = '" + arena.id() + "'")).isEqualTo(1);
  }

  @Test
  void recusaPedidoSemNomeOuWhatsapp() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    String itens = "[" + item(quadra, horario) + "]";

    MvcTestResult semNome =
        post(
            arena,
            "{\"data\": \"%s\", \"whatsapp\": \"1\", \"itens\": %s}".formatted(TERCA, itens));
    MvcTestResult semWhatsapp =
        post(arena, "{\"data\": \"%s\", \"nome\": \"Ana\", \"itens\": %s}".formatted(TERCA, itens));

    assertThat(semNome).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(semWhatsapp).hasStatus(HttpStatus.BAD_REQUEST);
  }

  /** Os limites valem nos dois caminhos: o link público, sem login, e o balcão. */
  @Test
  void pedidoMalformadoOuGrandeDemaisDa400SemGravar() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    String item = item(quadra, horario);
    String valido =
        "{\"data\": \"%s\", \"nome\": \"Ana\", \"whatsapp\": \"+55 95 99999-0000\", \"itens\": [%s], \"paga\": true, \"aceitouAvisoDePrivacidade\": true}"
            .formatted(TERCA, item);

    for (String corpo :
        List.of(
            valido.replace(item, "null"),
            valido.replace(item, String.join(",", Collections.nCopies(21, item))),
            valido.replace("Ana", "A".repeat(101)),
            valido.replace("+55 95 99999-0000", "9".repeat(31)))) {
      assertThat(post(painel, corpo)).hasStatus(HttpStatus.BAD_REQUEST);
      assertThat(lancar(corpo)).hasStatus(HttpStatus.BAD_REQUEST);
    }
    assertThat(post(painel, valido.replace("Privacidade\": true", "Privacidade\": 1")))
        .hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(lancar(valido.replace("paga\": true", "paga\": 1")))
        .hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(contar("ocupacao WHERE ambiente_id = '" + quadra + "'")).isZero();
  }

  @Test
  void mesmoHorarioDuasVezesNoPedidoNaoDizQueOutraPessoaReservou() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID dezenove = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID vinte = criarHorario(arena, quadra, TODOS_OS_DIAS, "20:00", "21:00", "100.00");

    MvcTestResult resposta =
        reservar(arena, TERCA, item(quadra, dezenove, vinte) + "," + item(quadra, vinte));

    assertThat(resposta).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(resposta)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("O mesmo Horário aparece mais de uma vez no pedido.");
    assertThat(contar("reserva WHERE espaco_id = '" + arena.id() + "'")).isZero();
  }

  @Test
  void donoAprovaReservaDoPainelUmaSoVez() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID reserva = idDaReserva(reservar(painel, TERCA, item(quadra, horario)));

    assertThat(aprovar(reserva)).hasStatus(HttpStatus.NO_CONTENT);
    assertThat(aprovar(reserva)).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    String status =
        jdbcClient
            .sql("SELECT status FROM reserva WHERE id = :id")
            .param("id", reserva)
            .query(String.class)
            .single();
    assertThat(status).isEqualTo("PAGA");
  }

  @Test
  void naoAprovaReservaDeOutroEspaco() {
    Arena outra = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(outra);
    UUID horario = criarHorario(outra, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID reservaDaOutra = idDaReserva(reservar(outra, TERCA, item(quadra, horario)));

    assertThat(aprovar(reservaDaOutra)).hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void slugInexistenteDa404() {
    Arena inexistente = new Arena(UUID.randomUUID(), "nao-existe-" + UUID.randomUUID());
    UUID horario = UUID.randomUUID();

    assertThat(reservar(inexistente, TERCA, item(UUID.randomUUID(), horario)))
        .hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void churrasqueiraExigeAQuadraEquivalenteNaMesmaReserva() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID outraQuadra = criarQuadra(arena);
    UUID churrasqueira = criarAmbiente(arena, "CHURRASQUEIRA", null);
    criarRequisito(churrasqueira, quadra, null);
    UUID horarioDaChurrasqueira =
        criarHorario(arena, churrasqueira, TODOS_OS_DIAS, "12:00", "23:00", "250.00");
    UUID horarioDaQuadra = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID horarioDaOutra =
        criarHorario(arena, outraQuadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");

    MvcTestResult semQuadra = reservar(arena, TERCA, item(churrasqueira, horarioDaChurrasqueira));
    MvcTestResult comOutraQuadra =
        reservar(
            arena,
            TERCA,
            item(churrasqueira, horarioDaChurrasqueira) + "," + item(outraQuadra, horarioDaOutra));
    MvcTestResult comAEquivalente =
        reservar(
            arena,
            TERCA,
            item(churrasqueira, horarioDaChurrasqueira) + "," + item(quadra, horarioDaQuadra));

    assertThat(semQuadra).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(comOutraQuadra).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(comAEquivalente).hasStatus(HttpStatus.CREATED);
    assertThat(comAEquivalente).bodyJson().extractingPath("$.valor").isEqualTo(350.0);
  }

  @Test
  void salaoComQuadraLivreOcupaAsDuasEOutraQuadraContinuaLivre() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID salao = criarAmbiente(arena, "SALAO", null);
    criarRequisito(salao, null, "QUADRA");
    UUID horarioDoSalao = criarHorarioDoSalao(arena, salao, "14:00", "22:00");
    UUID quadra = criarQuadra(arena);
    UUID outraQuadra = criarQuadra(arena);
    UUID horarioDaQuadra = criarHorario(arena, quadra, TODOS_OS_DIAS, "15:00", "16:00", "100.00");
    UUID horarioDaOutra =
        criarHorario(arena, outraQuadra, TODOS_OS_DIAS, "15:00", "16:00", "100.00");

    MvcTestResult salaoComQuadra =
        reservar(arena, TERCA, itemDoSalao(salao, quadra, horarioDoSalao));

    assertThat(salaoComQuadra).hasStatus(HttpStatus.CREATED);
    assertThat(salaoComQuadra)
        .bodyJson()
        .extractingPath("$.itens[0].quadraIncluidaId")
        .isEqualTo(quadra.toString());
    assertThat(reservar(arena, TERCA, item(quadra, horarioDaQuadra)))
        .hasStatus(HttpStatus.CONFLICT);
    assertThat(reservar(arena, TERCA, item(outraQuadra, horarioDaOutra)))
        .hasStatus(HttpStatus.CREATED);
  }

  @Test
  void salaoExigeQuadraIncluidaEOutrosAmbientesNaoAceitam() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID salao = criarAmbiente(arena, "SALAO", null);
    UUID horarioDoSalao = criarHorarioDoSalao(arena, salao, "14:00", "22:00");
    UUID quadra = criarQuadra(arena);
    UUID churrasqueira = criarAmbiente(arena, "CHURRASQUEIRA", null);
    UUID horarioDaQuadra = criarHorario(arena, quadra, TODOS_OS_DIAS, "15:00", "16:00", "100.00");

    assertThat(reservar(arena, TERCA, item(salao, horarioDoSalao)))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(reservar(arena, TERCA, itemDoSalao(quadra, quadra, horarioDaQuadra)))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(reservar(arena, TERCA, itemDoSalao(salao, churrasqueira, horarioDoSalao)))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void quadraReservadaDentroDoIntervaloDoSalaoDa409ESemGravarNada() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID salao = criarAmbiente(arena, "SALAO", null);
    UUID horarioDoSalao = criarHorarioDoSalao(arena, salao, "14:00", "22:00");
    UUID quadra = criarQuadra(arena);
    UUID horarioDaQuadra = criarHorario(arena, quadra, TODOS_OS_DIAS, "15:00", "16:00", "100.00");
    nomear(quadra, "Quadra do Salão");
    assertThat(reservar(arena, TERCA, item(quadra, horarioDaQuadra))).hasStatus(HttpStatus.CREATED);

    MvcTestResult resposta = reservar(arena, TERCA, itemDoSalao(salao, quadra, horarioDoSalao));

    assertThat(resposta).hasStatus(HttpStatus.CONFLICT);
    assertThat(resposta)
        .bodyJson()
        .extractingPath("$.detail")
        .asString()
        .contains("Quadra do Salão, das 14:00 às 22:00");
    assertThat(contar("ocupacao WHERE ambiente_id = '" + salao + "'")).isZero();
  }

  @Test
  void quadraReservadaForaDoIntervaloDoSalaoNaoImpede() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID salao = criarAmbiente(arena, "SALAO", null);
    UUID horarioDoSalao = criarHorarioDoSalao(arena, salao, "14:00", "22:00");
    UUID quadra = criarQuadra(arena);
    UUID horarioDeManha = criarHorario(arena, quadra, TODOS_OS_DIAS, "10:00", "11:00", "100.00");
    assertThat(reservar(arena, TERCA, item(quadra, horarioDeManha))).hasStatus(HttpStatus.CREATED);

    assertThat(reservar(arena, TERCA, itemDoSalao(salao, quadra, horarioDoSalao)))
        .hasStatus(HttpStatus.CREATED);
  }

  @Test
  void ocupacaoInativaDaQuadraNaoImpedeOSalao() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID salao = criarAmbiente(arena, "SALAO", null);
    UUID horarioDoSalao = criarHorarioDoSalao(arena, salao, "14:00", "22:00");
    UUID quadra = criarQuadra(arena);
    UUID horarioDaQuadra = criarHorario(arena, quadra, TODOS_OS_DIAS, "15:00", "16:00", "100.00");
    assertThat(reservar(arena, TERCA, item(quadra, horarioDaQuadra))).hasStatus(HttpStatus.CREATED);
    jdbcClient
        .sql("UPDATE ocupacao SET ativa = false WHERE ambiente_id = :id")
        .param("id", quadra)
        .update();

    assertThat(reservar(arena, TERCA, itemDoSalao(salao, quadra, horarioDoSalao)))
        .hasStatus(HttpStatus.CREATED);
  }

  @Test
  void salaoCobraOPrecoDaModalidadeDaQuadraIncluida() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID salao = criarAmbiente(arena, "SALAO", null);
    UUID horarioDoSalao = criarHorarioDoSalao(arena, salao, "14:00", "22:00");

    assertThat(reservarSalaoComQuadra(arena, salao, horarioDoSalao, "SOCIETY", TERCA))
        .bodyJson()
        .extractingPath("$.valor")
        .isEqualTo(400.0);
    assertThat(reservarSalaoComQuadra(arena, salao, horarioDoSalao, "FUTSAL", TERCA.plusWeeks(1)))
        .bodyJson()
        .extractingPath("$.valor")
        .isEqualTo(380.0);
    assertThat(
            reservarSalaoComQuadra(arena, salao, horarioDoSalao, "FUTEVOLEI", TERCA.plusWeeks(2)))
        .bodyJson()
        .extractingPath("$.valor")
        .isEqualTo(350.0);
  }

  @Test
  void cancelarAReservaInteiraLiberaOIntervalo() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID reserva = idDaReserva(reservar(painel, TERCA, item(quadra, horario)));

    assertThat(cancelar(reserva, null)).hasStatus(HttpStatus.NO_CONTENT);

    assertThat(statusDa(reserva)).isEqualTo("CANCELADA");
    assertThat(reservar(painel, TERCA, item(quadra, horario))).hasStatus(HttpStatus.CREATED);
  }

  @Test
  void recusaCancelarReservaJaCanceladaOuDeOutroEspaco() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID reserva = idDaReserva(reservar(painel, TERCA, item(quadra, horario)));
    cancelar(reserva, null);
    Arena outra = criarArena("America/Sao_Paulo");
    UUID quadraDaOutra = criarQuadra(outra);
    UUID horarioDaOutra =
        criarHorario(outra, quadraDaOutra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID reservaDaOutra = idDaReserva(reservar(outra, TERCA, item(quadraDaOutra, horarioDaOutra)));

    assertThat(cancelar(reserva, null)).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(cancelar(reservaDaOutra, null)).hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void cancelarSoAChurrasqueiraLiberaOIntervaloDelaEMantemAQuadra() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID churrasqueira = criarAmbiente(painel, "CHURRASQUEIRA", null);
    criarRequisito(churrasqueira, quadra, null);
    UUID horarioDaQuadra = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID horarioDaChurrasqueira =
        criarHorario(painel, churrasqueira, TODOS_OS_DIAS, "12:00", "23:00", "250.00");
    MvcTestResult criada =
        reservar(
            painel,
            TERCA,
            item(churrasqueira, horarioDaChurrasqueira) + "," + item(quadra, horarioDaQuadra));
    UUID reserva = idDaReserva(criada);
    List<UUID> itens = idsDosItens(criada);

    assertThat(cancelar(reserva, itensDoCancelamento(itens.get(0))))
        .hasStatus(HttpStatus.NO_CONTENT);

    assertThat(ocupacoesAtivas(churrasqueira)).isZero();
    assertThat(ocupacoesAtivas(quadra)).isEqualTo(1);
    assertThat(statusDa(reserva)).isEqualTo("AGUARDANDO_PAGAMENTO");
    assertThat(cancelar(reserva, itensDoCancelamento(itens.get(1))))
        .hasStatus(HttpStatus.NO_CONTENT);
    assertThat(statusDa(reserva)).isEqualTo("CANCELADA");
  }

  @Test
  void naoCancelaAQuadraEnquantoAChurrasqueiraDependeDela() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID churrasqueira = criarAmbiente(painel, "CHURRASQUEIRA", null);
    criarRequisito(churrasqueira, quadra, null);
    UUID horarioDaQuadra = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID horarioDaChurrasqueira =
        criarHorario(painel, churrasqueira, TODOS_OS_DIAS, "12:00", "23:00", "250.00");
    MvcTestResult criada =
        reservar(
            painel,
            TERCA,
            item(churrasqueira, horarioDaChurrasqueira) + "," + item(quadra, horarioDaQuadra));

    assertThat(cancelar(idDaReserva(criada), itensDoCancelamento(idsDosItens(criada).get(1))))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(ocupacoesAtivas(quadra)).isEqualTo(1);
  }

  @Test
  void cancelarOSalaoLiberaOSalaoEAQuadraIncluida() {
    Arena painel = criarArenaDoPainel();
    UUID salao = criarAmbiente(painel, "SALAO", null);
    criarRequisito(salao, null, "QUADRA");
    UUID horarioDoSalao = criarHorarioDoSalao(painel, salao, "14:00", "22:00");
    UUID quadra = criarQuadra(painel);
    UUID horarioDaQuadra = criarHorario(painel, quadra, TODOS_OS_DIAS, "15:00", "16:00", "100.00");
    MvcTestResult criada = reservar(painel, TERCA, itemDoSalao(salao, quadra, horarioDoSalao));
    UUID reserva = idDaReserva(criada);

    assertThat(cancelar(reserva, itensDoCancelamento(idsDosItens(criada).get(0))))
        .hasStatus(HttpStatus.NO_CONTENT);

    assertThat(ocupacoesAtivas(salao)).isZero();
    assertThat(ocupacoesAtivas(quadra)).isZero();
    assertThat(statusDa(reserva)).isEqualTo("CANCELADA");
    assertThat(reservar(painel, TERCA, item(quadra, horarioDaQuadra)))
        .hasStatus(HttpStatus.CREATED);
  }

  @Test
  void recusaCancelarItemDeOutraReservaOuListaVazia() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID outraQuadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID horarioDaOutra =
        criarHorario(painel, outraQuadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID reserva = idDaReserva(reservar(painel, TERCA, item(quadra, horario)));
    MvcTestResult outra = reservar(painel, TERCA, item(outraQuadra, horarioDaOutra));

    assertThat(cancelar(reserva, itensDoCancelamento(idsDosItens(outra).get(0))))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(cancelar(reserva, "{\"itens\": []}")).hasStatus(HttpStatus.BAD_REQUEST);
  }

  /** Ninguém paga pelo item que a arena cancelou, e cada item é descontado uma vez só. */
  @Test
  void cancelarItemDeReservaNaoPagaDescontaOPrecoDele() {
    Arena painel = criarArenaDoPainel();
    MvcTestResult criada = reservar(painel, TERCA, tresItens(painel));
    UUID reserva = idDaReserva(criada);
    List<UUID> itens = idsDosItens(criada);

    cancelar(reserva, itensDoCancelamento(itens.get(0)));
    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("150.50");
    assertThat(consultar(tokenDe(criada))).bodyJson().extractingPath("$.valor").isEqualTo(150.5);

    assertThat(cancelar(reserva, itensDoCancelamento(itens.get(0))))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("150.50");

    cancelar(reserva, itensDoCancelamento(itens.get(1)));
    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("50.50");
    assertThat(valorDa(reserva, "valor_calculado")).isEqualByComparingTo("230.50");
  }

  @Test
  void cancelarDoisItensDeUmaVezDescontaOsDois() {
    Arena painel = criarArenaDoPainel();
    MvcTestResult criada = reservar(painel, TERCA, tresItens(painel));
    UUID reserva = idDaReserva(criada);
    List<UUID> itens = idsDosItens(criada);

    cancelar(reserva, itensDoCancelamento(itens.get(0), itens.get(2)));

    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("100.00");
  }

  @Test
  void cancelarItemDescontaDoValorAjustadoSemPassarDeZero() {
    Arena painel = criarArenaDoPainel();
    MvcTestResult criada = lancar(TERCA, tresItens(painel), false);
    UUID reserva = idDaReserva(criada);
    List<UUID> itens = idsDosItens(criada);
    ajustar(reserva, "{\"valor\": 200}");

    cancelar(reserva, itensDoCancelamento(itens.get(0)));
    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("120.00");

    ajustar(reserva, "{\"valor\": 99.99}");
    cancelar(reserva, itensDoCancelamento(itens.get(1)));
    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("0.00");
    assertThat(valorDa(reserva, "valor_calculado")).isEqualByComparingTo("230.50");
  }

  @Test
  void cancelarMantemOValorDaReservaPagaEDaCanceladaPorInteiro() {
    Arena painel = criarArenaDoPainel();
    MvcTestResult criadaPaga = lancar(TERCA, tresItens(painel), true);
    UUID paga = idDaReserva(criadaPaga);
    UUID inteira = idDaReserva(reservar(painel, TERCA, tresItens(painel)));
    MvcTestResult criadaAosPoucos = reservar(painel, TERCA, tresItens(painel));
    UUID aosPoucos = idDaReserva(criadaAosPoucos);

    cancelar(paga, itensDoCancelamento(idsDosItens(criadaPaga).get(0)));
    cancelar(inteira, null);
    for (UUID item : idsDosItens(criadaAosPoucos)) {
      cancelar(aosPoucos, itensDoCancelamento(item));
    }

    assertThat(valorDa(paga, "valor")).isEqualByComparingTo("230.50");
    assertThat(valorDa(inteira, "valor")).isEqualByComparingTo("230.50");
    assertThat(statusDa(aosPoucos)).isEqualTo("CANCELADA");
    assertThat(valorDa(aosPoucos, "valor")).isEqualByComparingTo("50.50");
  }

  @Test
  void cancelamentoEsperaAAprovacaoEmAndamentoEMantemOValor() throws Exception {
    MvcTestResult criada = lancar(TERCA, tresItens(criarArenaDoPainel()), false);
    UUID reserva = idDaReserva(criada);

    MvcTestResult cancelamento =
        duranteAlteracao(
            reserva,
            "status = 'PAGA'",
            () -> cancelar(reserva, itensDoCancelamento(idsDosItens(criada).get(0))));

    assertThat(cancelamento).hasStatus(HttpStatus.NO_CONTENT);
    assertThat(statusDa(reserva)).isEqualTo("PAGA");
    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("230.50");
  }

  @Test
  void cancelamentoEsperaOAjusteEmAndamentoEDescontaDoValorNovo() throws Exception {
    MvcTestResult criada = lancar(TERCA, tresItens(criarArenaDoPainel()), false);
    UUID reserva = idDaReserva(criada);

    duranteAlteracao(
        reserva,
        "valor = 200",
        () -> cancelar(reserva, itensDoCancelamento(idsDosItens(criada).get(0))));

    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("120.00");
  }

  @Test
  void mensagemDaDependenciaDizOQueFalta() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID churrasqueira = criarAmbiente(arena, "CHURRASQUEIRA", null);
    criarRequisito(churrasqueira, null, "QUADRA");
    UUID horario = criarHorario(arena, churrasqueira, TODOS_OS_DIAS, "12:00", "23:00", "250.00");

    MvcTestResult resposta = reservar(arena, TERCA, item(churrasqueira, horario));

    assertThat(resposta).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(resposta).bodyJson().extractingPath("$.detail").asString().contains("uma quadra");
  }

  @Test
  void soAQuadraIncluidaSatisfazORequisitoDoSalao() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID salao = criarAmbiente(arena, "SALAO", null);
    UUID quadraExigida = criarQuadra(arena);
    UUID outraQuadra = criarQuadra(arena);
    criarRequisito(salao, quadraExigida, null);
    UUID horarioDoSalao = criarHorarioDoSalao(arena, salao, "14:00", "22:00");
    UUID horarioDeManha =
        criarHorario(arena, quadraExigida, TODOS_OS_DIAS, "10:00", "11:00", "100.00");

    MvcTestResult comOutraQuadraIncluida =
        reservar(
            arena,
            TERCA,
            itemDoSalao(salao, outraQuadra, horarioDoSalao)
                + ","
                + item(quadraExigida, horarioDeManha));
    MvcTestResult comAQuadraExigidaIncluida =
        reservar(arena, TERCA, itemDoSalao(salao, quadraExigida, horarioDoSalao));

    assertThat(comOutraQuadraIncluida).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(comAQuadraExigidaIncluida).hasStatus(HttpStatus.CREATED);
  }

  @Test
  void balcaoLancaReservaJaPaga() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");

    MvcTestResult resposta = lancar(TERCA, item(quadra, horario), true);

    assertThat(resposta).hasStatus(HttpStatus.CREATED);
    assertThat(resposta).bodyJson().extractingPath("$.status").isEqualTo("PAGA");
    assertThat(statusDa(idDaReserva(resposta))).isEqualTo("PAGA");
    assertThat(
            contar(
                "reserva WHERE id = '%s' AND espaco_id = '%s'"
                    .formatted(idDaReserva(resposta), painel.id())))
        .isEqualTo(1);
  }

  @Test
  void balcaoLancaReservaAindaNaoPaga() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");

    MvcTestResult resposta = lancar(TERCA, item(quadra, horario), false);

    assertThat(resposta).hasStatus(HttpStatus.CREATED);
    assertThat(statusDa(idDaReserva(resposta))).isEqualTo("AGUARDANDO_PAGAMENTO");
  }

  @Test
  void balcaoSegueAsValidacoesDoLinkPublico() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID dezenove = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID vinteUma = criarHorario(painel, quadra, TODOS_OS_DIAS, "21:00", "22:00", "100.00");
    UUID soDeQuarta = criarHorario(painel, quadra, "{3}", "08:00", "09:00", "100.00");
    UUID churrasqueira = criarAmbiente(painel, "CHURRASQUEIRA", null);
    criarRequisito(churrasqueira, null, "QUADRA");
    UUID horarioDaChurrasqueira =
        criarHorario(painel, churrasqueira, TODOS_OS_DIAS, "12:00", "23:00", "250.00");
    UUID salao = criarAmbiente(painel, "SALAO", null);
    UUID horarioDoSalao = criarHorarioDoSalao(painel, salao, "14:00", "22:00");

    Stream.of(
            lancar(TERCA, item(churrasqueira, horarioDaChurrasqueira), true),
            lancar(TERCA, item(salao, horarioDoSalao), true),
            lancar(TERCA, item(quadra, dezenove, vinteUma), true),
            lancar(TERCA, item(quadra, soDeQuarta), true),
            lancar(LocalDate.now().minusDays(2), item(quadra, dezenove), true))
        .forEach(resposta -> assertThat(resposta).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY));
    assertThat(contar("ocupacao WHERE ambiente_id = '" + quadra + "'")).isZero();
    assertThat(lancar(TERCA, itemDoSalao(salao, quadra, horarioDoSalao), true))
        .hasStatus(HttpStatus.CREATED);
  }

  @Test
  void balcaoRecusaPedidoSemNomeWhatsappOuSeEstaPaga() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    String completo =
        "{\"data\": \"%s\", \"nome\": \"Bia\", \"whatsapp\": \"1\", \"itens\": [%s], \"paga\": true}"
            .formatted(TERCA, item(quadra, horario));

    Stream.of("\"nome\": \"Bia\", ", "\"whatsapp\": \"1\", ", ", \"paga\": true")
        .forEach(campo ->
            assertThat(lancar(completo.replace(campo, ""))).hasStatus(HttpStatus.BAD_REQUEST));
    assertThat(contar("ocupacao WHERE ambiente_id = '" + quadra + "'")).isZero();
  }

  @Test
  void balcaoEmHorarioOcupadoDa409ESemGravarNada() {
    Arena painel = criarArenaDoPainel();
    UUID livre = criarQuadra(painel);
    UUID ocupada = criarQuadra(painel);
    UUID horarioLivre = criarHorario(painel, livre, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID horarioOcupado = criarHorario(painel, ocupada, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    assertThat(reservar(painel, TERCA, item(ocupada, horarioOcupado)))
        .hasStatus(HttpStatus.CREATED);
    int antes = contar("reserva WHERE espaco_id = '" + painel.id() + "'");

    MvcTestResult resposta =
        lancar(TERCA, item(livre, horarioLivre) + "," + item(ocupada, horarioOcupado), true);

    assertThat(resposta).hasStatus(HttpStatus.CONFLICT);
    assertThat(contar("reserva WHERE espaco_id = '" + painel.id() + "'")).isEqualTo(antes);
    assertThat(ocupacoesAtivas(livre)).isZero();
  }

  @Test
  void conflitoDizOAmbienteEOHorarioOcupadoSemDadosDeQuemReservou() throws Exception {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    nomear(quadra, "Quadra Central");
    UUID dezenove = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "19:30", "50.00");
    UUID dezenoveETrinta = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:30", "20:00", "50.00");
    assertThat(reservar(painel, TERCA, item(quadra, dezenoveETrinta)))
        .hasStatus(HttpStatus.CREATED);
    String osDois = item(quadra, dezenove, dezenoveETrinta);

    for (MvcTestResult resposta :
        List.of(lancar(TERCA, osDois, true), reservar(painel, TERCA, osDois))) {
      assertThat(resposta).hasStatus(HttpStatus.CONFLICT);
      assertThat(resposta.getResponse().getContentAsString(StandardCharsets.UTF_8))
          .contains("Quadra Central, das 19:30 às 20:00")
          .doesNotContain("Ana", "99999");
    }
    assertThat(ocupacoesAtivas(quadra)).isEqualTo(1);
  }

  @Test
  void linkPublicoIgnoraPagaNoCorpo() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");

    MvcTestResult resposta =
        post(
            arena,
            "{\"data\": \"%s\", \"nome\": \"Ana\", \"whatsapp\": \"1\", \"itens\": [%s], \"paga\": true, \"aceitouAvisoDePrivacidade\": true}"
                .formatted(TERCA, item(quadra, horario)));

    assertThat(resposta).hasStatus(HttpStatus.CREATED);
    assertThat(statusDa(idDaReserva(resposta))).isEqualTo("AGUARDANDO_PAGAMENTO");
  }

  @Test
  void ajustarOValorPreservaOValorCalculado() {
    Arena painel = criarArenaDoPainel();
    UUID reserva = reservaDoBalcaoAguardandoPagamento(painel);
    assertThat(valorDa(reserva, "valor_calculado")).isEqualByComparingTo("100.00");

    for (String novoValor : List.of("200.00", "0", "75.50")) {
      assertThat(ajustar(reserva, "{\"valor\": %s}".formatted(novoValor)))
          .hasStatus(HttpStatus.NO_CONTENT);
      assertThat(valorDa(reserva, "valor")).isEqualByComparingTo(novoValor);
      assertThat(valorDa(reserva, "valor_calculado")).isEqualByComparingTo("100.00");
    }
  }

  @Test
  void naoAjustaReservaPagaOuCancelada() {
    Arena painel = criarArenaDoPainel();
    UUID paga = reservaDoBalcaoAguardandoPagamento(painel);
    aprovar(paga);
    UUID cancelada = reservaDoBalcaoAguardandoPagamento(painel);
    cancelar(cancelada, null);

    for (UUID reserva : List.of(paga, cancelada)) {
      assertThat(ajustar(reserva, "{\"valor\": 200}")).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
      assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("100.00");
    }
  }

  @Test
  void naoAjustaReservaFeitaPeloLink() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID reserva = idDaReserva(reservar(painel, TERCA, item(quadra, horario)));

    assertThat(ajustar(reserva, "{\"valor\": 1}")).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("100.00");
  }

  @Test
  void recusaValorAusenteNegativoOuComMaisDeDuasCasas() {
    UUID reserva = reservaDoBalcaoAguardandoPagamento(criarArenaDoPainel());

    for (String corpo :
        List.of("{}", "{\"valor\": null}", "{\"valor\": -0.01}", "{\"valor\": 10.001}")) {
      assertThat(ajustar(reserva, corpo)).hasStatus(HttpStatus.BAD_REQUEST);
    }
    assertThat(valorDa(reserva, "valor")).isEqualByComparingTo("100.00");
  }

  /** Sem travar a linha, o ajuste lê o status antigo e o regrava por cima da aprovação. */
  @Test
  void ajusteEsperaAAprovacaoEmAndamentoENaoADesfaz() throws Exception {
    UUID reserva = reservaDoBalcaoAguardandoPagamento(criarArenaDoPainel());

    MvcTestResult ajuste =
        duranteAlteracao(reserva, "status = 'PAGA'", () -> ajustar(reserva, "{\"valor\": 50}"));

    assertThat(ajuste).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(statusDa(reserva)).isEqualTo("PAGA");
  }

  /** Faz o pedido enquanto outra transação altera a reserva, e só a confirma com ele à espera. */
  private MvcTestResult duranteAlteracao(
      UUID reserva, String alteracao, Callable<MvcTestResult> pedido) throws Exception {
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      return transacao
          .execute(emAndamento -> {
            jdbcClient
                .sql("UPDATE reserva SET " + alteracao + " WHERE id = :id")
                .param("id", reserva)
                .update();
            Future<MvcTestResult> pendente = executor.submit(pedido);
            await().until(() -> contar("pg_locks WHERE NOT granted") > 0);
            return pendente;
          })
          .get();
    } finally {
      executor.shutdown();
    }
  }

  /**
   * B para no Horário das 20:00, que outra transação segura e depois solta; A chega nesse
   * intervalo. Sem enfileirar as criações, A e B esperam um pelo outro, o banco aborta B e a recusa
   * cita um Horário que fica livre. A pausa passa do {@code deadlock_timeout} (1 s) para o abortado
   * ser B.
   */
  @Test
  void pedidosSimultaneosSoRecusamCitandoUmHorarioOcupado() throws Exception {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    nomear(quadra, "Quadra Disputada");
    UUID dezenove = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "19:30", "50.00");
    UUID dezenoveETrinta = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:30", "20:00", "50.00");
    UUID vinte = criarHorario(painel, quadra, TODOS_OS_DIAS, "20:00", "20:30", "50.00");
    UUID itemDeOutraData =
        idsDosItens(reservar(painel, TERCA.plusWeeks(1), item(quadra, vinte))).get(0);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      List<Future<MvcTestResult>> pedidos =
          transacao.execute(concorrente -> {
            concorrente.setRollbackOnly();
            ocuparNaTerca(quadra, itemDeOutraData, "20:00", "20:30");
            Future<MvcTestResult> pedidoB =
                executor.submit(
                    () -> reservar(painel, TERCA, item(quadra, dezenoveETrinta, vinte)));
            await().until(() -> contar("pg_locks WHERE NOT granted") == 1);
            Future<MvcTestResult> pedidoA =
                executor.submit(() -> lancar(TERCA, item(quadra, dezenove, dezenoveETrinta), true));
            await().until(() -> contar("pg_locks WHERE NOT granted") == 2);
            await().pollDelay(Duration.ofMillis(1500)).until(() -> true);
            return List.of(pedidoB, pedidoA);
          });

      assertThat(pedidos.get(0).get()).hasStatus(HttpStatus.CREATED);
      MvcTestResult recusa = pedidos.get(1).get();
      assertThat(recusa).hasStatus(HttpStatus.CONFLICT);
      assertThat(recusa)
          .bodyJson()
          .extractingPath("$.detail")
          .asString()
          .contains("Quadra Disputada, das 19:30 às 20:00");
    } finally {
      executor.shutdown();
    }
  }

  @Test
  void linkPublicoSemOAceiteDoAvisoEhRecusadoESemGravar() {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    String semAceite =
        "{\"data\": \"%s\", \"nome\": \"Ana\", \"whatsapp\": \"1\", \"itens\": [%s]}"
            .formatted(TERCA, item(quadra, horario));
    String recusado = semAceite.replaceFirst("\\{", "{\"aceitouAvisoDePrivacidade\": false, ");

    for (String corpo : List.of(semAceite, recusado)) {
      MvcTestResult resposta = post(arena, corpo);
      assertThat(resposta).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
      assertThat(resposta).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }
    assertThat(contar("reserva WHERE espaco_id = '" + arena.id() + "'")).isZero();
    assertThat(contar("ocupacao WHERE ambiente_id = '" + quadra + "'")).isZero();
  }

  @Test
  void oAceiteGravaOMomentoDoRelogioEOBalcaoNaoPedeAceite() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");

    Instant antes = relogio.instant();
    UUID peloLink = idDaReserva(reservar(painel, TERCA, item(quadra, horario)));
    Instant depois = relogio.instant();
    UUID peloBalcao = idDaReserva(lancar(TERCA.plusWeeks(1), item(quadra, horario), true));

    Instant aceite =
        jdbcClient
            .sql("SELECT aviso_aceito_em FROM reserva WHERE id = :id")
            .param("id", peloLink)
            .query(OffsetDateTime.class)
            .single()
            .toInstant();
    assertThat(aceite).isBetween(antes.minusMillis(1), depois.plusMillis(1));
    assertThat(contar("reserva WHERE id = '%s' AND aviso_aceito_em IS NULL".formatted(peloBalcao)))
        .isEqualTo(1);
  }

  @Test
  void cadaCriacaoDevolveUmTokenDe32BytesPeloLinkEPeloBalcao() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");

    String peloLink = tokenDe(reservar(painel, TERCA, item(quadra, horario)));
    String peloBalcao = tokenDe(lancar(TERCA.plusWeeks(1), item(quadra, horario), true));

    assertThat(List.of(peloLink, peloBalcao))
        .doesNotHaveDuplicates()
        .allMatch(token -> token.matches("[A-Za-z0-9_-]{43}"));
  }

  @Test
  void peloTokenAPessoaAcompanhaAReservaSemNomeNemWhatsapp() throws Exception {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    nomear(quadra, "Quadra Um");
    UUID churrasqueira = criarAmbiente(painel, "CHURRASQUEIRA", null);
    nomear(churrasqueira, "Churrasqueira Um");
    criarRequisito(churrasqueira, quadra, null);
    UUID horarioDaQuadra = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    UUID horarioDaChurrasqueira =
        criarHorario(painel, churrasqueira, TODOS_OS_DIAS, "12:00", "23:00", "250.00");
    MvcTestResult criada =
        reservar(
            painel,
            TERCA,
            item(quadra, horarioDaQuadra) + "," + item(churrasqueira, horarioDaChurrasqueira));
    String token = tokenDe(criada);
    UUID reserva = idDaReserva(criada);

    MvcTestResult consulta = consultar(token);

    assertThat(consulta).hasStatus(HttpStatus.OK);
    assertThat(consulta).bodyJson().extractingPath("$.data").isEqualTo(TERCA.toString());
    assertThat(consulta).bodyJson().extractingPath("$.fuso").isEqualTo(fusoDoPainel());
    assertThat(consulta).bodyJson().extractingPath("$.espaco").isEqualTo(doPainel("nome"));
    assertThat(consulta).bodyJson().extractingPath("$.slug").isEqualTo(doPainel("slug"));
    assertThat(consulta).bodyJson().extractingPath("$.status").isEqualTo("AGUARDANDO_PAGAMENTO");
    assertThat(consulta).bodyJson().extractingPath("$.valor").isEqualTo(350.0);
    // Em ordem de início, não de pedido.
    assertThat(consulta)
        .bodyJson()
        .extractingPath("$.itens[*].ambiente")
        .isEqualTo(List.of("Churrasqueira Um", "Quadra Um"));
    for (String campo : List.of("inicio", "fim")) {
      assertThat(consulta)
          .bodyJson()
          .extractingPath("$.itens[0]." + campo)
          .isEqualTo(lido(criada, "$.itens[1]." + campo));
    }
    assertThat(consulta)
        .bodyJson()
        .extractingPath("$.itens[*].cancelado")
        .isEqualTo(List.of(false, false));
    assertThat(consulta.getResponse().getContentAsString(StandardCharsets.UTF_8))
        .doesNotContain("Ana", "99999");

    aprovar(reserva);
    assertThat(consultar(token)).bodyJson().extractingPath("$.status").isEqualTo("PAGA");
    cancelar(reserva, itensDoCancelamento(idsDosItens(criada).get(1)));
    assertThat(consultar(token))
        .bodyJson()
        .extractingPath("$.itens[*].cancelado")
        .isEqualTo(List.of(true, false));
    cancelar(reserva, null);
    assertThat(consultar(token)).bodyJson().extractingPath("$.status").isEqualTo("CANCELADA");
  }

  @Test
  void salaoApareceComoUmItemSoNaConsulta() {
    Arena arena = criarArena("America/Boa_Vista");
    UUID salao = criarAmbiente(arena, "SALAO", null);
    UUID horarioDoSalao = criarHorarioDoSalao(arena, salao, "14:00", "22:00");
    UUID quadra = criarQuadra(arena);

    String token = tokenDe(reservar(arena, TERCA, itemDoSalao(salao, quadra, horarioDoSalao)));

    assertThat(consultar(token)).bodyJson().extractingPath("$.itens.length()").isEqualTo(1);
    assertThat(consultar(token))
        .bodyJson()
        .extractingPath("$.itens[0].inicio")
        .isEqualTo(TERCA + "T18:00:00Z");
  }

  @Test
  void semTokenValidoARespostaEhSempreOMesmo404() throws Exception {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    String token = tokenDe(reservar(arena, TERCA, item(quadra, horario)));
    Set<String> corpos = new HashSet<>();

    for (String autorizacao :
        Arrays.asList(null, "Basic abc", "Bearer", "Bearer ", "Bearer desconhecido", token)) {
      MvcTestResult resposta = consultarCom(autorizacao);
      assertThat(resposta).hasStatus(HttpStatus.NOT_FOUND);
      corpos.add(resposta.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    assertThat(corpos).hasSize(1);
  }

  @Test
  void painelGeraUmLinkNovoEOAntigoParaDeFuncionar() {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    MvcTestResult criada = reservar(painel, TERCA, item(quadra, horario));
    String antigo = tokenDe(criada);

    MvcTestResult gerado = gerarLink(idDaReserva(criada));

    assertThat(gerado).hasStatus(HttpStatus.OK);
    assertThat(consultar(antigo)).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(consultar(tokenDe(gerado))).hasStatus(HttpStatus.OK);
  }

  @Test
  void naoGeraLinkDeReservaDeOutroEspaco() {
    Arena outra = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(outra);
    UUID horario = criarHorario(outra, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    MvcTestResult criada = reservar(outra, TERCA, item(quadra, horario));

    assertThat(gerarLink(idDaReserva(criada))).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(consultar(tokenDe(criada))).hasStatus(HttpStatus.OK);
  }

  /** O Postgres detalha a linha recusada; a restrição temporária provoca essa recusa. */
  @Test
  void recusaDoBancoNaoLevaNomeNemWhatsappParaOLog(CapturedOutput saida) {
    Arena arena = criarArena("America/Sao_Paulo");
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    String corpo =
        "{\"data\": \"%s\", \"nome\": \"Nome Sigiloso\", \"whatsapp\": \"95988887777\", \"itens\": [%s], \"aceitouAvisoDePrivacidade\": true}"
            .formatted(TERCA, item(quadra, horario));
    jdbcClient
        .sql("ALTER TABLE reserva ADD CONSTRAINT so_do_teste CHECK (nome <> 'Nome Sigiloso')")
        .update();
    try {
      assertThat(post(arena, corpo)).hasFailed();
    } finally {
      jdbcClient.sql("ALTER TABLE reserva DROP CONSTRAINT so_do_teste").update();
    }

    assertThat(saida)
        .contains("violates check constraint \"so_do_teste\"")
        .doesNotContain("Nome Sigiloso", "95988887777", "Failing row");
  }

  /** Em TRACE o Spring MVC escreve os argumentos e o corpo da resposta: o pior caso. */
  @Test
  void oTokenNaoSaiNoLog(CapturedOutput saida) {
    Arena painel = criarArenaDoPainel();
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    LoggingSystem logs = LoggingSystem.get(getClass().getClassLoader());
    logs.setLogLevel("org.springframework.web", LogLevel.TRACE);
    try {
      MvcTestResult criada = reservar(painel, TERCA, item(quadra, horario));
      String antigo = tokenDe(criada);
      consultar(antigo);
      consultar(antigo + "x");
      String novo = tokenDe(gerarLink(idDaReserva(criada)));
      consultar(antigo);
      consultar(novo);

      assertThat(saida).contains("Writing [").doesNotContain(antigo, novo);
    } finally {
      logs.setLogLevel("org.springframework.web", null);
    }
  }

  private MvcTestResult consultar(String token) {
    return consultarCom("Bearer " + token);
  }

  private MvcTestResult consultarCom(String autorizacao) {
    var requisicao = mvc.get().uri("/api/publico/minha-reserva");
    if (autorizacao != null) {
      requisicao = requisicao.header("Authorization", autorizacao);
    }
    return requisicao.exchange();
  }

  private MvcTestResult gerarLink(UUID reservaId) {
    return mvc.post().uri("/api/painel/reservas/" + reservaId + "/link").exchange();
  }

  private static String tokenDe(MvcTestResult resposta) {
    return lido(resposta, "$.token");
  }

  private static <T> T lido(MvcTestResult resposta, String caminho) {
    return JsonPath.read(
        new String(resposta.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8),
        caminho);
  }

  private String fusoDoPainel() {
    return doPainel("fuso");
  }

  private String doPainel(String coluna) {
    return jdbcClient
        .sql("SELECT " + coluna + " FROM espaco WHERE id = :id")
        .param("id", espacoDoPainel)
        .query(String.class)
        .single();
  }

  /** Outros testes mudam o fuso do Espaço do painel, então o intervalo vem do fuso gravado. */
  private void ocuparNaTerca(UUID ambienteId, UUID itemId, String inicio, String fim) {
    jdbcClient
        .sql(
            """
            INSERT INTO ocupacao (espaco_id, ambiente_id, reserva_ambiente_id, inicio, fim)
            SELECT id, :ambiente, :item,
                (:data::date + :inicio::time) AT TIME ZONE fuso,
                (:data::date + :fim::time) AT TIME ZONE fuso
            FROM espaco WHERE id = :espaco
            """)
        .param("espaco", espacoDoPainel)
        .param("ambiente", ambienteId)
        .param("item", itemId)
        .param("data", TERCA.toString())
        .param("inicio", inicio)
        .param("fim", fim)
        .update();
  }

  /** Quadras novas de R$ 80, R$ 100 e R$ 50,50, sem dependência entre elas: R$ 230,50 ao todo. */
  private String tresItens(Arena painel) {
    return Stream.of("80.00", "100.00", "50.50")
        .map(preco -> {
          UUID quadra = criarQuadra(painel);
          return item(quadra, criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", preco));
        })
        .collect(Collectors.joining(","));
  }

  private UUID reservaDoBalcaoAguardandoPagamento(Arena painel) {
    UUID quadra = criarQuadra(painel);
    UUID horario = criarHorario(painel, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    return idDaReserva(lancar(TERCA, item(quadra, horario), false));
  }

  private MvcTestResult ajustar(UUID reservaId, String corpoJson) {
    return mvc.patch()
        .uri("/api/painel/reservas/" + reservaId)
        .contentType(MediaType.APPLICATION_JSON)
        .content(corpoJson)
        .exchange();
  }

  private BigDecimal valorDa(UUID reservaId, String coluna) {
    return jdbcClient
        .sql("SELECT " + coluna + " FROM reserva WHERE id = :id")
        .param("id", reservaId)
        .query(BigDecimal.class)
        .single();
  }

  private MvcTestResult lancar(LocalDate data, String itensJson, boolean paga) {
    return lancar(
        "{\"data\": \"%s\", \"nome\": \"Bia\", \"whatsapp\": \"95999990000\", \"itens\": [%s], \"paga\": %s}"
            .formatted(data, itensJson, paga));
  }

  private MvcTestResult lancar(String corpoJson) {
    return mvc.post()
        .uri("/api/painel/reservas")
        .contentType(MediaType.APPLICATION_JSON)
        .content(corpoJson)
        .exchange();
  }

  private MvcTestResult cancelar(UUID reservaId, String corpoJson) {
    var requisicao = mvc.post().uri("/api/painel/reservas/" + reservaId + "/cancelar");
    if (corpoJson != null) {
      requisicao = requisicao.contentType(MediaType.APPLICATION_JSON).content(corpoJson);
    }
    return requisicao.exchange();
  }

  private static String itensDoCancelamento(UUID... itemIds) {
    return "{\"itens\": [%s]}"
        .formatted(Stream.of(itemIds).map(id -> "\"" + id + "\"").collect(Collectors.joining(",")));
  }

  private List<UUID> idsDosItens(MvcTestResult resposta) {
    String corpo =
        new String(resposta.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    List<String> ids = JsonPath.read(corpo, "$.itens[*].id");
    return ids.stream().map(UUID::fromString).toList();
  }

  private String statusDa(UUID reservaId) {
    return jdbcClient
        .sql("SELECT status FROM reserva WHERE id = :id")
        .param("id", reservaId)
        .query(String.class)
        .single();
  }

  private int ocupacoesAtivas(UUID ambienteId) {
    return contar("ocupacao WHERE ativa AND ambiente_id = '" + ambienteId + "'");
  }

  private MvcTestResult reservarSalaoComQuadra(
      Arena arena, UUID salao, UUID horarioDoSalao, String modalidade, LocalDate data) {
    UUID quadra = criarAmbiente(arena, "QUADRA", modalidade);
    return reservar(arena, data, itemDoSalao(salao, quadra, horarioDoSalao));
  }

  private MvcTestResult reservarDasDezenoveAsVinte(Arena arena) {
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    return reservar(arena, TERCA, item(quadra, horario));
  }

  private MvcTestResult reservar(Arena arena, LocalDate data, String itensJson) {
    String itens = itensJson.startsWith("[") ? itensJson : "[" + itensJson + "]";
    return post(
        arena,
        "{\"data\": \"%s\", \"nome\": \"Ana\", \"whatsapp\": \"+55 95 99999-0000\", \"itens\": %s, \"aceitouAvisoDePrivacidade\": true}"
            .formatted(data, itens));
  }

  private MvcTestResult post(Arena arena, String corpoJson) {
    return mvc.post()
        .uri("/api/publico/" + arena.slug() + "/reservas")
        .contentType(MediaType.APPLICATION_JSON)
        .content(corpoJson)
        .exchange();
  }

  private MvcTestResult aprovar(UUID reservaId) {
    return mvc.post().uri("/api/painel/reservas/" + reservaId + "/aprovar").exchange();
  }

  private UUID idDaReserva(MvcTestResult resposta) {
    assertThat(resposta).hasStatus(HttpStatus.CREATED);
    String corpo =
        new String(resposta.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    return UUID.fromString(JsonPath.read(corpo, "$.id"));
  }

  private static String itemDoSalao(UUID salao, UUID quadraIncluida, UUID... horarioIds) {
    return item(salao, horarioIds)
        .replace("}", ", \"quadraIncluidaId\": \"%s\"}".formatted(quadraIncluida));
  }

  private static String item(UUID ambienteId, UUID... horarioIds) {
    String horarios =
        Stream.of(horarioIds).map(id -> "\"" + id + "\"").collect(Collectors.joining(","));
    return "{\"ambienteId\": \"%s\", \"horarioIds\": [%s]}".formatted(ambienteId, horarios);
  }

  private int contar(String tabelaEFiltro) {
    return jdbcClient.sql("SELECT count(*) FROM " + tabelaEFiltro).query(Integer.class).single();
  }

  private Arena criarArena(String fuso) {
    UUID id = UUID.randomUUID();
    return inserirArena(id, "arena-" + id, fuso);
  }

  private Arena criarArenaDoPainel() {
    return inserirArena(espacoDoPainel, "arena-do-painel", "America/Sao_Paulo");
  }

  private Arena inserirArena(UUID id, String slug, String fuso) {
    jdbcClient
        .sql(
            """
            INSERT INTO espaco (id, nome, slug, fuso) VALUES (:id, 'Arena de teste', :slug, :fuso)
            ON CONFLICT (id) DO NOTHING
            """)
        .param("id", id)
        .param("slug", slug)
        .param("fuso", fuso)
        .update();
    return new Arena(
        id,
        jdbcClient
            .sql("SELECT slug FROM espaco WHERE id = :id")
            .param("id", id)
            .query(String.class)
            .single());
  }

  private UUID criarQuadra(Arena arena) {
    return criarAmbiente(arena, "QUADRA", "SOCIETY");
  }

  private UUID criarAmbiente(Arena arena, String tipo, String modalidade) {
    return jdbcClient
        .sql(
            """
            INSERT INTO ambiente (espaco_id, nome, tipo, modalidade)
            VALUES (:espacoId, 'Ambiente', :tipo, :modalidade) RETURNING id
            """)
        .param("espacoId", arena.id())
        .param("tipo", tipo)
        .param("modalidade", modalidade)
        .query(UUID.class)
        .single();
  }

  private void nomear(UUID ambienteId, String nome) {
    jdbcClient
        .sql("UPDATE ambiente SET nome = :nome WHERE id = :id")
        .param("nome", nome)
        .param("id", ambienteId)
        .update();
  }

  private void criarRequisito(UUID ambienteId, UUID requerAmbienteId, String requerTipo) {
    jdbcClient
        .sql(
            """
            INSERT INTO ambiente_requisito (ambiente_id, requer_ambiente_id, requer_tipo)
            VALUES (:ambienteId, :requerAmbienteId, :requerTipo)
            """)
        .param("ambienteId", ambienteId)
        .param("requerAmbienteId", requerAmbienteId)
        .param("requerTipo", requerTipo)
        .update();
  }

  /** Horário do salão: sem preço único, com um preço por modalidade da quadra. */
  private UUID criarHorarioDoSalao(Arena arena, UUID salao, String inicio, String fim) {
    UUID horario =
        jdbcClient
            .sql(
                """
                INSERT INTO horario (espaco_id, ambiente_id, dias, inicio, fim, preco)
                VALUES (:espacoId, :salao, :dias::int[], :inicio::time, :fim::time, NULL)
                RETURNING id
                """)
            .param("espacoId", arena.id())
            .param("salao", salao)
            .param("dias", TODOS_OS_DIAS)
            .param("inicio", inicio)
            .param("fim", fim)
            .query(UUID.class)
            .single();
    jdbcClient
        .sql(
            """
            INSERT INTO horario_preco_modalidade (horario_id, modalidade, preco)
            VALUES (:id, 'SOCIETY', 400), (:id, 'FUTSAL', 380), (:id, 'FUTEVOLEI', 350)
            """)
        .param("id", horario)
        .update();
    return horario;
  }

  private UUID criarHorario(
      Arena arena, UUID ambienteId, String dias, String inicio, String fim, String preco) {
    return jdbcClient
        .sql(
            """
            INSERT INTO horario (espaco_id, ambiente_id, dias, inicio, fim, preco)
            VALUES (:espacoId, :ambienteId, :dias::int[], :inicio::time, :fim::time, :preco::numeric)
            RETURNING id
            """)
        .param("espacoId", arena.id())
        .param("ambienteId", ambienteId)
        .param("dias", dias)
        .param("inicio", inicio)
        .param("fim", fim)
        .param("preco", preco)
        .query(UUID.class)
        .single();
  }
}
