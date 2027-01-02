package br.com.vksport.espaco;

import java.time.ZoneId;
import java.util.UUID;

public record EspacoConsultado(UUID id, String nome, String slug, ZoneId fuso) {}
