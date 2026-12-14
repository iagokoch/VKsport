package br.com.vksport.espaco;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.vksport.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("demo")
@SpringBootTest
class EspacoDemoTests {

  @Autowired private JdbcClient jdbcClient;

  @Test
  void perfilDemoCriaOEspacoUsadoPeloPainel() {
    String fuso =
        jdbcClient
            .sql("SELECT fuso FROM espaco WHERE id = '0198f0a0-0000-7000-8000-000000000001'")
            .query(String.class)
            .single();

    assertThat(fuso).isEqualTo("America/Sao_Paulo");
  }
}
