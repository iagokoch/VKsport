import { QueryClientProvider } from "@tanstack/react-query";
import { act, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { criarClienteDeConsultas } from "./api";
import { App } from "./App";

const rede = vi.fn<(url: string, pedido?: RequestInit) => Promise<Response>>();

const RESERVA = {
  espaco: "Arena Demo",
  slug: "arena-demo",
  data: "2027-01-04",
  // Uma hora a menos que São Paulo: a tela não pode usar o relógio do aparelho.
  fuso: "America/Boa_Vista",
  status: "AGUARDANDO_PAGAMENTO",
  valor: 280,
  itens: [
    {
      ambiente: "Churrasqueira 1",
      inicio: "2027-01-04T22:00:00Z",
      fim: "2027-01-05T03:00:00Z",
      cancelado: false,
    },
    {
      ambiente: "Society 1",
      inicio: "2027-01-04T23:00:00Z",
      fim: "2027-01-05T01:00:00Z",
      cancelado: false,
    },
  ],
};

function responder(mudanca: object = {}) {
  rede.mockImplementation(async () =>
    Response.json({ ...RESERVA, ...mudanca }),
  );
}

function recusar(status: number) {
  rede.mockImplementation(async () =>
    Response.json({ status, detail: "Da API." }, { status }),
  );
}

function abrir(token = "abc_-123") {
  window.history.replaceState(null, "", `/minha-reserva#${token}`);
  render(
    <QueryClientProvider client={criarClienteDeConsultas()}>
      <App />
    </QueryClientProvider>,
  );
}

function passos() {
  return screen
    .getAllByRole("listitem")
    .map((item) => item.textContent?.replace(/\s/g, " "));
}

function titulo(nome: string) {
  return screen.findByRole("heading", { level: 1, name: nome });
}

function voltarAPagina() {
  fireEvent(document, new Event("visibilitychange", { bubbles: true }));
}

beforeEach(() => vi.stubGlobal("fetch", rede));

afterEach(() => {
  vi.unstubAllGlobals();
  rede.mockReset();
  window.history.replaceState(null, "", "/");
});

test("mostra o que falta, com as horas no relógio da arena", async () => {
  responder();
  abrir();

  await titulo("Falta pagar para confirmar");
  expect(screen.getByText("Arena Demo")).toBeDefined();
  expect(passos()).toEqual([
    "✓Horário separadosegunda-feira, 4 de janeiroChurrasqueira 1, 18:00 às 23:00Society 1, 19:00 às 21:00",
    "2Pague R$ 280 à arenaA arena marca como paga quando receber.",
    "3Chegue às 18:00Precisa mudar ou cancelar? Fale com a arena.",
  ]);
  expect(
    screen
      .getByRole("link", { name: "Ver horários da arena" })
      .getAttribute("href"),
  ).toBe("/arena-demo");
});

test("o token vai no cabeçalho, nunca no endereço do pedido", async () => {
  responder();
  abrir();
  await titulo("Falta pagar para confirmar");

  expect(rede.mock.calls).toEqual([
    [
      "/api/publico/minha-reserva",
      { headers: { Authorization: "Bearer abc_-123" } },
    ],
  ]);
});

test("paga, diz que a arena recebeu", async () => {
  responder({ status: "PAGA" });
  abrir();

  await titulo("Tudo certo, é só jogar");
  expect(passos()[1]).toBe("✓Pagamento recebidoA arena confirmou R$ 280.");
});

test("com um item cancelado, risca só ele e a chegada passa ao seguinte", async () => {
  const [churrasqueira, society] = RESERVA.itens;
  responder({ itens: [{ ...churrasqueira, cancelado: true }, society] });
  abrir();

  await titulo("Falta pagar para confirmar");
  const riscado = screen.getByText("Churrasqueira 1, 18:00 às 23:00");
  expect(riscado.tagName).toBe("S");
  expect(screen.getByText("Society 1, 19:00 às 21:00").tagName).toBe("P");
  expect(screen.getAllByText("A arena cancelou este item.")).toHaveLength(1);
  expect(passos()[2]).toContain("Chegue às 19:00");
});

test("cancelada, não pede pagamento nem oferece copiar o link", async () => {
  responder({
    status: "CANCELADA",
    itens: RESERVA.itens.map((item) => ({ ...item, cancelado: true })),
  });
  abrir();

  await titulo("Reserva cancelada");
  expect(passos()).toHaveLength(2);
  expect(screen.getByText("Society 1, 19:00 às 21:00").tagName).toBe("S");
  // O título já diz que tudo foi cancelado.
  expect(screen.queryByText("A arena cancelou este item.")).toBeNull();
  expect(screen.queryByText(/Pague/)).toBeNull();
  expect(screen.queryByRole("button", { name: /Copiar/ })).toBeNull();
});

test("o slug da arena não leva a outro site", async () => {
  responder({ slug: "/outro.exemplo" });
  abrir();
  await titulo("Falta pagar para confirmar");

  const link = screen.getByRole<HTMLAnchorElement>("link", {
    name: "Ver horários da arena",
  });
  expect(link.origin).toBe(window.location.origin);
});

test("link que não vale mais orienta a falar com a arena", async () => {
  recusar(404);
  abrir();

  await titulo("Este link não abre nenhuma reserva");
  expect(screen.queryByRole("button")).toBeNull();
});

test("sem conexão, tentar de novo abre a reserva", async () => {
  rede.mockRejectedValue(new TypeError("Failed to fetch"));
  abrir();
  await screen.findByText(
    "Não foi possível carregar sua reserva. Verifique sua conexão.",
  );

  responder();
  fireEvent.click(screen.getByRole("button", { name: "Tentar de novo" }));

  await titulo("Falta pagar para confirmar");
});

test("muitos pedidos não culpa a conexão", async () => {
  recusar(429);
  abrir();

  await screen.findByText(
    "Não foi possível carregar sua reserva. Espere um pouco e tente de novo.",
  );
});

test("ao voltar à página, o pagamento confirmado aparece", async () => {
  responder();
  abrir();
  await titulo("Falta pagar para confirmar");

  responder({ status: "PAGA" });
  voltarAPagina();

  await titulo("Tudo certo, é só jogar");
});

test("se a atualização falha, mantém a reserva e avisa que pode ter mudado", async () => {
  responder();
  abrir();
  await titulo("Falta pagar para confirmar");

  rede.mockRejectedValue(new TypeError("Failed to fetch"));
  voltarAPagina();

  await screen.findByText(/^Não deu para atualizar agora/);
  await titulo("Falta pagar para confirmar");
});

test("se a arena gera outro link com a página aberta, a reserva some", async () => {
  responder();
  abrir();
  await titulo("Falta pagar para confirmar");

  recusar(404);
  voltarAPagina();

  await titulo("Este link não abre nenhuma reserva");
  expect(screen.queryByText(/Society 1/)).toBeNull();

  // Uma queda de rede depois disso não pode trazer de volta o que já tinha sumido.
  rede.mockRejectedValue(new TypeError("Failed to fetch"));
  voltarAPagina();
  await vi.waitFor(() => expect(rede).toHaveBeenCalledTimes(3));
  await act(async () => {});
  await titulo("Este link não abre nenhuma reserva");
  expect(screen.queryByText(/Society 1/)).toBeNull();
});

test("colar outro link na mesma aba abre a outra reserva", async () => {
  responder();
  abrir();
  await titulo("Falta pagar para confirmar");

  responder({ status: "PAGA" });
  act(() => {
    window.history.replaceState(null, "", "/minha-reserva#outro");
    window.dispatchEvent(new HashChangeEvent("hashchange"));
  });

  await titulo("Tudo certo, é só jogar");
  expect(rede.mock.lastCall?.[1]?.headers).toEqual({
    Authorization: "Bearer outro",
  });
});

test("copia o link completo e confirma", async () => {
  const writeText = vi.fn(async () => {});
  vi.stubGlobal("navigator", { clipboard: { writeText } });
  responder();
  abrir();
  await titulo("Falta pagar para confirmar");

  fireEvent.click(
    screen.getByRole("button", { name: "Copiar o link da minha reserva" }),
  );

  await screen.findByRole("button", { name: "Link copiado" });
  expect(writeText).toHaveBeenCalledWith(
    `${window.location.origin}/minha-reserva#abc_-123`,
  );
});

test("se o navegador não deixa copiar, mostra o link para copiar à mão", async () => {
  vi.stubGlobal("navigator", {
    clipboard: { writeText: () => Promise.reject(new Error("Negado")) },
  });
  responder();
  abrir();
  await titulo("Falta pagar para confirmar");

  fireEvent.click(
    screen.getByRole("button", { name: "Copiar o link da minha reserva" }),
  );

  expect((await screen.findByRole("alert")).textContent).toContain(
    `${window.location.origin}/minha-reserva#abc_-123`,
  );
});
