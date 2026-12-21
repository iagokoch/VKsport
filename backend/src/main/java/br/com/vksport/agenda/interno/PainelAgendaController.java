package br.com.vksport.agenda.interno;

import br.com.vksport.acesso.ContaDoPainel;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PainelAgendaController {
  private final AgendaService agenda;

  PainelAgendaController(AgendaService agenda) {
    this.agenda = agenda;
  }

  @GetMapping("/api/painel/agenda")
  AgendaDoPainel consultar(
      @AuthenticationPrincipal ContaDoPainel conta,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {
    return agenda.painel(conta.espacoId(), data);
  }
}
