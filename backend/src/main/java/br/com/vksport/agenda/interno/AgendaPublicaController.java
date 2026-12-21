package br.com.vksport.agenda.interno;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AgendaPublicaController {
  private final AgendaService agenda;

  AgendaPublicaController(AgendaService agenda) {
    this.agenda = agenda;
  }

  @GetMapping("/api/publico/{slug}/ambientes/{id}/agenda")
  AgendaPublica consultar(
      @PathVariable String slug,
      @PathVariable UUID id,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {
    return agenda.publica(slug, id, data);
  }
}
