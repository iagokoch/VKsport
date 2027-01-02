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

export interface NovaReserva {
  data: string;
  nome: string;
  whatsapp: string;
  aceitouAvisoDePrivacidade: boolean;
  itens: { ambienteId: string; horarioIds: string[] }[];
}

export interface ReservaCriada {
  valor: number;
  /** O segredo do link pessoal: só vai para o link, nunca para o armazenamento do navegador. */
  token: string;
}

export interface ReservaDoLink {
  espaco: string;
  slug: string;
  data: string;
  fuso: string;
  status: "AGUARDANDO_PAGAMENTO" | "PAGA" | "CANCELADA";
  valor: number;
  /** Em ordem de início. */
  itens: {
    ambiente: string;
    inicio: string;
    fim: string;
    cancelado: boolean;
  }[];
}

export class ErroDaApi extends Error {
  constructor(
    readonly status: number,
    /** O texto do Problem Details, em português, quando a resposta traz um. */
    readonly detalhe?: string,
  ) {
    super(`A API respondeu ${status}`);
  }
}

async function ler<T>(resposta: Response): Promise<T> {
  if (!resposta.ok) {
    const problema = await resposta.json().catch(() => null);
    throw new ErroDaApi(resposta.status, problema?.detail);
  }
  return resposta.json();
}

async function buscar<T>(caminho: string) {
  return ler<T>(await fetch(`/api/publico/${caminho}`));
}

export function buscarEspaco(slug: string) {
  return buscar<Espaco>(encodeURIComponent(slug));
}

export function buscarAgenda(slug: string, data: string) {
  return buscar<Agenda>(`${encodeURIComponent(slug)}/agenda?data=${data}`);
}

/** O token vai no cabeçalho, e não no endereço, para não aparecer em log de acesso. */
export async function buscarReservaDoLink(token: string) {
  return ler<ReservaDoLink>(
    await fetch("/api/publico/minha-reserva", {
      headers: { Authorization: `Bearer ${token}` },
    }),
  );
}

/** Em rede ruim, a resposta pode nunca chegar; melhor avisar do que prender a tela. */
const PRAZO_DA_RESERVA = 20_000;

export async function criarReserva(slug: string, reserva: NovaReserva) {
  const resposta = await fetch(
    `/api/publico/${encodeURIComponent(slug)}/reservas`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(reserva),
      signal: AbortSignal.timeout(PRAZO_DA_RESERVA),
    },
  );
  const { valor, token } = await ler<ReservaCriada>(resposta);
  return { valor, token };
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
      mutations: { networkMode: "always" },
    },
  });
}
