package br.com.vksport.acesso;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.vksport.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** O dono B tenta cada rota do painel contra os dados da arena A, pela cadeia real. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class IsolamentoDoPainelTests {

  private static final String SENHA = "senha-so-de-teste";

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private PasswordEncoder senhas;

  private UUID espacoA;
  private UUID espacoB;
  private UUID quadraA;
  private UUID quadraB;
  private UUID horarioA;

  @BeforeAll
  void criarDoisEspacos() {
    espacoA = criarEspacoComDono("isola-a", "isola-a@arena.test");
    espacoB = criarEspacoComDono("isola-b", "isola-b@arena.test");
    quadraA = criarQuadra(espacoA, "Quadra A");
    quadraB = criarQuadra(espacoB, "Quadra B");
    horarioA =
        jdbc.sql(
                """
                INSERT INTO horario (espaco_id, ambiente_id, dias, inicio, fim, preco)
                VALUES (:e, :a, '{1,2,3,4,5,6,7}', '18:00', '19:00', 100) RETURNING id
                """)
            .param("e", espacoA)
            .param("a", quadraA)
            .query(UUID.class)
            .single();
  }

  @Test
  void agendaDoPainelMostraSoOsAmbientesDoDono() throws Exception {
    MvcTestResult resposta =
        mvc.get().uri("/api/painel/agenda?data=2027-01-05").session(entrarComoB()).exchange();

    assertThat(resposta).hasStatus(HttpStatus.OK);
    String corpo = resposta.getResponse().getContentAsString();
    assertThat(corpo).contains(quadraB.toString()).doesNotContain(quadraA.toString());
    assertThat(JsonPath.<String>read(corpo, "$.slug")).isEqualTo("isola-b");
  }

  @Test
  void naoAjustaOValorDeReservaAlheia() {
    UUID reserva = criarReservaDeA();

    assertThat(enviar(HttpMethod.PATCH, "/api/painel/reservas/" + reserva, "{\"valor\":1}"))
        .hasStatus(HttpStatus.NOT_FOUND);
    assertThat(contar("reserva WHERE id = '" + reserva + "' AND valor = 100")).isEqualTo(1);
  }

  @Test
  void naoLancaReservaComAmbienteAlheio() {
    int antes = contar("reserva");

    assertThat(enviar(HttpMethod.POST, "/api/painel/reservas", lancamentoNaQuadraA()))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(contar("reserva")).isEqualTo(antes);
    assertThat(contar("ocupacao WHERE ambiente_id = '" + quadraA + "'")).isZero();
  }

  @Test
  void lancarAjustarEGerarLinkSemSessaoDao401ESemTokenCsrfDao403() {
    UUID reserva = criarReservaDeA();
    Cookie token = tokenCsrf();
    MockHttpSession sessao = entrarComoB();

    for (var rota :
        java.util.Map.of(
                "/api/painel/reservas",
                HttpMethod.POST,
                "/api/painel/reservas/" + reserva,
                HttpMethod.PATCH,
                "/api/painel/reservas/" + reserva + "/link",
                HttpMethod.POST)
            .entrySet()) {
      assertThat(
              mvc.method(rota.getValue())
                  .uri(rota.getKey())
                  .cookie(token)
                  .header("X-XSRF-TOKEN", token.getValue())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .hasStatus(HttpStatus.UNAUTHORIZED);
      assertThat(
              mvc.method(rota.getValue())
                  .uri(rota.getKey())
                  .session(sessao)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .hasStatus(HttpStatus.FORBIDDEN);
    }
  }

  @Test
  void naoCriaHorarioNoAmbienteAlheio() {
    MvcTestResult resposta =
        enviar(
            HttpMethod.POST,
            "/api/painel/ambientes/" + quadraA + "/horarios",
            "{\"dias\":[1],\"inicio\":\"08:00\",\"fim\":\"09:00\",\"preco\":50}");

    assertThat(resposta).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(contar("horario WHERE ambiente_id = '" + quadraA + "'")).isEqualTo(1);
  }

  @Test
  void naoCriaRequisitoEnvolvendoAmbienteAlheio() {
    assertThat(
            enviar(
                HttpMethod.POST,
                "/api/painel/ambientes/" + quadraA + "/requisitos",
                "{\"requerTipo\":\"QUADRA\"}"))
        .hasStatus(HttpStatus.NOT_FOUND);
    assertThat(
            enviar(
                HttpMethod.POST,
                "/api/painel/ambientes/" + quadraB + "/requisitos",
                "{\"requerAmbienteId\":\"" + quadraA + "\"}"))
        .hasStatus(HttpStatus.NOT_FOUND);
    // Só os Ambientes deste teste: o banco é compartilhado com as outras classes.
    assertThat(
            contar(
                "ambiente_requisito WHERE ambiente_id IN ('%s', '%s') OR requer_ambiente_id = '%s'"
                    .formatted(quadraA, quadraB, quadraA)))
        .isZero();
  }

  @Test
  void naoDesativaHorarioAlheio() {
    assertThat(enviar(HttpMethod.DELETE, "/api/painel/horarios/" + horarioA, ""))
        .hasStatus(HttpStatus.NOT_FOUND);
    assertThat(contar("horario WHERE id = '" + horarioA + "' AND ativo")).isEqualTo(1);
  }

  @Test
  void naoAprovaReservaAlheia() {
    UUID reserva = criarReservaDeA();

    assertThat(enviar(HttpMethod.POST, "/api/painel/reservas/" + reserva + "/aprovar", ""))
        .hasStatus(HttpStatus.NOT_FOUND);
    assertThat(contar("reserva WHERE id = '" + reserva + "' AND status = 'AGUARDANDO_PAGAMENTO'"))
        .isEqualTo(1);
  }

  @Test
  void alterarEspacoECriarAmbienteValemSoNoEspacoDaConta() {
    assertThat(enviar(HttpMethod.PATCH, "/api/painel/espaco", "{\"nome\":\"Nome novo de B\"}"))
        .hasStatus(HttpStatus.OK);
    assertThat(
            enviar(
                HttpMethod.POST,
                "/api/painel/ambientes",
                "{\"nome\":\"Piscina de B\",\"tipo\":\"PISCINA\"}"))
        .hasStatus(HttpStatus.CREATED);

    assertThat(contar("espaco WHERE id = '" + espacoB + "' AND nome = 'Nome novo de B'"))
        .isEqualTo(1);
    assertThat(contar("ambiente WHERE espaco_id = '" + espacoB + "' AND nome = 'Piscina de B'"))
        .isEqualTo(1);
    assertThat(contar("espaco WHERE id = '" + espacoA + "' AND nome = 'Arena de teste'"))
        .isEqualTo(1);
  }

  @Test
  void agendaPublicaNaoPedeLogin() {
    assertThat(
            mvc.get()
                .uri("/api/publico/isola-a/ambientes/" + quadraA + "/agenda?data=2027-01-05")
                .exchange())
        .hasStatus(HttpStatus.OK);
  }

  private UUID criarReservaDeA() {
    return jdbc.sql(
            """
            INSERT INTO reserva
              (espaco_id, data, nome, whatsapp, status, origem, valor, valor_calculado)
            VALUES (:e, DATE '2027-01-05', 'Ana', '95999990000', 'AGUARDANDO_PAGAMENTO', 'PAINEL',
              100, 100)
            RETURNING id
            """)
        .param("e", espacoA)
        .query(UUID.class)
        .single();
  }

  /** Um lançamento válido se fosse feito pelo dono de A. */
  private String lancamentoNaQuadraA() {
    return """
    {"data":"%s","nome":"Ana","whatsapp":"1","paga":true,
     "itens":[{"ambienteId":"%s","horarioIds":["%s"]}]}
    """
        .formatted(LocalDate.now().plusMonths(1), quadraA, horarioA);
  }

  private MvcTestResult enviar(HttpMethod metodo, String uri, String json) {
    MockHttpSession sessao = entrarComoB();
    Cookie token = tokenCsrf();
    return mvc.method(metodo)
        .uri(uri)
        .session(sessao)
        .cookie(token)
        .header("X-XSRF-TOKEN", token.getValue())
        .contentType(MediaType.APPLICATION_JSON)
        .content(json)
        .exchange();
  }

  private MockHttpSession entrarComoB() {
    Cookie token = tokenCsrf();
    MvcTestResult resposta =
        mvc.post()
            .uri("/api/login")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .param("username", "isola-b@arena.test")
            .param("password", SENHA)
            .cookie(token)
            .header("X-XSRF-TOKEN", token.getValue())
            .exchange();
    assertThat(resposta).hasStatus(HttpStatus.NO_CONTENT);
    return (MockHttpSession) resposta.getRequest().getSession(false);
  }

  private Cookie tokenCsrf() {
    return mvc.get()
        .uri("/api/painel/agenda?data=2027-01-05")
        .exchange()
        .getResponse()
        .getCookie("XSRF-TOKEN");
  }

  private int contar(String deOnde) {
    return jdbc.sql("SELECT count(*) FROM " + deOnde).query(Integer.class).single();
  }

  private UUID criarEspacoComDono(String slug, String email) {
    UUID espaco =
        jdbc.sql(
                """
                INSERT INTO espaco (nome, slug, fuso)
                VALUES ('Arena de teste', :slug, 'America/Sao_Paulo') RETURNING id
                """)
            .param("slug", slug)
            .query(UUID.class)
            .single();
    jdbc.sql("INSERT INTO conta (espaco_id, email, senha_hash) VALUES (:e, :email, :hash)")
        .param("e", espaco)
        .param("email", email)
        .param("hash", senhas.encode(SENHA))
        .update();
    return espaco;
  }

  private UUID criarQuadra(UUID espaco, String nome) {
    return jdbc.sql(
            """
            INSERT INTO ambiente (espaco_id, nome, tipo, modalidade)
            VALUES (:e, :nome, 'QUADRA', 'FUTSAL') RETURNING id
            """)
        .param("e", espaco)
        .param("nome", nome)
        .query(UUID.class)
        .single();
  }
}
