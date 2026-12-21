package br.com.vksport.espaco;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.vksport.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PublicoCatalogoTests {

  @Autowired private MockMvcTester mvc;
  @Autowired private JdbcClient jdbcClient;

  @Test
  void listaSoOsAmbientesDoEspacoDoLinkComSeusRequisitos() {
    UUID espaco = criarEspaco("arena-do-link");
    UUID quadra = criarAmbiente(espaco, "Society 1", "QUADRA", "SOCIETY");
    UUID churrasqueira = criarAmbiente(espaco, "Churrasqueira", "CHURRASQUEIRA", null);
    jdbcClient
        .sql(
            "INSERT INTO ambiente_requisito (ambiente_id, requer_ambiente_id) VALUES (:a, :quadra)")
        .param("a", churrasqueira)
        .param("quadra", quadra)
        .update();
    criarAmbiente(criarEspaco("outra-arena"), "Quadra alheia", "QUADRA", "FUTSAL");

    MvcTestResult resposta = mvc.get().uri("/api/publico/arena-do-link").exchange();

    assertThat(resposta).hasStatus(HttpStatus.OK);
    assertThat(resposta).bodyJson().extractingPath("$.nome").isEqualTo("Arena de teste");
    assertThat(resposta).bodyJson().extractingPath("$.fuso").isEqualTo("America/Boa_Vista");
    assertThat(resposta)
        .bodyJson()
        .extractingPath("$.ambientes[*].nome")
        .asArray()
        .containsExactly("Churrasqueira", "Society 1");
    assertThat(resposta)
        .bodyJson()
        .extractingPath("$.ambientes[1].id")
        .isEqualTo(quadra.toString());
    assertThat(resposta).bodyJson().extractingPath("$.ambientes[1].tipo").isEqualTo("QUADRA");
    assertThat(resposta)
        .bodyJson()
        .extractingPath("$.ambientes[1].modalidade")
        .isEqualTo("SOCIETY");
    assertThat(resposta)
        .bodyJson()
        .extractingPath("$.ambientes[0].requisitos[0].requerAmbienteId")
        .isEqualTo(quadra.toString());
  }

  @Test
  void linkDeEspacoInexistenteResponde404() {
    assertThat(mvc.get().uri("/api/publico/nao-existe").exchange()).hasStatus(HttpStatus.NOT_FOUND);
  }

  private UUID criarEspaco(String slug) {
    return jdbcClient
        .sql(
            """
            INSERT INTO espaco (nome, slug, fuso)
            VALUES ('Arena de teste', :slug, 'America/Boa_Vista') RETURNING id
            """)
        .param("slug", slug)
        .query(UUID.class)
        .single();
  }

  private UUID criarAmbiente(UUID espaco, String nome, String tipo, String modalidade) {
    return jdbcClient
        .sql(
            """
            INSERT INTO ambiente (espaco_id, nome, tipo, modalidade)
            VALUES (:espaco, :nome, :tipo, :modalidade) RETURNING id
            """)
        .param("espaco", espaco)
        .param("nome", nome)
        .param("tipo", tipo)
        .param("modalidade", modalidade)
        .query(UUID.class)
        .single();
  }
}
