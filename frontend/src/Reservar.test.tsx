import { fireEvent, screen } from "@testing-library/react";
import { expect, test, vi } from "vitest";
import {
  agenda,
  abrir,
  botao,
  ESPACO,
  escolha,
  NADA_ESCOLHIDO,
  horario,
  NOITE_LIVRE,
  prepararTela,
  rede,
  responder,
  rolar,
  tocar,
} from "./testes";

prepararTela();

function campo(nome: string) {
  return screen.getByLabelText<HTMLInputElement>(nome);
}

function digitar(nome: string, valor: string) {
  fireEvent.change(campo(nome), { target: { value: valor } });
}

function preencher() {
  digitar("Nome", "Ana");
  digitar("WhatsApp com DDD", "(95) 95555-0101");
  fireEvent.click(campo("Aceito o aviso de privacidade"));
}

function confirmar() {
  // O envio do formulário é o que o toque no botão e a tecla Enter fazem.
  fireEvent.submit(screen.getByRole("form", { name: "Seus dados" }));
}

function pedidosDeReserva() {
  return rede.mock.calls.filter(([, pedido]) => pedido?.method === "POST");
}

/** Abre a página, escolhe das 19:00 às 21:00 e abre o formulário. */
async function escolherEReservar() {
  abrir();
  await escolha();
  tocar(/^19:00/);
  tocar(/^20:00/);
  tocar(/^Reservar$/);
}

test("Reservar abre o formulário, e voltar aos horários guarda o que foi digitado", async () => {
  responder(() => agenda(NOITE_LIVRE));
  await escolherEReservar();
  expect(document.activeElement).toBe(
    screen.getByRole("form", { name: "Seus dados" }),
  );
  // Quem escolheu o dia errado percebe antes de confirmar.
  expect(await escolha()).toContain("quinta-feira, 31 de dezembro");
  expect(screen.queryByRole("alert")).toBeNull();
  expect(campo("Nome").maxLength).toBe(100);
  expect(campo("WhatsApp com DDD").maxLength).toBe(30);
  digitar("Nome", "Ana");

  tocar(/^Voltar aos horários$/);
  expect(screen.queryByRole("form")).toBeNull();
  expect(document.activeElement).toBe(botao(/^Reservar$/));

  tocar(/^Reservar$/);
  expect(campo("Nome").value).toBe("Ana");
});

test("sem o aceite, nada é enviado e o foco vai para a caixa", async () => {
  responder(() => agenda(NOITE_LIVRE));
  await escolherEReservar();
  digitar("Nome", "Ana");
  digitar("WhatsApp com DDD", "(95) 95555-0101");

  confirmar();

  const aceite = campo("Aceito o aviso de privacidade");
  expect(document.activeElement).toBe(aceite);
  expect(aceite.getAttribute("aria-invalid")).toBe("true");
  const mensagem = screen.getByRole("alert");
  expect(mensagem.textContent).toBe(
    "Para reservar, aceite o aviso de privacidade.",
  );
  expect(aceite.getAttribute("aria-describedby")).toBe(mensagem.id);
  expect(pedidosDeReserva()).toEqual([]);

  fireEvent.click(aceite);
  expect(screen.queryByRole("alert")).toBeNull();
});

test("trocar de horário e de dia guarda nome e WhatsApp", async () => {
  responder(() => agenda(NOITE_LIVRE));
  await escolherEReservar();
  digitar("Nome", "Ana");
  digitar("WhatsApp com DDD", "(95) 95555-0101");

  tocar(/^19:00/);
  tocar(/^20:00/);
  tocar(/^Sex 1$/);
  await escolha();
  tocar(/^20:00/);

  expect(campo("Nome").value).toBe("Ana");
  expect(campo("WhatsApp com DDD").value).toBe("(95) 95555-0101");
});

