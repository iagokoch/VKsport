package br.com.vksport.espaco.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import br.com.vksport.espaco.AmbienteConsultado;
import br.com.vksport.espaco.ConsultaDoCatalogo;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** O que o link público mostra antes de o jogador escolher um Ambiente e uma data. */
@RestController
class PublicoCatalogoController {

  private final EspacoRepository espacos;
  private final ConsultaDoCatalogo catalogo;

  PublicoCatalogoController(EspacoRepository espacos, ConsultaDoCatalogo catalogo) {
    this.espacos = espacos;
    this.catalogo = catalogo;
  }

  @GetMapping("/api/publico/{slug}")
  EspacoPublico consultar(@PathVariable String slug) {
    Espaco espaco =
        espacos
            .findBySlug(slug)
            .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Espaço não encontrado."));
    return new EspacoPublico(
        espaco.getNome(), espaco.getFuso(), catalogo.listarAmbientes(espaco.getId()));
  }

  record EspacoPublico(String nome, String fuso, List<AmbienteConsultado> ambientes) {}
}
