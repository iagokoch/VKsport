package br.com.vksport.reserva.interno;

import br.com.vksport.acesso.ContaDoPainel;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ReservaController {

  private final ReservaService reservas;

  ReservaController(ReservaService reservas) {
    this.reservas = reservas;
  }

  @PostMapping("/api/publico/{slug}/reservas")
  @ResponseStatus(HttpStatus.CREATED)
  ReservaCriada criar(@PathVariable String slug, @Valid @RequestBody NovaReserva pedido) {
    return reservas.criar(slug, pedido);
  }

  /**
   * O token vem no header, e não no caminho, para não aparecer em log de acesso. O pedido entra
   * inteiro porque o Spring MVC, em TRACE, escreve os argumentos do método.
   */
  @GetMapping("/api/publico/minha-reserva")
  ReservaDoJogador consultar(HttpServletRequest pedido) {
    String autorizacao = pedido.getHeader(HttpHeaders.AUTHORIZATION);
    String esquema = "Bearer ";
    boolean temToken = autorizacao != null && autorizacao.startsWith(esquema);
    return reservas.consultarPeloLink(temToken ? autorizacao.substring(esquema.length()) : "");
  }

  @PostMapping("/api/painel/reservas/{reservaId}/link")
  LinkGerado gerarLink(@AuthenticationPrincipal ContaDoPainel conta, @PathVariable UUID reservaId) {
    return new LinkGerado(reservas.gerarLink(conta.espacoId(), reservaId));
  }

  record LinkGerado(TokenDoLink token) {}

  @PostMapping("/api/painel/reservas")
  @ResponseStatus(HttpStatus.CREATED)
  ReservaCriada lancar(
      @AuthenticationPrincipal ContaDoPainel conta,
      @Valid @RequestBody NovaReservaDoBalcao lancamento) {
    return reservas.lancarNoBalcao(conta.espacoId(), lancamento);
  }

  @PatchMapping("/api/painel/reservas/{reservaId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void ajustarValor(
      @AuthenticationPrincipal ContaDoPainel conta,
      @PathVariable UUID reservaId,
      @Valid @RequestBody AjusteDeValor ajuste) {
    reservas.ajustarValor(conta.espacoId(), reservaId, ajuste.valor());
  }

  /** Os limites são os da coluna {@code numeric(10,2)}; zero vale, para bloquear a agenda. */
  record AjusteDeValor(
      @NotNull @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal valor) {}

  /** Sem corpo, cancela a reserva inteira; com {@code itens}, só esses itens. */
  @PostMapping("/api/painel/reservas/{reservaId}/cancelar")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void cancelar(
      @AuthenticationPrincipal ContaDoPainel conta,
      @PathVariable UUID reservaId,
      @Valid @RequestBody(required = false) CancelamentoParcial pedido) {
    reservas.cancelar(conta.espacoId(), reservaId, pedido == null ? null : pedido.itens());
  }

  record CancelamentoParcial(@NotEmpty Set<UUID> itens) {}

  /** Enquanto não há pagamento, o dono ou funcionário confirma a reserva à mão. */
  @PostMapping("/api/painel/reservas/{reservaId}/aprovar")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void aprovar(@AuthenticationPrincipal ContaDoPainel conta, @PathVariable UUID reservaId) {
    reservas.aprovar(conta.espacoId(), reservaId);
  }
}
