CREATE OR REPLACE FUNCTION lgpd_purge_user(p_user_id uuid) RETURNS void AS $$
DECLARE
    v_covered := ARRAY['USERS', 'Payments'];
BEGIN
    DELETE FROM users WHERE column_name IN ('USER_ID');
END;
$$ LANGUAGE plpgsql;