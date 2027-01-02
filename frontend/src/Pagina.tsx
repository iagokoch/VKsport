import type { UseQueryResult } from "@tanstack/react-query";
import type { ReactNode } from "react";
import logoBranca from "../../brand/logos/svg/vk-sports-logo-horizontal-white-text.svg";
import logoNavy from "../../brand/logos/svg/vk-sports-logo-horizontal-navy-text.svg";
import { ErroDaApi } from "./api";
import { Botao } from "./Botao";

/** O conteúdo rola acima do rodapé, que assim nunca cobre um horário nem o foco do teclado. */
export function Pagina({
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
        <div className="mx-auto flex min-h-full max-w-3xl flex-col gap-space-4 p-space-4">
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

export function Carregando({ oQue }: { oQue: string }) {
  return <p role="status">{`Carregando ${oQue}…`}</p>;
}

export function Falha({
  consulta,
  oQue,
}: {
  consulta: UseQueryResult;
  oQue: string;
}) {
  if (consulta.isFetching) {
    return <Carregando oQue={oQue} />;
  }
  const { error: erro } = consulta;
  // Aqui a conexão está boa: a API pede para esperar.
  const espera = erro instanceof ErroDaApi && erro.status === 429;
  return (
    <div role="alert" className="flex flex-col items-start gap-space-3">
      <p>
        {`Não foi possível carregar ${oQue}. ${espera ? "Espere um pouco e tente de novo." : "Verifique sua conexão."}`}
      </p>
      <Botao onClick={() => consulta.refetch()}>Tentar de novo</Botao>
    </div>
  );
}
