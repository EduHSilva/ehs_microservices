-- Remove as colunas dt_inicio/dt_fim de monthly_goal.
-- O ddl-auto=update do Hibernate nunca derruba colunas removidas da entidade,
-- por isso a limpeza precisa ser manual. Seguro para rodar mais de uma vez.
--
-- Uso local:  docker exec postgres psql -U postgres -d finances -f /dev/stdin < scripts/migrate-investments-remove-dates.sql
-- Uso prod:   sudo docker exec -i postgres psql -U postgres -d finances -f /dev/stdin < scripts/migrate-investments-remove-dates.sql

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'monthly_goal' AND column_name = 'dt_inicio'
    ) THEN
        ALTER TABLE monthly_goal DROP COLUMN dt_inicio;
        RAISE NOTICE 'coluna dt_inicio removida de monthly_goal';
    ELSE
        RAISE NOTICE 'coluna dt_inicio já inexistente em monthly_goal';
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'monthly_goal' AND column_name = 'dt_fim'
    ) THEN
        ALTER TABLE monthly_goal DROP COLUMN dt_fim;
        RAISE NOTICE 'coluna dt_fim removida de monthly_goal';
    ELSE
        RAISE NOTICE 'coluna dt_fim já inexistente em monthly_goal';
    END IF;
END $$;
