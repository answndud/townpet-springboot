-- A page that broke in a visitor's browser. Neither who saw it nor what they wrote is kept.
CREATE TABLE client_error (
    id UUID NOT NULL,
    name VARCHAR(60) NOT NULL,
    route VARCHAR(200) NOT NULL,
    place VARCHAR(160),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT client_error_pk PRIMARY KEY (id)
);
CREATE INDEX client_error_created_at_idx ON client_error (created_at);
