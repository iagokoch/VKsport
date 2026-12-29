package br.com.vksport.espaco.interno;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.util.UUID;

@Entity
class Espaco {

  @Id private UUID id;
  private String nome;
  private String slug;
  private String fuso;

  protected Espaco() {}

  Espaco(UUID id, String nome, String slug, String fuso) {
    this.id = id;
    this.nome = nome;
    this.slug = slug;
    this.fuso = fuso;
  }

  UUID getId() {
    return id;
  }

  String getNome() {
    return nome;
  }

  String getSlug() {
    return slug;
  }

  String getFuso() {
    return fuso;
  }

  void alterar(String novoNome, String novoFuso) {
    this.nome = novoNome;
    this.fuso = novoFuso;
  }
}
