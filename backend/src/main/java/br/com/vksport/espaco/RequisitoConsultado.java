package br.com.vksport.espaco;

import java.util.UUID;

/** Exige um Ambiente específico ou qualquer Ambiente de um tipo; só um dos dois é preenchido. */
public record RequisitoConsultado(UUID requerAmbienteId, TipoDeAmbiente requerTipo) {

  public boolean atendidoPor(AmbienteConsultado candidato) {
    return requerAmbienteId != null
        ? requerAmbienteId.equals(candidato.id())
        : requerTipo == candidato.tipo();
  }
}
