package com.townpet.marketplace;

import com.townpet.common.DeletableTable;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class MarketplaceModeration extends DeletableTable {
  private final JdbcTemplate jdbc;

  MarketplaceModeration(JdbcTemplate jdbc) {
    super(jdbc, "MARKETPLACE", "market_listing", "owner_member_id", "title", "description");
    this.jdbc = jdbc;
  }

  @Override
  protected String publicCondition() {
    return "status IN ('AVAILABLE', 'RESERVED')";
  }

  @Override
  public Set<UUID> involvedMembers(UUID id) {
    return Set.copyOf(
        jdbc.queryForList(
            "SELECT buyer_member_id FROM market_listing"
                + " WHERE id = ? AND status = 'RESERVED' AND buyer_member_id IS NOT NULL",
            UUID.class,
            id));
  }
}
