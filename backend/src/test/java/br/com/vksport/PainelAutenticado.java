package br.com.vksport;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import br.com.vksport.acesso.ContaDoPainel;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;

/**
 * Faz os testes das regras de negócio chamarem o painel como o dono do Espaço configurado. Login,
 * CSRF e isolamento são testados pela cadeia real em {@code AcessoTests}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PainelAutenticado {

  @Bean
  MockMvcBuilderCustomizer comoDonoDoPainel(@Value("${vksport.painel.espaco-id}") UUID espaco) {
    ContaDoPainel dono = new ContaDoPainel("dono@arena.test", "", espaco);
    return builder -> builder.defaultRequest(get("/").with(user(dono)).with(csrf()));
  }
}
