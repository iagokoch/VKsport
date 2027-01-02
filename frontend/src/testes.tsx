import { QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, beforeEach, vi } from "vitest";
import { criarClienteDeConsultas } from "./api";
import { PaginaDaArena } from "./PaginaDaArena";

export const SOCIETY = "society";
export const ESPACO = {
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

export function horario(inicio: string, fim: string, extra = {}) {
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

export const QUADRAS_DO_SALAO = [
  { id: SOCIETY, nome: "Society 1", modalidade: "SOCIETY", preco: 400 },
  { id: "futsal", nome: "Futsal", modalidade: "FUTSAL", preco: 350.5 },
];

export function agenda(horariosDaSociety: object[]) {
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

export const LIVRE_OCUPADO_ENCERRADO = [
  horario("17:00", "18:00", { encerrado: true }),
  horario("18:00", "19:00", { ocupado: true }),
  horario("19:00", "20:00"),
];

/** O jsdom não tem rolagem. */
export const rolar = vi.fn();
Element.prototype.scrollIntoView = rolar;

export const rede =
  vi.fn<(url: string, pedido?: RequestInit) => Promise<Response>>();

export function responder(
  porData: (data: string) => object,
  espaco: object = ESPACO,
  aoReservar = async () =>
    Response.json({ valor: 0, token: "ficticio" }, { status: 201 }),
) {
  rede.mockImplementation(async (url, pedido) => {
    if (pedido?.method === "POST") {
      return aoReservar();
    }
    const data = new URL(url, "http://teste").searchParams.get("data");
    return Response.json(data ? porData(data) : espaco);
  });
}

export function abrir() {
  render(
    <QueryClientProvider client={criarClienteDeConsultas()}>
      <PaginaDaArena slug="arena-demo" />
    </QueryClientProvider>,
  );
}

export async function horariosDe(ambiente: string) {
  const secao = await screen.findByRole("region", { name: ambiente });
  return within(secao)
    .queryAllByRole("listitem")
    .map((item) => item.textContent?.replace(/\s/g, " "));
}

export const NOITE_LIVRE = [
  horario("18:00", "19:00", { ocupado: true }),
  horario("19:00", "20:00"),
  horario("20:00", "21:00"),
];

export function botao(nome: RegExp) {
  return screen.getByRole("button", { name: nome });
}

export function tocar(nome: RegExp) {
  fireEvent.click(botao(nome));
}

export async function escolha() {
  const rodape = await screen.findByRole("region", { name: "Sua escolha" });
  return rodape.textContent?.replace(/\s/g, " ");
}

export const NADA_ESCOLHIDO = "Toque nos horários que você quer.";

/** Relógio e rede falsos em cada teste do arquivo que chama. */
export function prepararTela() {
  beforeEach(() => {
    // Ainda é 31/12 em Boa Vista; em São Paulo e em UTC já é 01/01.
    vi.useFakeTimers({
      toFake: ["Date"],
      now: new Date("2027-01-01T03:30:00Z"),
    });
    vi.stubGlobal("fetch", rede);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
    rede.mockReset();
    rolar.mockReset();
  });
}
