package br.com.vksport;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** A produção já tem reservas; este teste migra um banco que parou na versão anterior. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class MigracaoDoValorCalculadoTests {

  @Autowired private PostgreSQLContainer postgres;
  @Autowired private JdbcClient jdbcClient;

  @Test
  void reservaJaExistenteRecebeOValorComoCalculadoEAOrigemDoLink() {
    jdbcClient.sql("CREATE DATABASE antes_do_valor_calculado").update();
    DriverManagerDataSource banco =
        new DriverManagerDataSource(
            postgres.getJdbcUrl().replace(postgres.getDatabaseName(), "antes_do_valor_calculado"),
            postgres.getUsername(),
            postgres.getPassword());
    Flyway.configure().dataSource(banco).target("5").load().migrate();
    JdbcClient antigo = JdbcClient.create(banco);
    antigo
        .sql(
            """
            WITH arena AS (
              INSERT INTO espaco (nome, slug, fuso)
              VALUES ('Arena', 'arena', 'America/Sao_Paulo') RETURNING id
            )
            INSERT INTO reserva (espaco_id, data, nome, whatsapp, valor)
            SELECT id, DATE '2027-01-05', 'Ana', '1', 123.45 FROM arena
            """)
        .update();

    Flyway.configure().dataSource(banco).load().migrate();

    BigDecimal calculado =
        antigo.sql("SELECT valor_calculado FROM reserva").query(BigDecimal.class).single();
    assertThat(calculado).isEqualByComparingTo("123.45");
    assertThat(antigo.sql("SELECT origem FROM reserva").query(String.class).single())
        .isEqualTo("LINK_PUBLICO");
  }
}
