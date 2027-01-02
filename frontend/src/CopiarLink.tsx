import { useState } from "react";
import { Botao } from "./Botao";

export function CopiarLink({ link }: { link: string }) {
  const [resultado, setResultado] = useState<"copiado" | "falhou">();

  async function copiar() {
    try {
      await navigator.clipboard.writeText(link);
      setResultado("copiado");
    } catch {
      setResultado("falhou");
    }
  }

  return (
    <>
      <Botao aria-live="polite" onClick={() => void copiar()}>
        {resultado === "copiado"
          ? "Link copiado"
          : "Copiar o link da minha reserva"}
      </Botao>
      {resultado === "falhou" && (
        <p role="alert" className="text-ui">
          Não deu para copiar. Selecione o link e copie:{" "}
          <span className="select-all break-all font-bold">{link}</span>
        </p>
      )}
    </>
  );
}
