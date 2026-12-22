## ADDED Requirements

### Requirement: Modal acessível
O sistema SHALL fornecer um componente `Modal` baseado no elemento nativo `<dialog>`, usado em toda criação, confirmação e exibição sobreposta. O conteúdo SHALL ser montado só enquanto o modal estiver aberto. A UI MUST NOT usar `window.confirm` ou `window.alert`.

#### Scenario: Abrir e navegar por teclado
- **WHEN** um modal é aberto
- **THEN** o foco vai para dentro dele e não alcança o conteúdo de trás

#### Scenario: Fechar
- **WHEN** o usuário pressiona Esc, clica fora ou aciona "Fechar"
- **THEN** o modal fecha e o foco volta ao elemento que o abriu

#### Scenario: Confirmação destrutiva
- **WHEN** um modal confirma uma exclusão
- **THEN** a ação de excluir usa a variante `danger`, e "Cancelar" usa a variante secundária

### Requirement: Acessibilidade básica
Texto SHALL ter contraste mínimo de 4,5:1 com o fundo nos dois temas. Todo botão só com ícone SHALL ter nome acessível. Todo elemento interativo SHALL ter foco visível por teclado e ser alcançável por Tab. Com `prefers-reduced-motion: reduce`, animações de movimento SHALL ser desativadas, exceto spinner e barra de progresso, que SHALL continuar em movimento para sinalizar atividade.

#### Scenario: Texto secundário
- **WHEN** a UI exibe texto secundário sobre painel, fundo ou pílula, em qualquer tema
- **THEN** o contraste é de pelo menos 4,5:1

#### Scenario: Botão só com ícone
- **WHEN** um leitor de tela alcança um botão só com ícone
- **THEN** ele anuncia a ação do botão

## MODIFIED Requirements

### Requirement: Tokens visuais derivados de DESIGN.md
O sistema SHALL definir as custom properties de cor, tipografia, espaçamento e raio em `index.css` a partir dos valores de DESIGN.md: accent `#0d0d0d`, fundo cinza-claro, superfícies brancas, raio de 24px em painéis e modais, 12px em itens e pílula em botões, grid base de 8px e fonte `system-ui`. O dark mode SHALL usar paleta neutra equivalente, sem cor de acento distinta do light mode.

#### Scenario: Inspecionar tokens de cor
- **WHEN** um componente lê a custom property `--accent`
- **THEN** o valor resolvido corresponde ao primary definido em DESIGN.md (`#0d0d0d`)

#### Scenario: Inspecionar tokens de cor no dark mode
- **WHEN** o tema escuro está ativo
- **THEN** `--accent` resolve para um tom neutro claro, e fundo e superfície têm tons distintos entre si

#### Scenario: Painel sobre o fundo
- **WHEN** uma tela renderiza um painel
- **THEN** o painel usa a cor de superfície, distinta da cor de fundo, com raio de 24px

### Requirement: Componente Button reutilizável
O sistema SHALL fornecer um componente `Button` em `components/ui/` com as variantes `primary`, `secondary` e `danger`, em formato de pílula, usando os tokens do DESIGN.md. O botão SHALL exibir estados distintos de hover, active, foco e disabled.

#### Scenario: Renderizar botão primário
- **WHEN** uma tela renderiza `<Button>` sem variante explícita
- **THEN** o botão aplica fundo primary (`#0d0d0d` no tema claro), texto on-primary, formato de pílula e transição de 400ms

#### Scenario: Hover em botão
- **WHEN** o usuário passa o mouse sobre `<Button>` de qualquer variante
- **THEN** o botão aplica uma mudança visível de cor de fundo ou borda, distinta do estado padrão e do estado `:disabled`

#### Scenario: Renderizar botão destrutivo
- **WHEN** uma tela renderiza `<Button variant="danger">`
- **THEN** o botão usa a cor `--danger`, com texto em contraste mínimo de 4,5:1

### Requirement: Componente Input reutilizável
O sistema SHALL fornecer um componente `Input` em `components/ui/` com estilo consistente aos tokens do DESIGN.md. Todo campo de formulário SHALL ter rótulo associado; placeholder não substitui rótulo.

#### Scenario: Renderizar campo de formulário
- **WHEN** uma tela renderiza `<Input>`
- **THEN** o campo aplica raio, cor de borda e tipografia (`body`, `system-ui`) definidos em DESIGN.md
- **AND** tem um rótulo visível associado, ou nome acessível no caso do campo de mensagem

### Requirement: Componente Card reutilizável
O sistema SHALL fornecer um componente `Card` em `components/ui/` para agrupar conteúdo, com cor de superfície, raio do token e espaçamento em múltiplos de 8px. A separação do fundo SHALL vir da cor, sem sombra no estado de repouso.

#### Scenario: Renderizar item de notebook
- **WHEN** `NotebooksPage` renderiza um item da lista de notebooks
- **THEN** o item usa o componente `Card` com padding em múltiplo de 8px e sem `box-shadow` em repouso
