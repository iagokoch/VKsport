package br.com.vksport.espaco;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.vksport.BackendApplication;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Sobe a aplicação como o comando de carga do deploy/README.md, cada teste sobre um banco vazio.
 */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class ImportadorDeEspacoTests {

  @Container static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

  private static final UUID ESPACO = UUID.fromString("0198f0a0-0000-7000-8000-000000000064");
  private static final String EMAIL = "dono@arena.test";
  private static final String SENHA = "senha-so-de-teste";

  private static final String ARQUIVO =
      """
      {
        "nome": "Arena Teste",
        "slug": "arena-teste",
        "fuso": "America/Boa_Vista",
        "ambientes": [
          {
            "nome": "Churrasqueira",
            "tipo": "CHURRASQUEIRA",
            "requisitos": [{"ambiente": "Quadra 1"}],
            "horarios": [{"dias": [6], "inicio": "12:00", "fim": "18:00", "preco": 100.00}]
          },
          {
            "nome": "Quadra 1",
            "tipo": "QUADRA",
            "modalidade": "SOCIETY",
            "horarios": [
              {"dias": [1, 2], "inicio": "18:00", "fim": "19:00", "preco": 150.00},
              {"dias": [1, 2], "inicio": "19:00", "fim": "20:00", "preco": 180.50}
            ]
          },
          {
            "nome": "Salão",
            "tipo": "SALAO",
            "requisitos": [{"tipo": "QUADRA"}],
            "horarios": [
              {
                "dias": [7],
                "inicio": "10:00",
                "fim": "16:00",
                "precosPorModalidade": {"SOCIETY": 400, "FUTSAL": 380, "FUTEVOLEI": 350}
              }
            ]
          }
        ]
      }
      """;

  @TempDir private Path pasta;

  private final JdbcClient banco =
      JdbcClient.create(
          new DriverManagerDataSource(
              postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));

  @BeforeEach
  void esvaziarOBanco() {
    banco.sql("DROP SCHEMA public CASCADE").update();
    banco.sql("CREATE SCHEMA public").update();
  }

  @Test
  void oComandoCarregaOEspacoCriaAContaETerminaComZero() throws Exception {
    var comando = executarComando(gravar(ARQUIVO));

    assertThat(comando.codigo()).as(comando.saida()).isZero();
    assertThat(
            banco
                .sql("SELECT slug || ' ' || fuso FROM espaco WHERE id = :id")
                .param("id", ESPACO)
                .query(String.class)
                .single())
        .isEqualTo("arena-teste America/Boa_Vista");
    assertThat(contagens()).isEqualTo(new Contagens(1, 3, 4, 3, 2, 1));
    assertThat(
            banco
                .sql("SELECT modalidade || ' ' || preco FROM horario_preco_modalidade ORDER BY 1")
                .query(String.class)
                .list())
        .containsExactly("FUTEVOLEI 350.00", "FUTSAL 380.00", "SOCIETY 400.00");
    assertThat(
            banco
                .sql(
                    """
                    SELECT a.nome || ' exige ' || coalesce(e.nome, r.requer_tipo)
                    FROM ambiente_requisito r
                    JOIN ambiente a ON a.id = r.ambiente_id
                    LEFT JOIN ambiente e ON e.id = r.requer_ambiente_id
                    ORDER BY 1
                    """)
                .query(String.class)
                .list())
        .containsExactly("Churrasqueira exige Quadra 1", "Salão exige QUADRA");
    assertThat(statusDoLogin()).isEqualTo(204);
  }

  @Test
  void repetirAcargaNaoAlteraNada(CapturedOutput saida) throws IOException {
    carregar(gravar(ARQUIVO)).close();
    var antes = contagens();
    String mudado =
        ARQUIVO.replace("Quadra 1", "Quadra 9").replace("Arena Teste", "Outro nome qualquer");

    carregar(gravar(mudado)).close();

    assertThat(saida).contains("nada foi alterado");
    assertThat(contagens()).isEqualTo(antes);
    assertThat(banco.sql("SELECT nome FROM espaco").query(String.class).single())
        .isEqualTo("Arena Teste");
  }

  static Stream<Arguments> arquivosInvalidos() {
    return Stream.of(
        Arguments.of(
            "\"19:00\", \"fim\": \"20:00\"",
            "\"18:30\", \"fim\": \"20:00\"",
            "Ambiente \"Quadra 1\", Horário 2: Esse Horário se sobrepõe"),
        Arguments.of(
            "America/Boa_Vista", "America/Atlantida", "O fuso \"America/Atlantida\" não existe"),
        Arguments.of(
            ", \"FUTSAL\": 380", "", "Ambiente \"Salão\", Horário 1: O salão não tem preço único"),
        Arguments.of(
            "\"inicio\": \"12:00\", ", "", "ambientes[0].horarios[0].inicio: é obrigatório"),
        Arguments.of("\"preco\": 100.00", "\"valor\": 100.00", "\"valor\""),
        Arguments.of(
            "\"nome\": \"Salão\"",
            "\"nome\": \"Quadra 1\"",
            "Ambiente \"Quadra 1\": o nome está repetido"),
        Arguments.of(
            "{\"ambiente\": \"Quadra 1\"}",
            "{\"ambiente\": \"Quadra 7\"}",
            "Ambiente \"Churrasqueira\": depende do Ambiente \"Quadra 7\""));
  }

  @ParameterizedTest
  @MethodSource("arquivosInvalidos")
  void arquivoInvalidoApontaOItemENaoGravaNada(String trecho, String troca, String mensagem)
      throws IOException {
    assertThat(ARQUIVO).contains(trecho);
    Path arquivo = gravar(ARQUIVO.replace(trecho, troca));

    assertThatThrownBy(() -> carregar(arquivo)).hasStackTraceContaining(mensagem);

    assertThat(contagens()).isEqualTo(new Contagens(0, 0, 0, 0, 0, 0));
  }

  @Test
  void oComandoComArquivoInvalidoNaoTerminaComZero() throws Exception {
    var comando = executarComando(gravar(ARQUIVO.replace("America/Boa_Vista", "Nenhum/Lugar")));

    assertThat(comando.codigo()).as(comando.saida()).isNotZero();
    assertThat(comando.saida()).contains("O fuso \"Nenhum/Lugar\" não existe");
  }

  @Test
  void recusaOidQueJaEhDeOutroSlug() throws IOException {
    carregar(gravar(ARQUIVO)).close();
    var antes = contagens();
    Path outro = gravar(ARQUIVO.replace("arena-teste", "arena-outra"));

    assertThatThrownBy(() -> carregar(outro))
        .hasStackTraceContaining("já é do Espaço \"arena-teste\"");
    assertThat(contagens()).isEqualTo(antes);
  }

  @Test
  void recusaOslugQueJaEhDeOutroId() throws IOException {
    carregar(gravar(ARQUIVO)).close();
    var antes = contagens();
    Path arquivo = gravar(ARQUIVO);

    assertThatThrownBy(() -> carregar(arquivo, "--vksport.painel.espaco-id=" + UUID.randomUUID()))
        .hasStackTraceContaining("O slug \"arena-teste\" já é de outro Espaço");
    assertThat(contagens()).isEqualTo(antes);
  }

  @Test
  void semOespacoAAplicacaoSobeAvisaENaoCriaAConta(CapturedOutput saida) throws Exception {
    try (var aplicacao = subir()) {
      var saude = HttpRequest.newBuilder(endereco(aplicacao, "/actuator/health")).build();
      assertThat(enviar(saude)).isEqualTo(200);
    }

    assertThat(saida).contains("Conta do dono não criada");
    assertThat(contagens().contas()).isZero();
  }

  @Test
  void carregaOArquivoDeExemploDoRepositorio() {
    carregar(Path.of("../deploy/espaco.exemplo.json")).close();

    assertThat(contagens().espacos()).isOne();
  }

  private Path gravar(String conteudo) throws IOException {
    return Files.writeString(Files.createTempFile(pasta, "espaco", ".json"), conteudo);
  }

  private static ConfigurableApplicationContext carregar(Path arquivo, String... extras) {
    var argumentos = new ArrayList<>(List.of(extras));
    argumentos.add("--vksport.espaco.arquivo=" + arquivo);
    return subir(argumentos.toArray(String[]::new));
  }

  private static ConfigurableApplicationContext subir(String... extras) {
    return SpringApplication.run(BackendApplication.class, argumentos(extras));
  }

  private static String[] argumentos(String... extras) {
    var argumentos =
        new ArrayList<>(
            List.of(
                "--server.port=0",
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword(),
                "--vksport.painel.espaco-id=" + ESPACO,
                "--vksport.dono.email=" + EMAIL,
                "--vksport.dono.senha=" + SENHA));
    // O último valor de uma opção repetida não substitui o primeiro: eles viram uma lista.
    for (String extra : extras) {
      String opcao = extra.substring(0, extra.indexOf('=') + 1);
      argumentos.removeIf(argumento -> argumento.startsWith(opcao));
      argumentos.add(extra);
    }
    return argumentos.toArray(String[]::new);
  }

  private record Comando(int codigo, String saida) {}

  /** Roda o {@code main} em outro processo, para medir o código de saída. */
  private Comando executarComando(Path arquivo) throws Exception {
    File saida = Files.createTempFile(pasta, "comando", ".log").toFile();
    var linha =
        new ArrayList<>(
            List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Dstdout.encoding=UTF-8",
                "-cp",
                System.getProperty("java.class.path"),
                BackendApplication.class.getName()));
    linha.addAll(List.of(argumentos("--vksport.espaco.arquivo=" + arquivo)));
    Process processo =
        new ProcessBuilder(linha).redirectErrorStream(true).redirectOutput(saida).start();
    boolean terminou = processo.waitFor(90, java.util.concurrent.TimeUnit.SECONDS);
    if (!terminou) {
      processo.destroyForcibly();
    }
    assertThat(terminou).as("o comando precisa terminar sozinho").isTrue();
    return new Comando(processo.exitValue(), Files.readString(saida.toPath()));
  }

  private int statusDoLogin() throws Exception {
    try (var aplicacao = subir()) {
      String csrf = UUID.randomUUID().toString();
      return enviar(
          HttpRequest.newBuilder(endereco(aplicacao, "/api/login"))
              .header("Content-Type", "application/x-www-form-urlencoded")
              .header("Cookie", "XSRF-TOKEN=" + csrf)
              .header("X-XSRF-TOKEN", csrf)
              .POST(HttpRequest.BodyPublishers.ofString("username=" + EMAIL + "&password=" + SENHA))
              .build());
    }
  }

  private static URI endereco(ConfigurableApplicationContext aplicacao, String caminho) {
    String porta = aplicacao.getEnvironment().getProperty("local.server.port");
    return URI.create("http://localhost:" + porta + caminho);
  }

  private static int enviar(HttpRequest pedido) throws Exception {
    try (var cliente = HttpClient.newHttpClient()) {
      return cliente.send(pedido, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
  }

  private record Contagens(
      int espacos, int ambientes, int horarios, int precos, int requisitos, int contas) {}

  private Contagens contagens() {
    return new Contagens(
        contar("espaco"),
        contar("ambiente"),
        contar("horario"),
        contar("horario_preco_modalidade"),
        contar("ambiente_requisito"),
        contar("conta"));
  }

  private int contar(String tabela) {
    return banco.sql("SELECT count(*) FROM " + tabela).query(Integer.class).single();
  }
}
