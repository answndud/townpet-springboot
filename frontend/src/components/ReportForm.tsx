import { ChoiceField, TextArea } from "./Fields";
import { type FormEvent, type ReactNode, useState } from "react";
import { ApiError, trustApi, type ContentKind, type TrustReportReason } from "../api/client";

const REASONS: Array<[TrustReportReason, string]> = [["SPAM", "스팸·홍보"], ["ABUSE", "욕설·괴롭힘"], ["PRIVACY", "개인정보 노출"], ["ILLEGAL", "불법·위험 정보"], ["OTHER", "기타"]];

interface ReportFormProps {
  heading: ReactNode;
  targetType: "PUBLICATION" | "COMMENT" | "MEMBER" | ContentKind;
  targetId: string;
  targetName: string;
  onMessage: (message: string, accepted: boolean) => void;
  onClose: () => void;
}

export function ReportForm({ heading, targetType, targetId, targetName, onMessage, onClose }: ReportFormProps) {
  const [reason, setReason] = useState<TrustReportReason | "">("");
  const [detail, setDetail] = useState("");

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!reason) return;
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
      <ChoiceField label="사유" options={REASONS} value={reason} onChange={setReason} />
      <label>상세 설명 (선택)<TextArea rows={3} maxLength={1000} value={detail} onChange={(event) => setDetail(event.target.value)} /></label>
      <div className="form-buttons"><button className="button button-soft" type="button" onClick={onClose}>취소</button><button className="button button-primary" type="submit">신고 접수</button></div>
    </form>
  );
}