test("o aviso de privacidade diz o nome da arena", async () => {
  responder(() => agenda(NOITE_LIVRE));
  await escolherEReservar();

  expect(screen.getByText("Ler o aviso")).toBeDefined();
  expect(screen.getByText(/^Arena Demo, que recebe a reserva/)).toBeDefined();
});

test("tocar na churrasqueira bloqueada não apaga o aviso de que a lista mudou", async () => {
  responder(() => agenda(NOITE_LIVRE));
  abrir();
  await escolha();
  tocar(/^19:00/);
  responder(() =>
    agenda([
      horario("19:00", "20:00", { ocupado: true }),
      horario("20:00", "21:00"),
    ]),
  );
  fireEvent(document, new Event("visibilitychange", { bubbles: true }));
  await screen.findByText(/^Sua lista mudou/);

  tocar(/^18:00 às 23:00/);

  expect(await escolha()).toContain("Sua lista mudou");
});

const SEM_RESPOSTA =
  "A conexão falhou e não sabemos se a reserva de quinta-feira, 31 de dezembro, foi feita (Society 1, 19:00 às 21:00). Se o horário aparecer como ocupado, fale com a arena antes de tentar de novo.";

function recusar(status: number, detail: string) {
  return async () => Response.json({ status, detail }, { status });
}

test("envia os horários escolhidos com os dados da pessoa", async () => {
  responder(() => agenda(NOITE_LIVRE));
  await escolherEReservar();
  tocar(/^18:00 às 23:00/);
  preencher();
  digitar("Nome", " Ana ");
  digitar("WhatsApp com DDD", " (95) 95555-0101 ");

  confirmar();

  await vi.waitFor(() => expect(pedidosDeReserva()).toHaveLength(1));
  const [url, pedido] = pedidosDeReserva()[0];
  expect(url).toBe("/api/publico/arena-demo/reservas");
  expect(JSON.parse(String(pedido?.body))).toEqual({
    data: "2026-12-31",
    nome: "Ana",
    whatsapp: "(95) 95555-0101",
    aceitouAvisoDePrivacidade: true,
    itens: [
      { ambienteId: "society", horarioIds: ["19:0020:00", "20:0021:00"] },
      { ambienteId: "churrasqueira", horarioIds: ["18:0023:00"] },
    ],
  });
});

test("dois toques em Confirmar fazem um pedido só", async () => {
  responder(
    () => agenda(NOITE_LIVRE),
    ESPACO,
    () => new Promise(() => {}),
  );
  await escolherEReservar();
  preencher();

  confirmar();
  confirmar();
  const enviando = await screen.findByRole("button", { name: "Reservando…" });
  expect(enviando.getAttribute("aria-disabled")).toBe("true");
  confirmar();

  expect(pedidosDeReserva()).toHaveLength(1);
});

test("durante o envio, a escolha fica parada e a agenda que atualiza não a desfaz", async () => {
  let horarios = NOITE_LIVRE;
  let responderReserva: (resposta: Response) => void = () => {};
  responder(
    () => agenda(horarios),
    ESPACO,
    () => new Promise((resolver) => (responderReserva = resolver)),
  );
  await escolherEReservar();
  preencher();
  confirmar();
  await screen.findByRole("button", { name: "Reservando…" });
  // Trocar de dia agora faria o erro aparecer no dia errado.
  expect(botao(/^Sex 1$/).closest("[inert]")).not.toBeNull();
  expect(botao(/^19:00/).closest("[inert]")).not.toBeNull();

  // A reserva já foi gravada, mas a resposta demora: o próprio horário volta ocupado.
  horarios = [horario("19:00", "20:00", { ocupado: true })];
  fireEvent(document, new Event("visibilitychange", { bubbles: true }));
  await vi.waitFor(() =>
    expect(screen.queryByRole("button", { name: /^19:00/ })).toBeNull(),
  );
  expect(await escolha()).toContain("Society 1, 19:00 às 21:00");
  expect(await escolha()).not.toContain("Sua lista mudou");
  expect(botao(/^Reservando…$/)).toBeDefined();

  responderReserva(Response.json({ valor: 180 }, { status: 201 }));
  await screen.findByText("Falta pagar para confirmar");
});

