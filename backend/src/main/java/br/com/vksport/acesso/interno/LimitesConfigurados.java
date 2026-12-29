package br.com.vksport.acesso.interno;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Quantos pedidos de um mesmo IP cada rota aceita por janela. */
@ConfigurationProperties("vksport.limite")
record LimitesConfigurados(int login, int reserva, Duration janela) {}
