package br.com.vksport.agenda.interno;

import br.com.vksport.espaco.Modalidade;
import br.com.vksport.espaco.TipoDeAmbiente;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

record AgendaPublica(LocalDate data, List<Ambiente> ambientes) {
  record Ambiente(
      UUID id, String nome, TipoDeAmbiente tipo, Modalidade modalidade, List<Horario> horarios) {}

  /** {@code encerrado}: já começou, então a reserva seria recusada mesmo com ele livre. */
  record Horario(
      UUID id,
      LocalTime inicio,
      LocalTime fim,
      boolean ocupado,
      boolean encerrado,
      BigDecimal preco,
      List<Quadra> quadrasDisponiveis) {}

  record Quadra(UUID id, String nome, Modalidade modalidade, BigDecimal preco) {}
}
