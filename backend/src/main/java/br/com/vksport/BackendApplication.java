package br.com.vksport;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class BackendApplication {

  public static void main(String[] args) {
    var contexto = SpringApplication.run(BackendApplication.class, args);
    // Com o arquivo do Espaço, a aplicação é um comando: carrega e termina.
    if (contexto.getEnvironment().containsProperty("vksport.espaco.arquivo")) {
      System.exit(SpringApplication.exit(contexto));
    }
  }
}
