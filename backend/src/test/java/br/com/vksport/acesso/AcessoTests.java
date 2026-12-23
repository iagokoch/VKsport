package br.com.vksport.acesso;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.vksport.TestcontainersConfiguration;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Passa pela cadeia de segurança real: sem usuário simulado e com o token CSRF do cookie. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AcessoTests {

  private static final String SENHA = "senha-so-de-teste";
  private static final String AGENDA = "/api/painel/agenda?data=2027-01-05";

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbcClient;
  @Autowired private PasswordEncoder senhas;

  @BeforeAll
  void criarDoisEspacosComDono() {
    criarEspacoComDono("arena-a", "dono-a@arena.test");
    criarEspacoComDono("arena-b", "dono-b@arena.test");
  }

  @Test
  void painelSemSessaoResponde401ComProblemDetails() {
    MvcTestResult resposta = mvc.get().uri(AGENDA).exchange();

    assertThat(resposta).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(resposta).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
  }

  @Test
  void loginIgnoraMaiusculasNoEmailEAbreASessao() {
    MockHttpSession sessao = entrar("Dono-A@arena.test");

    assertThat(mvc.get().uri(AGENDA).session(sessao).exchange()).hasStatus(HttpStatus.OK);
  }

  @Test
  void donoCancelaAPropriaReserva() {
    UUID reserva = criarReserva("arena-a");

    MvcTestResult resposta = cancelar(reserva, entrar("dono-a@arena.test"));

    assertThat(resposta).hasStatus(HttpStatus.NO_CONTENT);
    assertThat(statusDaReserva(reserva)).isEqualTo("CANCELADA");
  }

  @Test
  void senhaErradaEEmailDesconhecidoRespondemIgual() throws Exception {
    MvcTestResult senhaErrada = login("dono-a@arena.test", "outra-senha");
    MvcTestResult desconhecido = login("ninguem@arena.test", SENHA);

    assertThat(senhaErrada).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(desconhecido).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(desconhecido.getResponse().getContentAsString())
        .isEqualTo(senhaErrada.getResponse().getContentAsString());
  }

  @Test
  void donoNaoCancelaReservaDeOutroEspaco() {
    UUID reservaDaArenaA = criarReserva("arena-a");

    MvcTestResult resposta = cancelar(reservaDaArenaA, entrar("dono-b@arena.test"));

    assertThat(resposta).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(statusDaReserva(reservaDaArenaA)).isEqualTo("AGUARDANDO_PAGAMENTO");
  }

  @Test
  void postNoPainelSemTokenCsrfResponde403() {
    UUID reserva = criarReserva("arena-a");
    MockHttpSession sessao = entrar("dono-a@arena.test");

    MvcTestResult resposta =
        mvc.post().uri("/api/painel/reservas/" + reserva + "/cancelar").session(sessao).exchange();

    assertThat(resposta).hasStatus(HttpStatus.FORBIDDEN);
    assertThat(statusDaReserva(reserva)).isEqualTo("AGUARDANDO_PAGAMENTO");
  }

  @Test
  void sairEncerraASessao() {
    MockHttpSession sessao = entrar("dono-a@arena.test");
    Cookie token = tokenCsrf();

    MvcTestResult saida =
        mvc.post()
            .uri("/api/logout")
            .session(sessao)
            .cookie(token)
            .header("X-XSRF-TOKEN", token.getValue())
            .exchange();

    assertThat(saida).hasStatus(HttpStatus.NO_CONTENT);
    assertThat(mvc.get().uri(AGENDA).session(sessao).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void rotaForaDaApiENegada() {
    assertThat(mvc.get().uri("/actuator/env").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    // Sem as páginas de login e logout que o Spring Security gera por padrão.
    assertThat(mvc.get().uri("/login").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(mvc.get().uri("/actuator/health").exchange()).hasStatus(HttpStatus.OK);
  }

  @Test
  void reservaPublicaNaoPedeLoginNemToken() {
    MvcTestResult resposta =
        mvc.post()
            .uri("/api/publico/arena-a/reservas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}")
            .exchange();

    assertThat(resposta).hasStatus(HttpStatus.BAD_REQUEST);
  }

  private MvcTestResult cancelar(UUID reserva, MockHttpSession sessao) {
    Cookie token = tokenCsrf();
    return mvc.post()
        .uri("/api/painel/reservas/" + reserva + "/cancelar")
        .session(sessao)
        .cookie(token)
        .header("X-XSRF-TOKEN", token.getValue())
        .exchange();
  }

  private MockHttpSession entrar(String email) {
    MvcTestResult resposta = login(email, SENHA);
    assertThat(resposta).hasStatus(HttpStatus.NO_CONTENT);
    return (MockHttpSession) resposta.getRequest().getSession(false);
  }

  private MvcTestResult login(String email, String senha) {
    Cookie token = tokenCsrf();
    return mvc.post()
        .uri("/api/login")
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .param("username", email)
        .param("password", senha)
        .cookie(token)
        .header("X-XSRF-TOKEN", token.getValue())
        .exchange();
  }

  /** O mesmo caminho do front: qualquer leitura devolve o cookie com o token. */
  private Cookie tokenCsrf() {
    return mvc.get().uri(AGENDA).exchange().getResponse().getCookie("XSRF-TOKEN");
  }

  private void criarEspacoComDono(String slug, String email) {
    UUID espaco =
        jdbcClient
            .sql(
                """
                INSERT INTO espaco (nome, slug, fuso)
                VALUES ('Arena de teste', :slug, 'America/Sao_Paulo') RETURNING id
                """)
            .param("slug", slug)
            .query(UUID.class)
            .single();
    jdbcClient
        .sql("INSERT INTO conta (espaco_id, email, senha_hash) VALUES (:espaco, :email, :hash)")
        .param("espaco", espaco)
        .param("email", email)
        .param("hash", senhas.encode(SENHA))
        .update();
  }

  private UUID criarReserva(String slug) {
    return jdbcClient
        .sql(
            """
            INSERT INTO reserva (espaco_id, data, nome, whatsapp, status, valor, valor_calculado)
            SELECT id, DATE '2027-01-05', 'Ana', '95999990000', 'AGUARDANDO_PAGAMENTO', 100, 100
            FROM espaco WHERE slug = :slug
            RETURNING id
            """)
        .param("slug", slug)
        .query(UUID.class)
        .single();
  }

  private String statusDaReserva(UUID id) {
    return jdbcClient
        .sql("SELECT status FROM reserva WHERE id = :id")
        .param("id", id)
        .query(String.class)
        .single();
  }
}
