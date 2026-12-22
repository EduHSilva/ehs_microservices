CREATE OR REPLACE FUNCTION lgpd_purge_user(p_user_id uuid) RETURNS void AS $$
DECLARE
    v_covered text[] := ARRAY['users'];
BEGIN
    RETURN;
END;
$$ LANGUAGE plpgsql;