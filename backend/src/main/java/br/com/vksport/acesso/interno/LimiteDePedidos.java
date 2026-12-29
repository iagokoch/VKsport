package br.com.vksport.acesso.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * RNF-07: recusa com 429 o que passa do limite de uma rota, por IP, na janela atual. A contagem
 * fica em memória e zera quando a janela muda.
 */
class LimiteDePedidos extends OncePerRequestFilter {

  private record Origem(RequestMatcher rota, String ip) {}

  private final Map<RequestMatcher, Integer> limites;
  private final LimitesConfigurados configurados;
  private final Clock relogio;
  private final HandlerExceptionResolver erros;
  private final Map<Origem, Integer> contagem = new HashMap<>();
  private long janelaContada;

  LimiteDePedidos(LimitesConfigurados configurados, Clock relogio, HandlerExceptionResolver erros) {
    PathPatternRequestMatcher.Builder caminhos = PathPatternRequestMatcher.withDefaults();
    this.limites =
        Map.of(
            caminhos.matcher(HttpMethod.POST, "/api/login"), configurados.login(),
            caminhos.matcher(HttpMethod.POST, "/api/publico/{slug}/reservas"),
                configurados.reserva(),
            // Sem método, para o HEAD, que chega ao mesmo endpoint, não escapar da contagem.
            caminhos.matcher("/api/publico/minha-reserva"), configurados.reserva());
    this.configurados = configurados;
    this.relogio = relogio;
    this.erros = erros;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest pedido, HttpServletResponse resposta, FilterChain cadeia)
      throws ServletException, IOException {
    for (Map.Entry<RequestMatcher, Integer> limite : limites.entrySet()) {
      RequestMatcher rota = limite.getKey();
      if (rota.matches(pedido)
          && contar(new Origem(rota, pedido.getRemoteAddr())) > limite.getValue()) {
        erros.resolveException(
            pedido, resposta, null, ErroDeNegocio.limiteExcedido("Tente de novo em instantes."));
        return;
      }
    }
    cadeia.doFilter(pedido, resposta);
  }

  private synchronized int contar(Origem origem) {
    long janelaAtual = relogio.instant().toEpochMilli() / configurados.janela().toMillis();
    if (janelaAtual != janelaContada) {
      contagem.clear();
      janelaContada = janelaAtual;
    }
    return contagem.merge(origem, 1, Integer::sum);
  }
}
