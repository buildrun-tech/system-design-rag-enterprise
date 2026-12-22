## Context

O frontend tem três telas (`LoginPage`, `NotebooksPage`, `WorkspacePage`), CSS próprio em `index.css` e `ui.css`, sem biblioteca de componentes. Problemas estruturais:

- `#root` fixo em 1126px, com borda lateral.
- `.page` usa `min-height`, então `.chat-messages` não rola sozinho: a página inteira cresce.
- `GET /notebooks/{id}` devolve `name`, mas `WorkspacePage` só tipa `sources`.
- `NotebooksPage` renderiza `error` apenas dentro do modal de criação.
- `--text: #8e8ea0` sobre branco não atinge 4,5:1.

A change `add-url-source` está em implementação e altera o mesmo workspace. Ela define o contrato que esta UI precisa respeitar:

| Item | Contrato de `add-url-source` |
|---|---|
| Arquivo | `POST /notebooks/{id}/sources`, `multipart/form-data`, campo `file` |
| Link | mesmo endpoint, `application/json`, `{"type":"URL","url":"https://..."}`; `name` opcional |
| Resposta | `202` com a source em `PENDING` |
| Link inválido | `400` com código `INVALID_URL`, sem criar source |
| Nome padrão do link | host seguido do path, até 512 caracteres |
| Falha na ingestão | `status: FAILED`, `errorCode` de catálogo fechado, `errorMessage` amigável |
| Falha temporária | source fica em `PROCESSING` durante as reentregas, até cerca de 15 min na AWS |

## Goals / Non-Goals

**Goals:**
- Reproduzir a diagramação do Gemini Notebook com as funções que já existem.
- Dar localização constante ao usuário e manter o campo de mensagem sempre visível.
- Tirar todo termo técnico da UI fora do modo DEV.
- Manter o fluxo de adicionar fontes fiel ao contrato de `add-url-source`.

**Non-Goals:**
- Feature nova, endpoint novo ou mudança de contrato.
- Usar logo, nome ou ilustrações do Google.
- Botões "em breve" para funções inexistentes.
- Biblioteca de UI, de ícones ou de i18n.

## Decisions

### 1. Aplicar depois de `add-url-source`

`add-url-source` entrega comportamento (popup, `errorCode`, motivo da falha); esta change entrega apresentação. Fazer em paralelo gera conflito em `WorkspacePage.tsx`, e os blocos `MODIFIED` daqui só arquivam se os requisitos de lá já estiverem na spec principal.

| Assunto | `add-url-source` | Esta change |
|---|---|---|
| Endpoint, validação, catálogo de erros | sim | não toca |
| `errorCode` em `api/types.ts` | sim | usa |
| Popup com arquivo ou link | cria | extrai para `AddSourceModal`, novo visual e textos |
| `errorMessage` em fontes `FAILED` | exibe | mantém, novo visual |
| Ícone de link | cria | mantém |

Alternativa: absorver a parte de frontend de lá. Descartada, porque deixaria a feature de URL sem UI até a repaginação terminar.

### 2. Estrutura do workspace

```
┌──────────────────────────────────────────────────────────────────────┐
│ ◼  Notebooks › Contratos 2026                [+ Criar notebook] ⚙ (U)│
├──────────────────┬────────────────────────────────┬──────────────────┤
│ Fontes         ◧ │                                │ Estúdio        ◨ │
│ (+ Adicionar    )│  resposta em texto livre       │ [? Quiz        ] │
│ (  fontes       )│                 [ pergunta ]   │                  │
│ ▤ contrato.pdf 🗑│                                │ Conversas      + │
│ 🔗 docs.exemplo… │                                │ ▌Quais são as…   │
│    Na fila…      │                                │   12 dez         │
│ 🔗 site.com/x    │                                │   Resumo do…     │
│  ⚠ Página não    │ ╭────────────────────────────╮ │   10 dez         │
│    encontrada.   │ │ Faça uma pergunta…       ⬆ │ │                  │
│                  │ ╰────────────────────────────╯ │ 🗑 Excluir       │
│                  │  A IA pode errar. Confira.     │   conversa       │
└──────────────────┴────────────────────────────────┴──────────────────┘
```

`AppShell` recebe `breadcrumb`, `actions`, `left`, `right` e `children`, e substitui `Navbar`. Usa flexbox com `height: 100dvh`: laterais de 320px e centro flexível. Cada área tem `min-height: 0` e rolagem própria. `NotebooksPage` usa o mesmo componente sem laterais.

### 3. Painéis recolhíveis e gavetas

`matchMedia` decide se o painel é coluna (aberta por padrão) ou gaveta (fechada por padrão). O clique do usuário vale até a janela cruzar o breakpoint, quando volta o padrão do novo modo. Com gaveta aberta, o resto da tela fica `inert`.

