package br.com.vksport.espaco;

import java.util.UUID;

/**
 * Exige um Ambiente específico ou qualquer Ambiente de um tipo; só um dos dois é preenchido. {@code
 * descricao} diz o que falta, para a mensagem de erro (o nome do Ambiente ou "uma quadra").
 */
public record RequisitoConsultado(
    UUID requerAmbienteId, TipoDeAmbiente requerTipo, String descricao) {

  public boolean atendidoPor(AmbienteConsultado candidato) {
    return requerAmbienteId != null
        ? requerAmbienteId.equals(candidato.id())
        : requerTipo == candidato.tipo();
  }
}
