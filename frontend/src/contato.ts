export interface Contato {
  nome: string;
  whatsapp: string;
  aceite: boolean;
}

export type Campo = keyof Contato;

const BRASILEIRO = /^[1-9]{2}(9\d{8}|[2-9]\d{7})$/;

/** Sem o +, só número brasileiro com DDD, com ou sem o 55, como o painel espera ao abrir a conversa. */
function numeroCompleto(whatsapp: string) {
  const digitos = whatsapp.replace(/\D/g, "");
  const semPais = digitos.replace(/^55/, "");
  if (whatsapp.trim().startsWith("+")) {
    return digitos === semPais ? digitos.length >= 8 : BRASILEIRO.test(semPais);
  }
  return BRASILEIRO.test(digitos) || BRASILEIRO.test(semPais);
}

/** O primeiro campo que impede a reserva, ou nulo se estiver tudo certo. */
export function problemaDoContato({
  nome,
  whatsapp,
  aceite,
}: Contato): { campo: Campo; mensagem: string } | null {
  if (!nome.trim()) {
    return { campo: "nome", mensagem: "Preencha seu nome." };
  }
  if (!whatsapp.trim()) {
    return { campo: "whatsapp", mensagem: "Preencha seu WhatsApp." };
  }
  if (!numeroCompleto(whatsapp)) {
    return {
      campo: "whatsapp",
      mensagem: "Confira o WhatsApp: falta o DDD ou algum número está errado.",
    };
  }
  if (!aceite) {
    return {
      campo: "aceite",
      mensagem: "Para reservar, aceite o aviso de privacidade.",
    };
  }
  return null;
}