| Largura | Fontes | Estúdio |
|---|---|---|
| ≥ 1200px | coluna | coluna |
| 768 a 1199px | coluna | gaveta |
| < 768px | gaveta | gaveta |

Gaveta aberta cobre o chat com fundo escurecido, fecha com Esc, clique fora ou botão, e devolve o foco ao botão que a abriu. Painel fechado sai da ordem de tabulação. A preferência não é salva entre sessões.

Abaixo de 768px, o topo ganha os botões "Fontes" e "Estúdio", e "Criar notebook" mostra só o ícone (com `aria-label`).

### 4. Adicionar fontes

```
╭───────────────────────────────────────────╮
│ Adicionar fontes                        × │
│                                           │
│ Arquivo                                   │
│ ( ⬆ Escolher arquivo )                    │
│ PDF, DOCX ou Markdown                     │
│ ─────────────────  ou  ────────────────── │
│ Link de uma página                        │
│ [ https://                              ] │
│ A página precisa ser pública e ter texto. │
│                                           │
│ ⚠ Informe um link https válido.           │
│                 (Cancelar) (Adicionar link)│
╰───────────────────────────────────────────╯
```

- Arquivo: `accept=".pdf,.docx,.md"`; escolher já envia.
- Link: `<input type="url" required pattern="https://.*" maxlength="2048">`, com `trim`. A validação nativa evita a ida à API; o backend segue como autoridade.
- Sucesso nos dois casos: insere a source retornada no topo, fecha o popup, e o polling existente assume.
- Durante o envio, os controles ficam desabilitados. Fechar não cancela a requisição.
- Um único estado `sourceError`: aparece no popup se ele estiver aberto; senão, no painel Fontes.
- O popup não oferece nome para o link: a API aplica host e path. O nome longo é truncado com reticências e fica completo em `title`.

Estados na lista:

| Status | Ícone | Texto |
|---|---|---|
| `PENDING` | spinner e barra | Na fila… |
| `PROCESSING` | spinner e barra | Lendo o conteúdo… |
| `READY` | arquivo ou link, por `type` | só o nome |
| `FAILED` | alerta | `errorMessage` em texto, sem depender de hover |

O envio de arquivo usa `XMLHttpRequest`, porque `fetch` não informa progresso de envio. O percentual é o de bytes enviados; a ingestão não tem percentual na API, então usa barra indeterminada em vez de um número inventado.

Enquanto houver fonte em preparo, o painel mostra uma única linha: "Isso pode levar alguns minutos." Cobre a janela de reentrega de até 15 min sem prometer prazo.

`errorMessage` de fonte pode ser mostrado como vem porque `add-url-source` garante catálogo fechado e saneia as linhas antigas (`V8`). Se vier nulo, usa "Não foi possível preparar esta fonte."

A resposta da API não traz a `url`, então a fonte do tipo link não é clicável na lista.

### 5. Sem contador de fontes junto ao campo

A referência mostra "N fontes" no campo de mensagem. Aqui seria enganoso: `CreateConversationUseCase` fixa na conversa as fontes prontas no momento da criação, e o envio usa esse conjunto (ou todas as prontas, se ele estiver vazio). Fonte adicionada depois pode não entrar numa conversa antiga, e a listagem de conversas não devolve `activeSourceIds`.

A contagem fica no título do painel ("Fontes · 3"), que descreve o notebook, não a conversa. O popup traz a orientação: "Para usar novas fontes, comece uma nova conversa." Mudar esse comportamento é trabalho de backend, fora daqui.

### 6. Modal com `<dialog>`

`Modal` mantém as props e passa a usar `showModal()`: foco preso, Esc e fundo vêm do navegador. O conteúdo só é montado quando `open` é verdadeiro, porque `QuizPanel` gera o quiz ao montar e descarta o polling ao desmontar. `showModal()` só é chamado se `!dialog.open` (o StrictMode executa o efeito duas vezes).

`window.confirm` sai; excluir notebook e conversa usam o mesmo `Modal`. `Button` ganha a variante `danger`.

### 7. Tradução de erros por código

Uma função `friendlyError(err, fallback)` em `api/client.ts`, com mapa por `ApiError.code`. Código desconhecido ou erro de rede usa o `fallback` do contexto; `message` da API nunca é exibido.

| Código | Texto |
|---|---|
| `INVALID_URL` | Informe um link https válido. |
| `UNSUPPORTED_FILE_TYPE` | Esse tipo de arquivo não é aceito. Use PDF, DOCX ou Markdown. |
| `NOTEBOOK_NOT_FOUND` | Não encontramos este notebook. |
| `SOURCE_NOT_FOUND` | Esta fonte já foi removida. |
| `CONVERSATION_NOT_FOUND` | Esta conversa não existe mais. |
| `QUIZ_NOT_FOUND` | Não encontramos este quiz. Gere um novo. |
| `VALIDATION_ERROR` | Confira os dados e tente de novo. |

