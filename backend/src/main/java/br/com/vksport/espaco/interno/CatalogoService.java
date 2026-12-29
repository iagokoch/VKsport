package br.com.vksport.espaco.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import br.com.vksport.espaco.Modalidade;
import br.com.vksport.espaco.TipoDeAmbiente;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
class CatalogoService {

  private static final String RESTRICAO_DE_SOBREPOSICAO = "horario_sem_sobreposicao";

  private final EspacoRepository espacos;
  private final AmbienteRepository ambientes;
  private final HorarioRepository horarios;
  private final AmbienteRequisitoRepository requisitos;
  private final JdbcClient jdbcClient;

  CatalogoService(
      EspacoRepository espacos,
      AmbienteRepository ambientes,
      HorarioRepository horarios,
      AmbienteRequisitoRepository requisitos,
      JdbcClient jdbcClient) {
    this.espacos = espacos;
    this.ambientes = ambientes;
    this.horarios = horarios;
    this.requisitos = requisitos;
    this.jdbcClient = jdbcClient;
  }

  Espaco criarEspaco(UUID espacoId, String nome, String slug, String fuso) {
    validarFuso(fuso);
    return espacos.save(new Espaco(espacoId, nome, slug, fuso));
  }

  @Transactional
  Espaco alterarEspaco(UUID espacoId, String nome, String fuso) {
    Espaco espaco =
        espacos
            .findById(espacoId)
            .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Espaço não encontrado."));
    if (nome != null && nome.isBlank()) {
      throw ErroDeNegocio.regraViolada("O nome do Espaço não pode ficar em branco.");
    }
    if (fuso != null) {
      validarFuso(fuso);
    }
    espaco.alterar(nome != null ? nome : espaco.getNome(), fuso != null ? fuso : espaco.getFuso());
    return espaco;
  }

  private void validarFuso(String fuso) {
    if (!ZoneId.getAvailableZoneIds().contains(fuso)) {
      throw ErroDeNegocio.regraViolada(
          "O fuso \"" + fuso + "\" não existe. Exemplo: America/Sao_Paulo.");
    }
  }

  Ambiente criarAmbiente(UUID espacoId, String nome, TipoDeAmbiente tipo, Modalidade modalidade) {
    boolean ehQuadra = tipo == TipoDeAmbiente.QUADRA;
    if (ehQuadra && modalidade == null) {
      throw ErroDeNegocio.regraViolada(
          "Toda quadra precisa de modalidade: society, futsal ou futevôlei.");
    }
    if (!ehQuadra && modalidade != null) {
      throw ErroDeNegocio.regraViolada("Só a quadra tem modalidade.");
    }
    return ambientes.save(new Ambiente(espacoId, nome, tipo, modalidade));
  }

  AmbienteRequisito criarRequisito(
      UUID espacoId, UUID ambienteId, UUID requerAmbienteId, TipoDeAmbiente requerTipo) {
    if ((requerAmbienteId == null) == (requerTipo == null)) {
      throw ErroDeNegocio.regraViolada(
          "Informe o Ambiente exigido ou o tipo exigido, não os dois.");
    }
    if (ambienteId.equals(requerAmbienteId)) {
      throw ErroDeNegocio.regraViolada("Um Ambiente não pode exigir a si mesmo.");
    }
    buscarAmbiente(espacoId, ambienteId);
    if (requerAmbienteId != null) {
      buscarAmbiente(espacoId, requerAmbienteId);
    }
    return requisitos.save(new AmbienteRequisito(ambienteId, requerAmbienteId, requerTipo));
  }

