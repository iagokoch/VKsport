import type { ComponentProps } from "react";

const PRINCIPAL = "bg-vk-lime text-vk-navy";
const SECUNDARIO = "border border-vk-navy/20 dark:border-vk-white/25";

export function Botao({
  secundario = false,
  ...resto
}: ComponentProps<"button"> & { secundario?: boolean }) {
  return (
    <button
      type="button"
      {...resto}
      className={`min-h-touch-min shrink-0 rounded-vk-md px-space-5 text-ui outline-none focus-visible:shadow-vk-focus-light dark:focus-visible:shadow-vk-focus-dark ${secundario ? SECUNDARIO : PRINCIPAL}`}
    />
  );
}