O texto de `INVALID_URL` é igual ao do backend, o que preserva o cenário "Link recusado pela API".

Cognito, por `err.name`: `NotAuthorizedException` e `UserNotFoundException` compartilham "E-mail ou senha incorretos." para não revelar se a conta existe; `UsernameExistsException` vira "Já existe uma conta com este e-mail."; `InvalidPasswordException` vira "Essa senha não atende aos requisitos. Tente uma mais forte."; o resto, "Não foi possível entrar. Tente de novo."

`errorMessage` do quiz não tem catálogo e pode carregar texto de exceção: a UI ignora e mostra "Não foi possível criar o quiz."

### 8. Vocabulário

Textos ficam nos componentes; com um idioma só, um arquivo de i18n seria indireção sem uso.

| Hoje | Novo |
|---|---|
| Sources, source | Fontes, fonte |
| Chat, Novo chat | Conversas, Nova conversa |
| Ações ▾ | Estúdio |
| "Ola chat, etc" | Pergunte sobre suas fontes |
| Login Google, Login Github | Continuar com Google, Continuar com GitHub |
| ou entre com email e senha (dev local) | ou use seu e-mail e senha |
| Cadastrar | Criar conta |
| Apagar | Excluir |
| Gerando quiz com as fontes ativas... | Criando seu quiz… |
| (falha no envio, tente novamente) | Não foi possível responder. Sua pergunta voltou para o campo abaixo. |
| Conversa N | Nova conversa |

"Notebook" permanece: a referência usa o termo em português. Rotas, API e código não mudam.

### 9. Chat

- Pergunta em bolha à direita; resposta em texto livre, sem bolha. Os rótulos "Você" e "Assistente" ficam só para leitor de tela.
- Coluna central limitada a 760px para leitura.
- Boas-vindas quando a conversa não tem mensagens. Sem fonte pronta: convite e botão "Adicionar fontes". Com fonte pronta: convite a perguntar.
- Envio bloqueado enquanto a resposta chega, sem limpar o que o usuário digita. Hoje um segundo envio sobrescreve `abortRef` e deixa o primeiro stream órfão.
- Falha no stream devolve o texto ao campo se ele estiver vazio. Não há reenvio automático, porque a pergunta pode já ter sido gravada.
- Trocar, criar ou excluir conversa aborta o stream e libera o envio.

O título da conversa vem de `preview` (primeira mensagem). Como a lista não é recarregada, o primeiro envio atualiza o `preview` local com o mesmo limite de 50 caracteres.

### 10. Modo DEV só no ambiente local

`useDevMode` devolve `false` quando `import.meta.env.DEV` é falso, ignorando `localStorage`; sem isso, quem deixou o modo ligado ficaria preso nele em produção. O botão vai para o menu ⚙, junto do tema.

### 11. Tokens

| Token | Claro | Escuro |
|---|---|---|
| `--bg` (fundo) | `#f8f8f8` | `#131314` |
| `--surface` (painéis, modais, campo) | `#ffffff` | `#1e1f20` |
| `--surface-muted` (pílulas, bolha) | `#f0f0f1` | `#2a2b2d` |
| `--border` | `#e3e3e5` | `#3c4043` |
| `--text-h` | `#1f1f1f` | `#e8eaed` |
| `--text` (secundário) | `#5f6368` | `#9aa0a6` |
| `--accent` / `--on-accent` | `#0d0d0d` / `#ffffff` | `#f3f4f6` / `#16171d` |
| `--danger` | `#b3261e` | `#f2b8b5` |

Raios: 24px em painéis e modais, 12px em itens, 999px em botões e campo de mensagem. Espaçamento de 8px, `system-ui` e a transição de 400ms permanecem. `DESIGN.md` é atualizado, inclusive onde se contradiz hoje.

## Risks / Trade-offs

- [`add-url-source` muda o contrato antes de fechar] → tarefa 1.1 reconfere proposta, specs e código antes de começar.
- [Usuário adiciona fonte e a conversa atual não a usa] → orientação no popup; correção de backend em change própria.
- [Estúdio com um único item parece vazio] → aceito; Conversas ocupa o restante do painel.
- [Sem SSE em produção] → DevTools do navegador; reverter é remover uma condição.
- [Pergunta duplicada no histórico após falha e reenvio] → aceito; o reenvio é decisão do usuário.
- [Regressão visual no modo escuro] → verificação das três telas e dos modais nos dois temas.
- [Arquivo acima do limite de upload volta sem código conhecido] → cai no texto genérico; o limite não está configurado em `application.yml`.
- [A lista de notebooks só traz os 20 mais recentes, sem paginação] → problema existente, fora de escopo; registrar em change própria.

## Migration Plan

Deploy normal do frontend, sem migração. Rollback: publicar o build anterior. Chaves de `localStorage` (`theme`, `devMode`) não mudam.

## Open Questions

Nenhuma bloqueante.
