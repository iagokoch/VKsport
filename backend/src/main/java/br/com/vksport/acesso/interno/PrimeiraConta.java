package br.com.vksport.acesso.interno;

import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

  private static final Logger log = LoggerFactory.getLogger(PrimeiraConta.class);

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
    if (!espacoExiste()) {
      log.warn(
          "Conta do dono não criada: o Espaço {} não existe. Carregue o Espaço (deploy/README.md).",
          espaco);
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

  private boolean espacoExiste() {
    return jdbc.sql("SELECT EXISTS (SELECT 1 FROM espaco WHERE id = :espaco)")
        .param("espaco", espaco)
        .query(Boolean.class)
        .single();
  }
}
