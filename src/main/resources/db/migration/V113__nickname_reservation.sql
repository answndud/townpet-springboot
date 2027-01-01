-- A sign-up with the address of a member creates nothing, so its nickname stayed free, while the
-- same sign-up with an unknown address took it. A second attempt could tell the two apart. The
-- nickname is now kept in both cases, one per account like the account it stands for.
CREATE TABLE nickname_reservation (
    member_id UUID NOT NULL,
    nickname VARCHAR(40) NOT NULL,
    reserved_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT nickname_reservation_pk PRIMARY KEY (member_id),
    CONSTRAINT nickname_reservation_member_fk FOREIGN KEY (member_id)
        REFERENCES member_account (id) ON DELETE CASCADE
);
CREATE INDEX nickname_reservation_nickname_ix ON nickname_reservation (lower(nickname));
