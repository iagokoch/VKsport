import { type ReactNode, useEffect, useRef } from "react";
import { Botao } from "./Botao";
import type { ItemEscolhido } from "./escolha";
import { dataPorExtenso, intervalo, reais } from "./formato";

export function ReservaFeita({
  nomeDaArena,
  data,
  itens,
  valor,
  aoReservarOutra,
}: {
  nomeDaArena: string;
  data: string;
  itens: ItemEscolhido[];
  valor: number;
  aoReservarOutra: () => void;
}) {
  const titulo = useRef<HTMLHeadingElement>(null);
  // A tela trocou inteira: o leitor de tela e a rolagem recomeçam daqui.
  useEffect(() => titulo.current?.focus(), []);
  return (
    <>
      <title>{`${nomeDaArena} | VK Sports`}</title>
      <h1 ref={titulo} tabIndex={-1} className="text-title-md outline-none">
        Falta pagar para confirmar
      </h1>
      <ol>
        <Passo marca="✓" feito titulo="Horário separado">
          <p>{nomeDaArena}</p>
          <p>{dataPorExtenso(data)}</p>
          {itens.map(({ ambiente, horarios }) => (
            <p key={ambiente.id}>
              {ambiente.nome}, {intervalo(horarios)}
            </p>
          ))}
        </Passo>
        <Passo marca="2" titulo={`Pague ${reais.format(valor)} à arena`}>
          <p>A arena marca como paga quando receber.</p>
        </Passo>
      </ol>
      <Botao secundario onClick={aoReservarOutra}>
        Fazer outra reserva
      </Botao>
    </>
  );
}

function Passo({
  marca,
  feito = false,
  titulo,
  children,
}: {
  marca: string;
  feito?: boolean;
  titulo: string;
  children: ReactNode;
}) {
  return (
    <li className="group flex gap-space-3">
      <div aria-hidden="true" className="flex flex-col items-center">
        <span
          className={`flex size-space-6 shrink-0 items-center justify-center rounded-vk-full border text-ui font-bold ${feito ? "border-vk-lime bg-vk-lime text-vk-navy" : "border-vk-navy/20 dark:border-vk-white/25"}`}
        >
          {marca}
        </span>
        <span className="my-space-1 w-px flex-1 bg-vk-navy/20 group-last:hidden dark:bg-vk-white/25" />
      </div>
      <div className="min-w-0 break-words pb-space-5 pt-space-1 text-ui font-normal tabular-nums">
        <p className="text-body font-bold">{titulo}</p>
        {children}
      </div>
    </li>
  );
}
