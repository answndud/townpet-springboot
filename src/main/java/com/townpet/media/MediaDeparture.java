package com.townpet.media;

import com.townpet.member.api.MemberDeparture;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Deletes files the member uploaded but never attached. Pictures in posts stay with the post. */
@Component
class MediaDeparture implements MemberDeparture {
  private final UploadAssetRepository assets;
  private final ObjectStoragePort storage;

  MediaDeparture(UploadAssetRepository assets, ObjectStoragePort storage) {
    this.assets = assets;
    this.storage = storage;
  }

  @Override
  public void onDeparture(UUID memberId) {
    List<UploadAssetEntity> unattached =
        assets.findByOwnerMemberIdAndStatusNot(memberId, MediaAssetStatus.ATTACHED);
    unattached.forEach(asset -> asset.files().forEach(storage::delete));
    assets.deleteAll(unattached);
  }
}
