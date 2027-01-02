import { afterEach, expect, test, vi } from "vitest";
import { criarReserva } from "./api";

afterEach(() => vi.unstubAllGlobals());

test("da reserva criada, só saem o valor e o token do link pessoal", async () => {
  vi.stubGlobal("fetch", async () =>
    Response.json(
      { id: "1", valor: 90, token: "ficticio", status: "PAGA" },
      { status: 201 },
    ),
  );

  const criada = await criarReserva("arena-demo", {
    data: "2026-12-31",
    nome: "Ana",
    whatsapp: "(95) 95555-0101",
    aceitouAvisoDePrivacidade: true,
    itens: [],
  });

  expect(criada).toEqual({ valor: 90, token: "ficticio" });
});
