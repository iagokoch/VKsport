package br.com.vksport.reserva.interno;

import br.com.vksport.acesso.ContaDoPainel;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AvisosController {

  private final AvisosService avisos;

  AvisosController(AvisosService avisos) {
    this.avisos = avisos;
  }

  @GetMapping("/api/painel/avisos")
  Avisos listar(@AuthenticationPrincipal ContaDoPainel conta) {
    return avisos.listar(conta.espacoId());
  }
}
