#!/bin/sh
# Testa a proteção das sessões interativas: o validar-protecao.js e o que o iniciar.sh faz com ela, com um
# ai-memory de mentira. Nenhum agente é iniciado.
# Uso: sh scripts/agentes/testar-protecao.sh
set -u
unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_ALTERNATE_OBJECT_DIRECTORIES GIT_COMMON_DIR GIT_NAMESPACE GIT_PREFIX
unset MSYS_NO_PATHCONV MSYS2_ARG_CONV_EXCL VKSPORT_DIR VKSPORT_PROJETO VKSPORT_DESPACHO
AQUI=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
FALHAS=0
verificar() { if printf '%s\n' "$3" | grep -Eq "$2"; then echo "ok   $1"; else echo "FALHA $1"; printf '%s\n' "$3" | sed 's/^/     /'; FALHAS=$((FALHAS + 1)); fi; }
nativo() { if command -v cygpath >/dev/null 2>&1; then cygpath -m "$1"; else printf '%s' "$1"; fi; }
VALIDA="$AQUI/../../.claude/settings.json"
# Os settings do usuário de quem roda o teste ficam fora: o iniciar.sh os procura em CLAUDE_CONFIG_DIR.
export CLAUDE_CONFIG_DIR="$TMP/usuario"
mkdir -p "$CLAUDE_CONFIG_DIR"

# ---------- o validador
validar() { node "$(nativo "$AQUI/validar-protecao.js")" "$@" 2>&1; echo "codigo=$?"; }
verificar "o settings.json versionado é válido" "^codigo=0$" "$(validar "$(nativo "$VALIDA")")"
# alterado EXPRESSAO_JS -> caminho de uma cópia do arquivo versionado com a expressão aplicada ao objeto p
alterado() {
  node -e 'const fs=require("fs");const p=JSON.parse(fs.readFileSync(process.argv[1],"utf8"));eval(process.argv[2]);fs.writeFileSync(process.argv[3],JSON.stringify(p))' \
    "$(nativo "$VALIDA")" "$1" "$(nativo "$TMP/alterado.json")"
  nativo "$TMP/alterado.json"
}
recusado() { verificar "recusa: $1" "^codigo=1$" "$(validar "$(alterado "$2")")"; }
verificar "recusa: arquivo ausente" "^codigo=1$" "$(validar "$(nativo "$TMP/nao-existe.json")")"
printf '{ quebrado' >"$TMP/quebrado.json"
verificar "recusa: JSON inválido" "^codigo=1$" "$(validar "$(nativo "$TMP/quebrado.json")")"
printf '[]' >"$TMP/lista.json"
verificar "recusa: não é um objeto" "^codigo=1$" "$(validar "$(nativo "$TMP/lista.json")")"
recusado "sem disableClaudeAiConnectors" 'delete p.disableClaudeAiConnectors'
recusado "sem allowedMcpServers" 'delete p.allowedMcpServers'
recusado "sem permissions" 'delete p.permissions'
recusado "disableClaudeAiConnectors=false" 'p.disableClaudeAiConnectors=false'
recusado "disableClaudeAiConnectors como texto" 'p.disableClaudeAiConnectors="true"'
recusado "lista MCP com um servidor a mais" 'p.allowedMcpServers.push({serverName:"outro"})'
recusado "lista MCP com outro servidor" 'p.allowedMcpServers=[{serverName:"outro"}]'
recusado "lista MCP com entrada por comando" 'p.allowedMcpServers.push({serverCommand:["x"]})'
recusado "lista MCP com entrada por URL" 'p.allowedMcpServers.push({serverUrl:"https://exemplo.invalid/*"})'
recusado "entrada MCP com chave a mais" 'p.allowedMcpServers[0].serverUrl="*"'
recusado "lista MCP que não é lista" 'p.allowedMcpServers={serverName:"ai-memory"}'
recusado "lista MCP vazia (o ai-memory sumiria)" 'p.allowedMcpServers=[]'
for i in 0 1 2 3 4 5 6; do
  recusado "sem a regra de deny número $i" "p.permissions.deny.splice($i,1)"
