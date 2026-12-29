package br.com.vksport.reserva.interno;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Base64;
import org.springframework.security.crypto.keygen.Base64StringKeyGenerator;
import org.springframework.security.crypto.keygen.StringKeyGenerator;

/** O segredo do link pessoal da reserva. O {@code toString} o esconde, para não sair em log. */
record TokenDoLink(@JsonValue String valor) {

  private static final StringKeyGenerator GERADOR =
      new Base64StringKeyGenerator(Base64.getUrlEncoder().withoutPadding(), 32);

  static TokenDoLink novo() {
    return new TokenDoLink(GERADOR.generateKey());
  }

  @Override
  public String toString() {
    return "TokenDoLink[oculto]";
  }
}
