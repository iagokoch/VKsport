package br.com.vksport.agenda;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.vksport.PainelAutenticado;
import br.com.vksport.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@Import({TestcontainersConfiguration.class, PainelAutenticado.class})
@SpringBootTest
@AutoConfigureMockMvc
class AgendaTests {
  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @TestBean Clock relogio;

  static Clock relogio() {
    return Clock.fixed(Instant.parse("2027-01-05T22:30:00Z"), ZoneOffset.UTC);
  }

  @Test
  void agendaPublicaMostraHorarioLivreSemDadosPessoais() {
    UUID espaco = UUID.randomUUID();
    String slug = "agenda-" + espaco;
    jdbc.sql("INSERT INTO espaco(id,nome,slug,fuso) VALUES (:id,'Arena',:slug,'America/Sao_Paulo')")
        .param("id", espaco)
        .param("slug", slug)
        .update();
    UUID ambiente =
        jdbc.sql(
                "INSERT INTO ambiente(espaco_id,nome,tipo,modalidade) VALUES (:id,'Quadra','QUADRA','SOCIETY') RETURNING id")
            .param("id", espaco)
            .query(UUID.class)
            .single();
    jdbc.sql(
            "INSERT INTO horario(espaco_id,ambiente_id,dias,inicio,fim,preco) VALUES (:id,:ambiente,ARRAY[1,2,3,4,5,6,7],'19:00','20:00',100)")
        .param("id", espaco)
        .param("ambiente", ambiente)
        .update();
    var resposta = mvc.get().uri("/api/publico/" + slug + "/agenda?data=2027-01-05").exchange();
    assertThat(resposta).hasStatus(HttpStatus.OK);
    String primeiro = "$.ambientes[0].horarios[0]";
    assertThat(resposta).bodyJson().extractingPath(primeiro + ".ocupado").isEqualTo(false);
    assertThat(resposta).bodyJson().extractingPath(primeiro + ".preco").isEqualTo(100.0);
    assertThat(
            new String(
                resposta.getResponse().getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8))
        .doesNotContain("whatsapp", "reservaId");
  }

  private record Arena(UUID id, String slug) {}

  private Arena arena(String fuso) {
    UUID id = UUID.randomUUID();
    String slug = "agenda-" + id;
    jdbc.sql("INSERT INTO espaco(id,nome,slug,fuso) VALUES (:id,'Arena',:slug,:fuso)")
        .param("id", id)
        .param("slug", slug)
        .param("fuso", fuso)
        .update();
    return new Arena(id, slug);
  }

  private UUID ambiente(Arena arena, String tipo, String modalidade) {
    return jdbc.sql(
            "INSERT INTO ambiente(espaco_id,nome,tipo,modalidade) VALUES (:id,'Ambiente',:tipo,:modalidade) RETURNING id")
        .param("id", arena.id())
        .param("tipo", tipo)
        .param("modalidade", modalidade)
        .query(UUID.class)
        .single();
  }

  private UUID horario(Arena arena, UUID ambiente, String inicio, String fim) {
    return jdbc.sql(
            "INSERT INTO horario(espaco_id,ambiente_id,dias,inicio,fim,preco) VALUES (:id,:ambiente,ARRAY[1,2,3,4,5,6,7],:inicio::time,:fim::time,100) RETURNING id")
        .param("id", arena.id())
        .param("ambiente", ambiente)
        .param("inicio", inicio)
        .param("fim", fim)
        .query(UUID.class)
        .single();
  }

  private UUID ocupar(Arena arena, UUID ambiente, String inicio, String fim) {
    UUID reserva =
        jdbc.sql(
                "INSERT INTO reserva(espaco_id,data,nome,whatsapp,valor,valor_calculado) VALUES (:espaco,'2027-01-05','Jogador da agenda','contato de teste',100,100) RETURNING id")
            .param("espaco", arena.id())
            .query(UUID.class)
            .single();
    UUID item =
        jdbc.sql(
                "INSERT INTO reserva_ambiente(reserva_id,ambiente_id,valor) VALUES (:reserva,:ambiente,100) RETURNING id")
            .param("reserva", reserva)
            .param("ambiente", ambiente)
            .query(UUID.class)
            .single();
    jdbc.sql(
            "INSERT INTO ocupacao(espaco_id,ambiente_id,reserva_ambiente_id,inicio,fim) VALUES (:espaco,:ambiente,:item,:inicio,:fim)")
        .param("espaco", arena.id())
        .param("ambiente", ambiente)
        .param("item", item)
        .param("inicio", java.sql.Timestamp.from(java.time.Instant.parse(inicio)))
        .param("fim", java.sql.Timestamp.from(java.time.Instant.parse(fim)))
        .update();
    return reserva;
  }

