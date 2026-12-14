package br.com.vksport.espaco.interno;

import br.com.vksport.espaco.Modalidade;
import br.com.vksport.espaco.TipoDeAmbiente;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Cadastro do catálogo pelo dono. Ainda sem login: usa o Espaço configurado para o painel. */
@RestController
@RequestMapping("/api/painel")
class PainelCatalogoController {

  private final CatalogoService catalogo;
  private final UUID espacoDoPainel;

  PainelCatalogoController(
      CatalogoService catalogo, @Value("${vksport.painel.espaco-id}") UUID espacoDoPainel) {
    this.catalogo = catalogo;
    this.espacoDoPainel = espacoDoPainel;
  }

  @PatchMapping("/espaco")
  EspacoResposta alterarEspaco(@Valid @RequestBody AlterarEspacoPedido pedido) {
    Espaco espaco = catalogo.alterarEspaco(espacoDoPainel, pedido.nome(), pedido.fuso());
    return new EspacoResposta(espaco.getId(), espaco.getNome(), espaco.getSlug(), espaco.getFuso());
  }

  @PostMapping("/ambientes")
  @ResponseStatus(HttpStatus.CREATED)
  AmbienteResposta criarAmbiente(@Valid @RequestBody CriarAmbientePedido pedido) {
    Ambiente ambiente =
        catalogo.criarAmbiente(espacoDoPainel, pedido.nome(), pedido.tipo(), pedido.modalidade());
    return new AmbienteResposta(
        ambiente.getId(), ambiente.getNome(), ambiente.getTipo(), ambiente.getModalidade());
  }

  @PostMapping("/ambientes/{ambienteId}/horarios")
  @ResponseStatus(HttpStatus.CREATED)
  HorarioResposta criarHorario(
      @PathVariable UUID ambienteId, @Valid @RequestBody NovoHorario pedido) {
    Horario horario = catalogo.criarHorario(espacoDoPainel, ambienteId, pedido);
    return new HorarioResposta(
        horario.getId(),
        horario.getAmbienteId(),
        List.of(horario.getDias()),
        horario.getInicio(),
        horario.getFim(),
        horario.getPreco(),
        horario.getPrecosPorModalidade());
  }

  @PostMapping("/ambientes/{ambienteId}/requisitos")
  @ResponseStatus(HttpStatus.CREATED)
  RequisitoResposta criarRequisito(
      @PathVariable UUID ambienteId, @RequestBody CriarRequisitoPedido pedido) {
    AmbienteRequisito requisito =
        catalogo.criarRequisito(
            espacoDoPainel, ambienteId, pedido.requerAmbienteId(), pedido.requerTipo());
    return new RequisitoResposta(
        requisito.getId(),
        requisito.getAmbienteId(),
        requisito.getRequerAmbienteId(),
        requisito.getRequerTipo());
  }

  @DeleteMapping("/horarios/{horarioId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void desativarHorario(@PathVariable UUID horarioId) {
    catalogo.desativarHorario(espacoDoPainel, horarioId);
  }

  record AlterarEspacoPedido(String nome, String fuso) {}

  record CriarAmbientePedido(
      @NotBlank String nome, @NotNull TipoDeAmbiente tipo, Modalidade modalidade) {}

  record CriarRequisitoPedido(UUID requerAmbienteId, TipoDeAmbiente requerTipo) {}

  record EspacoResposta(UUID id, String nome, String slug, String fuso) {}

  record AmbienteResposta(UUID id, String nome, TipoDeAmbiente tipo, Modalidade modalidade) {}

  record HorarioResposta(
      UUID id,
      UUID ambienteId,
      List<Integer> dias,
      LocalTime inicio,
      LocalTime fim,
      BigDecimal preco,
      Map<Modalidade, BigDecimal> precosPorModalidade) {}

  record RequisitoResposta(
      UUID id, UUID ambienteId, UUID requerAmbienteId, TipoDeAmbiente requerTipo) {}
}
