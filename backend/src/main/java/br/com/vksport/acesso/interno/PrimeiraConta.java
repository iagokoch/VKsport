package br.com.vksport.acesso.interno;

import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Cria a conta do dono a partir das variáveis de ambiente, enquanto não há cadastro pela tela. Uma
 * conta que já existe não é alterada.
 */
@Component
class PrimeiraConta implements ApplicationRunner {

  private final JdbcClient jdbc;
  private final PasswordEncoder senhas;
  private final UUID espaco;
  private final String email;
  private final String senha;

  PrimeiraConta(
      JdbcClient jdbc,
      PasswordEncoder senhas,
      @Value("${vksport.painel.espaco-id}") UUID espaco,
      @Value("${vksport.dono.email}") String email,
      @Value("${vksport.dono.senha}") String senha) {
    this.jdbc = jdbc;
    this.senhas = senhas;
    this.espaco = espaco;
    this.email = email;
    this.senha = senha;
  }

  @Override
  public void run(ApplicationArguments argumentos) {
    if (email.isBlank() || senha.isBlank()) {
      return;
    }
    jdbc.sql(
            """
            INSERT INTO conta (espaco_id, email, senha_hash) VALUES (:espaco, :email, :hash)
            ON CONFLICT (email) DO NOTHING
            """)
        .param("espaco", espaco)
        .param("email", email.strip().toLowerCase(Locale.ROOT))
        .param("hash", senhas.encode(senha))
        .update();
  }
}