  /**
   * Sem {@code @Transactional} de propósito: quando o banco recusa a sobreposição, a transação do
   * {@code saveAndFlush} já terminou e a consulta do Horário em conflito pode rodar. Dentro de uma
   * transação maior (a carga do Espaço) o banco a abortou, e o erro sai sem o Horário em conflito.
   */
  Horario criarHorario(UUID espacoId, UUID ambienteId, NovoHorario novo) {
    Ambiente ambiente = buscarAmbiente(espacoId, ambienteId);
    validarHorario(ambiente.getTipo(), novo);
    Integer[] diasOrdenados = novo.dias().stream().distinct().sorted().toArray(Integer[]::new);
    LocalTime inicio = novo.inicio();
    LocalTime fim = novo.fim();
    try {
      return horarios.saveAndFlush(
          new Horario(
              espacoId,
              ambienteId,
              diasOrdenados,
              inicio,
              fim,
              novo.preco(),
              novo.precosPorModalidade()));
    } catch (DataIntegrityViolationException erro) {
      if (!violaSobreposicao(erro)) {
        throw erro;
      }
      var conflito =
          ErroDeNegocio.conflito("Esse Horário se sobrepõe a outro já cadastrado no Ambiente.");
      if (TransactionSynchronizationManager.isActualTransactionActive()) {
        throw conflito;
      }
      throw conflito.comPropriedade(
          "horarioEmConflitoId", buscarHorarioEmConflito(ambienteId, diasOrdenados, inicio, fim));
    }
  }

  @Transactional
  void desativarHorario(UUID espacoId, UUID horarioId) {
    horarios
        .findByIdAndEspacoId(horarioId, espacoId)
        .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Horário não encontrado."))
        .desativar();
  }

  private Ambiente buscarAmbiente(UUID espacoId, UUID ambienteId) {
    return ambientes
        .findByIdAndEspacoId(ambienteId, espacoId)
        .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Ambiente não encontrado."));
  }

  private void validarHorario(TipoDeAmbiente tipo, NovoHorario novo) {
    if (novo.dias().isEmpty()
        || novo.dias().stream().anyMatch(dia -> dia == null || dia < 1 || dia > 7)) {
      throw ErroDeNegocio.regraViolada("Informe os dias da semana de 1 (segunda) a 7 (domingo).");
    }
    if (!novo.fim().isAfter(novo.inicio())) {
      throw ErroDeNegocio.regraViolada("O fim do Horário precisa ser depois do início.");
    }
    var precosPorModalidade = novo.precosPorModalidade();
    boolean temPrecosPorModalidade = precosPorModalidade != null && !precosPorModalidade.isEmpty();
    if (tipo == TipoDeAmbiente.SALAO) {
      if (novo.preco() != null
          || !temPrecosPorModalidade
          || !precosPorModalidade.keySet().equals(EnumSet.allOf(Modalidade.class))) {
        throw ErroDeNegocio.regraViolada(
            "O salão não tem preço único: informe o preço de society, futsal e futevôlei.");
      }
    } else if (novo.preco() == null || temPrecosPorModalidade) {
      throw ErroDeNegocio.regraViolada(
          "Informe o preço do Horário; só o salão tem preço por modalidade.");
    }
    Stream<BigDecimal> precos =
        Stream.concat(
            Stream.ofNullable(novo.preco()),
            temPrecosPorModalidade ? precosPorModalidade.values().stream() : Stream.empty());
    if (precos.anyMatch(
        preco -> preco == null || preco.signum() < 0 || preco.stripTrailingZeros().scale() > 2)) {
      throw ErroDeNegocio.regraViolada(
          "O preço não pode ser negativo e tem no máximo duas casas decimais.");
    }
  }

  private boolean violaSobreposicao(DataIntegrityViolationException erro) {
    String causa = NestedExceptionUtils.getMostSpecificCause(erro).getMessage();
    return causa != null && causa.contains(RESTRICAO_DE_SOBREPOSICAO);
  }

  /** Usa o mesmo critério da restrição do banco para apontar qual Horário conflita. */
  private UUID buscarHorarioEmConflito(
      UUID ambienteId, Integer[] dias, LocalTime inicio, LocalTime fim) {
    return jdbcClient
        .sql(
            """
            SELECT id FROM horario
            WHERE ambiente_id = :ambienteId AND ativo
              AND dias && :dias
              AND faixa_horaria(inicio, fim, '[)') && faixa_horaria(:inicio, :fim, '[)')
            LIMIT 1
            """)
        .param("ambienteId", ambienteId)
        .param("dias", dias)
        .param("inicio", inicio)
        .param("fim", fim)
        .query(UUID.class)
        .optional()
        .orElse(null);
  }
}
