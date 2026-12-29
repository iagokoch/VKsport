package br.com.vksport.espaco.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import br.com.vksport.espaco.Modalidade;
import br.com.vksport.espaco.TipoDeAmbiente;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Carga inicial de um Espaço a partir de um arquivo JSON (deploy/README.md). Grava tudo ou nada, e
 * um Espaço que já existe não é alterado.
 */
@Component
@ConditionalOnProperty("vksport.espaco.arquivo")
// Antes da conta do dono, que só é criada quando o Espaço existe.
@Order(Ordered.HIGHEST_PRECEDENCE)
class ImportadorDeEspaco implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(ImportadorDeEspaco.class);

  private final CatalogoService catalogo;
  private final EspacoRepository espacos;
  private final JsonMapper json;
  private final Validator validador;
  private final Path arquivo;
  private final UUID espacoId;

  ImportadorDeEspaco(
      CatalogoService catalogo,
      EspacoRepository espacos,
      JsonMapper json,
      Validator validador,
      @Value("${vksport.espaco.arquivo}") String arquivo,
      @Value("${vksport.painel.espaco-id}") UUID espacoId) {
    this.catalogo = catalogo;
    this.espacos = espacos;
    this.json = json;
    this.validador = validador;
    // O Spring recusa "../" ao converter direto para Path.
    this.arquivo = Path.of(arquivo);
    this.espacoId = espacoId;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments argumentos) {
    ArquivoDoEspaco espaco = ler();
    validarCampos(espaco);
    if (jaCarregado(espaco.slug())) {
      log.info("O Espaço \"{}\" já existe: nada foi alterado.", espaco.slug());
      return;
    }
    gravar(espaco);
    log.info("Espaço \"{}\" carregado.", espaco.slug());
  }

  private ArquivoDoEspaco ler() {
    try {
      return json.readerFor(ArquivoDoEspaco.class)
          .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .readValue(arquivo);
    } catch (JacksonException erro) {
      throw invalido(erro.getPathReference(), erro.getOriginalMessage());
    }
  }

  private void validarCampos(ArquivoDoEspaco espaco) {
    String problemas =
        validador.validate(espaco).stream()
            .map(ImportadorDeEspaco::descrever)
            .sorted()
            .collect(Collectors.joining("; "));
    if (!problemas.isEmpty()) {
      throw invalido("campos", problemas);
    }
  }

  private static String descrever(ConstraintViolation<?> violacao) {
    return violacao.getPropertyPath() + ": " + violacao.getMessage();
  }

  private boolean jaCarregado(String slug) {
    var existente = espacos.findById(espacoId);
    if (existente.isPresent()) {
      String slugAtual = existente.get().getSlug();
      if (!slugAtual.equals(slug)) {
        throw invalido(
            "slug", "o id " + espacoId + " já é do Espaço \"" + slugAtual + "\", não deste.");
      }
      return true;
    }
    if (espacos.findBySlug(slug).isPresent()) {
      throw invalido("slug", "O slug \"" + slug + "\" já é de outro Espaço.");
    }
    return false;
  }

  private void gravar(ArquivoDoEspaco espaco) {
    noItem(
        "Espaço",
        () -> catalogo.criarEspaco(espacoId, espaco.nome(), espaco.slug(), espaco.fuso()));
    Map<String, UUID> ids = new HashMap<>();
    for (AmbienteDoArquivo ambiente : espaco.ambientes()) {
      if (ids.containsKey(ambiente.nome())) {
        throw invalido(item(ambiente), "o nome está repetido.");
      }
      ids.put(ambiente.nome(), gravarAmbiente(ambiente));
    }
    // Só depois de todos os Ambientes: um requisito pode apontar outro que vem mais abaixo.
    espaco.ambientes().forEach(ambiente -> gravarRequisitos(ambiente, ids));
  }

  private UUID gravarAmbiente(AmbienteDoArquivo ambiente) {
    UUID id =
        noItem(
                item(ambiente),
                () ->
                    catalogo.criarAmbiente(
                        espacoId, ambiente.nome(), ambiente.tipo(), ambiente.modalidade()))
            .getId();
    for (int posicao = 0; posicao < ambiente.horarios().size(); posicao++) {
      NovoHorario horario = ambiente.horarios().get(posicao);
      noItem(
          item(ambiente) + ", Horário " + (posicao + 1),
          () -> catalogo.criarHorario(espacoId, id, horario));
    }
    return id;
  }

  private void gravarRequisitos(AmbienteDoArquivo ambiente, Map<String, UUID> ids) {
    for (RequisitoDoArquivo requisito : ambiente.requisitos()) {
      UUID exigido = ids.get(requisito.ambiente());
      if (requisito.ambiente() != null && exigido == null) {
        throw invalido(
            item(ambiente),
            "depende do Ambiente \"" + requisito.ambiente() + "\", que não está no arquivo.");
      }
      noItem(
          item(ambiente),
          () ->
              catalogo.criarRequisito(
                  espacoId, ids.get(ambiente.nome()), exigido, requisito.tipo()));
    }
  }

  private static String item(AmbienteDoArquivo ambiente) {
    return "Ambiente \"" + ambiente.nome() + "\"";
  }

  /** Acrescenta ao erro de regra o item do arquivo que o causou. */
  private static <T> T noItem(String item, Supplier<T> gravacao) {
    try {
      return gravacao.get();
    } catch (ErroDeNegocio erro) {
      throw invalido(item, erro.getBody().getDetail());
    }
  }

  private static IllegalStateException invalido(String item, String motivo) {
    return new IllegalStateException("Arquivo do Espaço recusado. " + item + ": " + motivo);
  }

  record ArquivoDoEspaco(
      @NotBlank(message = "é obrigatório") String nome,
      @NotBlank(message = "é obrigatório") String slug,
      @NotBlank(message = "é obrigatório") String fuso,
      @NotEmpty(message = "é obrigatório")
          List<@NotNull(message = "é obrigatório") @Valid AmbienteDoArquivo> ambientes) {}

  record AmbienteDoArquivo(
      @NotBlank(message = "é obrigatório") String nome,
      @NotNull(message = "é obrigatório") TipoDeAmbiente tipo,
      Modalidade modalidade,
      List<@NotNull(message = "é obrigatório") @Valid NovoHorario> horarios,
      List<@NotNull(message = "é obrigatório") RequisitoDoArquivo> requisitos) {

    AmbienteDoArquivo {
      horarios = horarios == null ? List.of() : horarios;
      requisitos = requisitos == null ? List.of() : requisitos;
    }
  }

  /** Aponta o Ambiente exigido pelo nome, ou um tipo. */
  record RequisitoDoArquivo(String ambiente, TipoDeAmbiente tipo) {}
}
