package com.townpet.marketplace;

import com.townpet.common.DeletableTable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class MarketplaceModeration extends DeletableTable {
  MarketplaceModeration(JdbcTemplate jdbc) {
    super(jdbc, "MARKETPLACE", "market_listing", "owner_member_id", "title", "description");
  }

  @Override
  protected String publicCondition() {
    return "status IN ('AVAILABLE', 'RESERVED')";
  }
}
