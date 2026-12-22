package br.com.vksport.acesso.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration(proxyBeanMethods = false)
class SegurancaDaApi {

  @Bean
  SecurityFilterChain rotas(
      HttpSecurity http, @Qualifier("handlerExceptionResolver") HandlerExceptionResolver erros)
      throws Exception {
    AuthenticationEntryPoint naoAutenticado =
        (pedido, resposta, causa) ->
            erros.resolveException(
                pedido, resposta, null, ErroDeNegocio.naoAutenticado("Entre com e-mail e senha."));
    return http.authorizeHttpRequests(regras ->
            regras
                .dispatcherTypeMatchers(DispatcherType.ERROR)
                .permitAll()
                .requestMatchers("/api/publico/**", "/actuator/health")
                .permitAll()
                .requestMatchers("/api/painel/**")
                .authenticated()
                .anyRequest()
                .denyAll())
        .formLogin(login ->
            login
                .loginProcessingUrl("/api/login")
                .successHandler(
                    (pedido, resposta, conta) -> resposta.setStatus(HttpStatus.NO_CONTENT.value()))
                .failureHandler((pedido, resposta, causa) ->
                    erros.resolveException(
                        pedido,
                        resposta,
                        null,
                        ErroDeNegocio.naoAutenticado("E-mail ou senha incorretos."))))
        .logout(saida ->
            saida
                .logoutUrl("/api/logout")
                .logoutSuccessHandler(
                    new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
        .exceptionHandling(falhas ->
            falhas
                .authenticationEntryPoint(naoAutenticado)
                .accessDeniedHandler((pedido, resposta, causa) ->
                    erros.resolveException(
                        pedido, resposta, null, ErroDeNegocio.acessoNegado("Pedido recusado."))))
        // Os endpoints públicos não usam cookie, então não há o que um outro site forjar.
        .csrf(csrf -> csrf.spa().ignoringRequestMatchers("/api/publico/**"))
        .requestCache(cache -> cache.disable())
        .build();
  }

  @Bean
  PasswordEncoder senhas() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }
}