test("quando outra pessoa reserva antes, diz qual horário caiu e mantém o resto", async () => {
  const CAIU =
    "Society 1, das 20:00 às 21:00: esse horário acabou de ser reservado por outra pessoa.";
  let horarios = NOITE_LIVRE;
  responder(
    () => agenda(horarios),
    ESPACO,
    async () => {
      horarios = [
        horario("19:00", "20:00"),
        horario("20:00", "21:00", { ocupado: true }),
      ];
      return recusar(409, CAIU)();
    },
  );
  await escolherEReservar();
  preencher();

  confirmar();

  await screen.findByText(CAIU);
  await vi.waitFor(async () =>
    expect(await escolha()).toContain("Society 1, 19:00 às 20:00R$ 90"),
  );
  // Um aviso só para a mesma perda.
  expect(await escolha()).not.toContain("Sua lista mudou");
  expect(campo("Nome").value).toBe("Ana");
  expect(campo("Aceito o aviso de privacidade").checked).toBe(true);

  tocar(/^19:00/);
  expect(await escolha()).not.toContain(CAIU);
});

test("perder o único horário mantém o motivo e os dados digitados", async () => {
  let horarios = NOITE_LIVRE;
  responder(
    () => agenda(horarios),
    ESPACO,
    async () => {
      horarios = [horario("21:00", "22:00")];
      return recusar(409, "Esse horário acabou de ser reservado.")();
    },
  );
  await escolherEReservar();
  preencher();

  confirmar();

  await vi.waitFor(async () =>
    expect(await escolha()).toBe(
      `Esse horário acabou de ser reservado.${NADA_ESCOLHIDO}`,
    ),
  );
  tocar(/^21:00/);
  expect(campo("Nome").value).toBe("Ana");
});

test("sem resposta, avisa que a reserva pode ter sido feita, mesmo sem agenda", async () => {
  responder(() => agenda(NOITE_LIVRE));
  await escolherEReservar();
  preencher();
  rede.mockRejectedValue(new TypeError("Failed to fetch"));

  confirmar();

  // A atualização da agenda também falha, e o aviso não some com ela.
  await screen.findByRole("button", { name: "Tentar de novo" });
  expect(screen.getByText(SEM_RESPOSTA)).toBeDefined();
});

test("a dúvida sobre a reserva continua à vista ao trocar de dia e de horário", async () => {
  const CAIU = "Esse horário acabou de ser reservado por outra pessoa.";
  let horarios = NOITE_LIVRE;
  let aoReservar = async (): Promise<Response> => {
    // A API gravou, e a resposta se perdeu: o próprio horário volta ocupado.
    horarios = [
      horario("19:00", "20:00", { ocupado: true }),
      horario("20:00", "21:00", { ocupado: true }),
      horario("21:00", "22:00"),
    ];
    throw new TypeError("Failed to fetch");
  };
  responder(
    () => agenda(horarios),
    ESPACO,
    () => aoReservar(),
  );
  await escolherEReservar();
  preencher();
  confirmar();
  await screen.findByText(SEM_RESPOSTA);

  tocar(/^Sex 1$/);
  await screen.findByRole("button", { name: /^21:00/ });
  tocar(/^Hoje$/);
  expect(await escolha()).toContain(SEM_RESPOSTA);
  expect(await escolha()).not.toContain("Sua lista mudou");

  // Na nova tentativa, a recusa aparece junto: a "outra pessoa" pode ser ela mesma.
  aoReservar = recusar(409, CAIU);
  tocar(/^21:00/);
  confirmar();
  await screen.findByText(CAIU);
  expect(screen.getByText(SEM_RESPOSTA)).toBeDefined();

  aoReservar = async () => Response.json({ valor: 90 }, { status: 201 });
  confirmar();
  fireEvent.click(
    await screen.findByRole("button", { name: "Fazer outra reserva" }),
  );
  await escolha();
  expect(screen.queryByText(SEM_RESPOSTA)).toBeNull();
});

