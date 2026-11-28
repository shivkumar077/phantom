-- PHANTOM Digital Twin Hardening (Milestone 8.1.1)
-- Enforces database-level immutability for finalized topology snapshots and their child
-- projections, plus stricter non-blank and JSONB object-type check constraints.

ALTER TABLE topologies
    ADD CONSTRAINT chk_topologies_name_non_blank CHECK (length(btrim(name)) > 0);

ALTER TABLE topology_nodes
    ADD CONSTRAINT chk_topology_nodes_ext_id_non_blank CHECK (length(btrim(external_resource_id)) > 0),
    ADD CONSTRAINT chk_topology_nodes_display_name_non_blank CHECK (length(btrim(display_name)) > 0),
    ADD CONSTRAINT chk_topology_nodes_metadata_object CHECK (jsonb_typeof(metadata_json) = 'object'),
    ADD CONSTRAINT chk_topology_nodes_labels_object CHECK (jsonb_typeof(labels_json) = 'object');

ALTER TABLE topology_edges
    ADD CONSTRAINT chk_topology_edges_metadata_object CHECK (jsonb_typeof(metadata_json) = 'object');

ALTER TABLE topology_snapshots
    ADD CONSTRAINT chk_topology_snapshots_summary_object CHECK (jsonb_typeof(summary_metadata_json) = 'object'),
    ADD CONSTRAINT chk_topology_snapshots_finalized_at
        CHECK (snapshot_status <> 'FINALIZED' OR finalized_at IS NOT NULL);

ALTER TABLE topology_observations
    ADD CONSTRAINT chk_topology_observations_resource_non_blank CHECK (length(btrim(resource_identifier)) > 0),
    ADD CONSTRAINT chk_topology_observations_metadata_object CHECK (jsonb_typeof(metadata_json) = 'object');

-- Prevent any UPDATE or DELETE on FINALIZED topology_snapshots rows.
CREATE OR REPLACE FUNCTION prevent_finalized_topology_snapshot_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.snapshot_status = 'FINALIZED' THEN
        RAISE EXCEPTION 'Topology snapshot % is FINALIZED and immutable', OLD.id
            USING ERRCODE = 'check_violation';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_topology_snapshots_immutable
    BEFORE UPDATE OR DELETE ON topology_snapshots
    FOR EACH ROW
    EXECUTE FUNCTION prevent_finalized_topology_snapshot_mutation();

-- Prevent INSERT, UPDATE, or DELETE on child snapshot_nodes / snapshot_edges
-- when the parent topology_snapshot is FINALIZED.
CREATE OR REPLACE FUNCTION prevent_finalized_snapshot_child_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    target_snapshot_id UUID;
    parent_status VARCHAR(32);
BEGIN
    target_snapshot_id := COALESCE(NEW.snapshot_id, OLD.snapshot_id);
    SELECT snapshot_status INTO parent_status
    FROM topology_snapshots
    WHERE id = target_snapshot_id;

    IF parent_status = 'FINALIZED' THEN
        RAISE EXCEPTION 'Cannot mutate child records of FINALIZED topology snapshot %', target_snapshot_id
            USING ERRCODE = 'check_violation';
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_topology_snapshot_nodes_immutable
    BEFORE INSERT OR UPDATE OR DELETE ON topology_snapshot_nodes
    FOR EACH ROW
    EXECUTE FUNCTION prevent_finalized_snapshot_child_mutation();

CREATE TRIGGER trg_topology_snapshot_edges_immutable
    BEFORE INSERT OR UPDATE OR DELETE ON topology_snapshot_edges
    FOR EACH ROW
    EXECUTE FUNCTION prevent_finalized_snapshot_child_mutation();
