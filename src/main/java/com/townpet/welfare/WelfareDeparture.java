package com.townpet.welfare;

import com.townpet.member.api.MemberDeparture;
import com.townpet.notification.api.NotificationEvent;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Members cannot close adoption or volunteer posts themselves, so leaving closes them. */
@Component
class WelfareDeparture implements MemberDeparture {
  private final JdbcTemplate jdbc;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  WelfareDeparture(JdbcTemplate jdbc, Clock clock, ApplicationEventPublisher events) {
    this.events = events;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Override
  public void onDeparture(UUID memberId) {
    Timestamp now = Timestamp.from(Instant.now(clock));
    jdbc.update(
        "UPDATE adoption_listing SET status = 'CLOSED', updated_at = ?, version = version + 1"
            + " WHERE publisher_member_id = ? AND status IN ('OPEN', 'RESERVED')",
        now,
        memberId);
    List<NotificationEvent> notices =
        jdbc.query(
            "SELECT a.applicant_member_id, o.id FROM volunteer_application a"
                + " JOIN volunteer_opportunity o ON o.id = a.opportunity_id"
                + " WHERE o.publisher_member_id = ? AND o.status IN ('OPEN', 'FULL')"
                + " AND o.starts_at > ? AND o.hidden_at IS NULL AND a.status IN ('PENDING', 'ACCEPTED')",
            (row, index) ->
                VolunteerService.closed(
                    row.getObject("applicant_member_id", UUID.class),
                    memberId,
                    row.getObject("id", UUID.class)),
            memberId,
            now);
    notices.forEach(events::publishEvent);
    jdbc.update(
        "UPDATE volunteer_opportunity SET status = 'CLOSED', updated_at = ?, version = version + 1"
            + " WHERE publisher_member_id = ? AND status IN ('OPEN', 'FULL')",
        now,
        memberId);
    // Gives back the places taken on activities that have not started.
    jdbc.update(
        "UPDATE volunteer_opportunity o SET status = 'OPEN', updated_at = ?, version = version + 1"
            + " WHERE o.status = 'FULL' AND o.starts_at > ? AND EXISTS (SELECT 1"
            + " FROM volunteer_application a WHERE a.opportunity_id = o.id"
            + " AND a.applicant_member_id = ? AND a.status IN ('PENDING', 'ACCEPTED'))",
        now,
        now,
        memberId);
    jdbc.update(
        "DELETE FROM volunteer_application a USING volunteer_opportunity o"
            + " WHERE o.id = a.opportunity_id AND a.applicant_member_id = ? AND o.starts_at > ?",
        memberId,
        now);
  }
}
