CREATE OR REPLACE FUNCTION lgpd_purge_user(p_user_id uuid) RETURNS void AS $$
DECLARE
    v_covered text[] := ARRAY['users', 'payments'];
BEGIN
    DELETE FROM users WHERE column_name IN ('user_id', 'owner_id');
END;
$$ LANGUAGE plpgsql;