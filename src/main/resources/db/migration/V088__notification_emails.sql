-- A member without a row gets no notification emails.
CREATE TABLE notification_email_setting (
    member_id UUID NOT NULL,
    sightings BOOLEAN NOT NULL,
    comments BOOLEAN NOT NULL,
    applications BOOLEAN NOT NULL,
    unsubscribe_token VARCHAR(64) NOT NULL,
    CONSTRAINT notification_email_setting_pk PRIMARY KEY (member_id),
    CONSTRAINT notification_email_setting_member_fk FOREIGN KEY (member_id)
        REFERENCES member_account (id),
    CONSTRAINT notification_email_setting_token_uk UNIQUE (unsubscribe_token)
);

-- Keeps a repeated event from sending twice and counts the emails of the last day.
CREATE TABLE notification_email_sent (
    event_id UUID NOT NULL,
    member_id UUID NOT NULL,
    kind VARCHAR(20) NOT NULL,
    sent_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT notification_email_sent_pk PRIMARY KEY (event_id),
    CONSTRAINT notification_email_sent_member_fk FOREIGN KEY (member_id)
        REFERENCES member_account (id)
);

CREATE INDEX notification_email_sent_at_ix ON notification_email_sent (sent_at);
