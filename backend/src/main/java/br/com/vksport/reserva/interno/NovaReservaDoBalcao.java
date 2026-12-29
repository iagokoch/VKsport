package br.com.vksport.reserva.interno;

import br.com.vksport.reserva.interno.NovaReserva.ItemDaReserva;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;

/** Reserva lançada pelo painel: é o pedido do link público mais a informação de já estar paga. */
record NovaReservaDoBalcao(
    @NotNull LocalDate data,
    @NotBlank String nome,
    @NotBlank String whatsapp,
    @NotEmpty @Valid List<ItemDaReserva> itens,
    @NotNull Boolean paga) {

  NovaReserva pedido() {
    // O aceite é do jogador; no balcão não há o que registrar.
    return new NovaReserva(data, nome, whatsapp, itens, null);
  }

  StatusDaReserva status() {
    return paga ? StatusDaReserva.PAGA : StatusDaReserva.AGUARDANDO_PAGAMENTO;
  }
}
