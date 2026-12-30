import { type ReactNode, useEffect, useRef } from "react";
import { type ItemEscolhido, total } from "./escolha";
import { intervalo, reais } from "./formato";

export function ResumoDaEscolha({
  itens,
  aviso,
  aberto,
  children,
}: {
  itens: ItemEscolhido[];
  aviso: string | null;
  /** Com o formulário aberto, o rodapé cresce e rola inteiro. */
  aberto: boolean;
  children: ReactNode;
}) {
  const textoDoAviso = useRef<HTMLParagraphElement>(null);
  // Quem confirma está no fim do formulário, e o aviso aparece no começo.
  useEffect(() => {
    if (aviso) {
      textoDoAviso.current?.scrollIntoView({ block: "nearest" });
    }
  }, [aviso]);
  return (
    <section
      aria-label="Sua escolha"
      className={`flex shrink-0 flex-col overflow-y-auto border-t border-vk-navy/20 bg-vk-navy/5 [scrollbar-gutter:stable] dark:border-vk-white/25 dark:bg-vk-white/10 ${aberto ? "max-h-[80dvh]" : "max-h-[50dvh]"}`}
    >
      <div
        className={`mx-auto flex w-full max-w-3xl flex-col gap-space-2 px-space-4 py-space-3 ${aberto ? "shrink-0" : "min-h-0"}`}
      >
        <div
          aria-live="polite"
          aria-atomic="true"
          className="flex min-h-0 flex-col gap-space-2"
        >
          {aviso && (
            <p ref={textoDoAviso} className="text-ui font-bold">
              {aviso}
            </p>
          )}
          {itens.length === 0 ? (
            <p className="text-ui">Toque nos horários que você quer.</p>
          ) : (
            <Itens itens={itens} />
          )}
        </div>
        {itens.length > 0 && children}
      </div>
    </section>
  );
}

/** Com muitos Ambientes, só a lista rola: o total fica sempre à vista. */
function Itens({ itens }: { itens: ItemEscolhido[] }) {
  return (
    // Só opacidade e posição: a altura muda de uma vez, para a rolagem não errar a conta.
    <div className="flex min-h-0 flex-col gap-space-2 motion-safe:animate-[entrar_200ms_ease-out]">
      <ul className="flex min-h-space-5 flex-col gap-space-1 overflow-y-auto">
        {itens.map((item) => (
          <li
            key={item.ambiente.id}
            className="flex shrink-0 justify-between gap-space-3 text-ui tabular-nums"
          >
            <span className="min-w-0 break-words">
              {item.ambiente.nome}, {intervalo(item.horarios)}
            </span>
            <span className="shrink-0">{reais.format(total([item]))}</span>
          </li>
        ))}
      </ul>
      <p className="flex shrink-0 justify-between gap-space-3 text-body font-bold tabular-nums">
        <span>Total</span>
        <span>{reais.format(total(itens))}</span>
      </p>
    </div>
  );
}
