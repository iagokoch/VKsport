export interface Contato {
  nome: string;
  whatsapp: string;
  aceite: boolean;
}

export type Campo = keyof Contato;

/** A mesma regra que o painel usa para abrir a conversa: sem o +, só número brasileiro com DDD. */
function numeroCompleto(whatsapp: string) {
  const digitos = whatsapp.replace(/\D/g, "");
  if (!whatsapp.trim().startsWith("+")) {
    return /^(55)?\d{10,11}$/.test(digitos);
  }
  return digitos.startsWith("55")
    ? /^55\d{10,11}$/.test(digitos)
    : digitos.length >= 8;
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
