package br.com.vksport.acesso.interno;

import br.com.vksport.acesso.ContaDoPainel;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
class ContasDoPainel implements UserDetailsService {

  private final JdbcClient jdbc;

  ContasDoPainel(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public UserDetails loadUserByUsername(String email) {
    String normalizado = email.toLowerCase(Locale.ROOT);
    return jdbc.sql("SELECT espaco_id, senha_hash FROM conta WHERE email = :email")
        .param("email", normalizado)
        .query((linha, numero) ->
            new ContaDoPainel(
                normalizado,
                linha.getString("senha_hash"),
                linha.getObject("espaco_id", UUID.class)))
        .optional()
        .orElseThrow(() -> new UsernameNotFoundException("Conta não encontrada"));
  }
}
