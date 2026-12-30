import { useMutation, useQueryClient } from "@tanstack/react-query";
import { criarReserva, ErroDaApi } from "./api";
import type { Contato } from "./contato";
import { idsDosHorarios, type ItemEscolhido } from "./escolha";

interface Pedido {
  data: string;
  itens: ItemEscolhido[];
  contato: Contato;
}

const SEM_RESPOSTA =
  "A conexão falhou e não sabemos se a reserva foi feita. Se o horário aparecer como ocupado, fale com a arena antes de tentar de novo.";

/** Só uma recusa da API garante que a reserva não foi feita. */
function recusa(erro: Error) {
  return erro instanceof ErroDaApi && erro.status < 500 ? erro : null;
}

/** Pedido malformado ou em excesso: a agenda não mudou por causa dele. */
const AGENDA_CONTINUA_VALENDO = [400, 429];

export function useReserva(slug: string) {
  const consultas = useQueryClient();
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
    onError: (erro) => {
      const status = recusa(erro)?.status;
      if (!status || !AGENDA_CONTINUA_VALENDO.includes(status)) {
        atualizarAgenda();
      }
    },
    onSuccess: atualizarAgenda,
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
    erro: envio.error && (recusa(envio.error)?.detalhe ?? SEM_RESPOSTA),
    feita:
      envio.isSuccess && envio.variables
        ? { ...envio.variables, valor: envio.data.valor }
        : null,
    /** Volta ao começo, com a agenda já sem o que foi reservado. */
    recomecar() {
      envio.reset();
      atualizarAgenda();
    },
    limparErro: envio.reset,
  };
}
