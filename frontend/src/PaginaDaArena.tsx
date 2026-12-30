import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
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

function AgendaDaArena({ slug, espaco }: { slug: string; espaco: Espaco }) {
  const [dias] = useState(() =>
    proximosDias(espaco.fuso, new Date(), DIAS_A_VISTA),
  );
  const [data, setData] = useState(dias[0].data);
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
        className="-mx-space-4 flex gap-space-2 overflow-x-auto px-space-4 py-space-1 [scrollbar-width:none] sm:flex-wrap"
      >
        {dias.map((dia) => (
          <button
            key={dia.data}
            type="button"
            aria-pressed={dia.data === data}
            onClick={() => setData(dia.data)}
            className="min-h-touch-min shrink-0 rounded-vk-full border border-vk-navy/20 px-space-4 text-ui outline-none focus-visible:shadow-vk-focus-light aria-pressed:border-vk-lime aria-pressed:bg-vk-lime aria-pressed:text-vk-navy dark:border-vk-white/25 dark:focus-visible:shadow-vk-focus-dark"
          >
            {dia.rotulo}
          </button>
        ))}
      </div>
      {agenda.data ? (
        <GradeDoDia ambientes={espaco.ambientes} agenda={agenda.data} />
      ) : agenda.isError ? (
        <Falha tentarDeNovo={agenda.refetch} />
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
