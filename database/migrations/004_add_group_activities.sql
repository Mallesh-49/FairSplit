USE fairsplit;

CREATE TABLE group_activities (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    group_id BIGINT UNSIGNED NOT NULL,
    actor_user_id BIGINT UNSIGNED NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    summary VARCHAR(500) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_group_activities_group_created (group_id, created_at, id),
    CONSTRAINT fk_group_activities_group
        FOREIGN KEY (group_id) REFERENCES expense_groups (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_group_activities_actor
        FOREIGN KEY (actor_user_id) REFERENCES users (id)
        ON DELETE RESTRICT
) ENGINE = InnoDB;
