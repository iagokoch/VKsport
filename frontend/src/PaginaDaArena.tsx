import { useQuery, type UseQueryResult } from "@tanstack/react-query";
import { type ReactNode, useEffect, useRef, useState } from "react";
import { flushSync } from "react-dom";
import logoBranca from "../../brand/logos/svg/vk-sports-logo-horizontal-white-text.svg";
import logoNavy from "../../brand/logos/svg/vk-sports-logo-horizontal-navy-text.svg";
import { buscarAgenda, buscarEspaco, ErroDaApi, type Espaco } from "./api";
import { Botao } from "./Botao";
import type { Contato } from "./contato";
import { proximosDias } from "./dias";
import {
  idsDosHorarios,
  itensEscolhidos,
  quadrasPrimeiro,
  tocar,
} from "./escolha";
import { FormularioDaReserva } from "./FormularioDaReserva";
import { GradeDoDia } from "./GradeDoDia";
import { ReservaFeita } from "./ReservaFeita";
import { ResumoDaEscolha } from "./ResumoDaEscolha";
import { useReserva } from "./useReserva";

const DIAS_A_VISTA = 14;
const LISTA_MUDOU =
  "Sua lista mudou: um horário que você escolheu não está mais livre.";

export function PaginaDaArena({ slug }: { slug: string }) {
  const espaco = useQuery({
    queryKey: ["espaco", slug],
    queryFn: () => buscarEspaco(slug),
  });
  if (espaco.data) {
    return <AgendaDaArena slug={slug} espaco={espaco.data} />;
  }
  return (
    <Pagina>
      {espaco.error instanceof ErroDaApi && espaco.error.status === 404 ? (
        <p>Não encontramos essa arena. Confira o link ou peça outro a ela.</p>
      ) : espaco.isError ? (
        <Falha consulta={espaco} />
      ) : (
        <Carregando />
      )}
    </Pagina>
  );
}

/** O conteúdo rola acima do rodapé, que assim nunca cobre um horário nem o foco do teclado. */
function Pagina({
  parada = false,
  children,
  rodape,
}: {
  /** Durante o envio, trocar de dia ou de horário confundiria a resposta. */
  parada?: boolean;
  children: ReactNode;
  rodape?: ReactNode;
}) {
  return (
    <main className="flex h-dvh flex-col">
      <div
        inert={parada}
        className="min-h-0 flex-1 overflow-y-auto [scrollbar-gutter:stable]"
      >
        <div className="mx-auto flex max-w-3xl flex-col gap-space-4 p-space-4">
          <picture className="self-start">
            <source media="(prefers-color-scheme: dark)" srcSet={logoBranca} />
            <img src={logoNavy} alt="VK Sports" className="h-8" />
          </picture>
          {children}
        </div>
      </div>
      {rodape}
    </main>
  );
}

/** Atualiza quando a pessoa volta à página, que pode ter ficado aberta de um dia para o outro. */
function useAgora() {
  const [agora, setAgora] = useState(() => new Date());
  useEffect(() => {
    const atualizar = () => setAgora(new Date());
    document.addEventListener("visibilitychange", atualizar);
    return () => document.removeEventListener("visibilitychange", atualizar);
  }, []);
  return agora;
}

