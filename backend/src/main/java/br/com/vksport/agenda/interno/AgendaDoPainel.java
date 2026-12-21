package br.com.vksport.agenda.interno;

import br.com.vksport.espaco.Modalidade;
import br.com.vksport.espaco.TipoDeAmbiente;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

record AgendaDoPainel(LocalDate data, List<Ambiente> ambientes) {
  record Ambiente(
      UUID id,
      String nome,
      TipoDeAmbiente tipo,
      Modalidade modalidade,
      List<Horario> horarios,
      List<Ocupacao> ocupacoes) {}

  record Horario(UUID id, LocalTime inicio, LocalTime fim, boolean ocupado) {}

  record Ocupacao(UUID reservaId, Instant inicio, Instant fim, String nome, String status) {}
}