done
recusado "deny que não é lista" 'p.permissions.deny="RemoteTrigger"'
recusado "permissions.allow presente" 'p.permissions.allow=["Bash"]'
recusado "modo de permissão definido" 'p.permissions.defaultMode="bypassPermissions"'
recusado "chave a mais no topo (hooks)" 'p.hooks={}'
verificar "aceita: regra de deny a mais" "^codigo=0$" "$(validar "$(alterado 'p.permissions.deny.push("WebFetch")')")"

# Outros arquivos de settings não podem ampliar a lista.
outro() { printf '%s' "$1" >"$TMP/outro.json"; validar "$(nativo "$VALIDA")" "$(nativo "$TMP/outro.json")"; }
verificar "outro arquivo sem a lista: aceito" "^codigo=0$" "$(outro '{"theme":"dark"}')"
verificar "outro arquivo só com ai-memory: aceito" "^codigo=0$" "$(outro '{"allowedMcpServers":[{"serverName":"ai-memory"}]}')"
verificar "outro arquivo ampliando a lista: recusado" "^codigo=1$" "$(outro '{"allowedMcpServers":[{"serverName":"outro"}]}')"
verificar "outro arquivo com JSON inválido: recusado" "^codigo=1$" "$(outro '{ quebrado')"

# ---------- o iniciar.sh, numa cópia com o terminal presente e um ai-memory de mentira
mkdir -p "$TMP/bin"
cat >"$TMP/bin/ai-memory" <<'STUB'
#!/bin/sh
[ "$1" = run ] || exit 0
echo "cwd $(pwd)" >>"$CHAMADAS"
for argumento in "$@"; do printf 'arg %s\n' "$argumento" >>"$CHAMADAS"; done
STUB
chmod +x "$TMP/bin/ai-memory"
export PATH="$TMP/bin:$PATH" CHAMADAS="$TMP/chamadas" VKSPORT_PAPEIS="$TMP/papeis"
# montar PASTA: uma raiz de repositório com os scripts, a proteção versionada e o terminal presente.
montar() {
  mkdir -p "$1/scripts/agentes" "$1/.claude" "$1/sub pasta"
  cp "$AQUI"/*.sh "$AQUI/validar-protecao.js" "$1/scripts/agentes/"
  cp "$VALIDA" "$1/.claude/settings.json"
  printf 'headless_liberado() { return 1; }\nterminal_presente() { return 0; }\n' >"$1/scripts/agentes/headless.sh"
}
# abrir RAIZ PASTA_ATUAL ARG... -> saída e codigo=N; as chamadas ao ai-memory ficam em $CHAMADAS
abrir() {
  raiz=$1 pasta=$2; shift 2
  : >"$CHAMADAS"; rm -rf "$TMP/papeis"
  (cd "$pasta" && sh "$raiz/scripts/agentes/iniciar.sh" "$@" 2>&1; echo "codigo=$?")
}
chamadas() { cat "$CHAMADAS"; }
apos_settings() { grep -A1 '^arg --settings$' "$CHAMADAS" | tail -n 1; }
sem_efeito() {
  verificar "$1: ai-memory não é chamado" "^0$" "$(wc -l <"$CHAMADAS" | tr -d ' ')"
  verificar "$1: nenhum lock é criado" "^nao$" "$([ -e "$TMP/papeis" ] && echo sim || echo nao)"
}

R="$TMP/raiz com espaço"
montar "$R"
(cd "$R" && git init -q && git config user.email t@t && git config user.name t && git add -A && git commit -q -m base)
for pasta in "$R" "$R/sub pasta"; do
  nome=${pasta#"$TMP/"}
  for papel in developer reviewer; do
    verificar "$papel em '$nome': inicia" "codigo=0" "$(abrir "$R" "$pasta" "$papel" claude)"
    verificar "$papel em '$nome': recebe o --settings da raiz, caminho absoluto" "^arg $(nativo "$R/.claude/settings.json")$" "$(apos_settings)"
    verificar "$papel em '$nome': o diretório de trabalho não muda" "^cwd $(cd "$pasta" && pwd)$" "$(chamadas)"
  done
done
verificar "o pedido inicial continua sendo o último argumento" "^arg Você é o developer" "$(abrir "$R" "$R" developer claude >/dev/null; tail -n 1 "$CHAMADAS")"
verificar "codex interativo: inicia" "codigo=0" "$(abrir "$R" "$R" developer codex)"
verificar "codex não recebe --settings" "^0$" "$(grep -c '^arg --settings$' "$CHAMADAS")"

W="$TMP/worktree ligado"
git -C "$R" worktree add -q "$W" -b ligado
printf 'headless_liberado() { return 1; }\nterminal_presente() { return 0; }\n' >"$W/scripts/agentes/headless.sh"
mkdir -p "$W/sub pasta"
verificar "worktree ligado, subpasta: inicia" "codigo=0" "$(abrir "$W" "$W/sub pasta" reviewer claude)"
verificar "worktree ligado: usa o settings do próprio worktree" "^arg $(nativo "$W/.claude/settings.json")$" "$(apos_settings)"
# O checkout principal amplia a lista: o worktree também recusa.
printf '{"allowedMcpServers":[{"serverName":"outro"}]}' >"$R/.claude/settings.local.json"
verificar "lista ampliada no settings.local do checkout principal: worktree recusa" "codigo=8" "$(abrir "$W" "$W" reviewer claude)"
verificar "lista ampliada: a mensagem diz qual arquivo" "amplia a lista" "$(abrir "$W" "$W" reviewer claude)"
rm "$R/.claude/settings.local.json"

mkdir -p "$TMP/outro repo/.claude" && git -C "$TMP/outro repo" init -q
printf '{"allowedMcpServers":[{"serverName":"outro"}]}' >"$TMP/outro repo/.claude/settings.local.json"
verificar "lista ampliada na pasta de onde se chama: recusa" "codigo=8" "$(abrir "$R" "$TMP/outro repo" developer claude)"
printf '{"allowedMcpServers":[{"serverName":"outro"}]}' >"$CLAUDE_CONFIG_DIR/settings.json"
verificar "lista ampliada nos settings do usuário: recusa" "codigo=8" "$(abrir "$R" "$R" developer claude)"
rm "$CLAUDE_CONFIG_DIR/settings.json"

# Proteção inválida: nada é iniciado, nem pelo Codex.
recusa_iniciar() { # nome
  for fornecedor in claude codex; do
    verificar "$1 ($fornecedor): sai com código 8" "codigo=8" "$(abrir "$R" "$R" developer "$fornecedor")"
    sem_efeito "$1 ($fornecedor)"
  done
}
rm "$R/.claude/settings.json"; recusa_iniciar "settings ausente"
printf '{ quebrado' >"$R/.claude/settings.json"; recusa_iniciar "settings com JSON inválido"
printf '{"disableClaudeAiConnectors":true}' >"$R/.claude/settings.json"; recusa_iniciar "settings incompleto"
cp "$(alterado 'p.disableClaudeAiConnectors=false')" "$R/.claude/settings.json"; recusa_iniciar "conectores liberados"
cp "$VALIDA" "$R/.claude/settings.json"

# Validador indisponível: node que não roda, ou o script do validador ausente.
mkdir -p "$TMP/sem-node"; printf '#!/bin/sh\nexit 127\n' >"$TMP/sem-node/node"; chmod +x "$TMP/sem-node/node"
CAMINHO_ANTES=$PATH; PATH="$TMP/sem-node:$PATH"
verificar "node indisponível: sai com código 8" "codigo=8" "$(abrir "$R" "$R" developer claude)"
sem_efeito "node indisponível"
PATH=$CAMINHO_ANTES
rm "$R/scripts/agentes/validar-protecao.js"
verificar "validador ausente: sai com código 8" "codigo=8" "$(abrir "$R" "$R" developer claude)"
sem_efeito "validador ausente"

# A recusa do headless continua antes de tudo, com a proteção válida ou não.
rm "$R/.claude/settings.json"
verificar "headless com a proteção inválida: continua 7" "codigo=7" "$(abrir "$R" "$R" developer claude --headless 7)"
sem_efeito "headless"

echo
[ "$FALHAS" -eq 0 ] && echo "todos os cenários da proteção passaram" || { echo "$FALHAS cenário(s) falharam"; exit 1; }
