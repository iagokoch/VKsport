package br.com.vksport.reserva.interno;

import br.com.vksport.compartilhado.ErroDeNegocio;
import br.com.vksport.espaco.AmbienteConsultado;
import br.com.vksport.espaco.ConsultaDoCatalogo;
import br.com.vksport.espaco.EspacoConsultado;
import br.com.vksport.reserva.interno.Avisos.Aviso;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriUtils;

/** Monta as mensagens de {@code wa.me}; nada é gravado, porque o envio é do balcão. */
@Service
class AvisosService {

  private static final Locale PORTUGUES = Locale.of("pt", "BR");
  private static final DateTimeFormatter DIA_E_MES = DateTimeFormatter.ofPattern("dd/MM");
  private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

  private static final Pattern FORA_DE_UM_NOME = Pattern.compile("[^\\p{L}\\p{M}'’-]+");
  private static final int TAMANHO_MAXIMO_DO_NOME = 60;

  private final ConsultaDoCatalogo catalogo;
  private final JdbcClient jdbc;
  private final Clock relogio;

  AvisosService(ConsultaDoCatalogo catalogo, JdbcClient jdbc, Clock relogio) {
    this.catalogo = catalogo;
    this.jdbc = jdbc;
    this.relogio = relogio;
  }

  @Transactional(readOnly = true)
  Avisos listar(UUID espacoId) {
    EspacoConsultado espaco =
        catalogo
            .buscarEspaco(espacoId)
            .orElseThrow(() -> ErroDeNegocio.naoEncontrado("Espaço não encontrado."));
    LocalDate amanha = LocalDate.now(relogio.withZone(espaco.fuso())).plusDays(1);
    Map<UUID, String> ambientes =
        catalogo.listarAmbientes(espacoId).stream()
            .collect(Collectors.toMap(AmbienteConsultado::id, AmbienteConsultado::nome));
    Map<UUID, List<ItemDoAviso>> reservas =
        buscarItens(espacoId, amanha).stream()
            .collect(
                Collectors.groupingBy(
                    ItemDoAviso::reservaId, LinkedHashMap::new, Collectors.toList()));
    return new Avisos(
        reservas.values().stream()
            .filter(itens -> itens.getFirst().data().equals(amanha))
            .map(itens -> aviso(itens, ambientes, espaco.fuso()))
            .toList(),
        reservas.values().stream()
            .filter(itens -> itens.getFirst().status() == StatusDaReserva.AGUARDANDO_PAGAMENTO)
            .map(itens -> aviso(itens, ambientes, espaco.fuso()))
            .toList());
  }

  /**
   * Os itens ativos das reservas das duas listas, por ordem de horário. O salão tem uma segunda
   * ocupação, a da quadra incluída, que fica de fora.
   */
  private List<ItemDoAviso> buscarItens(UUID espacoId, LocalDate amanha) {
    return jdbc.sql(
            """
            SELECT r.id, r.nome, r.whatsapp, r.data, r.valor, r.status, ra.ambiente_id,
                o.inicio, o.fim
            FROM reserva r
            JOIN reserva_ambiente ra ON ra.reserva_id = r.id AND ra.ativo
            JOIN ocupacao o ON o.reserva_ambiente_id = ra.id AND o.ambiente_id = ra.ambiente_id
                AND o.ativa
            WHERE r.espaco_id = :espaco
                AND (r.status = 'AGUARDANDO_PAGAMENTO'
                    OR (r.status = 'PAGA' AND r.data = :amanha))
            ORDER BY o.inicio, r.id, o.id
            """)
        .param("espaco", espacoId)
        .param("amanha", amanha)
        .query((linha, numero) -> itemDoAviso(linha))
        .list();
  }

  private ItemDoAviso itemDoAviso(ResultSet linha) throws SQLException {
    return new ItemDoAviso(
        linha.getObject("id", UUID.class),
        linha.getString("nome"),
        linha.getString("whatsapp"),
        linha.getObject("data", LocalDate.class),
        linha.getBigDecimal("valor"),
        StatusDaReserva.valueOf(linha.getString("status")),
        linha.getObject("ambiente_id", UUID.class),
        linha.getTimestamp("inicio").toInstant(),
        linha.getTimestamp("fim").toInstant());
  }

  private Aviso aviso(List<ItemDoAviso> itens, Map<UUID, String> ambientes, ZoneId fuso) {
    ItemDoAviso reserva = itens.getFirst();
    String texto = texto(itens, ambientes, fuso);
    return new Aviso(
        reserva.reservaId(),
        reserva.nome(),
        reserva.whatsapp(),
        texto,
        link(reserva.whatsapp(), texto));
  }

  private String texto(List<ItemDoAviso> itens, Map<UUID, String> ambientes, ZoneId fuso) {
    ItemDoAviso reserva = itens.getFirst();
    String horarios =
        itens.stream()
            .map(item ->
                "%s, das %s às %s"
                    .formatted(
                        ambientes.get(item.ambienteId()),
                        HORA.format(item.inicio().atZone(fuso)),
                        HORA.format(item.fim().atZone(fuso))))
            .collect(Collectors.joining("; "));
    String situacao = reserva.status() == StatusDaReserva.PAGA ? "pago" : "aguardando pagamento";
    return String.format(
        PORTUGUES,
        "%s Sua reserva de %s: %s. Valor: R$ %,.2f (%s).",
        saudacao(reserva.nome()),
        DIA_E_MES.format(reserva.data()),
        horarios,
        reserva.valor(),
        situacao);
  }

  /**
   * O nome vem do link público, sem login, e a mensagem sai do WhatsApp da arena: sem pontuação,
   * número nem quebra de linha, quem reserva não põe nela link, telefone ou chave PIX.
   */
  private static String saudacao(String nome) {
    String limpo =
        FORA_DE_UM_NOME
            .matcher(nome)
            .replaceAll(" ")
            .strip()
            .codePoints()
            .limit(TAMANHO_MAXIMO_DO_NOME)
            .mapToObj(Character::toString)
            .collect(Collectors.joining())
            .strip();
    return limpo.isEmpty() ? "Olá!" : "Olá, " + limpo + "!";
  }

  private String link(String whatsapp, String texto) {
    String numero = numeroInternacional(whatsapp);
    return numero == null
        ? null
        : "https://wa.me/" + numero + "?text=" + UriUtils.encode(texto, StandardCharsets.UTF_8);
  }

  /** Sem {@code +}, só vale o número brasileiro com DDD, com ou sem o 55. */
  private static String numeroInternacional(String whatsapp) {
    String digitos = whatsapp.replaceAll("\\D", "");
    if (whatsapp.strip().startsWith("+")) {
      return digitos.isEmpty() ? null : digitos;
    }
    if (digitos.length() == 10 || digitos.length() == 11) {
      return "55" + digitos;
    }
    boolean jaTemOPais =
        (digitos.length() == 12 || digitos.length() == 13) && digitos.startsWith("55");
    return jaTemOPais ? digitos : null;
  }

  private record ItemDoAviso(
      UUID reservaId,
      String nome,
      String whatsapp,
      LocalDate data,
      BigDecimal valor,
      StatusDaReserva status,
      UUID ambienteId,
      Instant inicio,
      Instant fim) {}
}