function AgendaDaArena({ slug, espaco }: { slug: string; espaco: Espaco }) {
  const dias = proximosDias(espaco.fuso, useAgora(), DIAS_A_VISTA);
  const [escolhida, setEscolhida] = useState(dias[0].data);
  const [idsPorDia, setIdsPorDia] = useState<Record<string, string[]>>({});
  const [contato, setContato] = useState<Contato>({
    nome: "",
    whatsapp: "",
    aceite: false,
  });
  const [aberto, setAberto] = useState(false);
  const reserva = useReserva(slug);
  const formulario = useRef<HTMLFormElement>(null);
  const botaoDeReservar = useRef<HTMLButtonElement>(null);
  const titulo = useRef<HTMLHeadingElement>(null);
  const voltando = useRef(false);
  // O dia escolhido sai da lista quando a página fica aberta até ele passar.
  const { data } = dias.find((dia) => dia.data === escolhida) ?? dias[0];
  const agenda = useQuery({
    queryKey: ["agenda", slug, data],
    queryFn: () => buscarAgenda(slug, data),
  });
  // O erro vem antes: uma agenda antiga mostraria livre um horário já ocupado.
  const doDia = agenda.isError ? undefined : agenda.data;
  const ambientes = quadrasPrimeiro(espaco.ambientes);
  const ids = idsPorDia[data] ?? [];
  const { enviando, feita } = reserva;
  // Durante o envio vale o que foi pedido: a agenda pode voltar já com o próprio horário ocupado.
  const itens =
    enviando?.itens ?? (doDia ? itensEscolhidos(ids, ambientes, doDia) : []);
  const livres = idsDosHorarios(itens);
  const listaMudou =
    !enviando &&
    ids.some((id) => !livres.includes(id) && !reserva.explica(data, id));
  const avisos = listaMudou ? [LISTA_MUDOU, ...reserva.avisos] : reserva.avisos;
  useEffect(() => {
    if (!feita && voltando.current) {
      voltando.current = false;
      titulo.current?.focus();
    }
  }, [feita]);
  if (feita) {
    return (
      <Pagina>
        <ReservaFeita
          nomeDaArena={espaco.nome}
          data={feita.data}
          itens={feita.itens}
          valor={feita.valor}
          aoReservarOutra={() => {
            setIdsPorDia({ ...idsPorDia, [feita.data]: [] });
            setContato({ ...contato, aceite: false });
            setAberto(false);
            voltando.current = true;
            reserva.recomecar();
          }}
        />
      </Pagina>
    );
  }
  return (
    <Pagina
      parada={enviando !== null}
      rodape={
        (doDia || enviando) && (
          <ResumoDaEscolha
            itens={itens}
            data={enviando?.data ?? data}
            avisos={avisos}
            aberto={aberto && itens.length > 0}
          >
            {aberto ? (
              <FormularioDaReserva
                ref={formulario}
                nomeDaArena={espaco.nome}
                contato={contato}
                aoMudar={setContato}
                enviando={enviando !== null}
                aoEnviar={() => reserva.enviar({ data, itens, contato })}
                aoVoltar={() => {
                  flushSync(() => setAberto(false));
                  botaoDeReservar.current?.focus();
                }}
              />
            ) : (
              <>
                <p className="text-caption">
                  Quer horários separados na mesma quadra? Faça uma reserva para
                  cada um.
                </p>
                <Botao
                  ref={botaoDeReservar}
                  onClick={() => {
                    flushSync(() => setAberto(true));
                    // O formulário, e não o campo: o teclado do celular cobriria o resumo.
                    formulario.current?.focus({ preventScroll: true });
                  }}
                >
                  Reservar
                </Botao>
              </>
            )}
          </ResumoDaEscolha>
        )
      }
    >
      <title>{`${espaco.nome} | VK Sports`}</title>
      <h1 ref={titulo} tabIndex={-1} className="text-title-md outline-none">
        {espaco.nome}
      </h1>
      <div
        role="group"
        aria-label="Dia"
        className="-mx-space-4 flex gap-space-2 scroll-px-space-4 overflow-x-auto px-space-4 py-space-1 [scrollbar-width:none] sm:flex-wrap"
      >
        {dias.map((dia) => (
          <button
            key={dia.data}
            type="button"
            aria-pressed={dia.data === data}
            onClick={() => {
              reserva.limparRecusa();
              setEscolhida(dia.data);
            }}
            // No teclado, o navegador não rola o botão que já aparece em parte. No toque, rolar aqui
            // tiraria o botão de baixo do dedo e o clique se perderia.
            onFocus={({ currentTarget: botao }) => {
              if (botao.matches(":focus-visible")) {
                botao.scrollIntoView({ block: "nearest" });
              }
            }}
            className="min-h-touch-min shrink-0 rounded-vk-full border border-vk-navy/20 px-space-4 text-ui outline-none focus-visible:shadow-vk-focus-light aria-pressed:border-vk-lime aria-pressed:bg-vk-lime aria-pressed:text-vk-navy dark:border-vk-white/25 dark:focus-visible:shadow-vk-focus-dark"
          >
            {dia.rotulo}
          </button>
        ))}
      </div>
      {!doDia &&
        reserva.avisos.map((aviso) => (
          <p key={aviso} role="alert" className="text-ui font-bold">
            {aviso}
          </p>
        ))}
      {doDia ? (
        <GradeDoDia
          ambientes={ambientes}
          agenda={doDia}
          itens={itens}
          aoTocar={(id) => {
            reserva.limparRecusa();
            setIdsPorDia({
              ...idsPorDia,
              [data]: tocar(ids, id, ambientes, doDia),
            });
          }}
        />
      ) : agenda.isError ? (
        <Falha consulta={agenda} />
      ) : (
        <Carregando />
      )}
    </Pagina>
  );
}

function Carregando() {
  return <p role="status">Carregando horários…</p>;
}

function Falha({ consulta }: { consulta: UseQueryResult }) {
  if (consulta.isFetching) {
    return <Carregando />;
  }
  return (
    <div role="alert" className="flex flex-col items-start gap-space-3">
      <p>Não foi possível carregar os horários. Verifique sua conexão.</p>
      <Botao onClick={() => consulta.refetch()}>Tentar de novo</Botao>
    </div>
  );
}
