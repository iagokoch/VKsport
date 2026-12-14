package br.com.vksport.compartilhado;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Relógio injetável: os testes o trocam para controlar "agora". */
@Configuration
class RelogioConfig {

  @Bean
  Clock relogio() {
    return Clock.systemUTC();
  }
}
