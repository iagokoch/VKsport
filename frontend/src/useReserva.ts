import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { criarReserva, ErroDaApi } from "./api";
import type { Contato } from "./contato";
import { idsDosHorarios, type ItemEscolhido } from "./escolha";
import { dataPorExtenso, intervalo } from "./formato";

interface Pedido {
  data: string;
  itens: ItemEscolhido[];
  contato: Contato;
}

/** Só uma recusa explicada pela API garante que a reserva não foi feita. */
function recusa(erro: Error | null) {
  return erro instanceof ErroDaApi && erro.status < 500 && erro.detalhe
    ? { status: erro.status, texto: erro.detalhe }
    : null;
}

function semResposta({ data, itens }: Pedido) {
  const escolhidos = itens
    .map(({ ambiente, horarios }) => `${ambiente.nome}, ${intervalo(horarios)}`)
    .join("; ");
  return `A conexão falhou e não sabemos se a reserva de ${dataPorExtenso(data)}, foi feita (${escolhidos}). Se o horário aparecer como ocupado, fale com a arena antes de tentar de novo.`;
}

/** Pedido malformado ou em excesso: a agenda não mudou por causa dele. */
const AGENDA_CONTINUA_VALENDO = [400, 429];

export function useReserva(slug: string) {
  const consultas = useQueryClient();
  // Fica até uma reserva dar certo: trocar de dia ou de horário não tira a dúvida.
  const [duvida, setDuvida] = useState<string | null>(null);
  const atualizarAgenda = () =>
    void consultas.invalidateQueries({ queryKey: ["agenda", slug] });
  const envio = useMutation({
    mutationFn: ({ data, itens, contato }: Pedido) =>
      criarReserva(slug, {
        data,
        nome: contato.nome.trim(),
        whatsapp: contato.whatsapp.trim(),
        aceitouAvisoDePrivacidade: contato.aceite,
        itens: itens.map((item) => ({
          ambienteId: item.ambiente.id,
          horarioIds: idsDosHorarios([item]),
        })),
      }),
    onError: (erro, pedido) => {
      const recusada = recusa(erro);
      if (!recusada) {
        setDuvida(semResposta(pedido));
      }
      if (!recusada || !AGENDA_CONTINUA_VALENDO.includes(recusada.status)) {
        atualizarAgenda();
      }
    },
    onSuccess: () => {
      setDuvida(null);
      atualizarAgenda();
    },
    // Nome e WhatsApp não ficam na memória depois que a tela não precisa mais deles.
    gcTime: 0,
  });
  return {
    enviar(pedido: Pedido) {
      // O isPending só muda no próximo desenho da tela, tarde demais para um toque duplo.
      if (consultas.isMutating() === 0) {
        envio.mutate(pedido);
      }
    },
    /** O pedido que espera resposta. */
    enviando: envio.isPending ? envio.variables : null,
    avisos: [recusa(envio.error)?.texto, duvida].filter(
      (aviso) => typeof aviso === "string",
    ),
    feita:
      envio.isSuccess && envio.variables
        ? { ...envio.variables, valor: envio.data.valor }
        : null,
    /** Volta ao começo, com a agenda já sem o que foi reservado. */
    recomecar() {
      envio.reset();
      atualizarAgenda();
    },
    limparRecusa: envio.reset,
  };
}