test("cada queda guarda a sua dúvida, e perder outro horário também é explicado", async () => {
  let deSexta = NOITE_LIVRE;
  responder(
    (data) => agenda(data === "2027-01-01" ? deSexta : NOITE_LIVRE),
    ESPACO,
    async () => {
      throw new TypeError("Failed to fetch");
    },
  );
  await escolherEReservar();
  preencher();
  confirmar();
  await screen.findByText(SEM_RESPOSTA);

  tocar(/^Sex 1$/);
  await screen.findByRole("button", { name: /^19:00/ });
  tocar(/^19:00/);
  tocar(/^20:00/);
  // Outra pessoa reserva as 20:00 de sexta: a dúvida de quinta não explica essa perda.
  deSexta = [
    horario("19:00", "20:00"),
    horario("20:00", "21:00", { ocupado: true }),
  ];
  fireEvent(document, new Event("visibilitychange", { bubbles: true }));
  await screen.findByText(/^Sua lista mudou/);
  expect(screen.getByText(SEM_RESPOSTA)).toBeDefined();

  confirmar();
  await screen.findByText(/reserva de sexta-feira, 1 de janeiro, foi feita/);
  expect(screen.getByText(SEM_RESPOSTA)).toBeDefined();
});

test("se a agenda falhar durante o envio, o formulário continua até a resposta", async () => {
  let responderReserva: (resposta: Response) => void = () => {};
  responder(() => agenda(NOITE_LIVRE));
  await escolherEReservar();
  preencher();
  rede.mockImplementation((_, pedido) =>
    pedido?.method === "POST"
      ? new Promise((resolver) => (responderReserva = resolver))
      : Promise.reject(new TypeError("Failed to fetch")),
  );
  confirmar();
  await screen.findByRole("button", { name: "Reservando…" });

  // A pessoa sai e volta já no dia seguinte: a folha segue com o dia do pedido.
  vi.setSystemTime(new Date("2027-01-01T12:00:00Z"));
  fireEvent(document, new Event("visibilitychange", { bubbles: true }));
  await screen.findByText(/^Não foi possível carregar os horários/);
  expect(botao(/^Reservando…$/)).toBeDefined();
  expect(await escolha()).toContain("quinta-feira, 31 de dezembro");

  responderReserva(Response.json({ valor: 180 }, { status: 201 }));
  await screen.findByText("Falta pagar para confirmar");
});

test("uma resposta que nunca chega não prende a tela", async () => {
  const prazo = new AbortController();
  const limite = vi.spyOn(AbortSignal, "timeout").mockReturnValue(prazo.signal);
  responder(() => agenda(NOITE_LIVRE));
  await escolherEReservar();
  preencher();
  const atender = rede.getMockImplementation()!;
  rede.mockImplementation((url, pedido) =>
    pedido?.method === "POST"
      ? new Promise((_, recusar) =>
          pedido.signal?.addEventListener("abort", () =>
            recusar(new DOMException("Prazo", "TimeoutError")),
          ),
        )
      : atender(url, pedido),
  );
  confirmar();
  await screen.findByRole("button", { name: "Reservando…" });

  expect(limite).toHaveBeenCalledWith(20_000);
  expect(botao(/^Voltar aos horários$/)).toHaveProperty("disabled", true);
  prazo.abort();

  expect(await screen.findByText(SEM_RESPOSTA)).toBeDefined();
  expect(botao(/^Confirmar reserva$/)).toBeDefined();
});

