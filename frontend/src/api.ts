import { QueryClient } from "@tanstack/react-query";

export interface Requisito {
  requerAmbienteId: string | null;
  requerTipo: string | null;
  descricao: string;
}

export interface Ambiente {
  id: string;
  nome: string;
  tipo: string;
  requisitos: Requisito[];
}

export interface Espaco {
  nome: string;
  fuso: string;
  ambientes: Ambiente[];
}

export interface Horario {
  id: string;
  inicio: string;
  fim: string;
  ocupado: boolean;
  encerrado: boolean;
  /** Nulo no salão, que cobra pela quadra escolhida. */
  preco: number | null;
  quadrasDisponiveis: { id: string; preco: number }[];
}

export interface Agenda {
  ambientes: { id: string; horarios: Horario[] }[];
}

export class ErroDaApi extends Error {
  constructor(readonly status: number) {
    super(`A API respondeu ${status}`);
  }
}

async function buscar<T>(caminho: string): Promise<T> {
  const resposta = await fetch(`/api/publico/${caminho}`);
  if (!resposta.ok) {
    throw new ErroDaApi(resposta.status);
  }
  return resposta.json();
}

export function buscarEspaco(slug: string) {
  return buscar<Espaco>(encodeURIComponent(slug));
}

export function buscarAgenda(slug: string, data: string) {
  return buscar<Agenda>(`${encodeURIComponent(slug)}/agenda?data=${data}`);
}

/**
 * Sem novas tentativas escondidas nem pausa quando o aparelho fica sem rede: quem espera vê logo o
 * erro e o botão de tentar de novo.
 */
export function criarClienteDeConsultas() {
  return new QueryClient({
    defaultOptions: {
      queries: {
        retry: false,
        networkMode: "always",
        refetchOnReconnect: true,
      },
    },
  });
}
