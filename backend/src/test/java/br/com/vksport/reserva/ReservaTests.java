package br.com.vksport.reserva;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.vksport.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ReservaTests {

  private static final String TODOS_OS_DIAS = "{1,2,3,4,5,6,7}";
  private static final LocalDate TERCA =
      LocalDate.now().plusMonths(1).with(TemporalAdjusters.next(DayOfWeek.TUESDAY));

  private record Arena(UUID id, String slug) {}

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbcClient;

  @Value("${vksport.painel.espaco-id}")
  private UUID espacoDoPainel;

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

  private MvcTestResult reservarDasDezenoveAsVinte(Arena arena) {
    UUID quadra = criarQuadra(arena);
    UUID horario = criarHorario(arena, quadra, TODOS_OS_DIAS, "19:00", "20:00", "100.00");
    return reservar(arena, TERCA, item(quadra, horario));
  }

  private MvcTestResult reservar(Arena arena, LocalDate data, String itensJson) {
    String itens = itensJson.startsWith("[") ? itensJson : "[" + itensJson + "]";
    return post(
        arena,
        "{\"data\": \"%s\", \"nome\": \"Ana\", \"whatsapp\": \"+55 95 99999-0000\", \"itens\": %s}"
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
    return jdbcClient
        .sql("SELECT id FROM reserva ORDER BY criado_em DESC, id DESC LIMIT 1")
        .query(UUID.class)
        .single();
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
    return jdbcClient
        .sql(
            """
            INSERT INTO ambiente (espaco_id, nome, tipo, modalidade)
            VALUES (:espacoId, 'Society', 'QUADRA', 'SOCIETY') RETURNING id
            """)
        .param("espacoId", arena.id())
        .query(UUID.class)
        .single();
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
