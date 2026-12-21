package br.com.vksport.acesso;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.vksport.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;

/** O perfil "demo" cria o Espaço do painel; a conta vem das variáveis do dono. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(
    properties = {
      "spring.profiles.active=demo",
      "vksport.dono.email=Primeiro@arena.test",
      "vksport.dono.senha=senha-so-de-teste"
    })
class PrimeiraContaTests {

  @Autowired private JdbcClient jdbcClient;
  @Autowired private UserDetailsService contas;
  @Autowired private PasswordEncoder senhas;

  @Test
  void criaAContaDoDonoComASenhaEmHash() {
    var conta = contas.loadUserByUsername("primeiro@arena.test");

    assertThat(senhas.matches("senha-so-de-teste", conta.getPassword())).isTrue();
    assertThat(jdbcClient.sql("SELECT senha_hash FROM conta").query(String.class).single())
        .doesNotContain("senha-so-de-teste");
  }
}
