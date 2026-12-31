-- One row for each mail of any kind, so that operators see the daily limit and failures.
CREATE TABLE mail_delivery (
    id UUID NOT NULL,
    delivered BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT mail_delivery_pk PRIMARY KEY (id)
);

CREATE INDEX mail_delivery_created_at_ix ON mail_delivery (created_at);
