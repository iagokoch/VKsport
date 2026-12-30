package br.com.vksport.reserva.interno;

import br.com.vksport.reserva.interno.NovaReserva.ItemDaReserva;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** Reserva lançada pelo painel: é o pedido do link público mais a informação de já estar paga. */
record NovaReservaDoBalcao(
    @NotNull LocalDate data,
    @NotBlank @Size(max = NovaReserva.MAXIMO_DO_NOME) String nome,
    @NotBlank @Size(max = NovaReserva.MAXIMO_DO_WHATSAPP) String whatsapp,
    @NotEmpty @Size(max = NovaReserva.MAXIMO_DE_ITENS) List<@NotNull @Valid ItemDaReserva> itens,
    @NotNull Boolean paga) {

  NovaReserva pedido() {
    // O aceite é do jogador; no balcão não há o que registrar.
    return new NovaReserva(data, nome, whatsapp, itens, null);
  }

  StatusDaReserva status() {
    return paga ? StatusDaReserva.PAGA : StatusDaReserva.AGUARDANDO_PAGAMENTO;
  }
}