test("erro do servidor não garante que a reserva deixou de ser feita", async () => {
  responder(() => agenda(NOITE_LIVRE), ESPACO, recusar(502, "Bad Gateway"));
  await escolherEReservar();
  preencher();

  confirmar();

  expect(await screen.findByText(SEM_RESPOSTA)).toBeDefined();
});

test("muitos pedidos mostra o texto da API", async () => {
  responder(
    () => agenda(NOITE_LIVRE),
    ESPACO,
    recusar(429, "Tente de novo em instantes."),
  );
  await escolherEReservar();
  preencher();

  confirmar();

  const aviso = await screen.findByText("Tente de novo em instantes.");
  expect(rolar.mock.instances).toContain(aviso);
  expect(await escolha()).toContain("Society 1, 19:00 às 21:00");
  // A agenda não mudou por causa disso: buscar de novo só gastaria a rede.
  expect(rede.mock.lastCall?.[1]?.method).toBe("POST");

  tocar(/^Sex 1$/);
  expect(await escolha()).toBe(NADA_ESCOLHIDO);
});

test("depois de reservar, mostra o que falta com o valor da API", async () => {
  responder(
    () => agenda(NOITE_LIVRE),
    ESPACO,
    // O preço mudou depois que a agenda foi aberta: vale o que a API gravou.
    async () =>
      Response.json({ valor: 200.5, token: "abc_-123" }, { status: 201 }),
  );
  await escolherEReservar();
  preencher();

  confirmar();

  const titulo = await screen.findByRole("heading", {
    level: 1,
    name: "Falta pagar para confirmar",
  });
  expect(document.activeElement).toBe(titulo);
  expect(
    screen
      .getAllByRole("listitem")
      .map((item) => item.textContent?.replace(/\s/g, " ")),
  ).toEqual([
    "✓Horário separadoArena Demoquinta-feira, 31 de dezembroSociety 1, 19:00 às 21:00",
    "2Pague R$ 200,50 à arenaA arena marca como paga quando receber.",
    "3Acompanhe pelo seu linkEle mostra se o pagamento já foi confirmado. Guarde agora: esta tela não aparece de novo.",
  ]);
  expect(document.title).toBe("Arena Demo | VK Sports");
  expect(screen.queryByRole("region", { name: "Sua escolha" })).toBeNull();
  expect(
    screen
      .getByRole("link", { name: "Abrir minha reserva" })
      .getAttribute("href"),
  ).toBe(`${window.location.origin}/minha-reserva#abc_-123`);
  const writeText = vi.fn(async () => {});
  vi.stubGlobal("navigator", { clipboard: { writeText } });
  tocar(/^Copiar o link da minha reserva$/);
  await screen.findByRole("button", { name: "Link copiado" });
  expect(writeText).toHaveBeenCalledWith(
    `${window.location.origin}/minha-reserva#abc_-123`,
  );
  // O token não pode sobrar no aparelho depois de fechar a página.
  expect(localStorage).toHaveLength(0);
  expect(sessionStorage).toHaveLength(0);
});

test("fazer outra reserva volta à agenda atualizada, sem a escolha anterior", async () => {
  let horarios = NOITE_LIVRE;
  responder(
    () => agenda(horarios),
    ESPACO,
    async () => {
      horarios = [horario("21:00", "22:00")];
      return Response.json({ valor: 180 }, { status: 201 });
    },
  );
  await escolherEReservar();
  preencher();
  confirmar();

  fireEvent.click(
    await screen.findByRole("button", { name: "Fazer outra reserva" }),
  );

  await screen.findByRole("button", { name: /^21:00/ });
  expect(document.activeElement?.textContent).toBe("Arena Demo");
  expect(await escolha()).toBe(NADA_ESCOLHIDO);
  tocar(/^21:00/);
  tocar(/^Reservar$/);
  expect(campo("Nome").value).toBe("Ana");
  expect(campo("Aceito o aviso de privacidade").checked).toBe(false);
});
