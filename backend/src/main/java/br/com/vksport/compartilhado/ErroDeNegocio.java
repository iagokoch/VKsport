package br.com.vksport.compartilhado;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Erro previsto pelas regras do sistema, devolvido ao cliente como Problem Details (RFC 9457). */
public class ErroDeNegocio extends ErrorResponseException {

  private ErroDeNegocio(HttpStatus status, String titulo, String detalhe) {
    super(status, criarProblema(status, titulo, detalhe), null);
  }

  public static ErroDeNegocio naoAutenticado(String detalhe) {
    return new ErroDeNegocio(HttpStatus.UNAUTHORIZED, "Não autenticado", detalhe);
  }

  public static ErroDeNegocio acessoNegado(String detalhe) {
    return new ErroDeNegocio(HttpStatus.FORBIDDEN, "Acesso negado", detalhe);
  }

  public static ErroDeNegocio naoEncontrado(String detalhe) {
    return new ErroDeNegocio(HttpStatus.NOT_FOUND, "Não encontrado", detalhe);
  }

  public static ErroDeNegocio conflito(String detalhe) {
    return new ErroDeNegocio(HttpStatus.CONFLICT, "Conflito", detalhe);
  }

  public static ErroDeNegocio regraViolada(String detalhe) {
    return new ErroDeNegocio(HttpStatus.UNPROCESSABLE_ENTITY, "Regra violada", detalhe);
  }

  public static ErroDeNegocio limiteExcedido(String detalhe) {
    return new ErroDeNegocio(HttpStatus.TOO_MANY_REQUESTS, "Muitos pedidos", detalhe);
  }

  /** Acrescenta um campo ao corpo do erro, como o id do registro que causou o conflito. */
  public ErroDeNegocio comPropriedade(String nome, Object valor) {
    getBody().setProperty(nome, valor);
    return this;
  }

  private static ProblemDetail criarProblema(HttpStatus status, String titulo, String detalhe) {
    ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
    problema.setTitle(titulo);
    return problema;
  }
}
