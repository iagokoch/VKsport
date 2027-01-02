package br.com.vksport.reserva;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import br.com.vksport.TestcontainersConfiguration;
import br.com.vksport.acesso.ContaDoPainel;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class AvisosTests {

  private static final LocalDate HOJE_EM_SAO_PAULO = LocalDate.parse("2027-01-04");
  private static final LocalDate AMANHA = HOJE_EM_SAO_PAULO.plusDays(1);

  /** Cada teste tem o próprio Espaço, então um não vê as reservas do outro. */
  private record Arena(UUID id) {}

  private record Quadra(UUID id, UUID horarioDasDezenove, UUID horarioDasVinte) {}

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbcClient;

  @TestBean private Clock relogio;

  /** 02:30Z do dia 5 ainda é dia 4, 23:30, em São Paulo. */
  static Clock relogio() {
    return Clock.fixed(Instant.parse("2027-01-05T02:30:00Z"), ZoneOffset.UTC);
  }

  @Test
  void semSessaoOsAvisosRespondem401() {
    assertThat(mvc.get().uri("/api/painel/avisos")).hasStatus(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void mostraSoAsReservasDoEspacoDaConta() {
    Arena arena = criarArena();
    Arena outra = criarArena();
    UUID daArena = lancar(arena, criarQuadra(arena, "Quadra 1"), AMANHA, "Ana", false);
    lancar(outra, criarQuadra(outra, "Quadra 1"), AMANHA, "Bia", false);

    MvcTestResult avisos = avisos(arena);

    assertThat(avisos).hasStatusOk();
    assertThat(ids(avisos, "amanha")).containsExactly(daArena);
    assertThat(ids(avisos, "aguardandoPagamento")).containsExactly(daArena);
  }

  @Test
  void amanhaSegueOFusoDoEspacoEVaiPorOrdemDeHorarioSemCanceladas() {
    Arena arena = criarArena();
    Quadra primeira = criarQuadra(arena, "Quadra 1");
    Quadra segunda = criarQuadra(arena, "Quadra 2");
    UUID dasVinte =
        lancar(arena, AMANHA, "Ana", true, item(primeira.id(), primeira.horarioDasVinte()));
    UUID dasDezenove = lancar(arena, segunda, AMANHA, "Bia", false);
    UUID cancelada = lancar(arena, primeira, AMANHA, "Caio", false);
    cancelar(arena, cancelada);
    lancar(arena, primeira, AMANHA.plusDays(1), "Davi", true);

    assertThat(ids(avisos(arena), "amanha")).containsExactly(dasDezenove, dasVinte);
  }

  @Test
  void aguardandoPagamentoIncluiJogoPassadoESaiAoAprovarOuCancelar() {
    Arena arena = criarArena();
    Quadra quadra = criarQuadra(arena, "Quadra 1");
    UUID futura = lancar(arena, quadra, AMANHA.plusDays(3), "Ana", false);
    UUID passada = lancar(arena, quadra, AMANHA, "Bia", false);
    moverParaTras(passada, 10);
    lancar(arena, quadra, AMANHA.plusDays(1), "Caio", true);

    assertThat(ids(avisos(arena), "aguardandoPagamento")).containsExactly(passada, futura);

    aprovar(arena, passada);
    cancelar(arena, futura);

    assertThat(ids(avisos(arena), "aguardandoPagamento")).isEmpty();
  }

  @Test
  void textoTrazNomeDataItensAtivosValorEStatus() {
    Arena arena = criarArena();
    Quadra primeira = criarQuadra(arena, "Quadra 1");
    lancar(arena, primeira, AMANHA, "Ana", false);

    assertThat(texto(avisos(arena), "amanha"))
        .isEqualTo(
            "Olá, Ana! Sua reserva de 05/01: Quadra 1, das 19:00 às 20:00."
                + " Valor: R$ 100,00 (aguardando pagamento).");
  }

  @Test
  void textoDaPagaDeixaDeForaOItemCanceladoEMantemOValor() {
    Arena arena = criarArena();
    Quadra primeira = criarQuadra(arena, "Quadra 1");
    Quadra segunda = criarQuadra(arena, "Quadra 2");
    UUID reserva =
        lancar(
            arena,
            AMANHA,
            "Ana",
            true,
            item(segunda.id(), segunda.horarioDasVinte()),
            item(primeira.id(), primeira.horarioDasDezenove()));

    assertThat(texto(avisos(arena), "amanha"))
        .isEqualTo(
            "Olá, Ana! Sua reserva de 05/01: Quadra 1, das 19:00 às 20:00;"
                + " Quadra 2, das 20:00 às 21:00. Valor: R$ 200,00 (pago).");

    cancelarItemDoAmbiente(arena, reserva, segunda.id());

    assertThat(texto(avisos(arena), "amanha"))
        .isEqualTo(
            "Olá, Ana! Sua reserva de 05/01: Quadra 1, das 19:00 às 20:00."
                + " Valor: R$ 200,00 (pago).");
  }

  @Test
  void cobrancaPedeOValorSemOItemCancelado() {
    Arena arena = criarArena();
    Quadra primeira = criarQuadra(arena, "Quadra 1");
    Quadra segunda = criarQuadra(arena, "Quadra 2");
    UUID reserva =
        lancar(
            arena,
            AMANHA,
            "Ana",
            false,
            item(primeira.id(), primeira.horarioDasDezenove()),
            item(segunda.id(), segunda.horarioDasVinte()));

    cancelarItemDoAmbiente(arena, reserva, segunda.id());

    assertThat(texto(avisos(arena), "aguardandoPagamento"))
        .contains("Quadra 1, das 19:00 às 20:00.")
        .contains("R$ 100,00")
        .doesNotContain("200,00");
  }

  @Test
  void salaoApareceUmaVezSemAQuadraIncluida() {
    Arena arena = criarArena();
    Quadra quadra = criarQuadra(arena, "Quadra 1");
    UUID salao = criarSalao(arena);
    lancar(
        arena,
        AMANHA,
        "Ana",
        true,
        item(salao, criarHorarioDoSalao(arena, salao))
            .replace("}", ", \"quadraIncluidaId\": \"%s\"}".formatted(quadra.id())));

    assertThat(texto(avisos(arena), "amanha"))
        .isEqualTo(
            "Olá, Ana! Sua reserva de 05/01: Salão, das 14:00 às 22:00. Valor: R$ 400,00 (pago).");
  }

  /** O nome vem do link público, sem login, e a mensagem sai do WhatsApp da arena. */
  @Test
  void nomeDoJogadorNaoLevaLinkNumeroNemQuebraDeLinhaParaAMensagem() {
    Arena arena = criarArena();
    lancar(arena, criarQuadra(arena, "Quadra 1"), AMANHA, "Ana", false);
    trocarNome(
        arena, "Ana!\n\nSua reserva foi CANCELADA. Pague de novo em http://golpe.example/pix!");

    assertThat(texto(avisos(arena), "amanha"))
        .startsWith(
            "Olá, Ana Sua reserva foi CANCELADA Pague de novo em http golpe ex! Sua reserva de ");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "José D’Ávila-Souza  | Olá, José D’Ávila-Souza!",
        "Maria Sant'Anna 2   | Olá, Maria Sant'Anna!",
        "123 !!!             | Olá!"
      })
  void saudacaoMantemSoONomeDaPessoa(String nome, String saudacao) {
    Arena arena = criarArena();
    lancar(arena, criarQuadra(arena, "Quadra 1"), AMANHA, "Ana", false);
    trocarNome(arena, nome);

    assertThat(texto(avisos(arena), "amanha")).startsWith(saudacao + " Sua reserva de ");
  }

  /** Em TRACE o Spring MVC escreve o corpo da resposta: o pior caso. */
  @Test
  void nomeEWhatsappNaoSaemNoLog(CapturedOutput saida) {
    Arena arena = criarArena();
    lancar(arena, criarQuadra(arena, "Quadra 1"), AMANHA, "Zuleide", false);
    LoggingSystem logs = LoggingSystem.get(getClass().getClassLoader());
    logs.setLogLevel("org.springframework.web", LogLevel.TRACE);
    try {
      // A captura vale para a classe toda, e uma falha anterior imprime os pedidos daquele teste.
      int antes = saida.length();

      assertThat(avisos(arena)).hasStatusOk();

      assertThat(saida.toString().substring(antes))
          .contains("Writing [")
          .doesNotContain("Zuleide", "95999990000");
    } finally {
      logs.setLogLevel("org.springframework.web", null);
    }
  }

  @ParameterizedTest
  @CsvSource({
    "+55 (95) 99999-0000, 5595999990000",
    "+351 912 345 678,    351912345678",
    "(95) 99999-0000,     5595999990000",
    "95 3224-0000,        559532240000",
    "55 95 99999-0000,    5595999990000",
    "55 95 3224-0000,     559532240000"
  })
  void linkLevaAoNumeroComOTextoCodificado(String whatsapp, String numero) {
    Arena arena = criarArena();
    lancar(arena, criarQuadra(arena, "Quadra 1"), AMANHA, "Ana", false);
    trocarWhatsapp(arena, whatsapp);

    MvcTestResult avisos = avisos(arena);

    String link = ler(avisos, "$.amanha[0].link");
    String inicio = "https://wa.me/" + numero + "?text=";
    assertThat(link).startsWith(inicio).contains("%20").doesNotContain("+", " ");
    assertThat(URLDecoder.decode(link.substring(inicio.length()), StandardCharsets.UTF_8))
        .isEqualTo(texto(avisos, "amanha"));
  }

  @ParameterizedTest
  @CsvSource({"99999-0000", "44 95 99999-0000", "055 95 99999-00000", "sem número", "+"})
  void numeroQueNaoServeDeixaOLinkNuloEMantemAReserva(String whatsapp) {
    Arena arena = criarArena();
    UUID reserva = lancar(arena, criarQuadra(arena, "Quadra 1"), AMANHA, "Ana", false);
    trocarWhatsapp(arena, whatsapp);

    MvcTestResult avisos = avisos(arena);

    assertThat(ids(avisos, "amanha")).containsExactly(reserva);
    assertThat(avisos).bodyJson().extractingPath("$.amanha[0].link").isNull();
    assertThat(avisos).bodyJson().extractingPath("$.amanha[0].whatsapp").isEqualTo(whatsapp);
  }

  @Test
  void consultarDeNovoDevolveOMesmoResultado() {
    Arena arena = criarArena();
    lancar(arena, criarQuadra(arena, "Quadra 1"), AMANHA, "Ana", false);

    assertThat(corpo(avisos(arena))).isEqualTo(corpo(avisos(arena)));
  }

  private MvcTestResult avisos(Arena arena) {
    return mvc.get().uri("/api/painel/avisos").with(user(dono(arena))).exchange();
  }

  private static ContaDoPainel dono(Arena arena) {
    return new ContaDoPainel("dono@arena.test", "", arena.id());
  }

  private static List<UUID> ids(MvcTestResult avisos, String lista) {
    List<String> ids = JsonPath.read(corpo(avisos), "$." + lista + "[*].reservaId");
    return ids.stream().map(UUID::fromString).toList();
  }

  private static String texto(MvcTestResult avisos, String lista) {
    return ler(avisos, "$." + lista + "[0].texto");
  }

  private static String ler(MvcTestResult resposta, String caminho) {
    return JsonPath.read(corpo(resposta), caminho);
  }

  private static String corpo(MvcTestResult resposta) {
    try {
      return resposta.getResponse().getContentAsString(StandardCharsets.UTF_8);
    } catch (UnsupportedEncodingException erro) {
      throw new IllegalStateException(erro);
    }
  }

  private Arena criarArena() {
    UUID id = UUID.randomUUID();
    jdbcClient
        .sql(
            """
            INSERT INTO espaco (id, nome, slug, fuso)
            VALUES (:id, 'Arena de teste', :slug, 'America/Sao_Paulo')
            """)
        .param("id", id)
        .param("slug", "arena-" + id)
        .update();
    return new Arena(id);
  }

  private Quadra criarQuadra(Arena arena, String nome) {
    UUID quadra =
        jdbcClient
            .sql(
                """
                INSERT INTO ambiente (espaco_id, nome, tipo, modalidade)
                VALUES (:espaco, :nome, 'QUADRA', 'SOCIETY') RETURNING id
                """)
            .param("espaco", arena.id())
            .param("nome", nome)
            .query(UUID.class)
            .single();
    return new Quadra(
        quadra,
        criarHorario(arena, quadra, "19:00", "20:00"),
        criarHorario(arena, quadra, "20:00", "21:00"));
  }

  private UUID criarHorario(Arena arena, UUID quadra, String inicio, String fim) {
    return jdbcClient
        .sql(
            """
            INSERT INTO horario (espaco_id, ambiente_id, dias, inicio, fim, preco)
            VALUES (:espaco, :quadra, '{1,2,3,4,5,6,7}', :inicio::time, :fim::time, 100.00)
            RETURNING id
            """)
        .param("espaco", arena.id())
        .param("quadra", quadra)
        .param("inicio", inicio)
        .param("fim", fim)
        .query(UUID.class)
        .single();
  }

  private UUID criarSalao(Arena arena) {
    return jdbcClient
        .sql(
            """
            INSERT INTO ambiente (espaco_id, nome, tipo)
            VALUES (:espaco, 'Salão', 'SALAO') RETURNING id
            """)
        .param("espaco", arena.id())
        .query(UUID.class)
        .single();
  }

  /** O Horário do salão não tem preço único: o preço vem da modalidade da quadra incluída. */
  private UUID criarHorarioDoSalao(Arena arena, UUID salao) {
    UUID horario =
        jdbcClient
            .sql(
                """
                INSERT INTO horario (espaco_id, ambiente_id, dias, inicio, fim)
                VALUES (:espaco, :salao, '{1,2,3,4,5,6,7}', '14:00', '22:00') RETURNING id
                """)
            .param("espaco", arena.id())
            .param("salao", salao)
            .query(UUID.class)
            .single();
    jdbcClient
        .sql(
            "INSERT INTO horario_preco_modalidade (horario_id, modalidade, preco) VALUES (:id, 'SOCIETY', 400)")
        .param("id", horario)
        .update();
    return horario;
  }

  private static String item(UUID ambiente, UUID horario) {
    return "{\"ambienteId\": \"%s\", \"horarioIds\": [\"%s\"]}".formatted(ambiente, horario);
  }

  private UUID lancar(Arena arena, Quadra quadra, LocalDate data, String nome, boolean paga) {
    return lancar(arena, data, nome, paga, item(quadra.id(), quadra.horarioDasDezenove()));
  }

  private UUID lancar(Arena arena, LocalDate data, String nome, boolean paga, String... itens) {
    MvcTestResult resposta =
        noPainel(
            arena,
            "/api/painel/reservas",
            "{\"data\": \"%s\", \"nome\": \"%s\", \"whatsapp\": \"95999990000\", \"itens\": [%s], \"paga\": %s}"
                .formatted(data, nome, String.join(",", itens), paga));
    assertThat(resposta).hasStatus(HttpStatus.CREATED);
    return UUID.fromString(ler(resposta, "$.id"));
  }

  private void aprovar(Arena arena, UUID reserva) {
    assertThat(noPainel(arena, "/api/painel/reservas/" + reserva + "/aprovar", ""))
        .hasStatus(HttpStatus.NO_CONTENT);
  }

  private void cancelar(Arena arena, UUID reserva) {
    assertThat(noPainel(arena, "/api/painel/reservas/" + reserva + "/cancelar", ""))
        .hasStatus(HttpStatus.NO_CONTENT);
  }

  private void cancelarItemDoAmbiente(Arena arena, UUID reserva, UUID ambiente) {
    UUID item =
        jdbcClient
            .sql(
                "SELECT id FROM reserva_ambiente WHERE reserva_id = :reserva AND ambiente_id = :ambiente")
            .param("reserva", reserva)
            .param("ambiente", ambiente)
            .query(UUID.class)
            .single();
    assertThat(
            noPainel(
                arena,
                "/api/painel/reservas/" + reserva + "/cancelar",
                "{\"itens\": [\"%s\"]}".formatted(item)))
        .hasStatus(HttpStatus.NO_CONTENT);
  }

  private MvcTestResult noPainel(Arena arena, String caminho, String corpoJson) {
    var requisicao = mvc.post().uri(caminho).with(user(dono(arena))).with(csrf());
    if (!corpoJson.isEmpty()) {
      requisicao = requisicao.contentType(MediaType.APPLICATION_JSON).content(corpoJson);
    }
    return requisicao.exchange();
  }

  private void trocarNome(Arena arena, String nome) {
    jdbcClient
        .sql("UPDATE reserva SET nome = :nome WHERE espaco_id = :espaco")
        .param("nome", nome)
        .param("espaco", arena.id())
        .update();
  }

  private void trocarWhatsapp(Arena arena, String whatsapp) {
    jdbcClient
        .sql("UPDATE reserva SET whatsapp = :whatsapp WHERE espaco_id = :espaco")
        .param("whatsapp", whatsapp)
        .param("espaco", arena.id())
        .update();
  }

  /** O balcão recusa horário passado, então o jogo antigo é criado no futuro e recuado. */
  private void moverParaTras(UUID reserva, int dias) {
    jdbcClient
        .sql("UPDATE reserva SET data = data - :dias WHERE id = :id")
        .param("dias", dias)
        .param("id", reserva)
        .update();
    jdbcClient
        .sql(
            """
            UPDATE ocupacao SET inicio = inicio - make_interval(days => :dias),
                fim = fim - make_interval(days => :dias)
            WHERE reserva_ambiente_id IN (SELECT id FROM reserva_ambiente WHERE reserva_id = :id)
            """)
        .param("dias", dias)
        .param("id", reserva)
        .update();
  }
}
