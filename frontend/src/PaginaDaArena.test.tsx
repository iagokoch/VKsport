import { fireEvent, screen } from "@testing-library/react";
import { expect, test, vi } from "vitest";
import {
  SOCIETY,
  ESPACO,
  horario,
  agenda,
  LIVRE_OCUPADO_ENCERRADO,
  rolar,
  rede,
  responder,
  abrir,
  horariosDe,
  NOITE_LIVRE,
  botao,
  tocar,
  escolha,
  NADA_ESCOLHIDO,
  prepararTela,
} from "./testes";

prepararTela();

test("mostra todos os Ambientes com preço, ocupado e encerrado", async () => {
  responder(() => agenda(LIVRE_OCUPADO_ENCERRADO));
  abrir();

  expect(
    await screen.findByRole("heading", { level: 1, name: "Arena Demo" }),
  ).toBeDefined();
  expect(await horariosDe("Society 1")).toEqual([
    "17:00Encerrado",
    "18:00Ocupado",
    "19:00R$ 90",
  ]);
  expect(await horariosDe("Churrasqueira 1")).toEqual(["18:00 às 23:00R$ 80"]);
  expect(await horariosDe("Salão")).toEqual([
    "14:00 às 22:00a partir de R$ 350,50",
  ]);
  expect(await horariosDe("Piscina")).toEqual([]);
  expect(screen.getByText("Sem horários neste dia.")).toBeDefined();
  // As quadras vêm primeiro: os outros Ambientes dependem delas.
  expect(
    screen
      .getAllByRole("heading", { level: 2 })
      .map((titulo) => titulo.textContent),
  ).toEqual(["Society 1", "Churrasqueira 1", "Salão", "Piscina"]);
  expect(screen.getByText("junto com Society 1")).toBeDefined();
});

test("começa pelo dia de hoje no fuso da arena e busca o dia escolhido", async () => {
  responder((data) =>
    agenda(data === "2027-01-01" ? [horario("08:00", "09:00")] : []),
  );
  abrir();

  const hoje = await screen.findByRole("button", { name: "Hoje" });
  expect(hoje.getAttribute("aria-pressed")).toBe("true");
  await horariosDe("Society 1");
  expect(rede).toHaveBeenLastCalledWith(
    "/api/publico/arena-demo/agenda?data=2026-12-31",
  );

  fireEvent.click(screen.getByRole("button", { name: "Sex 1" }));

  expect(await horariosDe("Society 1")).toEqual(["08:00R$ 90"]);
  expect(rede).toHaveBeenLastCalledWith(
    "/api/publico/arena-demo/agenda?data=2027-01-01",
  );
  expect(hoje.getAttribute("aria-pressed")).toBe("false");
});

test.each([
  { exige: "a quadra dela", requerAmbienteId: SOCIETY, requerTipo: null },
  { exige: "qualquer quadra", requerAmbienteId: null, requerTipo: "QUADRA" },
])(
  "a churrasqueira que exige $exige só aparece livre se houver vaga",
  async (requisito) => {
    const lotada = [
      horario("17:00", "18:00", { encerrado: true }),
      horario("18:00", "19:00", { ocupado: true }),
    ];
    const espaco = {
      ...ESPACO,
      ambientes: ESPACO.ambientes.map((ambiente) =>
        ambiente.id === "churrasqueira"
          ? { ...ambiente, requisitos: [requisito] }
          : ambiente,
      ),
    };
    responder(
      (data) =>
        agenda(data === "2026-12-31" ? lotada : LIVRE_OCUPADO_ENCERRADO),
      espaco,
    );
    abrir();

    expect(await horariosDe("Churrasqueira 1")).toEqual([
      "18:00 às 23:00Indisponível",
    ]);
    // No salão quem faz essa conta é a API, que o devolveu livre.
    expect(await horariosDe("Salão")).toEqual([
      "14:00 às 22:00a partir de R$ 350,50",
    ]);

    fireEvent.click(screen.getByRole("button", { name: "Sex 1" }));
    expect(await horariosDe("Churrasqueira 1")).toEqual([
      "18:00 às 23:00R$ 80",
    ]);
  },
);

