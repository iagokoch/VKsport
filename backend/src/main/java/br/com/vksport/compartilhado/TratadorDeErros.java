package br.com.vksport.compartilhado;

import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Devolve todo erro da API em Problem Details. A base já trata os erros do Spring MVC e o {@link
 * ErroDeNegocio}; as mensagens em português vêm de {@code messages.properties}.
 */
@RestControllerAdvice
class TratadorDeErros extends ResponseEntityExceptionHandler {}
