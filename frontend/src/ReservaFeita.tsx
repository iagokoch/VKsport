import { useEffect, useRef } from "react";
import { Botao, LinkSecundario } from "./Botao";
import { CopiarLink } from "./CopiarLink";
import type { ItemEscolhido } from "./escolha";
import { dataPorExtenso, intervalo, reais } from "./formato";
import { linkDaReserva } from "./linkDaReserva";
import { Passo } from "./Passo";

export function ReservaFeita({
  nomeDaArena,
  data,
  itens,
  valor,
  token,
  aoReservarOutra,
}: {
  nomeDaArena: string;
  data: string;
  itens: ItemEscolhido[];
  valor: number;
  token: string;
  aoReservarOutra: () => void;
}) {
  const link = linkDaReserva(token);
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
        <Passo marca="3" titulo="Acompanhe pelo seu link">
          <p>
            Ele mostra se o pagamento já foi confirmado. Guarde agora: esta tela
            não aparece de novo.
          </p>
        </Passo>
      </ol>
      <div className="mt-auto flex flex-col gap-space-2 sm:mt-0">
        <CopiarLink link={link} />
        <LinkSecundario href={link}>Abrir minha reserva</LinkSecundario>
        <Botao secundario onClick={aoReservarOutra}>
          Fazer outra reserva
        </Botao>
      </div>
    </>
  );
}
