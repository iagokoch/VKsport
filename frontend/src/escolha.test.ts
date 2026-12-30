import { expect, test } from "vitest";
import type { Agenda, Ambiente, Horario } from "./api";
import { itensEscolhidos, tocar, total } from "./escolha";

function horario(id: string, inicio: number, fim: number, preco: number) {
  return {
    id,
    inicio: `${inicio}:00:00`,
    fim: `${fim}:00:00`,
    ocupado: false,
    encerrado: false,
    preco,
    quadrasDisponiveis: [],
  } satisfies Horario;
}

const ambientes: Ambiente[] = [
  { id: "society", nome: "Society 1", tipo: "QUADRA", requisitos: [] },
  { id: "futsal", nome: "Futsal", tipo: "QUADRA", requisitos: [] },
  {
    id: "churrasqueira",
    nome: "Churrasqueira 1",
    tipo: "CHURRASQUEIRA",
    requisitos: [
      { requerAmbienteId: "society", requerTipo: null, descricao: "Society 1" },
    ],
  },
];

const agenda: Agenda = {
  ambientes: [
    {
      id: "society",
      horarios: [
        horario("s18", 18, 19, 90),
        horario("s19", 19, 20, 120),
        horario("s20", 20, 21, 120),
        horario("s21", 21, 22, 90),
        horario("s22", 22, 23, 90),
      ],
    },
    { id: "futsal", horarios: [horario("f19", 19, 20, 100)] },
    { id: "churrasqueira", horarios: [horario("c18", 18, 23, 80)] },
  ],
};

function toques(...tocados: string[]) {
  return tocados.reduce<string[]>(
    (ids, id) => tocar(ids, id, ambientes, agenda),
    [],
  );
}

test.each([
  ["seguidos formam um bloco", ["s19", "s20"], ["s19", "s20"]],
  ["o anterior também encosta", ["s20", "s19"], ["s19", "s20"]],
  ["um separado recomeça o bloco", ["s18", "s21"], ["s21"]],
  [
    "tirar o primeiro mantém o resto",
    ["s19", "s20", "s21", "s19"],
    ["s20", "s21"],
  ],
  ["tirar o do meio tira os seguintes", ["s19", "s20", "s21", "s20"], ["s19"]],
  ["cada quadra tem o seu bloco", ["s19", "f19"], ["s19", "f19"]],
  ["a churrasqueira entra com a quadra dela", ["s19", "c18"], ["s19", "c18"]],
  ["a churrasqueira sai com a quadra dela", ["s19", "c18", "s19"], []],
  ["a churrasqueira não entra com outra quadra", ["f19", "c18"], ["f19"]],
])("%s", (_, tocados, esperado) => {
  expect(toques(...tocados)).toEqual(esperado);
});

test("um horário perdido no meio não deixa buraco", () => {
  const comOcupado: Agenda = {
    ambientes: agenda.ambientes.map(({ id, horarios }) => ({
      id,
      horarios: horarios.map((h) => ({ ...h, ocupado: h.id === "s20" })),
    })),
  };

  const itens = itensEscolhidos(["s19", "s20", "s21"], ambientes, comOcupado);

  expect(itens.map(({ horarios }) => horarios.map(({ id }) => id))).toEqual([
    ["s19"],
  ]);
});

test("o total soma os Horários de todos os itens", () => {
  const itens = itensEscolhidos(["s19", "s20", "c18"], ambientes, agenda);

  expect(total(itens)).toBe(320);
});

test("o total mantém os centavos", () => {
  const comCentavos: Agenda = {
    ambientes: [{ id: "futsal", horarios: [horario("f19", 19, 20, 100.5)] }],
  };

  expect(total(itensEscolhidos(["f19"], ambientes, comCentavos))).toBe(100.5);
});

test("sai tudo o que dependia da quadra, mesmo por outro Ambiente", () => {
  const comPiscina: Ambiente[] = [
    {
      id: "piscina",
      nome: "Piscina",
      tipo: "PISCINA",
      requisitos: [
        {
          requerAmbienteId: "churrasqueira",
          requerTipo: null,
          descricao: "Churrasqueira 1",
        },
      ],
    },
    ...ambientes,
  ];
  const comHorario: Agenda = {
    ambientes: [
      ...agenda.ambientes,
      { id: "piscina", horarios: [horario("p18", 18, 23, 50)] },
    ],
  };

  expect(tocar(["s19", "c18", "p18"], "s19", comPiscina, comHorario)).toEqual(
    [],
  );
});
