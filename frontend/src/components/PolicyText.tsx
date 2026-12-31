/** Shows a stored policy: "## " starts a heading, "- " a list item, and an empty line a new paragraph. */
export default function PolicyText({ body }: { body: string }) {
  return (
    <div className="policy-text">
      {body.split(/\n\s*\n/).map((block, index) => {
        const lines = block.trim().split("\n").map((line) => line.trim());
        if (lines[0].startsWith("## ")) return <h2 key={index}>{lines.join(" ").slice(3)}</h2>;
        if (lines.every((line) => line.startsWith("- "))) return <ul key={index}>{lines.map((line) => <li key={line}>{line.slice(2)}</li>)}</ul>;
        return <p key={index}>{lines.join("\n")}</p>;
      })}
    </div>
  );
}
