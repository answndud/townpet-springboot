package com.townpet.operations;

import com.townpet.common.MaintenanceMode;
import com.townpet.media.api.MediaOperations;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes what members began to upload and did not finish, so that it cannot fill the storage. */
@Component
class UnfinishedUploadCleanup {
  private static final Logger log = LoggerFactory.getLogger(UnfinishedUploadCleanup.class);

  private final MediaOperations media;
  private final MaintenanceMode maintenance;
  private final Clock clock;

  UnfinishedUploadCleanup(MediaOperations media, MaintenanceMode maintenance, Clock clock) {
    this.media = media;
    this.maintenance = maintenance;
    this.clock = clock;
  }

  @Scheduled(
      initialDelayString = "${townpet.media.unfinished-upload-cleanup:PT1M}",
      fixedDelayString = "${townpet.media.unfinished-upload-cleanup:PT1M}")
  void deleteUnfinished() {
    // A backup copies the database and the files one after the other, so nothing may go in between.
    if (!maintenance.tryEnterWrite()) return;
    try {
      int deleted = media.deleteUnfinishedUploads(Instant.now(clock));
      if (deleted > 0) {
        log.info(
            "event=scheduled_job job=unfinished_upload_cleanup outcome=success deleted={}",
            deleted);
      }
    } finally {
      maintenance.leaveWrite();
    }
  }
}
