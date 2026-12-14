package br.com.vksport.espaco;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.vksport.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class EsquemaDoCatalogoTests {

  @Autowired private JdbcClient jdbcClient;

  @Test
  void quadraSemModalidadeEhRecusadaPeloBanco() {
    UUID espacoId = criarEspaco();

    assertThatThrownBy(() -> inserirAmbiente(espacoId, "QUADRA", null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ambiente_modalidade_so_para_quadra");
  }

  @Test
  void churrasqueiraComModalidadeEhRecusadaPeloBanco() {
    UUID espacoId = criarEspaco();

    assertThatThrownBy(() -> inserirAmbiente(espacoId, "CHURRASQUEIRA", "SOCIETY"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ambiente_modalidade_so_para_quadra");
  }

  @Test
  void horariosQueSeSobrepoemNoMesmoDiaSaoRecusadosPeloBanco() {
    UUID ambienteId = criarQuadra();
    inserirHorario(ambienteId, "{2}", "19:00", "19:30");

    assertThatThrownBy(() -> inserirHorario(ambienteId, "{2,3}", "19:15", "20:00"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("horario_sem_sobreposicao");
  }

  @Test
  void requisitoSemAlvoUnicoOuParaSiMesmoEhRecusadoPeloBanco() {
    UUID quadra = criarQuadra();
    UUID churrasqueira = inserirAmbiente(espacoDe(quadra), "CHURRASQUEIRA", null);

    assertThatThrownBy(() -> inserirRequisito(churrasqueira, quadra, "QUADRA"))
        .hasMessageContaining("requisito_um_so_alvo");
    assertThatThrownBy(() -> inserirRequisito(churrasqueira, null, null))
        .hasMessageContaining("requisito_um_so_alvo");
    assertThatThrownBy(() -> inserirRequisito(quadra, quadra, null))
        .hasMessageContaining("requisito_nao_exige_a_si_mesmo");
  }

  private UUID espacoDe(UUID ambienteId) {
    return jdbcClient
        .sql("SELECT espaco_id FROM ambiente WHERE id = :id")
        .param("id", ambienteId)
        .query(UUID.class)
        .single();
  }

  private void inserirRequisito(UUID ambienteId, UUID requerAmbienteId, String requerTipo) {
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

  private UUID criarEspaco() {
    return jdbcClient
        .sql(
            """
            INSERT INTO espaco (nome, slug, fuso)
            VALUES ('Arena de teste', :slug, 'America/Sao_Paulo') RETURNING id
            """)
        .param("slug", "arena-" + UUID.randomUUID())
        .query(UUID.class)
        .single();
  }

  private UUID criarQuadra() {
    return inserirAmbiente(criarEspaco(), "QUADRA", "SOCIETY");
  }

  private UUID inserirAmbiente(UUID espacoId, String tipo, String modalidade) {
    return jdbcClient
        .sql(
            """
            INSERT INTO ambiente (espaco_id, nome, tipo, modalidade)
            VALUES (:espacoId, 'Ambiente', :tipo, :modalidade) RETURNING id
            """)
        .param("espacoId", espacoId)
        .param("tipo", tipo)
        .param("modalidade", modalidade)
        .query(UUID.class)
        .single();
  }

  private void inserirHorario(UUID ambienteId, String dias, String inicio, String fim) {
    jdbcClient
        .sql(
            """
            INSERT INTO horario (espaco_id, ambiente_id, dias, inicio, fim, preco)
            SELECT espaco_id, id, :dias::int[], :inicio::time, :fim::time, 100
            FROM ambiente WHERE id = :ambienteId
            """)
        .param("ambienteId", ambienteId)
        .param("dias", dias)
        .param("inicio", inicio)
        .param("fim", fim)
        .update();
  }
}
