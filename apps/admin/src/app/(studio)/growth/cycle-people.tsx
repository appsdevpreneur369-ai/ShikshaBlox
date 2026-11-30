"use client";

import { useCallback, useEffect, useState } from "react";
import { ArrowLeft } from "lucide-react";
import { Badge, Btn, Card, Empty, Field, Loading, inputCls, useAction } from "@/components/kit";
import { sb } from "@/lib/studio";
import { AppraisalSheet } from "./appraisal-sheet";
import { STAGE_LABEL, type Appraisal, type Cycle, type Row } from "./types";

type Person = { userId: string; name: string };
type Staff = { id: string; name: string; designation?: string | null };

export function CyclePeople({
  cycle,
  onChanged,
  onEdit,
}: {
  cycle: Cycle;
  onChanged: () => Promise<void>;
  onEdit: () => void;
}) {
  const [rows, setRows] = useState<Row[] | null>(null);
  const [people, setPeople] = useState<Person[]>([]);
  const [staff, setStaff] = useState<Staff[]>([]);
  const [adding, setAdding] = useState(false);
  const [chosen, setChosen] = useState<string[]>([]);
  const [reviewer, setReviewer] = useState("");
  const [peersFor, setPeersFor] = useState<string | null>(null);
  const [peers, setPeers] = useState<string[]>([]);
  const [sheet, setSheet] = useState<Appraisal | null>(null);
  const [confirmName, setConfirmName] = useState("");
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    setRows((await run("people", () => sb<Row[]>(`growth/cycles/${cycle.id}/people`))) ?? []);
  }, [cycle.id, run]);
  useEffect(() => {
    const t = setTimeout(() => {
      void load();
      void run("panel", () => sb<Person[]>("growth/reviewers")).then((r) => setPeople(r ?? []));
      void run("staff", () => sb<Staff[]>("growth/staff")).then((r) => setStaff(r ?? []));
    }, 0);
    return () => clearTimeout(t);
  }, [load, run]);
  const change = async (key: string, path: string, body: unknown, ok: string, method = "POST") => {
    const r = await run(key, () => sb<Row[]>(path, { method, body }), ok);
    if (r) {
      setRows(r);
      await onChanged();
    }
    return !!r;
  };
  const status = async (to: string, ok: string) => {
    const r = await run(
      "status",
      () => sb(`growth/cycles/${cycle.id}/status`, { body: { status: to } }),
      ok,
    );
    if (r !== undefined) await onChanged();
  };

  if (sheet)
    return (
      <div className="space-y-4">
        <Btn size="sm" variant="ghost" onClick={() => setSheet(null)}>
          <ArrowLeft className="size-4" aria-hidden /> People in this cycle
        </Btn>
        <AppraisalSheet a={sheet} mode="office" />
      </div>
    );
  if (!rows) return <Loading />;
  const waiting = staff.filter((s) => !rows.some((r) => r.staffId === s.id));

  return (
    <div className="space-y-4">
      <Card className="space-y-3">
        <h2 className="text-xl font-bold">{cycle.name}</h2>
        <p className="text-ink-muted text-sm">
          {cycle.criteria.map((c) => `${c.name} ${c.weight}`).join(" · ")}
        </p>
        <div className="flex flex-wrap gap-2">
          {cycle.status !== "CLOSED" && (
            <Btn size="sm" onClick={() => setAdding(!adding)}>
              Add people
            </Btn>
          )}
          <Btn size="sm" variant="ghost" onClick={onEdit}>
            Edit cycle
          </Btn>
          {cycle.status !== "OPEN" && (
            <Btn
              size="sm"
              variant="success"
              busy={busy === "status"}
              onClick={() => void status("OPEN", "Cycle opened")}
            >
              Open cycle
            </Btn>
          )}
          {cycle.status === "OPEN" && (
            <Btn size="sm" onClick={() => void status("CLOSED", "Cycle closed")}>
              Close cycle
            </Btn>
          )}
          {cycle.status === "DRAFT" && (
            <Btn
              size="sm"
              variant="danger"
              onClick={async () => {
                const ok = await run(
                  "delete",
                  async () => {
                    await sb(`growth/cycles/${cycle.id}`, { method: "DELETE" });
                    return true;
                  },
                  "Draft deleted",
                );
                if (ok) await onChanged();
              }}
            >
              Delete draft
            </Btn>
          )}
        </div>
      </Card>

      {cycle.status === "CLOSED" && (
        <Card className="flex flex-wrap items-end gap-2">
          <Field
            label="Delete this cycle and its appraisals"
            hint="School administrator only. Type the cycle's name."
          >
            <input
              className={inputCls}
              value={confirmName}
              onChange={(e) => setConfirmName(e.target.value)}
            />
          </Field>
          <Btn
            size="sm"
            variant="danger"
            disabled={confirmName.trim() !== cycle.name}
            onClick={async () => {
              const ok = await run(
                "delete",
                async () => {
                  await sb(
                    `growth/cycles/${cycle.id}?confirm=${encodeURIComponent(confirmName.trim())}`,
                    { method: "DELETE" },
                  );
                  return true;
                },
                "Cycle deleted",
              );
              if (ok) await onChanged();
            }}
          >
            Delete cycle
          </Btn>
        </Card>
      )}

      {adding && (
        <Card className="space-y-3">
          <fieldset className="flex flex-wrap gap-3 text-sm">
            <legend className="mb-1.5 font-medium">Who is appraised</legend>
            {waiting.length === 0 && <p>Everyone is already in this cycle.</p>}
            {waiting.map((s) => (
              <label key={s.id} className="flex items-center gap-1.5">
                <input
                  type="checkbox"
                  checked={chosen.includes(s.id)}
                  onChange={(e) =>
                    setChosen(
                      e.target.checked ? [...chosen, s.id] : chosen.filter((x) => x !== s.id),
                    )
                  }
                />
                {s.name}
              </label>
            ))}
          </fieldset>
          <div className="flex flex-wrap items-end gap-2">
            {waiting.length > 0 && (
              <Btn size="sm" variant="ghost" onClick={() => setChosen(waiting.map((s) => s.id))}>
                Choose everyone
              </Btn>
            )}
            <Field label="Reviewer for these people">
              <select
                className={inputCls}
                value={reviewer}
                onChange={(e) => setReviewer(e.target.value)}
              >
                <option value="">Choose later</option>
                {people.map((p) => (
                  <option key={p.userId} value={p.userId}>
                    {p.name}
                  </option>
                ))}
              </select>
            </Field>
            <Btn
              size="sm"
              variant="primary"
              disabled={chosen.length === 0}
              busy={busy === "add"}
              onClick={async () => {
                if (
                  await change(
                    "add",
                    `growth/cycles/${cycle.id}/people`,
                    { staffIds: chosen, reviewerId: reviewer || null },
                    "Added",
                  )
                ) {
                  setChosen([]);
                  setAdding(false);
                }
              }}
            >
              Add to cycle
            </Btn>
          </div>
        </Card>
      )}

      {rows.length === 0 ? (
        <Empty>Nobody has been added yet.</Empty>
      ) : (
        <ul className="space-y-3">
          {rows.map((r) => (
            <li key={r.id}>
              <Card className="space-y-2 p-4">
                <div className="flex flex-wrap items-start justify-between gap-2 text-sm">
                  <div>
                    <p className="font-semibold">{r.staffName}</p>
                    <p className="text-ink-muted text-xs">
                      {r.designation}
                      {r.overall != null ? ` · overall ${r.overall}` : ""}
                      {cycle.peerReviews ? ` · ${r.peersDone} of ${r.peers} peer(s) replied` : ""}
                    </p>
                  </div>
                  <Badge tone={r.stage === "SIGNED_OFF" ? "green" : "gray"}>
                    {STAGE_LABEL[r.stage]}
                  </Badge>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <select
                    aria-label={`Reviewer of ${r.staffName}`}
                    className={`${inputCls} w-auto! max-w-full`}
                    value={r.reviewerId ?? ""}
                    disabled={r.stage === "REVIEWED" || r.stage === "SIGNED_OFF"}
                    onChange={(e) =>
                      void change(
                        "reviewer",
                        `growth/appraisals/${r.id}/reviewer`,
                        { reviewerId: e.target.value || null },
                        "Reviewer saved",
                        "PUT",
                      )
                    }
                  >
                    <option value="">No reviewer</option>
                    {people.map((p) => (
                      <option key={p.userId} value={p.userId}>
                        {p.name}
                      </option>
                    ))}
                  </select>
                  <Btn
                    size="sm"
                    aria-label={`Open appraisal of ${r.staffName}`}
                    onClick={async () => {
                      const a = await run("open", () => sb<Appraisal>(`growth/appraisals/${r.id}`));
                      if (a) setSheet(a);
                    }}
                  >
                    Open
                  </Btn>
                  {cycle.peerReviews && (r.stage === "STARTED" || r.stage === "SELF_DONE") && (
                    <Btn
                      size="sm"
                      variant="ghost"
                      aria-label={`Choose peers for ${r.staffName}`}
                      onClick={() => {
                        setPeers([]);
                        setPeersFor(peersFor === r.id ? null : r.id);
                      }}
                    >
                      Ask peers
                    </Btn>
                  )}
                  {r.stage === "STARTED" && (
                    <Btn
                      size="sm"
                      variant="ghost"
                      aria-label={`Remove ${r.staffName}`}
                      onClick={() =>
                        void change(
                          "remove",
                          `growth/appraisals/${r.id}`,
                          undefined,
                          "Removed",
                          "DELETE",
                        )
                      }
                    >
                      Remove
                    </Btn>
                  )}
                </div>
                {peersFor === r.id && (
                  <div className="space-y-2 rounded-xl bg-black/[0.02] p-3">
                    <fieldset className="flex flex-wrap gap-3 text-sm">
                      <legend className="mb-1.5 font-medium">Peers (up to 6)</legend>
                      {people
                        .filter((p) => p.userId !== r.reviewerId && p.name !== r.staffName)
                        .map((p) => (
                          <label key={p.userId} className="flex items-center gap-1.5">
                            <input
                              type="checkbox"
                              checked={peers.includes(p.userId)}
                              onChange={(e) =>
                                setPeers(
                                  e.target.checked
                                    ? [...peers, p.userId]
                                    : peers.filter((x) => x !== p.userId),
                                )
                              }
                            />
                            {p.name}
                          </label>
                        ))}
                    </fieldset>
                    <p className="text-ink-muted text-xs">
                      Saving replaces earlier requests that have not been answered. The person sees
                      comments only when at least two peers have replied.
                    </p>
                    <Btn
                      size="sm"
                      variant="primary"
                      disabled={peers.length === 0}
                      onClick={async () => {
                        if (
                          await change(
                            "peers",
                            `growth/appraisals/${r.id}/peers`,
                            { userIds: peers },
                            "Peers asked",
                            "PUT",
                          )
                        )
                          setPeersFor(null);
                      }}
                    >
                      Save peers
                    </Btn>
                  </div>
                )}
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
