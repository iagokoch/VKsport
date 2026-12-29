package br.com.vksport.reserva.interno;

import java.util.List;
import java.util.UUID;

/** Mensagens que o balcão envia à mão; uma reserva pode aparecer nas duas listas. */
record Avisos(List<Aviso> amanha, List<Aviso> aguardandoPagamento) {

  /** {@code link} é nulo quando o WhatsApp informado não forma um número. */
  record Aviso(UUID reservaId, String nome, String whatsapp, String texto, String link) {

    /** Nome e WhatsApp não vão para o log. */
    @Override
    public String toString() {
      return reservaId.toString();
    }
  }
}
