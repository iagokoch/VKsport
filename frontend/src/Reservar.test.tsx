import { fireEvent, screen } from "@testing-library/react";
import { expect, test } from "vitest";
import {
  agenda,
  abrir,
  botao,
  escolha,
  horario,
  NOITE_LIVRE,
  prepararTela,
  rede,
  responder,
  tocar,
} from "./testes";

prepararTela();

function campo(nome: string) {
  return screen.getByLabelText<HTMLInputElement>(nome);
}

function digitar(nome: string, valor: string) {
  fireEvent.change(campo(nome), { target: { value: valor } });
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
  expect(screen.getByText(/^A Arena Demo, que recebe a reserva/)).toBeDefined();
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
