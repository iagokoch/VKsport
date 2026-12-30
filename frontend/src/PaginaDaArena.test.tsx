import { QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { criarClienteDeConsultas } from "./api";
import { PaginaDaArena } from "./PaginaDaArena";

const SOCIETY = "society";
const ESPACO = {
  nome: "Arena Demo",
  fuso: "America/Boa_Vista",
  ambientes: [
    {
      id: "churrasqueira",
      nome: "Churrasqueira 1",
      tipo: "CHURRASQUEIRA",
      requisitos: [
        { requerAmbienteId: SOCIETY, requerTipo: null, descricao: "Society 1" },
      ],
    },
    {
      id: "salao",
      nome: "Salão",
      tipo: "SALAO",
      requisitos: [
        {
          requerAmbienteId: null,
          requerTipo: "QUADRA",
          descricao: "uma quadra",
        },
      ],
    },
    { id: "piscina", nome: "Piscina", tipo: "PISCINA", requisitos: [] },
    { id: SOCIETY, nome: "Society 1", tipo: "QUADRA", requisitos: [] },
  ],
};

function horario(inicio: string, fim: string, extra = {}) {
  return {
    id: inicio + fim,
    inicio: `${inicio}:00`,
    fim: `${fim}:00`,
    ocupado: false,
    encerrado: false,
    preco: 90,
    quadrasDisponiveis: [],
    ...extra,
  };
}

const QUADRAS_DO_SALAO = [
  { id: SOCIETY, nome: "Society 1", modalidade: "SOCIETY", preco: 400 },
  { id: "futsal", nome: "Futsal", modalidade: "FUTSAL", preco: 350.5 },
];

function agenda(horariosDaSociety: object[]) {
  return {
    ambientes: [
      { id: SOCIETY, horarios: horariosDaSociety },
      {
        id: "churrasqueira",
        horarios: [horario("18:00", "23:00", { preco: 80 })],
      },
      {
        id: "salao",
        horarios: [
          horario("14:00", "22:00", {
            preco: null,
            quadrasDisponiveis: QUADRAS_DO_SALAO,
          }),
        ],
      },
      { id: "piscina", horarios: [] },
    ],
  };
}

const LIVRE_OCUPADO_ENCERRADO = [
  horario("17:00", "18:00", { encerrado: true }),
  horario("18:00", "19:00", { ocupado: true }),
  horario("19:00", "20:00"),
];

const rede = vi.fn<(url: string) => Promise<Response>>();

function responder(porData: (data: string) => object, espaco: object = ESPACO) {
  rede.mockImplementation(async (url) => {
    const data = new URL(url, "http://teste").searchParams.get("data");
    return Response.json(data ? porData(data) : espaco);
  });
}

function abrir() {
  render(
    <QueryClientProvider client={criarClienteDeConsultas()}>
      <PaginaDaArena slug="arena-demo" />
    </QueryClientProvider>,
  );
}

async function horariosDe(ambiente: string) {
  const secao = await screen.findByRole("region", { name: ambiente });
  return within(secao)
    .queryAllByRole("listitem")
    .map((item) => item.textContent?.replace(/\s/g, " "));
}

beforeEach(() => {
  // Ainda é 31/12 em Boa Vista; em São Paulo e em UTC já é 01/01.
  vi.useFakeTimers({ toFake: ["Date"], now: new Date("2027-01-01T03:30:00Z") });
  vi.stubGlobal("fetch", rede);
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  rede.mockReset();
});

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