test("ao voltar à página no dia seguinte, hoje passa a ser o novo dia", async () => {
  responder(() => agenda(LIVRE_OCUPADO_ENCERRADO));
  abrir();
  await horariosDe("Society 1");

  vi.setSystemTime(new Date("2027-01-01T12:00:00Z"));
  fireEvent(document, new Event("visibilitychange"));

  await vi.waitFor(() =>
    expect(rede).toHaveBeenLastCalledWith(
      "/api/publico/arena-demo/agenda?data=2027-01-01",
    ),
  );
  expect(
    screen.getByRole("button", { name: "Hoje" }).getAttribute("aria-pressed"),
  ).toBe("true");
  expect(screen.queryByRole("button", { name: "Sex 1" })).toBeNull();
});

test("link de arena que não existe explica o que fazer", async () => {
  rede.mockResolvedValue(
    Response.json({ detail: "Espaço não encontrado." }, { status: 404 }),
  );
  abrir();

  expect(await screen.findByText(/Não encontramos essa arena/)).toBeDefined();
  expect(screen.queryByRole("button", { name: "Tentar de novo" })).toBeNull();
});

test("sem conexão, dá para tentar de novo", async () => {
  rede.mockRejectedValue(new TypeError("Failed to fetch"));
  abrir();

  const tentar = await screen.findByRole("button", { name: "Tentar de novo" });
  responder(() => agenda(LIVRE_OCUPADO_ENCERRADO));
  fireEvent.click(tentar);

  expect(
    await screen.findByRole("heading", { level: 1, name: "Arena Demo" }),
  ).toBeDefined();
});

test("trocar de dia com o aparelho sem rede mostra o aviso, e não um carregando sem fim", async () => {
  responder(() => agenda(LIVRE_OCUPADO_ENCERRADO));
  abrir();
  await horariosDe("Society 1");
  rede.mockRejectedValue(new TypeError("Failed to fetch"));
  fireEvent(window, new Event("offline"));

  fireEvent.click(screen.getByRole("button", { name: "Sex 1" }));

  expect(
    await screen.findByRole("button", { name: "Tentar de novo" }),
  ).toBeDefined();

  // Quando a rede volta, a agenda aparece sem ninguém tocar em nada.
  responder(() => agenda(LIVRE_OCUPADO_ENCERRADO));
  fireEvent(window, new Event("online"));
  expect(await horariosDe("Society 1")).toHaveLength(3);
});

test("voltar a um dia já visto, com a API fora, não mostra a agenda antiga como se valesse", async () => {
  responder(() => agenda(LIVRE_OCUPADO_ENCERRADO));
  abrir();
  await horariosDe("Society 1");
  fireEvent.click(screen.getByRole("button", { name: "Sex 1" }));
  await horariosDe("Society 1");
  rede.mockResolvedValue(new Response(null, { status: 502 }));

  fireEvent.click(screen.getByRole("button", { name: "Hoje" }));

  expect(
    await screen.findByRole("button", { name: "Tentar de novo" }),
  ).toBeDefined();
  expect(screen.queryByRole("region", { name: "Society 1" })).toBeNull();

  // Enquanto tenta de novo, a tela diz que está buscando.
  rede.mockReturnValue(new Promise(() => {}));
  fireEvent.click(screen.getByRole("button", { name: "Tentar de novo" }));
  expect(await screen.findByRole("status")).toBeDefined();
});

test("escolher horários seguidos mostra o intervalo e o total", async () => {
  responder(() => agenda(NOITE_LIVRE));
  abrir();
  expect(await escolha()).toBe(NADA_ESCOLHIDO);

  tocar(/^19:00/);
  tocar(/^20:00/);

  expect(await escolha()).toContain("Society 1, 19:00 às 21:00R$ 180");
  expect(await escolha()).toContain("TotalR$ 180");
  // O leitor de tela ouve o resumo inteiro, e não só o número que mudou.
  const lido = screen.getByText("Total").closest("[aria-live=polite]");
  expect(lido?.getAttribute("aria-atomic")).toBe("true");
  expect(botao(/^19:00/).getAttribute("aria-pressed")).toBe("true");
  expect(botao(/^20:00/).getAttribute("aria-pressed")).toBe("true");
});

