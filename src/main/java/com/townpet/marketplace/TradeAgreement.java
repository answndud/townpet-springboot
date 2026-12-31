package com.townpet.marketplace;

import com.townpet.relationship.api.ContactAgreement;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** A listing that its seller reserved for a member, by the id of the listing. */
@Component
class TradeAgreement implements ContactAgreement {
  private final JdbcTemplate jdbc;

  TradeAgreement(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Kind kind() {
    return Kind.MARKETPLACE;
  }

  @Override
  public Optional<Parties> find(UUID id) {
    return jdbc
        .query(
            "SELECT owner_member_id AS owner_id, buyer_member_id AS partner_id, title, id AS post_id"
                + " FROM market_listing WHERE id = ? AND status = 'RESERVED'"
                + " AND buyer_member_id IS NOT NULL AND hidden_at IS NULL",
            (row, index) ->
                new Parties(
                    row.getObject("owner_id", UUID.class),
                    row.getObject("partner_id", UUID.class),
                    row.getString("title"),
                    "/marketplace/" + row.getObject("post_id", UUID.class)),
            id)
        .stream()
        .findFirst();
  }
}
