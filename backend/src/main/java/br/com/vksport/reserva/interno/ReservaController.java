package br.com.vksport.reserva.interno;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ReservaController {

  private final ReservaService reservas;
  private final UUID espacoDoPainel;

  ReservaController(
      ReservaService reservas, @Value("${vksport.painel.espaco-id}") UUID espacoDoPainel) {
    this.reservas = reservas;
    this.espacoDoPainel = espacoDoPainel;
  }

  @PostMapping("/api/publico/{slug}/reservas")
  @ResponseStatus(HttpStatus.CREATED)
  ReservaCriada criar(@PathVariable String slug, @Valid @RequestBody NovaReserva pedido) {
    return reservas.criar(slug, pedido);
  }

  /** Enquanto não há pagamento, o dono ou funcionário confirma a reserva à mão. */
  @PostMapping("/api/painel/reservas/{reservaId}/aprovar")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void aprovar(@PathVariable UUID reservaId) {
    reservas.aprovar(espacoDoPainel, reservaId);
  }
}
