package br.com.vksport.espaco;

public enum TipoDeAmbiente {
  QUADRA("uma quadra"),
  CHURRASQUEIRA("uma churrasqueira"),
  PISCINA("uma piscina"),
  SALAO("um salão"),
  OUTRO("outro Ambiente");

  private final String descricao;

  TipoDeAmbiente(String descricao) {
    this.descricao = descricao;
  }

  /** Como a mensagem de erro se refere ao tipo, ex.: "uma quadra". */
  public String descricao() {
    return descricao;
  }
}
