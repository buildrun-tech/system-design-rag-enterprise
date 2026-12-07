## ADDED Requirements

### Requirement: Threshold mínimo de similaridade configurável
O sistema SHALL descartar chunks cuja similaridade com a query seja menor que o threshold configurado em `rag.similarity-threshold`, tanto para o contexto do prompt quanto para a lista de fontes da resposta.

#### Scenario: Nenhum chunk acima do threshold
- **WHEN** todos os chunks recuperados têm similaridade abaixo do threshold
- **THEN** o prompt é montado sem seção de contexto
- **AND** a lista de fontes de documento da resposta é vazia

#### Scenario: Parte dos chunks acima do threshold
- **WHEN** apenas alguns dos `topK` chunks atingem o threshold
- **THEN** somente esses chunks entram no prompt e nas fontes

#### Scenario: Threshold alterado por configuração
- **WHEN** `rag.similarity-threshold` é alterado e a aplicação reinicia
- **THEN** o novo valor passa a ser aplicado sem mudança de código
