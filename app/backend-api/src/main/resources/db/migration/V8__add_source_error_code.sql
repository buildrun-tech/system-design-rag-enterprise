ALTER TABLE tb_sources ADD COLUMN error_code VARCHAR(40);

UPDATE tb_sources
SET error_code = 'INTERNAL_ERROR',
    error_message = 'Erro interno ao processar. Se persistir, contate o suporte.'
WHERE status = 'FAILED';
