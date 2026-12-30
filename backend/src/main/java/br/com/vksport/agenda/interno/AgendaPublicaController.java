package br.com.vksport.agenda.interno;

import java.time.LocalDate;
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

  @GetMapping("/api/publico/{slug}/agenda")
  AgendaPublica consultar(
      @PathVariable String slug,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {
    return agenda.publica(slug, data);
  }
}
