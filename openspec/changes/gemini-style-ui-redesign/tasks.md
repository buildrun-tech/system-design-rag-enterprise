## 1. Pré-requisito

- [ ] 1.1 Confirmar que `add-url-source` está implementada e arquivada; reconferir contrato (payload do link, `INVALID_URL`, `errorCode`, `errorMessage`) contra a seção Context do design e ajustar esta change se algo mudou

## 2. Base visual

- [x] 2.1 Tokens claro e escuro do design (seção 11) em `index.css`; remover largura fixa, borda e `text-align: center` de `#root`; remover CSS de scaffold sem uso
- [x] 2.2 `index.html` com `lang="pt-BR"`
- [x] 2.3 `Button` em pílula com variante `danger`; `Card` e `Input` nos novos tokens; foco visível em todos os interativos
- [x] 2.4 `Modal` com `<dialog>`: `showModal()` protegido contra StrictMode, clique fora, retorno de foco, conteúdo montado só quando aberto
- [x] 2.5 Ícones que faltam em `icons.tsx` (recolher painel, configurações, alerta, quiz), no estilo dos existentes
- [x] 2.6 `prefers-reduced-motion` cobrindo shimmer, spinner, modal e gaveta

## 3. Linguagem e erros

- [x] 3.1 `friendlyError(err, fallback)` em `api/client.ts` com o mapa de códigos do design (seção 7)
- [x] 3.2 Tradução dos erros do Cognito em `useDirectAuth` por `err.name`; erro OIDC genérico em `LoginPage`
- [x] 3.3 Trocar todos os usos de `err.message` e `quiz.errorMessage` na UI
- [x] 3.4 `useDevMode` desligado quando `import.meta.env.DEV` é falso, ignorando `localStorage`
- [x] 3.5 `ToolTimeline`: duração e `name` só em DEV; fallback "Trabalhando nisso"

## 4. Estrutura comum

- [x] 4.1 `AppShell` com topo (logo, breadcrumb, ações), laterais opcionais e centro, em `100dvh` com rolagem por área; remover `Navbar`
- [x] 4.2 Menu ⚙ com tema e, em ambiente local, "Modo DEV"; `UserMenu` com "Sair"; ambos com teclado e Esc
- [x] 4.3 Painéis recolhíveis e gavetas nos breakpoints de 768px e 1200px, com Esc, clique fora, retorno de foco e saída da ordem de tabulação
- [x] 4.4 `CreateNotebookModal` extraído de `NotebooksPage`: campo com rótulo, recusa de nome só com espaços, navegação para o novo notebook
- [x] 4.5 `ProtectedRoute` e `LoginPage`: esqueleto no lugar de "Carregando..."

## 5. Notebooks

- [x] 5.1 Grade com card "Criar notebook" e cards clicáveis como `Link` (nome e data), com o botão de excluir fora do link
- [x] 5.2 Exclusão em `Modal` com o nome do notebook; erro visível na página
- [x] 5.3 Estado vazio com orientação; falha de carga com "Tentar de novo"

## 6. Workspace: Fontes

- [x] 6.1 Extrair `AddSourceModal` do popup de `add-url-source`, com o visual e os textos do design (seção 4): arquivo `.pdf,.docx,.md` ou link `https`
- [x] 6.2 Validação nativa do link (`type="url"`, `pattern`, `maxlength`, `trim`); preservar o link em caso de erro
- [x] 6.3 `sourceError` único: no popup, se aberto; no painel, se fechado
- [x] 6.4 `SourcesPanel`: contagem de prontas no título, ícone por `type`, etapas de preparo, aviso único de demora, `errorMessage` com fallback, nome truncado com `title`
- [x] 6.5 Estado vazio e falha de carga; falha pontual do polling mantém a lista

## 7. Workspace: chat

- [x] 7.1 Usar `name` do notebook no breadcrumb e em `document.title`; tela de notebook inexistente (`404`)
- [x] 7.2 Resposta sem bolha, pergunta em bolha, coluna de 760px, campo em pílula fixo e aviso "A IA pode errar. Confira as respostas."
- [x] 7.3 Boas-vindas conforme o estado das fontes
- [x] 7.4 Bloquear envio durante a resposta, preservando o texto digitado; liberar em fim, erro e troca de conversa
- [x] 7.5 Falha no stream devolve a pergunta ao campo vazio e mostra mensagem amigável
- [x] 7.6 Revisar `MessageSources` no novo visual, sem mudar o comportamento

## 8. Workspace: Estúdio

- [x] 8.1 Card "Quiz" com confirmação e modal; remover menu "Ações"
- [x] 8.2 Lista de conversas com `preview`, data e item ativo (`aria-current`); remover o `<select>`
- [x] 8.3 "Nova conversa" e "Excluir conversa" com confirmação e erro visível
- [x] 8.4 Atualizar o `preview` local no primeiro envio, com limite de 50 caracteres
- [x] 8.5 `QuizPanel` nos novos tokens e textos

## 9. Login

- [x] 9.1 Novo visual, frase de apresentação, "Continuar com Google" e "Continuar com GitHub"
- [x] 9.2 Campos com rótulo e `autocomplete`; "Entrar" e "Criar conta"

## 10. Verificação e docs

- [x] 10.1 Atualizar `e2e/console-errors.spec.ts` e `e2e/direct-signup.spec.ts` aos novos textos; o primeiro hoje preenche o nome sem abrir o modal
- [x] 10.2 E2E do popup com rota interceptada: link envia `{"type":"URL","url":...}`; `INVALID_URL` mantém o popup aberto com a mensagem; source `FAILED` mostra `errorMessage`
- [x] 10.3 E2E de linguagem: textos visíveis das três telas sem `PENDING`, `PROCESSING`, `READY`, `FAILED`, "Source" ou "dev local"
- [x] 10.4 `rtk npm run build`, `rtk npm run lint` e `rtk npm run test:e2e`
- [x] 10.5 Conferir `rtk npm run preview` com `devMode=1` no `localStorage`: modo DEV não aparece
- [x] 10.6 Revisão visual das três telas e dos modais em 1440px, 1024px e 375px, nos dois temas, com percurso só por teclado e checagem de contraste
- [x] 10.7 Atualizar `DESIGN.md` com os novos tokens e remover as contradições (primary `#8e8ea0`, raio de 5px)

## 11. Progresso de envio

- [x] 11.1 `apiUpload` com progresso real de bytes e `UploadProgress` no popup e no painel
- [x] 11.2 Etapas "Na fila…" e "Lendo o conteúdo…" com barra de atividade; indicadores ativos também com movimento reduzido
- [x] 11.3 E2E de progresso com servidor lento e de animação nos dois modos de movimento
