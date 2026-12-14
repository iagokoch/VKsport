package br.com.vksport;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class MigracaoInicialTests {

  @Autowired private JdbcClient jdbcClient;

  @Test
  void bancoEhPostgres18() {
    String versao = jdbcClient.sql("SHOW server_version_num").query(String.class).single();

    assertThat(Integer.parseInt(versao)).isGreaterThanOrEqualTo(180000);
  }

  @Test
  void extensaoBtreeGistFoiCriadaPelasMigracoes() {
    Integer quantidade =
        jdbcClient
            .sql("SELECT count(*) FROM pg_extension WHERE extname = 'btree_gist'")
            .query(Integer.class)
            .single();

    assertThat(quantidade).isEqualTo(1);
  }

  @Test
  void uuidv7GeraIdentificadorDaVersao7() {
    String versaoDoUuid =
        jdbcClient.sql("SELECT substr(uuidv7()::text, 15, 1)").query(String.class).single();

    assertThat(versaoDoUuid).isEqualTo("7");
  }
}
