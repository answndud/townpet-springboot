/** Put it before the title of a post that nobody will answer. */
export default function ExampleMark({ shown }: { shown: boolean }) {
  return shown ? <><span className="example-mark">예시</span>{" "}</> : null;
}

export const EXAMPLE_NOTICE = "예시로 올린 글이라 신청을 받지 않습니다.";