  private org.springframework.test.web.servlet.assertj.MvcTestResult publica(Arena arena) {
    return mvc.get().uri("/api/publico/" + arena.slug() + "/agenda?data=2027-01-05").exchange();
  }

  private List<Map<String, Object>> horariosDe(Arena arena, UUID ambiente) {
    var resposta = publica(arena);
    assertThat(resposta).hasStatus(HttpStatus.OK);
    String corpo =
        new String(
            resposta.getResponse().getContentAsByteArray(),
            java.nio.charset.StandardCharsets.UTF_8);
    return JsonPath.read(corpo, "$.ambientes[?(@.id=='" + ambiente + "')].horarios[*]");
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> quadrasDe(Map<String, Object> horario) {
    return (List<Map<String, Object>>) horario.get("quadrasDisponiveis");
  }

  @Test
  void agendaPublicaTrazTodosOsAmbientesDaArenaESoDela() {
    Arena arena = arena("America/Sao_Paulo");
    UUID quadra = ambiente(arena, "QUADRA", "SOCIETY");
    UUID churrasqueira = ambiente(arena, "CHURRASQUEIRA", null);
    UUID semHorario = ambiente(arena, "QUADRA", "FUTSAL");
    horario(arena, quadra, "19:00", "20:00");
    horario(arena, quadra, "20:00", "21:00");
    horario(arena, churrasqueira, "18:00", "23:00");
    ambiente(arena("America/Sao_Paulo"), "QUADRA", "SOCIETY");

    assertThat(publica(arena))
        .hasStatus(HttpStatus.OK)
        .bodyJson()
        .extractingPath("$.ambientes[*].id")
        .asArray()
        .containsExactlyInAnyOrder(
            quadra.toString(), churrasqueira.toString(), semHorario.toString());
    assertThat(horariosDe(arena, quadra)).hasSize(2);
    assertThat(horariosDe(arena, churrasqueira)).hasSize(1);
    assertThat(horariosDe(arena, semHorario)).isEmpty();
  }

  /** O relógio marca 19:30 em São Paulo e 18:30 em Boa Vista; no instante do início ainda vale. */
  @Test
  void horarioQueJaComecouVemEncerradoNoFusoDaArena() {
    for (String fuso : List.of("America/Sao_Paulo", "America/Boa_Vista")) {
      Arena arena = arena(fuso);
      UUID quadra = ambiente(arena, "QUADRA", "SOCIETY");
      horario(arena, quadra, "19:00", "19:30");
      horario(arena, quadra, "19:30", "20:30");

      assertThat(horariosDe(arena, quadra))
          .extracting(horario -> horario.get("encerrado"))
          .containsExactly(fuso.equals("America/Sao_Paulo"), false);
    }
  }

  @Test
  void publicoOcupaPorIntervaloSemExporJogadorEPermiteLimiteAdjacente() {
    Arena arena = arena("America/Sao_Paulo");
    UUID ambiente = ambiente(arena, "QUADRA", "SOCIETY");
    horario(arena, ambiente, "19:00", "20:00");
    horario(arena, ambiente, "20:00", "21:00");
    UUID reserva = ocupar(arena, ambiente, "2027-01-05T22:00:00Z", "2027-01-05T23:00:00Z");
    assertThat(horariosDe(arena, ambiente))
        .extracting(horario -> horario.get("ocupado"))
        .containsExactly(true, false);
    var resposta = publica(arena);
    assertThat(
            new String(
                resposta.getResponse().getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8))
        .doesNotContain(
            "Jogador da agenda", "contato de teste", "whatsapp", "reservaId", reserva.toString());
  }

  @Test
  void horarioSubstituidoContinuaOcupadoEInativarOcupacaoLibera() {
    Arena arena = arena("America/Sao_Paulo");
    UUID ambiente = ambiente(arena, "QUADRA", "SOCIETY");
    UUID antigo = horario(arena, ambiente, "19:00", "20:00");
    UUID reserva = ocupar(arena, ambiente, "2027-01-05T22:00:00Z", "2027-01-05T23:00:00Z");
    jdbc.sql("UPDATE horario SET ativo=false WHERE id=:id").param("id", antigo).update();
    horario(arena, ambiente, "19:30", "20:30");
    assertThat(horariosDe(arena, ambiente).getFirst()).containsEntry("ocupado", true);
    jdbc.sql(
            "UPDATE ocupacao SET ativa=false WHERE reserva_ambiente_id IN (SELECT id FROM reserva_ambiente WHERE reserva_id=:id)")
        .param("id", reserva)
        .update();
    assertThat(horariosDe(arena, ambiente).getFirst()).containsEntry("ocupado", false);
  }

  @Test
  void filtraDiaDaSemanaEHorariosInativos() {
    Arena arena = arena("America/Sao_Paulo");
    UUID ambiente = ambiente(arena, "QUADRA", "SOCIETY");
    UUID segunda = horario(arena, ambiente, "10:00", "11:00");
    UUID inativo = horario(arena, ambiente, "11:00", "12:00");
    jdbc.sql("UPDATE horario SET dias=ARRAY[1] WHERE id=:id").param("id", segunda).update();
    jdbc.sql("UPDATE horario SET ativo=false WHERE id=:id").param("id", inativo).update();
    assertThat(horariosDe(arena, ambiente)).isEmpty();
  }

  @Test
  void respeitaFusoDoEspaco() {
    for (String fuso : java.util.List.of("America/Sao_Paulo", "America/Boa_Vista")) {
      Arena arena = arena(fuso);
      UUID ambiente = ambiente(arena, "QUADRA", "SOCIETY");
      horario(arena, ambiente, "19:00", "20:00");
      ocupar(arena, ambiente, "2027-01-05T22:00:00Z", "2027-01-05T23:00:00Z");
      assertThat(horariosDe(arena, ambiente).getFirst())
          .containsEntry("ocupado", fuso.equals("America/Sao_Paulo"));
    }
  }

  @Test
  void slugInexistenteDa404() {
    assertThat(publica(new Arena(UUID.randomUUID(), "ausente-" + UUID.randomUUID())))
        .hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void dataAusenteOuInvalidaRetornaProblemDetailsEmPortugues() {
    for (String parametro : java.util.List.of("", "?data=nao-e-data", "?data=2027-02-30")) {
      var resposta = mvc.get().uri("/api/painel/agenda" + parametro).exchange();
      assertThat(resposta).hasStatus(HttpStatus.BAD_REQUEST);
      assertThat(resposta).bodyJson().extractingPath("$.title").isEqualTo("Pedido inválido");
    }
  }

  @org.springframework.beans.factory.annotation.Value("${vksport.painel.espaco-id}")
  UUID painel;

  @Test
  void painelPreservaOcupacaoSemHorarioAtivoEIsolaArena() {
    String slug = "painel-" + painel;
    jdbc.sql(
            "INSERT INTO espaco(id,nome,slug,fuso) VALUES (:id,'Painel',:slug,'America/Sao_Paulo') ON CONFLICT(id) DO NOTHING")
        .param("id", painel)
        .param("slug", slug)
        .update();
    Arena arena = new Arena(painel, slug);
    UUID ambiente = ambiente(arena, "QUADRA", "SOCIETY");
    UUID antigo = horario(arena, ambiente, "19:00", "20:00");
    UUID reserva = ocupar(arena, ambiente, "2027-01-05T22:00:00Z", "2027-01-05T23:00:00Z");
    jdbc.sql("UPDATE horario SET ativo=false WHERE id=:id").param("id", antigo).update();
    Arena outra = arena("America/Boa_Vista");
    UUID fora = ambiente(outra, "QUADRA", "SOCIETY");
    UUID reservaFora = ocupar(outra, fora, "2027-01-05T22:00:00Z", "2027-01-05T23:00:00Z");
    var resposta = mvc.get().uri("/api/painel/agenda?data=2027-01-05").exchange();
    assertThat(resposta).hasStatus(HttpStatus.OK);
    assertThat(
            new String(
                resposta.getResponse().getContentAsByteArray(),
                java.nio.charset.StandardCharsets.UTF_8))
        .contains(reserva.toString(), "Jogador da agenda", "2027-01-05T22:00:00Z")
        .doesNotContain(reservaFora.toString(), fora.toString());
  }

  @Test
  void painelTrazSlugPrecoEQuadrasLivresDoSalao() throws Exception {
    jdbc.sql(
            "INSERT INTO espaco(id,nome,slug,fuso) VALUES (:id,'Painel',:slug,'America/Sao_Paulo') ON CONFLICT(id) DO NOTHING")
        .param("id", painel)
        .param("slug", "painel-" + painel)
        .update();
    String slug =
        jdbc.sql("SELECT slug FROM espaco WHERE id=:id")
            .param("id", painel)
            .query(String.class)
            .single();
    Arena arena = new Arena(painel, slug);
    UUID quadra = ambiente(arena, "QUADRA", "SOCIETY");
    UUID salao = ambiente(arena, "SALAO", null);
    horario(arena, quadra, "09:00", "10:00");
    UUID horarioDoSalao = horario(arena, salao, "14:00", "22:00");
    jdbc.sql("UPDATE horario SET preco=NULL WHERE id=:id").param("id", horarioDoSalao).update();
    jdbc.sql(
            "INSERT INTO horario_preco_modalidade(horario_id,modalidade,preco) VALUES (:id,'SOCIETY',400),(:id,'FUTSAL',380),(:id,'FUTEVOLEI',350)")
        .param("id", horarioDoSalao)
        .update();

    var resposta = mvc.get().uri("/api/painel/agenda?data=2027-01-05").exchange();

    assertThat(resposta).hasStatus(HttpStatus.OK);
    assertThat(resposta).bodyJson().extractingPath("$.slug").isEqualTo(slug);
    String corpo =
        resposta.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    String daQuadra = "$.ambientes[?(@.id=='" + quadra + "')].horarios[0]";
    String doSalao = "$.ambientes[?(@.id=='" + salao + "')].horarios[0]";
    assertThat(JsonPath.<List<Object>>read(corpo, daQuadra + ".preco")).containsExactly(100.0);
    assertThat(JsonPath.<List<Object>>read(corpo, daQuadra + ".quadrasDisponiveis[*]")).isEmpty();
    assertThat(JsonPath.<List<Object>>read(corpo, doSalao + ".preco")).containsOnlyNulls();
    assertThat(
            JsonPath.<List<Map<String, Object>>>read(
                corpo, doSalao + ".quadrasDisponiveis[?(@.id=='" + quadra + "')]"))
        .containsExactly(
            Map.of(
                "id",
                quadra.toString(),
                "nome",
                "Ambiente",
                "modalidade",
                "SOCIETY",
                "preco",
                400.0));
  }

  @Test
  void salaoMostraSomenteQuadrasElegiveisELivresNoIntervaloCompleto() {
    Arena arena = arena("America/Sao_Paulo");
    UUID salao = ambiente(arena, "SALAO", null);
    UUID livre = ambiente(arena, "QUADRA", "SOCIETY");
    UUID ocupada = ambiente(arena, "QUADRA", "FUTSAL");
    UUID horario = horario(arena, salao, "14:00", "22:00");
    jdbc.sql("UPDATE horario SET preco=NULL WHERE id=:id").param("id", horario).update();
    jdbc.sql(
            "INSERT INTO horario_preco_modalidade(horario_id,modalidade,preco) VALUES (:id,'SOCIETY',400),(:id,'FUTSAL',380),(:id,'FUTEVOLEI',350)")
        .param("id", horario)
        .update();
    jdbc.sql("INSERT INTO ambiente_requisito(ambiente_id,requer_tipo) VALUES (:id,'QUADRA')")
        .param("id", salao)
        .update();
    ocupar(arena, livre, "2027-01-05T13:00:00Z", "2027-01-05T14:00:00Z");
    ocupar(arena, ocupada, "2027-01-05T22:00:00Z", "2027-01-05T23:00:00Z");
    var resposta = horariosDe(arena, salao).getFirst();
    assertThat(resposta).containsEntry("ocupado", false);
    assertThat(quadrasDe(resposta))
        .extracting(quadra -> quadra.get("id"))
        .containsExactly(livre.toString());
    assertThat(quadrasDe(resposta).getFirst()).containsEntry("preco", 400.0);
    ocupar(arena, livre, "2027-01-05T17:00:00Z", "2027-01-05T18:00:00Z");
    assertThat(horariosDe(arena, salao).getFirst()).containsEntry("ocupado", true);
  }

  @Test
  void salaoExigeQuadraEspecificaMesmoQuandoOutraEstaLivre() {
    Arena arena = arena("America/Sao_Paulo");
    UUID salao = ambiente(arena, "SALAO", null);
    UUID quadraExigida = ambiente(arena, "QUADRA", "SOCIETY");
    UUID outraQuadra = ambiente(arena, "QUADRA", "FUTSAL");
    UUID horario = horario(arena, salao, "14:00", "22:00");
    horario(arena, outraQuadra, "14:00", "22:00");
    jdbc.sql("UPDATE horario SET preco=NULL WHERE id=:id").param("id", horario).update();
    jdbc.sql(
            "INSERT INTO horario_preco_modalidade(horario_id,modalidade,preco) VALUES (:id,'SOCIETY',400),(:id,'FUTSAL',380),(:id,'FUTEVOLEI',350)")
        .param("id", horario)
        .update();
    jdbc.sql(
            "INSERT INTO ambiente_requisito(ambiente_id,requer_ambiente_id) VALUES (:salao,:quadra)")
        .param("salao", salao)
        .param("quadra", quadraExigida)
        .update();

    var disponivel = horariosDe(arena, salao).getFirst();
    assertThat(disponivel).containsEntry("ocupado", false);
    assertThat(quadrasDe(disponivel))
        .extracting(quadra -> quadra.get("id"))
        .containsExactly(quadraExigida.toString());

    ocupar(arena, quadraExigida, "2027-01-05T17:00:00Z", "2027-01-05T18:00:00Z");
    var indisponivel = horariosDe(arena, salao).getFirst();
    assertThat(indisponivel).containsEntry("ocupado", true);
    assertThat(quadrasDe(indisponivel)).isEmpty();
    assertThat(horariosDe(arena, outraQuadra).getFirst()).containsEntry("ocupado", false);
  }

  @Test
  void cancelamentoParcialPeloPainelLiberaSomenteItemCancelado() {
    String slug = "painel-" + painel;
    jdbc.sql(
            "INSERT INTO espaco(id,nome,slug,fuso) VALUES (:id,'Painel',:slug,'America/Sao_Paulo') ON CONFLICT(id) DO NOTHING")
        .param("id", painel)
        .param("slug", slug)
        .update();
    String slugReal =
        jdbc.sql("SELECT slug FROM espaco WHERE id=:id")
            .param("id", painel)
            .query(String.class)
            .single();
    Arena arena = new Arena(painel, slugReal);
    UUID quadra = ambiente(arena, "QUADRA", "SOCIETY");
    UUID churrasqueira = ambiente(arena, "CHURRASQUEIRA", null);
    horario(arena, quadra, "19:00", "20:00");
    horario(arena, churrasqueira, "19:00", "20:00");
    UUID reserva = ocupar(arena, quadra, "2027-01-05T22:00:00Z", "2027-01-05T23:00:00Z");
    UUID item =
        jdbc.sql(
                "INSERT INTO reserva_ambiente(reserva_id,ambiente_id,valor) VALUES (:reserva,:ambiente,100) RETURNING id")
            .param("reserva", reserva)
            .param("ambiente", churrasqueira)
            .query(UUID.class)
            .single();
    jdbc.sql(
            "INSERT INTO ocupacao(espaco_id,ambiente_id,reserva_ambiente_id,inicio,fim) VALUES (:espaco,:ambiente,:item,'2027-01-05T22:00:00Z','2027-01-05T23:00:00Z')")
        .param("espaco", painel)
        .param("ambiente", churrasqueira)
        .param("item", item)
        .update();
    assertThat(
            mvc.post()
                .uri("/api/painel/reservas/" + reserva + "/cancelar")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"itens\":[\"" + item + "\"]}")
                .exchange())
        .hasStatus(HttpStatus.NO_CONTENT);
    assertThat(horariosDe(arena, churrasqueira).getFirst()).containsEntry("ocupado", false);
    assertThat(horariosDe(arena, quadra).getFirst()).containsEntry("ocupado", true);
    assertThat(mvc.post().uri("/api/painel/reservas/" + reserva + "/cancelar").exchange())
        .hasStatus(HttpStatus.NO_CONTENT);
    assertThat(horariosDe(arena, quadra).getFirst()).containsEntry("ocupado", false);
  }

  @Test
  void ocupacaoDaQuadraIncluidaNoSalaoApareceNaAgendaDaQuadra() {
    Arena arena = arena("America/Sao_Paulo");
    UUID salao = ambiente(arena, "SALAO", null);
    UUID quadra = ambiente(arena, "QUADRA", "SOCIETY");
    horario(arena, quadra, "19:00", "20:00");
    UUID reserva = ocupar(arena, salao, "2027-01-05T17:00:00Z", "2027-01-06T01:00:00Z");
    UUID item =
        jdbc.sql("SELECT id FROM reserva_ambiente WHERE reserva_id=:id")
            .param("id", reserva)
            .query(UUID.class)
            .single();
    jdbc.sql(
            "INSERT INTO ocupacao(espaco_id,ambiente_id,reserva_ambiente_id,inicio,fim) VALUES (:espaco,:ambiente,:item,'2027-01-05T17:00:00Z','2027-01-06T01:00:00Z')")
        .param("espaco", arena.id())
        .param("ambiente", quadra)
        .param("item", item)
        .update();
    assertThat(horariosDe(arena, quadra).getFirst()).containsEntry("ocupado", true);
  }
}
