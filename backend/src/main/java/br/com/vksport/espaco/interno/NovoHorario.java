package br.com.vksport.espaco.interno;

import br.com.vksport.espaco.Modalidade;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * Pedido de Horário. O salão traz {@code precosPorModalidade}; os demais Ambientes, {@code preco}.
 */
record NovoHorario(
    @NotNull List<Integer> dias,
    @NotNull LocalTime inicio,
    @NotNull LocalTime fim,
    BigDecimal preco,
    Map<Modalidade, BigDecimal> precosPorModalidade) {}
