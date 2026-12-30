import { expect, test } from "vitest";
import { type Contato, problemaDoContato } from "./contato";

const VALIDO: Contato = {
  nome: "Ana",
  whatsapp: "(95) 95555-0101",
  aceite: true,
};

const NUMERO_INCOMPLETO =
  "Confira o WhatsApp: falta o DDD ou algum número está errado.";

test.each<[Partial<Contato>, string, string]>([
  [{ nome: "  " }, "nome", "Preencha seu nome."],
  [{ whatsapp: " " }, "whatsapp", "Preencha seu WhatsApp."],
  [{ whatsapp: "95555-0101" }, "whatsapp", NUMERO_INCOMPLETO],
  [{ whatsapp: "11 95 95555-0101" }, "whatsapp", NUMERO_INCOMPLETO],
  // Com o +55 e sem o DDD, o painel abriria a conversa com outra pessoa.
  [{ whatsapp: "+55 95555-0101" }, "whatsapp", NUMERO_INCOMPLETO],
  [{ whatsapp: "00 95555-0101" }, "whatsapp", NUMERO_INCOMPLETO],
  [{ whatsapp: "11111111111" }, "whatsapp", NUMERO_INCOMPLETO],
  [{ whatsapp: "+595 981" }, "whatsapp", NUMERO_INCOMPLETO],
  [
    { aceite: false },
    "aceite",
    "Para reservar, aceite o aviso de privacidade.",
  ],
])("%o impede a reserva", (mudanca, campo, mensagem) => {
  expect(problemaDoContato({ ...VALIDO, ...mudanca })).toEqual({
    campo,
    mensagem,
  });
});

test.each([
  "(95) 95555-0101",
  "9532220101",
  "55 95 95555-0101",
  "+55 95 95555-0101",
  "+595 981 555 010",
])("aceita %s", (whatsapp) => {
  expect(problemaDoContato({ ...VALIDO, whatsapp })).toBeNull();
});
