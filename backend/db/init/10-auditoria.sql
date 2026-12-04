-- SIGEP · Auditoria de accesos a datos de salud (rama test/seguridad-y-pruebas)
-- Idempotente: se puede aplicar sobre una BD existente sin borrar el volumen.

CREATE INDEX IF NOT EXISTS idx_auditoria_entidad ON auditoria_accesos (entidad, entidad_id);
CREATE INDEX IF NOT EXISTS idx_auditoria_fecha ON auditoria_accesos (ocurrido_en);

-- La traza es solo de agregado: no se borra ni se corrige. Unica excepcion: cuando se
-- elimina un usuario, la FK (ON DELETE SET NULL) deja usuario_id en NULL y nada mas cambia.
CREATE OR REPLACE FUNCTION proteger_auditoria() RETURNS trigger AS $$
BEGIN
    IF TG_OP IN ('DELETE', 'TRUNCATE') THEN
        RAISE EXCEPTION 'auditoria_accesos es de solo agregado: no se pueden borrar registros';
    END IF;
    IF NEW.usuario_id IS NULL
       AND NEW.id = OLD.id AND NEW.accion = OLD.accion AND NEW.entidad = OLD.entidad
       AND NEW.entidad_id IS NOT DISTINCT FROM OLD.entidad_id
       AND NEW.ip IS NOT DISTINCT FROM OLD.ip AND NEW.ocurrido_en = OLD.ocurrido_en THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'auditoria_accesos es de solo agregado: no se pueden modificar registros';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_proteger_auditoria ON auditoria_accesos;
CREATE TRIGGER trg_proteger_auditoria
    BEFORE UPDATE OR DELETE ON auditoria_accesos
    FOR EACH ROW EXECUTE FUNCTION proteger_auditoria();

DROP TRIGGER IF EXISTS trg_proteger_auditoria_vaciado ON auditoria_accesos;
CREATE TRIGGER trg_proteger_auditoria_vaciado
    BEFORE TRUNCATE ON auditoria_accesos
    FOR EACH STATEMENT EXECUTE FUNCTION proteger_auditoria();

-- Limite honesto: quien sea DUENO de la tabla o superusuario puede desactivar estos triggers.
-- La proteccion real exige que la app se conecte con un rol sin ese privilegio (ver docs/seguridad.md).
