import { afterEach, expect, test, vi } from "vitest";
import { criarReserva } from "./api";

afterEach(() => vi.unstubAllGlobals());

test("a reserva criada não carrega o token do link pessoal", async () => {
  vi.stubGlobal("fetch", async () =>
    Response.json({ valor: 90, token: "ficticio" }, { status: 201 }),
  );

  const criada = await criarReserva("arena-demo", {
    data: "2026-12-31",
    nome: "Ana",
    whatsapp: "(95) 95555-0101",
    aceitouAvisoDePrivacidade: true,
    itens: [],
  });

  expect(criada).toEqual({ valor: 90 });
});
