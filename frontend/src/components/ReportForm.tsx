import { type FormEvent, type ReactNode, useState } from "react";
import { ApiError, trustApi, type ContentKind, type TrustReportReason } from "../api/client";

interface ReportFormProps {
  heading: ReactNode;
  targetType: "PUBLICATION" | "COMMENT" | "MEMBER" | ContentKind;
  targetId: string;
  targetName: string;
  onMessage: (message: string, accepted: boolean) => void;
  onClose: () => void;
}

export function ReportForm({ heading, targetType, targetId, targetName, onMessage, onClose }: ReportFormProps) {
  const [reason, setReason] = useState<TrustReportReason>("OTHER");
  const [detail, setDetail] = useState("");

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    try {
      await trustApi.report({ targetType, targetId, reason, detail: detail.trim() || undefined });
      onMessage(targetType === "COMMENT" ? "댓글 신고를 접수했습니다." : "신고를 접수했습니다. 운영자가 확인합니다.", true);
      onClose();
    } catch (requestError) {
      const duplicate = requestError instanceof ApiError && requestError.status === 409;
      const tooMany = requestError instanceof ApiError && requestError.status === 429;
      if (tooMany) onMessage("신고를 너무 많이 보냈습니다. 잠시 후 다시 시도해 주세요.", false);
      else if (duplicate) onMessage(`이미 신고한 ${targetName}입니다.`, false);
      else onMessage(targetType === "COMMENT" ? "댓글 신고를 접수하지 못했습니다." : "신고를 접수하지 못했습니다.", false);
    }
  }

  return (
    <form className="form-box board-form" onSubmit={submit}>
      {heading}
      <label>사유<select value={reason} onChange={(event) => setReason(event.target.value as TrustReportReason)}><option value="SPAM">스팸·홍보</option><option value="ABUSE">욕설·괴롭힘</option><option value="PRIVACY">개인정보 노출</option><option value="ILLEGAL">불법·위험 정보</option><option value="OTHER">기타</option></select></label>
      <label>상세 설명<textarea maxLength={1000} value={detail} onChange={(event) => setDetail(event.target.value)} /></label>
      <div className="post-actions post-actions-start"><button className="button button-primary" type="submit">신고 접수</button><button className="button button-soft" type="button" onClick={onClose}>취소</button></div>
    </form>
  );
}
