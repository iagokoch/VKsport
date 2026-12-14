package br.com.vksport.espaco;

import static org.assertj.core.api.Assertions.assertThat;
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
  void horariosSeguidosOuEmOutroDiaNaoConflitam() {
    UUID ambienteId = criarQuadra();
    inserirHorario(ambienteId, "{2}", "19:00", "19:30");

    inserirHorario(ambienteId, "{2}", "19:30", "20:00");
    inserirHorario(ambienteId, "{3}", "19:15", "20:00");

    Integer total =
        jdbcClient
            .sql("SELECT count(*) FROM horario WHERE ambiente_id = :id")
            .param("id", ambienteId)
            .query(Integer.class)
            .single();
    assertThat(total).isEqualTo(3);
  }

  @Test
  void horarioDesativadoNaoBloqueiaOMesmoIntervalo() {
    UUID ambienteId = criarQuadra();
    inserirHorario(ambienteId, "{2}", "19:00", "20:00");
    jdbcClient
        .sql("UPDATE horario SET ativo = false WHERE ambiente_id = :id")
        .param("id", ambienteId)
        .update();

    inserirHorario(ambienteId, "{2}", "19:00", "20:00");
  }

  @Test
  void horarioComFimAntesDoInicioEhRecusado() {
    UUID ambienteId = criarQuadra();

    assertThatThrownBy(() -> inserirHorario(ambienteId, "{2}", "20:00", "19:00"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("horario_fim_depois_do_inicio");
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
