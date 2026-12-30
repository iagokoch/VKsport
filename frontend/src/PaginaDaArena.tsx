import { useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import logoBranca from "../../brand/logos/svg/vk-sports-logo-horizontal-white-text.svg";
import logoNavy from "../../brand/logos/svg/vk-sports-logo-horizontal-navy-text.svg";
import { buscarAgenda, buscarEspaco, ErroDaApi, type Espaco } from "./api";
import { proximosDias } from "./dias";
import { GradeDoDia } from "./GradeDoDia";

const DIAS_A_VISTA = 14;

export function PaginaDaArena({ slug }: { slug: string }) {
  const espaco = useQuery({
    queryKey: ["espaco", slug],
    queryFn: () => buscarEspaco(slug),
  });
  return (
    <main className="mx-auto flex max-w-3xl flex-col gap-space-4 p-space-4">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcSet={logoBranca} />
        <img src={logoNavy} alt="VK Sports" className="h-8" />
      </picture>
      {espaco.data ? (
        <AgendaDaArena slug={slug} espaco={espaco.data} />
      ) : espaco.error instanceof ErroDaApi && espaco.error.status === 404 ? (
        <p>Não encontramos essa arena. Confira o link ou peça outro a ela.</p>
      ) : espaco.isError ? (
        <Falha tentarDeNovo={espaco.refetch} />
      ) : (
        <Carregando />
      )}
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
  // O dia escolhido sai da lista quando a página fica aberta até ele passar.
  const { data } = dias.find((dia) => dia.data === escolhida) ?? dias[0];
  const agenda = useQuery({
    queryKey: ["agenda", slug, data],
    queryFn: () => buscarAgenda(slug, data),
  });
  return (
    <>
      <title>{`${espaco.nome} | VK Sports`}</title>
      <h1 className="text-title-md">{espaco.nome}</h1>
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
            onClick={() => setEscolhida(dia.data)}
            // O navegador não rola quando o botão já aparece em parte, e o foco ficaria cortado.
            onFocus={(evento) =>
              evento.currentTarget.scrollIntoView({ block: "nearest" })
            }
            className="min-h-touch-min shrink-0 rounded-vk-full border border-vk-navy/20 px-space-4 text-ui outline-none focus-visible:shadow-vk-focus-light aria-pressed:border-vk-lime aria-pressed:bg-vk-lime aria-pressed:text-vk-navy dark:border-vk-white/25 dark:focus-visible:shadow-vk-focus-dark"
          >
            {dia.rotulo}
          </button>
        ))}
      </div>
      {/* O erro vem antes: uma agenda antiga mostraria livre um horário já ocupado. */}
      {agenda.isError ? (
        <Falha tentarDeNovo={agenda.refetch} />
      ) : agenda.data ? (
        <GradeDoDia ambientes={espaco.ambientes} agenda={agenda.data} />
      ) : (
        <Carregando />
      )}
    </>
  );
}

function Carregando() {
  return <p role="status">Carregando horários…</p>;
}

function Falha({ tentarDeNovo }: { tentarDeNovo: () => void }) {
  return (
    <div role="alert" className="flex flex-col items-start gap-space-3">
      <p>Não foi possível carregar os horários. Verifique sua conexão.</p>
      <button
        type="button"
        onClick={() => tentarDeNovo()}
        className="min-h-touch-min rounded-vk-md bg-vk-lime px-space-5 text-ui text-vk-navy outline-none focus-visible:shadow-vk-focus-light dark:focus-visible:shadow-vk-focus-dark"
      >
        Tentar de novo
      </button>
    </div>
  );
}
