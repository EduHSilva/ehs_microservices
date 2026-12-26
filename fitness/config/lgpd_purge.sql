CREATE OR REPLACE FUNCTION lgpd_purge_user(p_user_id uuid, p_email text DEFAULT NULL)
RETURNS TABLE(tabela text, excluidos bigint)
LANGUAGE plpgsql
SET search_path = public
AS $fn$
DECLARE
    v_count bigint;
    v_missing text;
    v_children text;
    v_covered text[] := ARRAY['exercises', 'exercise_workouts', 'foods', 'histories',
                              'load_changes', 'meal_foods', 'meal_template_foods',
                              'meal_templates', 'meals', 'strava_activities',
                              'strava_connections', 'strava_oauth_states',
                              'student_professionals',
                              'training_plan_phase_workouts', 'training_plan_phases',
                              'training_plans', 'user_configs', 'workout_logs',
                              'workout_template_exercises', 'workout_templates', 'workouts'];
BEGIN
    IF p_user_id IS NULL THEN
        RAISE EXCEPTION 'lgpd_purge_user: p_user_id é obrigatório';
    END IF;

    SELECT string_agg(DISTINCT c.table_name, ', ')
      INTO v_missing
      FROM information_schema.columns c
      JOIN information_schema.tables t
        ON t.table_schema = c.table_schema
       AND t.table_name = c.table_name
     WHERE c.table_schema = 'public'
       AND t.table_type = 'BASE TABLE'
       AND c.column_name IN ('user_id', 'users_id', 'userid', 'user_i_d', 'owner_id',
                             'student_id', 'author_id', 'professional_id', 'account_id',
                             'invited_email')
       AND c.table_name <> ALL (v_covered);

    SELECT string_agg(DISTINCT child.relname, ', ')
      INTO v_children
      FROM pg_constraint con
      JOIN pg_class parent ON parent.oid = con.confrelid
      JOIN pg_class child ON child.oid = con.conrelid
      JOIN pg_namespace pn ON pn.oid = parent.relnamespace
      JOIN pg_namespace cn ON cn.oid = child.relnamespace
     WHERE con.contype = 'f'
       AND pn.nspname = 'public'
       AND cn.nspname = 'public'
       AND child.relkind IN ('r', 'p')
       AND parent.relname = ANY (v_covered)
       AND child.relname <> ALL (v_covered);

    IF v_missing IS NOT NULL OR v_children IS NOT NULL THEN
        RAISE EXCEPTION 'lgpd_purge_user: revisar cobertura do schema (colunas de dono: %; filhas de tabela coberta: %)',
            coalesce(v_missing, '-'), coalesce(v_children, '-');
    END IF;

    CREATE TEMP TABLE IF NOT EXISTS _lgpd_purge_counts (
        tabela text PRIMARY KEY,
        excluidos bigint NOT NULL
    ) ON COMMIT DROP;
    TRUNCATE _lgpd_purge_counts;

    DELETE FROM training_plan_phase_workouts
     WHERE phase_id IN (
         SELECT p.id FROM training_plan_phases p
          WHERE p.plan_id IN (
              SELECT id FROM training_plans
               WHERE student_id = p_user_id OR author_id = p_user_id
          )
     )
        OR workout_id IN (
         SELECT id FROM workouts
          WHERE student_id = p_user_id OR author_id = p_user_id
     );
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('training_plan_phase_workouts', v_count);

    DELETE FROM training_plan_phases
     WHERE plan_id IN (
         SELECT id FROM training_plans
          WHERE student_id = p_user_id OR author_id = p_user_id
     );
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('training_plan_phases', v_count);

    DELETE FROM training_plans
     WHERE student_id = p_user_id OR author_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('training_plans', v_count);

    DELETE FROM exercise_workouts
     WHERE workout_id IN (
         SELECT id FROM workouts
          WHERE student_id = p_user_id OR author_id = p_user_id
     );
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('exercise_workouts', v_count);

    DELETE FROM meal_foods
     WHERE meal_id IN (
         SELECT id FROM meals
          WHERE student_id = p_user_id OR author_id = p_user_id
     );
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('meal_foods', v_count);

    DELETE FROM workouts
     WHERE student_id = p_user_id OR author_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('workouts', v_count);

    DELETE FROM meals
     WHERE student_id = p_user_id OR author_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('meals', v_count);

    -- Biblioteca de modelos do profissional: filhos primeiro, depois os modelos.
    DELETE FROM workout_template_exercises
     WHERE template_id IN (
         SELECT id FROM workout_templates WHERE author_id = p_user_id
     );
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('workout_template_exercises', v_count);

    DELETE FROM workout_templates
     WHERE author_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('workout_templates', v_count);

    DELETE FROM meal_template_foods
     WHERE template_id IN (
         SELECT id FROM meal_templates WHERE author_id = p_user_id
     );
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('meal_template_foods', v_count);

    DELETE FROM meal_templates
     WHERE author_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('meal_templates', v_count);

    -- Só a biblioteca pessoal sai; o catálogo global (author_id nulo) permanece.
    DELETE FROM foods WHERE author_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('foods', v_count);

    DELETE FROM user_configs WHERE user_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('user_configs', v_count);

    DELETE FROM histories WHERE user_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('histories', v_count);

    DELETE FROM strava_activities WHERE user_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('strava_activities', v_count);

    DELETE FROM strava_oauth_states WHERE user_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('strava_oauth_states', v_count);

    DELETE FROM strava_connections WHERE user_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('strava_connections', v_count);

    DELETE FROM load_changes
     WHERE student_id = p_user_id OR author_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('load_changes', v_count);

    DELETE FROM workout_logs
     WHERE student_id = p_user_id OR author_id = p_user_id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('workout_logs', v_count);

    DELETE FROM student_professionals
     WHERE student_id = p_user_id
        OR professional_id = p_user_id
        OR (p_email IS NOT NULL AND lower(invited_email) = lower(p_email));
    GET DIAGNOSTICS v_count = ROW_COUNT;
    INSERT INTO _lgpd_purge_counts VALUES ('student_professionals', v_count);

    RETURN QUERY SELECT c.tabela, c.excluidos FROM _lgpd_purge_counts c ORDER BY c.tabela;
END;
$fn$;
