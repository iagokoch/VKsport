package br.com.vksport.espaco;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** {@code preco} é vazio no salão, que tem um preço por modalidade da quadra. */
public record HorarioConsultado(
    UUID id, List<Integer> dias, LocalTime inicio, LocalTime fim, BigDecimal preco) {}
