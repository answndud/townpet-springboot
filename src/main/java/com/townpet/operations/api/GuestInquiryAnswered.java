package com.townpet.operations.api;

import java.util.UUID;

/** Holds no address, because events are stored. */
public record GuestInquiryAnswered(UUID inquiryId) {}
