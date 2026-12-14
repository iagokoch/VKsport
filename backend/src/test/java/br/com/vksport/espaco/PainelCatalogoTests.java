package br.com.vksport.espaco;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.vksport.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PainelCatalogoTests {

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbcClient;

  @Value("${vksport.painel.espaco-id}")
  private UUID espacoDoPainel;

  @BeforeEach
  void garantirEspacoDoPainel() {
    inserirEspaco(espacoDoPainel, "arena-do-painel", "America/Sao_Paulo");
  }

  @Test
  void alteraNomeEFusoDoEspaco() {
    MvcTestResult resposta =
        enviar(
            HttpMethod.PATCH,
            "/api/painel/espaco",
            """
            {"nome": "Arena Boa Vista", "fuso": "America/Boa_Vista"}\
            """);

    assertThat(resposta).hasStatus(HttpStatus.OK);
    assertThat(resposta).bodyJson().extractingPath("$.fuso").isEqualTo("America/Boa_Vista");
  }

  @Test
  void recusaFusoInexistenteComProblemDetails() {
    MvcTestResult resposta =
        enviar(
            HttpMethod.PATCH,
            "/api/painel/espaco",
            """
            {"fuso": "America/Inexistente"}\
            """);

    assertThat(resposta).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(resposta).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(resposta).bodyJson().extractingPath("$.detail").asString().contains("fuso");
  }

  @Test
  void criaQuadraComModalidade() {
    MvcTestResult resposta =
        enviar(
            HttpMethod.POST,
            "/api/painel/ambientes",
            """
            {"nome": "Society 1", "tipo": "QUADRA", "modalidade": "SOCIETY"}\
            """);

    assertThat(resposta).hasStatus(HttpStatus.CREATED);
    assertThat(resposta).bodyJson().extractingPath("$.id").isNotNull();
  }

  @Test
  void recusaQuadraSemModalidade() {
    MvcTestResult resposta =
        enviar(
            HttpMethod.POST,
            "/api/painel/ambientes",
            """
            {"nome": "Society 1", "tipo": "QUADRA"}\
            """);

    assertThat(resposta).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void recusaChurrasqueiraComModalidade() {
    MvcTestResult resposta =
        enviar(
            HttpMethod.POST,
            "/api/painel/ambientes",
            """
            {"nome": "Churrasqueira 1", "tipo": "CHURRASQUEIRA", "modalidade": "SOCIETY"}\
            """);

    assertThat(resposta).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void recusaPedidoSemNome() {
    MvcTestResult resposta =
        enviar(
            HttpMethod.POST,
            "/api/painel/ambientes",
            """
            {"tipo": "CHURRASQUEIRA"}\
            """);

    assertThat(resposta).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(resposta).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(resposta).bodyJson().extractingPath("$.title").isEqualTo("Pedido inválido");
  }

  @Test
  void horarioQueSeSobrepoeRecebe409ApontandoOHorarioEmConflito() {
    UUID quadra = inserirQuadra(espacoDoPainel);
    assertThat(criarHorario(quadra, "[2]", "19:00", "19:30")).hasStatus(HttpStatus.CREATED);
    UUID horarioExistente = buscarHorarioAtivo(quadra);

    MvcTestResult resposta = criarHorario(quadra, "[2]", "19:15", "20:00");

    assertThat(resposta).hasStatus(HttpStatus.CONFLICT);
    assertThat(resposta)
        .bodyJson()
        .extractingPath("$.horarioEmConflitoId")
        .isEqualTo(horarioExistente.toString());
  }

  @Test
  void guardaAHoraDeRelogioDoHorarioSemDeslocarPeloFuso() {
    UUID quadra = inserirQuadra(espacoDoPainel);

    assertThat(criarHorario(quadra, "[2]", "19:00", "20:00")).hasStatus(HttpStatus.CREATED);

    String gravado =
        jdbcClient
            .sql("SELECT inicio::text || '-' || fim::text FROM horario WHERE ambiente_id = :id")
            .param("id", quadra)
            .query(String.class)
            .single();
    assertThat(gravado).isEqualTo("19:00:00-20:00:00");
  }

  @Test
  void horarioSeguidoOuEmOutroDiaNaoConflita() {
    UUID quadra = inserirQuadra(espacoDoPainel);
    assertThat(criarHorario(quadra, "[2]", "19:00", "19:30")).hasStatus(HttpStatus.CREATED);

    assertThat(criarHorario(quadra, "[2]", "19:30", "20:00")).hasStatus(HttpStatus.CREATED);
    assertThat(criarHorario(quadra, "[3]", "19:15", "20:00")).hasStatus(HttpStatus.CREATED);
  }

  @Test
  void horarioDesativadoDeixaDeBloquearOIntervalo() {
    UUID quadra = inserirQuadra(espacoDoPainel);
    assertThat(criarHorario(quadra, "[2]", "19:00", "20:00")).hasStatus(HttpStatus.CREATED);
    UUID horario = buscarHorarioAtivo(quadra);

    assertThat(enviar(HttpMethod.DELETE, "/api/painel/horarios/" + horario, null))
        .hasStatus(HttpStatus.NO_CONTENT);

    assertThat(criarHorario(quadra, "[2]", "19:00", "20:00")).hasStatus(HttpStatus.CREATED);
  }

  @Test
  void recusaHorarioComFimAntesDoInicio() {
    UUID quadra = inserirQuadra(espacoDoPainel);

    assertThat(criarHorario(quadra, "[2]", "20:00", "19:00"))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void recusaHorarioComPrecoNegativo() {
    UUID quadra = inserirQuadra(espacoDoPainel);

    MvcTestResult resposta =
        enviar(
            HttpMethod.POST,
            "/api/painel/ambientes/" + quadra + "/horarios",
            """
            {"dias": [2], "inicio": "19:00", "fim": "20:00", "preco": -1}\
            """);

    assertThat(resposta).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void recusaHorarioComDiaForaDaSemana() {
    UUID quadra = inserirQuadra(espacoDoPainel);

    assertThat(criarHorario(quadra, "[8]", "19:00", "20:00"))
        .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void naoCriaHorarioEmAmbienteDeOutroEspaco() {
    UUID outroEspaco = UUID.randomUUID();
    inserirEspaco(outroEspaco, "arena-" + outroEspaco, "America/Boa_Vista");
    UUID quadraDeOutroEspaco = inserirQuadra(outroEspaco);

    assertThat(criarHorario(quadraDeOutroEspaco, "[2]", "19:00", "20:00"))
        .hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void naoDesativaHorarioDeOutroEspaco() {
    UUID outroEspaco = UUID.randomUUID();
    inserirEspaco(outroEspaco, "arena-" + outroEspaco, "America/Boa_Vista");
    UUID quadraDeOutroEspaco = inserirQuadra(outroEspaco);
    jdbcClient
        .sql(
            """
            INSERT INTO horario (espaco_id, ambiente_id, dias, inicio, fim, preco)
            VALUES (:espacoId, :ambienteId, '{2}', '19:00', '20:00', 100)
            """)
        .param("espacoId", outroEspaco)
        .param("ambienteId", quadraDeOutroEspaco)
        .update();
    UUID horarioDeOutroEspaco = buscarHorarioAtivo(quadraDeOutroEspaco);

    assertThat(enviar(HttpMethod.DELETE, "/api/painel/horarios/" + horarioDeOutroEspaco, null))
        .hasStatus(HttpStatus.NOT_FOUND);
  }

  private MvcTestResult criarHorario(UUID ambienteId, String dias, String inicio, String fim) {
    return enviar(
        HttpMethod.POST,
        "/api/painel/ambientes/" + ambienteId + "/horarios",
        """
        {"dias": %s, "inicio": "%s", "fim": "%s", "preco": 100.00}\
        """
            .formatted(dias, inicio, fim));
  }

  private MvcTestResult enviar(HttpMethod metodo, String caminho, String corpoJson) {
    var requisicao = mvc.method(metodo).uri(caminho);
    if (corpoJson != null) {
      requisicao = requisicao.contentType(MediaType.APPLICATION_JSON).content(corpoJson);
    }
    return requisicao.exchange();
  }

  private void inserirEspaco(UUID id, String slug, String fuso) {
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
  }

  private UUID inserirQuadra(UUID espacoId) {
    return jdbcClient
        .sql(
            """
            INSERT INTO ambiente (espaco_id, nome, tipo, modalidade)
            VALUES (:espacoId, 'Society 1', 'QUADRA', 'SOCIETY') RETURNING id
            """)
        .param("espacoId", espacoId)
        .query(UUID.class)
        .single();
  }

  private UUID buscarHorarioAtivo(UUID ambienteId) {
    return jdbcClient
        .sql("SELECT id FROM horario WHERE ambiente_id = :ambienteId AND ativo")
        .param("ambienteId", ambienteId)
        .query(UUID.class)
        .single();
  }
}
