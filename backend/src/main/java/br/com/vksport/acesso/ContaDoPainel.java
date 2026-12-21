package br.com.vksport.acesso;

import java.util.List;
import java.util.UUID;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

/** Quem está logado no painel. Os controllers usam o Espaço daqui, nunca um id vindo do pedido. */
public class ContaDoPainel extends User {

  private final UUID espacoId;

  public ContaDoPainel(String email, String senhaHash, UUID espacoId) {
    super(email, senhaHash, List.of(new SimpleGrantedAuthority("ROLE_DONO")));
    this.espacoId = espacoId;
  }

  public UUID espacoId() {
    return espacoId;
  }
}
