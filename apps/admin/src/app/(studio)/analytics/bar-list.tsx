import { Card } from "@/components/kit";

export type Chart = {
  key: string;
  title: string;
  definition: string;
  unit: "count" | "percent" | "money";
  points: { label: string; value: number; shown: string }[];
};

/**
 * One series as horizontal bars in one colour. It is a table too: every row has its label and value
 * in text, so nothing depends on seeing the bar.
 */
export function BarList({ chart }: { chart: Chart }) {
  const most = chart.unit === "percent" ? 100 : Math.max(1, ...chart.points.map((p) => p.value));
  return (
    <Card className="p-4">
      <h2 className="font-semibold">{chart.title}</h2>
      <p className="text-ink-muted mb-3 text-xs">{chart.definition}</p>
      {chart.points.length === 0 ? (
        <p className="text-ink-muted text-sm">No data yet.</p>
      ) : (
        <table className="w-full text-sm">
          <caption className="sr-only">{chart.title}</caption>
          <tbody>
            {chart.points.map((p) => (
              <tr key={p.label} title={`${p.label}: ${p.shown}`} className="hover:bg-black/[0.04]">
                <th
                  scope="row"
                  className="text-ink-muted w-1/4 py-1 pr-2 text-left text-xs font-normal"
                >
                  {p.label}
                </th>
                <td className="border-l border-black/15 py-1">
                  <div
                    aria-hidden
                    className="bg-primary h-2.5 rounded-r"
                    style={{
                      width: `${(Math.max(0, p.value) / most) * 100}%`,
                      minWidth: p.value > 0 ? 2 : 0,
                    }}
                  />
                </td>
                <td className="w-px py-1 pl-2 text-right text-xs whitespace-nowrap tabular-nums">
                  {p.shown}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </Card>
  );
}
