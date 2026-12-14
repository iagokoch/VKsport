package br.com.vksport.espaco;

import java.util.List;
import java.util.UUID;

/** {@code modalidade} só existe na quadra. */
public record AmbienteConsultado(
    UUID id, TipoDeAmbiente tipo, Modalidade modalidade, List<RequisitoConsultado> requisitos) {}
