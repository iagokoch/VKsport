import type { ReactNode } from "react";

export function Passo({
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