test("a churrasqueira só libera depois da quadra dela", async () => {
  responder(() => agenda(NOITE_LIVRE));
  abrir();
  await escolha();
  const churrasqueira = botao(/^18:00 às 23:00/);
  expect(churrasqueira.getAttribute("aria-disabled")).toBe("true");
  // Quem usa leitor de tela ouve o motivo no próprio botão.
  const motivo = churrasqueira.getAttribute("aria-describedby") ?? "";
  expect(document.getElementById(motivo)?.textContent).toBe(
    "junto com Society 1",
  );
  tocar(/^18:00 às 23:00/);
  expect(await escolha()).toBe(NADA_ESCOLHIDO);

  tocar(/^19:00/);
  expect(churrasqueira.getAttribute("aria-disabled")).toBe("false");
  expect(churrasqueira.getAttribute("aria-describedby")).toBeNull();
  tocar(/^18:00 às 23:00/);
  expect(await escolha()).toContain("Churrasqueira 1, 18:00 às 23:00R$ 80");
  expect(await escolha()).toContain("TotalR$ 170");

  tocar(/^19:00/);
  expect(await escolha()).toBe(NADA_ESCOLHIDO);
});

test("a escolha fica no dia dela", async () => {
  responder(() => agenda(NOITE_LIVRE));
  abrir();
  await escolha();
  tocar(/^19:00/);

  tocar(/^Sex 1$/);
  expect(await escolha()).toBe(NADA_ESCOLHIDO);
  tocar(/^20:00/);

  tocar(/^Hoje$/);
  expect(await escolha()).toContain("Society 1, 19:00 às 20:00");
});

test("horário reservado por outra pessoa sai da escolha com aviso", async () => {
  const AVISO =
    "Sua lista mudou: um horário que você escolheu não está mais livre.";
  responder(() => agenda(NOITE_LIVRE));
  abrir();
  await escolha();
  tocar(/^19:00/);
  tocar(/^20:00/);

  responder(() =>
    agenda([
      horario("19:00", "20:00"),
      horario("20:00", "21:00", { ocupado: true }),
      horario("21:00", "22:00"),
    ]),
  );
  fireEvent(document, new Event("visibilitychange", { bubbles: true }));

  const aviso = await screen.findByText(AVISO);
  expect(aviso.closest("[aria-live=polite]")).not.toBeNull();
  expect(await escolha()).toContain("Society 1, 19:00 às 20:00R$ 90");

  tocar(/^21:00/);
  expect(await escolha()).toContain("Society 1, 21:00 às 22:00");
  expect(await escolha()).not.toContain(AVISO);
});

test("ocupado, encerrado e salão não são botões", async () => {
  responder(() => agenda(LIVRE_OCUPADO_ENCERRADO));
  abrir();
  await escolha();

  expect(screen.queryByRole("button", { name: /^17:00/ })).toBeNull();
  expect(screen.queryByRole("button", { name: /^18:00O/ })).toBeNull();
  expect(screen.queryByRole("button", { name: /^14:00/ })).toBeNull();
  expect(botao(/^19:00/)).toBeDefined();
});

test("com a API fora, o rodapé some junto com a agenda", async () => {
  responder(() => agenda(NOITE_LIVRE));
  abrir();
  await escolha();
  tocar(/^19:00/);

  rede.mockResolvedValue(new Response(null, { status: 502 }));
  tocar(/^Sex 1$/);

  await screen.findByRole("button", { name: "Tentar de novo" });
  expect(screen.queryByRole("region", { name: "Sua escolha" })).toBeNull();
});

test("o horário tocado é trazido à vista depois que o rodapé cresce", async () => {
  responder(() => agenda(NOITE_LIVRE));
  abrir();
  await escolha();
  const rolados: unknown[] = [];
  rolar.mockImplementation(function (this: Element) {
    const rodape = screen.getByRole("region", { name: "Sua escolha" });
    rolados.push([this, rodape.textContent?.includes("19:00 às 20:00")]);
  });

  tocar(/^19:00/);

  expect(rolados).toEqual([[botao(/^19:00/), true]]);
  expect(rolar).toHaveBeenCalledWith({ block: "nearest" });
});
