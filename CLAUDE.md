@AGENTS.md

# Específico do Claude Code

- Entre duas sessões do Claude, `SendMessage` (nomes `developer` e `reviewer`) acorda a outra sessão. Ele não substitui o evento no PR: `agents/protocolo.md` manda emitir o evento sempre.
- Skills e plugins do Claude Code valem, mas não substituem as regras de `AGENTS.md` nem do arquivo do papel.
