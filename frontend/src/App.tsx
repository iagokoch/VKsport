import { MINHA_RESERVA } from "./linkDaReserva";
import { MinhaReserva } from "./MinhaReserva";
import { PaginaDaArena } from "./PaginaDaArena";
import { PaginaInicial } from "./PaginaInicial";

/** O link público é o endereço seguido do slug da arena, como em /arena-demo. */
export function slugDoCaminho(caminho: string) {
  return caminho.split("/")[1] || null;
}

export function App() {
  const slug = slugDoCaminho(window.location.pathname);
  if (slug === MINHA_RESERVA) {
    return <MinhaReserva />;
  }
  return slug ? <PaginaDaArena slug={slug} /> : <PaginaInicial />;
}
