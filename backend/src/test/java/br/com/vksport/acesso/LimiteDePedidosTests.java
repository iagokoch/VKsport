package br.com.vksport.acesso;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import br.com.vksport.TestcontainersConfiguration;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Porta de verdade, porque é o Tomcat que troca o IP do proxy pelo do {@code X-Forwarded-For}. Cada
 * teste começa numa janela nova, com o relógio parado.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {"vksport.limite.login=2", "vksport.limite.reserva=2", "vksport.limite.janela=1m"})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LimiteDePedidosTests {

  private static final String ORIGEM = "203.0.113.1";
  private static final String OUTRA_ORIGEM = "203.0.113.2";
  private static final String EMAIL = "dono-do-limite@arena.test";
  private static final String SENHA = "senha-so-de-teste";

  @Autowired private JdbcClient jdbcClient;
  @Autowired private PasswordEncoder senhas;
  @MockitoBean private Clock relogio;
  @LocalServerPort private int porta;

  private final HttpClient cliente = HttpClient.newHttpClient();
  private Instant agora = Instant.parse("2027-01-01T12:00:00Z");
  private UUID ambiente;
  private UUID horario;

  @BeforeAll
  void criarArenaComDono() {
    UUID espaco =
        inserir(
            """
            INSERT INTO espaco (nome, slug, fuso)
            VALUES ('Arena de teste', 'arena-do-limite', 'America/Sao_Paulo') RETURNING id
            """);
    ambiente =
        inserir(
            """
            INSERT INTO ambiente (espaco_id, nome, tipo, modalidade)
            VALUES ('%s', 'Quadra', 'QUADRA', 'SOCIETY') RETURNING id
            """
                .formatted(espaco));
    horario =
        inserir(
            """
            INSERT INTO horario (espaco_id, ambiente_id, dias, inicio, fim, preco)
            VALUES ('%s', '%s', '{1,2,3,4,5,6,7}', '19:00', '20:00', 100) RETURNING id
            """
                .formatted(espaco, ambiente));
    jdbcClient
        .sql("INSERT INTO conta (espaco_id, email, senha_hash) VALUES (:espaco, :email, :hash)")
        .param("espaco", espaco)
        .param("email", EMAIL)
        .param("hash", senhas.encode(SENHA))
        .update();
  }

  @BeforeEach
  void abrirJanelaNova() {
    agora = agora.plus(Duration.ofMinutes(1));
    when(relogio.instant()).thenAnswer(chamada -> agora);
  }

  @Test
  void loginAcimaDoLimiteDa429MesmoComASenhaCerta() {
    assertThat(enviar(loginSemToken(ORIGEM)).statusCode()).isEqualTo(403);
    assertThat(login(ORIGEM, "senha-errada").statusCode()).isEqualTo(401);

    HttpResponse<String> recusa = login(ORIGEM, SENHA);

    assertThat(recusa.statusCode()).isEqualTo(429);
    assertThat(recusa.headers().firstValue("Content-Type"))
        .hasValueSatisfying(tipo -> assertThat(tipo).startsWith("application/problem+json"));
    assertThat(recusa.body())
        .contains("\"title\":\"Muitos pedidos\"", "Tente de novo em instantes.");
  }

  @Test
  void reservaPublicaAcimaDoLimiteDa429ESemGravar() {
    int antes = reservasGravadas();
    assertThat(reservar(ORIGEM, "2027-01-05").statusCode()).isEqualTo(201);
    // Corpo inválido e outro slug entram na mesma contagem.
    assertThat(enviar(pedidoDeReserva(ORIGEM, "outra-arena", "{}")).statusCode()).isEqualTo(400);

    assertThat(reservar(ORIGEM, "2027-01-06").statusCode()).isEqualTo(429);
    assertThat(reservasGravadas()).isEqualTo(antes + 1);
  }

  @Test
  void limiteValePorOrigemERotaESoNaJanela() {
    esgotarReservas(ORIGEM);

    assertThat(reservaInvalida(OUTRA_ORIGEM).statusCode()).isEqualTo(400);
    assertThat(login(ORIGEM, SENHA).statusCode()).isEqualTo(204);
    for (int i = 0; i < 3; i++) {
      assertThat(enviar(get(ORIGEM, "/api/publico/arena-do-limite")).statusCode()).isEqualTo(200);
      assertThat(enviar(post(ORIGEM, "/api/painel/reservas", "{}")).statusCode()).isEqualTo(403);
    }
    agora = agora.plus(Duration.ofMinutes(1));
    assertThat(reservaInvalida(ORIGEM).statusCode()).isEqualTo(400);
  }

  @Test
  void consultaPeloTokenTemContadorProprioEContaTambemOHead() {
    esgotarReservas(ORIGEM);
    HttpRequest consulta = get(ORIGEM, "/api/publico/minha-reserva");

    assertThat(enviar(consulta).statusCode()).isEqualTo(404);
    assertThat(enviar(consulta).statusCode()).isEqualTo(404);
    assertThat(enviar(consulta).statusCode()).isEqualTo(429);
    HttpRequest head =
        pedido(ORIGEM, "/api/publico/minha-reserva")
            .method("HEAD", BodyPublishers.noBody())
            .build();
    assertThat(enviar(head).statusCode()).isEqualTo(429);
    assertThat(reservaInvalida(OUTRA_ORIGEM).statusCode()).isEqualTo(400);
  }

  @Test
  void clienteNaoZeraAContagemForjandoCabecalhos() {
    esgotarReservas(ORIGEM);

    HttpRequest comForwarded =
        pedidoDeReserva(ORIGEM, "arena-do-limite", "{}", "Forwarded", "for=198.51.100.7");
    HttpRequest comValorAEsquerda =
        pedidoDeReserva("198.51.100.8, " + ORIGEM, "arena-do-limite", "{}");

    assertThat(enviar(comForwarded).statusCode()).isEqualTo(429);
    assertThat(enviar(comValorAEsquerda).statusCode()).isEqualTo(429);
  }

  private void esgotarReservas(String origem) {
    assertThat(reservaInvalida(origem).statusCode()).isEqualTo(400);
    assertThat(reservaInvalida(origem).statusCode()).isEqualTo(400);
    assertThat(reservaInvalida(origem).statusCode()).isEqualTo(429);
  }

  private HttpResponse<String> reservaInvalida(String origem) {
    return enviar(pedidoDeReserva(origem, "arena-do-limite", "{}"));
  }

  private HttpResponse<String> reservar(String origem, String data) {
    String corpo =
        """
        {"data": "%s", "nome": "Ana", "whatsapp": "95999990000", "aceitouAvisoDePrivacidade": true,
         "itens": [{"ambienteId": "%s", "horarioIds": ["%s"]}]}
        """
            .formatted(data, ambiente, horario);
    return enviar(pedidoDeReserva(origem, "arena-do-limite", corpo));
  }

  private HttpRequest pedidoDeReserva(
      String origem, String slug, String corpo, String... cabecalhos) {
    HttpRequest.Builder pedido =
        pedido(origem, "/api/publico/" + slug + "/reservas")
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(corpo));
    if (cabecalhos.length > 0) {
      pedido.headers(cabecalhos);
    }
    return pedido.build();
  }

  private HttpRequest loginSemToken(String origem) {
    return post(origem, "/api/login", "username=" + EMAIL + "&password=" + SENHA);
  }

  /** O mesmo caminho do front: uma leitura devolve o cookie com o token. */
  private HttpResponse<String> login(String origem, String senha) {
    String cookie =
        enviar(get(origem, "/api/painel/agenda?data=2027-01-05"))
            .headers()
            .firstValue("Set-Cookie")
            .orElseThrow()
            .split(";")[0];
    return enviar(
        pedido(origem, "/api/login")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("Cookie", cookie)
            .header("X-XSRF-TOKEN", cookie.substring(cookie.indexOf('=') + 1))
            .POST(BodyPublishers.ofString("username=" + EMAIL + "&password=" + senha))
            .build());
  }

  private HttpRequest get(String origem, String caminho) {
    return pedido(origem, caminho).build();
  }

  private HttpRequest post(String origem, String caminho, String corpo) {
    return pedido(origem, caminho)
        .header("Content-Type", "application/x-www-form-urlencoded")
        .POST(BodyPublishers.ofString(corpo))
        .build();
  }

  private HttpRequest.Builder pedido(String origem, String caminho) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
        .header("X-Forwarded-For", origem);
  }

  private HttpResponse<String> enviar(HttpRequest pedido) {
    try {
      return cliente.send(pedido, BodyHandlers.ofString());
    } catch (IOException | InterruptedException erro) {
      throw new IllegalStateException(erro);
    }
  }

  private UUID inserir(String sql) {
    return jdbcClient.sql(sql).query(UUID.class).single();
  }

  private int reservasGravadas() {
    return jdbcClient.sql("SELECT count(*) FROM reserva").query(Integer.class).single();
  }
}
