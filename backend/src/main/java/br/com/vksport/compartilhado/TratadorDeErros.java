package br.com.vksport.compartilhado;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Devolve todo erro da API em Problem Details. A base já trata os erros do Spring MVC e o {@link
 * ErroDeNegocio}; aqui só trocamos pelas mensagens em português as que o cliente de fato lê.
 */
@RestControllerAdvice
class TratadorDeErros extends ResponseEntityExceptionHandler {

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException excecao,
      HttpHeaders cabecalhos,
      HttpStatusCode status,
      WebRequest requisicao) {
    String campos =
        String.join(
            ", ",
            excecao.getBindingResult().getFieldErrors().stream().map(e -> e.getField()).toList());
    return handleExceptionInternal(
        excecao,
        problema(status, "Pedido inválido", "Confira os campos: " + campos + "."),
        cabecalhos,
        status,
        requisicao);
  }

  @Override
  protected ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException excecao,
      HttpHeaders cabecalhos,
      HttpStatusCode status,
      WebRequest requisicao) {
    return handleExceptionInternal(
        excecao,
        problema(status, "Pedido inválido", "O corpo do pedido não é um JSON válido."),
        cabecalhos,
        status,
        requisicao);
  }

  private static ProblemDetail problema(HttpStatusCode status, String titulo, String detalhe) {
    ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
    problema.setTitle(titulo);
    return problema;
  }
}
