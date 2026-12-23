package br.com.vksport.agenda.interno;

import br.com.vksport.espaco.Modalidade;
import br.com.vksport.espaco.TipoDeAmbiente;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

record AgendaDoPainel(LocalDate data, String slug, List<Ambiente> ambientes) {
  record Ambiente(
      UUID id,
      String nome,
      TipoDeAmbiente tipo,
      Modalidade modalidade,
      List<Horario> horarios,
      List<Ocupacao> ocupacoes) {}

  /** Preço e quadras vêm como no link público, para o balcão montar o lançamento. */
  record Horario(
      UUID id,
      LocalTime inicio,
      LocalTime fim,
      boolean ocupado,
      BigDecimal preco,
      List<AgendaPublica.Quadra> quadrasDisponiveis) {}

  record Ocupacao(UUID reservaId, Instant inicio, Instant fim, String nome, String status) {}
}
