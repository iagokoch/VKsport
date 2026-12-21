package br.com.vksport.agenda.interno;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PainelAgendaController {
  private final AgendaService agenda;
  private final UUID espaco;

  PainelAgendaController(AgendaService agenda, @Value("${vksport.painel.espaco-id}") UUID espaco) {
    this.agenda = agenda;
    this.espaco = espaco;
  }

  @GetMapping("/api/painel/agenda")
  AgendaDoPainel consultar(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {
    return agenda.painel(espaco, data);
  }
}
