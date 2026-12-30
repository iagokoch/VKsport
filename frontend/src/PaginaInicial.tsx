import logoBranca from "../../brand/logos/svg/vk-sports-logo-full-white-text.svg";
import logoNavy from "../../brand/logos/svg/vk-sports-logo-full-navy-text.svg";

/** Quem chega sem o link de uma arena; o link público e o balcão têm páginas próprias. */
export function PaginaInicial() {
  return (
    <main className="flex min-h-dvh flex-col items-center justify-center gap-space-5 p-space-4 text-center">
      <h1>
        <picture>
          <source media="(prefers-color-scheme: dark)" srcSet={logoBranca} />
          <img src={logoNavy} alt="VK Sports" className="w-60" />
        </picture>
      </h1>
      <p className="text-body">Para reservar, abra o link da sua arena.</p>
    </main>
  );
}
