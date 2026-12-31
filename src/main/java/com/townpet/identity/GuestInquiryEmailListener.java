package com.townpet.identity;

import com.townpet.operations.api.GuestInquiryAnswered;
import com.townpet.operations.api.GuestInquiryReplies;
import com.townpet.operations.api.GuestInquiryReplies.Reply;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Mails the answer of an operator to a guest, who has no list of inquiries to read it on. */
@Component
@Profile("production | smtp-local")
@ConditionalOnProperty(name = "townpet.email.enabled", havingValue = "true")
class GuestInquiryEmailListener {
  private static final Logger log = LoggerFactory.getLogger(GuestInquiryEmailListener.class);
  private static final DateTimeFormatter KOREAN_DATE =
      DateTimeFormatter.ofPattern("yyyy년 M월 d일").withZone(ZoneId.of("Asia/Seoul"));

  private final JavaMailSender mailSender;
  private final TownpetEmailProperties properties;
  private final GuestInquiryReplies replies;
  private final MailDeliveryLog deliveries;

  GuestInquiryEmailListener(
      JavaMailSender mailSender,
      TownpetEmailProperties properties,
      GuestInquiryReplies replies,
      MailDeliveryLog deliveries) {
    this.mailSender = mailSender;
    this.properties = properties;
    this.replies = replies;
    this.deliveries = deliveries;
  }

  @ApplicationModuleListener
  void send(GuestInquiryAnswered event) {
    Reply reply = replies.findWaiting(event.inquiryId()).orElse(null);
    if (reply == null) return;
    try {
      mailSender.send(message(reply));
      replies.sent(event.inquiryId());
      deliveries.record(true);
      log.info("event=guest_inquiry_email outcome=success");
    } catch (MailException exception) {
      replies.failed(event.inquiryId());
      deliveries.record(false);
      // The exception text can hold the address.
      log.warn(
          "event=guest_inquiry_email outcome=failure error={}",
          exception.getClass().getSimpleName());
    }
  }

  /** Leaves out what the guest wrote: anyone can enter the address of someone else. */
  private SimpleMailMessage message(Reply reply) {
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(properties.from());
    message.setTo(reply.email());
    message.setSubject("[TownPet] 문의하신 내용에 답변드립니다");
    message.setText(
        KOREAN_DATE.format(reply.askedAt())
            + "에 TownPet에 보내신 문의의 답변입니다.\n\n"
            + reply.answer()
            + "\n\n이 메일에는 답장할 수 없습니다. 더 물어보려면 아래에서 새로 문의해 주세요.\n"
            + properties.publicBaseUrl().resolve("/contact")
            + "\n\n문의한 적이 없다면 이 메일을 무시하세요. 적힌 이메일 주소는 이 답변을 보낸 뒤 지웁니다.");
    return message;
  }
}
