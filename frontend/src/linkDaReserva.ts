/** O endereço da página do link pessoal. */
export const MINHA_RESERVA = "minha-reserva";

/** O token vem depois do #, que o navegador não manda ao servidor nem a outro site. */
export function linkDaReserva(token: string) {
  return `${window.location.origin}/${MINHA_RESERVA}#${token}`;
}
