package br.com.vksport.reserva.interno;

import br.com.vksport.reserva.ConsultaDeOcupacoes;
import br.com.vksport.reserva.OcupacaoConsultada;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
class ConsultaDeOcupacoesImpl implements ConsultaDeOcupacoes {
  private final JdbcClient jdbc;

  ConsultaDeOcupacoesImpl(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<OcupacaoConsultada> buscarAtivas(UUID espacoId, Instant inicio, Instant fim) {
    return jdbc.sql(
            """
            SELECT o.ambiente_id, o.inicio, o.fim, r.id AS reserva_id, r.nome, r.status
            FROM ocupacao o JOIN reserva_ambiente ra ON ra.id=o.reserva_ambiente_id
            JOIN reserva r ON r.id=ra.reserva_id
            WHERE o.espaco_id=:espaco AND r.espaco_id=:espaco AND o.ativa
            AND o.inicio < :fim AND o.fim > :inicio
            ORDER BY o.inicio, o.fim, o.id
            """)
        .param("espaco", espacoId)
        .param("inicio", Timestamp.from(inicio))
        .param("fim", Timestamp.from(fim))
        .query((rs, n) ->
            new OcupacaoConsultada(
                rs.getObject("ambiente_id", UUID.class),
                rs.getTimestamp("inicio").toInstant(),
                rs.getTimestamp("fim").toInstant(),
                rs.getObject("reserva_id", UUID.class),
                rs.getString("nome"),
                rs.getString("status")))
        .list();
  }
}
