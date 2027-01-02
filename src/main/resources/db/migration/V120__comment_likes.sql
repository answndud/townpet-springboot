-- Members can like a comment once. Hidden comments keep their likes; removed ones take them along.
CREATE TABLE engagement_comment_like (
    comment_id UUID NOT NULL,
    member_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT engagement_comment_like_pk PRIMARY KEY (comment_id, member_id),
    CONSTRAINT engagement_comment_like_comment_fk FOREIGN KEY (comment_id)
        REFERENCES engagement_comment (id) ON DELETE CASCADE,
    CONSTRAINT engagement_comment_like_member_fk FOREIGN KEY (member_id)
        REFERENCES member_account (id) ON DELETE CASCADE
);

CREATE INDEX engagement_comment_like_member_ix ON engagement_comment_like (member_id);
