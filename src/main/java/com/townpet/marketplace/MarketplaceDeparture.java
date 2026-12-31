package com.townpet.marketplace;

import com.townpet.member.api.MemberDeparture;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** A listing still on sale keeps the member from leaving. */
@Component
class MarketplaceDeparture implements MemberDeparture {
  private final JdbcTemplate jdbc;

  MarketplaceDeparture(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<OpenActivity> openActivities(UUID memberId) {
    return jdbc.query(
        "SELECT id, title FROM market_listing WHERE hidden_at IS NULL AND owner_member_id = ?"
            + " AND status IN ('AVAILABLE', 'RESERVED') ORDER BY created_at, id",
        (row, number) ->
            new OpenActivity(Kind.MARKETPLACE_LISTING, row.getObject("id", UUID.class), row.getString("title")),
        memberId);
  }

  /** The listing stays reserved, but for nobody: the seller can offer it again. */
  @Override
  public void onDeparture(UUID memberId) {
    jdbc.update(
        "UPDATE market_listing SET buyer_member_id = NULL WHERE buyer_member_id = ?", memberId);
  }
}
