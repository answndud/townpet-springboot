CREATE TABLE notice (
    id UUID NOT NULL,
    title VARCHAR(120) NOT NULL,
    body VARCHAR(10000) NOT NULL,
    pinned BOOLEAN NOT NULL,
    published BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL REFERENCES member_account (id),
    CONSTRAINT notice_pk PRIMARY KEY (id)
);

CREATE INDEX notice_created_ix ON notice (created_at DESC, id DESC);
