package br.com.vksport.reserva;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ConsultaDeOcupacoes {
  List<OcupacaoConsultada> buscarAtivas(UUID espacoId, Instant inicio, Instant fim);
}
