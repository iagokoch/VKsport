package br.com.vksport.espaco.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CatalogoService {

  private static final String RESTRICAO_DE_SOBREPOSICAO = "horario_sem_sobreposicao";

  private final EspacoRepository espacos;
  private final AmbienteRepository ambientes;
  private final HorarioRepository horarios;
  private final JdbcClient jdbcClient;

  CatalogoService(
      EspacoRepository espacos,
      AmbienteRepository ambientes,
      HorarioRepository horarios,
      JdbcClient jdbcClient) {
    this.espacos = espacos;
    this.ambientes = ambientes;
    this.horarios = horarios;
    this.jdbcClient = jdbcClient;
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
    if (fuso != null && !ZoneId.getAvailableZoneIds().contains(fuso)) {
      throw ErroDeNegocio.regraViolada(
          "O fuso \"" + fuso + "\" não existe. Exemplo: America/Sao_Paulo.");
    }
    espaco.alterar(nome != null ? nome : espaco.getNome(), fuso != null ? fuso : espaco.getFuso());
    return espaco;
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

  /**
   * Sem {@code @Transactional} de propósito: quando o banco recusa a sobreposição, a transação do
   * {@code saveAndFlush} já terminou e a consulta do Horário em conflito pode rodar.
   */
  Horario criarHorario(
      UUID espacoId,
      UUID ambienteId,
      List<Integer> dias,
      LocalTime inicio,
      LocalTime fim,
      BigDecimal preco) {
    validarHorario(dias, inicio, fim, preco);
    ambientes
        .findByIdAndEspacoId(ambienteId, espacoId)
        .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Ambiente não encontrado."));
    Integer[] diasOrdenados = dias.stream().distinct().sorted().toArray(Integer[]::new);
    try {
      return horarios.saveAndFlush(
          new Horario(espacoId, ambienteId, diasOrdenados, inicio, fim, preco));
    } catch (DataIntegrityViolationException erro) {
      if (!violaSobreposicao(erro)) {
        throw erro;
      }
      throw ErroDeNegocio.conflito("Esse Horário se sobrepõe a outro já cadastrado no Ambiente.")
          .comPropriedade(
              "horarioEmConflitoId",
              buscarHorarioEmConflito(ambienteId, diasOrdenados, inicio, fim));
    }
  }

  @Transactional
  void desativarHorario(UUID espacoId, UUID horarioId) {
    horarios
        .findByIdAndEspacoId(horarioId, espacoId)
        .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Horário não encontrado."))
        .desativar();
  }

  private void validarHorario(
      List<Integer> dias, LocalTime inicio, LocalTime fim, BigDecimal preco) {
    if (dias.isEmpty() || dias.stream().anyMatch(dia -> dia == null || dia < 1 || dia > 7)) {
      throw ErroDeNegocio.regraViolada("Informe os dias da semana de 1 (segunda) a 7 (domingo).");
    }
    if (!fim.isAfter(inicio)) {
      throw ErroDeNegocio.regraViolada("O fim do Horário precisa ser depois do início.");
    }
    if (preco.signum() < 0 || preco.stripTrailingZeros().scale() > 2) {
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
