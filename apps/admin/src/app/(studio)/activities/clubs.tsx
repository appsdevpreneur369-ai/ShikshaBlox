"use client";

import { useState } from "react";
import { Badge, Btn, Card, Empty, Loading, useAction } from "@/components/kit";
import {
  options,
  PupilPicker,
  RecordForm,
  timeText,
  useLoad,
  type Colleague,
  type Values,
} from "@/components/forms";
import { sb } from "@/lib/studio";
import { RESULT, type Club, type Detail, type Fixture } from "./types";

const places = (c: Club) =>
  `${c.enrolled}${c.capacity ? ` of ${c.capacity}` : ""} members${c.waiting ? ` · ${c.waiting} waiting` : ""}`;

export function Clubs({ manager }: { manager: boolean }) {
  const [open, setOpen] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const { data: clubs, reload } = useLoad<Club[]>("activities/clubs");
  const { data: leaders } = useLoad<Colleague[]>(manager ? "activities/leaders" : null);
  const { run } = useAction();
  if (!clubs) return <Loading />;
  if (open)
    return (
      <ClubView
        id={open}
        manager={manager}
        leaders={leaders ?? []}
        onBack={() => {
          setOpen(null);
          reload();
        }}
      />
    );
  return (
    <div className="space-y-4">
      {manager &&
        (adding ? (
          <ClubForm
            leaders={leaders ?? []}
            onCancel={() => setAdding(false)}
            onSubmit={async (v) => {
              const r = await run(
                "add",
                () => sb<Detail>("activities/clubs", { body: v }),
                "Group added",
              );
              if (r) {
                setAdding(false);
                setOpen(r.club.id);
              }
            }}
          />
        ) : (
          <Btn variant="primary" onClick={() => setAdding(true)}>
            Add a club or team
          </Btn>
        ))}
      {clubs.length === 0 && <Empty>No clubs or teams yet.</Empty>}
      <ul className="grid gap-2 sm:grid-cols-2">
        {clubs.map((c) => (
          <li key={c.id}>
            <button type="button" className="w-full text-left" onClick={() => setOpen(c.id)}>
              <Card className="p-4">
                <p className="font-semibold">{c.name}</p>
                <p className="text-ink-muted text-xs">
                  {c.kind === "TEAM" ? "Team" : "Club"}
                  {c.leader ? ` · ${c.leader}` : ""}
                  {c.meets ? ` · ${c.meets}` : ""}
                </p>
                <p className="mt-1 text-sm">{places(c)}</p>
                <p className="mt-1 flex gap-1">
                  {!c.active && <Badge>Not running</Badge>}
                  {c.signupOpen && c.active && <Badge tone="green">Sign-up open</Badge>}
                  {c.mine && !manager && <Badge tone="blue">You lead this</Badge>}
                </p>
              </Card>
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}

function ClubForm({
  initial,
  leaders,
  onSubmit,
  onCancel,
}: {
  initial?: Club;
  leaders: Colleague[];
  onSubmit: (v: Values) => Promise<unknown>;
  onCancel: () => void;
}) {
  return (
    <RecordForm
      title={initial ? "Change this group" : "New club or team"}
      submit="Save group"
      initial={initial ?? { kind: "CLUB", active: true }}
      fields={[
        { name: "name", label: "Name", required: true, maxLength: 80 },
        {
          name: "kind",
          label: "Kind",
          type: "select",
          required: true,
          options: [
            ["CLUB", "Club"],
            ["TEAM", "Team"],
          ],
        },
        {
          name: "leaderUserId",
          label: "Led by",
          type: "select",
          options: leaders.map((l) => [l.id, l.name] as const),
        },
        { name: "capacity", label: "Places (empty for no limit)", type: "number" },
        { name: "meets", label: "Meets", maxLength: 120 },
        { name: "venue", label: "Venue", maxLength: 80 },
        { name: "description", label: "Description", type: "textarea", maxLength: 500 },
        { name: "signupOpen", label: "Parents can sign up on the portal", type: "checkbox" },
        { name: "active", label: "Running this year", type: "checkbox" },
      ]}
      onSubmit={onSubmit}
      onCancel={onCancel}
    />
  );
}

function ClubView({
  id,
  manager,
  leaders,
  onBack,
}: {
  id: string;
  manager: boolean;
  leaders: Colleague[];
  onBack: () => void;
}) {
  const { data: d, setData } = useLoad<Detail>(`activities/clubs/${id}`);
  const [editing, setEditing] = useState(false);
  const [fixture, setFixture] = useState<Fixture | "new" | null>(null);
  const [present, setPresent] = useState<string[] | null>(null);
  const { busy, run } = useAction();
  if (!d) return <Loading />;
  const c = d.club;
  const send = async (path: string, method: string, body: unknown, ok: string) => {
    const r = await run(path, () => sb<Detail>(path, { method, body }), ok);
    if (r) setData(r);
    return r !== undefined;
  };
  const here = present ?? d.members.filter((m) => m.presentToday === true).map((m) => m.studentId);
  const enrolled = d.members.filter((m) => m.status === "ENROLLED");
  return (
    <div className="space-y-4">
      <Btn size="sm" onClick={onBack}>
        ← All groups
      </Btn>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-xl font-semibold">{c.name}</h2>
          <p className="text-ink-muted text-sm">
            {places(c)}
            {c.venue ? ` · ${c.venue}` : ""}
          </p>
        </div>
        {manager && <Btn onClick={() => setEditing(true)}>Change</Btn>}
      </div>
      {editing && (
        <ClubForm
          initial={c}
          leaders={leaders}
          onCancel={() => setEditing(false)}
          onSubmit={async (v) => {
            if (await send(`activities/clubs/${id}`, "PUT", v, "Saved")) setEditing(false);
          }}
        />
      )}
      {c.mine && (
        <Card>
          <PupilPicker
            label="Add a student"
            onPick={(p) =>
              void send(
                `activities/clubs/${id}/members`,
                "POST",
                { studentId: p.id },
                "Student added",
              )
            }
          />
        </Card>
      )}
      {d.members.length === 0 ? (
        <Empty>No members yet.</Empty>
      ) : (
        <Card className="space-y-2">
          <h3 className="font-semibold">Members and today&apos;s attendance</h3>
          <ul className="divide-y divide-black/5">
            {d.members.map((m) => (
              <li key={m.studentId} className="flex flex-wrap items-center gap-3 py-2 text-sm">
                {c.mine && m.status === "ENROLLED" && (
                  <input
                    type="checkbox"
                    className="size-5"
                    aria-label={`${m.name} is present`}
                    checked={here.includes(m.studentId)}
                    onChange={(e) =>
                      setPresent(
                        e.target.checked
                          ? [...here, m.studentId]
                          : here.filter((x) => x !== m.studentId),
                      )
                    }
                  />
                )}
                <span className="min-w-32 flex-1">
                  <span className="font-medium">{m.name}</span>
                  <span className="text-ink-muted block text-xs">
                    {m.classLabel}
                    {m.sessions ? ` · came ${m.attended} of ${m.sessions}` : ""}
                    {m.byFamily ? " · signed up by family" : ""}
                  </span>
                </span>
                {m.status === "WAITING" && <Badge tone="amber">Waiting</Badge>}
                {c.mine && (
                  <Btn
                    size="sm"
                    aria-label={`Remove ${m.name}`}
                    onClick={() =>
                      void send(
                        `activities/clubs/${id}/members/${m.studentId}`,
                        "DELETE",
                        undefined,
                        "Removed",
                      )
                    }
                  >
                    Remove
                  </Btn>
                )}
              </li>
            ))}
          </ul>
          {c.mine && enrolled.length > 0 && (
            <div className="flex gap-2">
              <Btn size="sm" onClick={() => setPresent(enrolled.map((m) => m.studentId))}>
                All present
              </Btn>
              <Btn
                variant="primary"
                size="sm"
                busy={busy === `activities/clubs/${id}/attendance`}
                onClick={() =>
                  void send(
                    `activities/clubs/${id}/attendance`,
                    "POST",
                    { present: here },
                    "Attendance saved",
                  )
                }
              >
                Save attendance
              </Btn>
            </div>
          )}
        </Card>
      )}
      <section aria-labelledby="fix" className="space-y-2">
        <div className="flex items-center justify-between gap-2">
          <h3 id="fix" className="font-semibold">
            Fixtures and results
          </h3>
          {c.mine && !fixture && (
            <Btn size="sm" onClick={() => setFixture("new")}>
              Add a fixture
            </Btn>
          )}
        </div>
        {fixture && (
          <RecordForm
            key={fixture === "new" ? "new" : fixture.id}
            title={fixture === "new" ? "New fixture" : "Change fixture"}
            submit="Save fixture"
            initial={
              fixture === "new"
                ? { status: "SCHEDULED" }
                : { ...fixture, startsAt: localInput(fixture.startsAt) }
            }
            fields={[
              { name: "title", label: "Title", required: true, maxLength: 120 },
              { name: "opponent", label: "Against", maxLength: 120 },
              { name: "startsAt", label: "Date and time", type: "datetime", required: true },
              { name: "venue", label: "Venue", maxLength: 120 },
              {
                name: "status",
                label: "Status",
                type: "select",
                required: true,
                options: [
                  ["SCHEDULED", "Coming up"],
                  ["PLAYED", "Played"],
                  ["CANCELLED", "Cancelled"],
                ],
              },
              { name: "result", label: "Result", type: "select", options: options(RESULT) },
              { name: "score", label: "Score", maxLength: 60 },
              { name: "note", label: "Note", maxLength: 300 },
            ]}
            onCancel={() => setFixture(null)}
            onSubmit={async (v) => {
              const base = `activities/clubs/${id}/fixtures`;
              const ok = await send(
                fixture === "new" ? base : `${base}/${fixture.id}`,
                fixture === "new" ? "POST" : "PUT",
                v,
                "Fixture saved",
              );
              if (ok) setFixture(null);
            }}
          />
        )}
        {d.fixtures.length === 0 && <Empty>No fixtures yet.</Empty>}
        {d.fixtures.map((f) => (
          <Card key={f.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
            <span className="min-w-40 flex-1">
              <span className="font-medium">
                {f.title}
                {f.opponent ? ` v ${f.opponent}` : ""}
              </span>
              <span className="text-ink-muted block text-xs">
                {timeText(f.startsAt)}
                {f.venue ? ` · ${f.venue}` : ""}
              </span>
            </span>
            {f.status === "PLAYED" ? (
              <Badge tone="green">
                {f.result ? RESULT[f.result] : "Played"} {f.score}
              </Badge>
            ) : f.status === "CANCELLED" ? (
              <Badge tone="red">Cancelled</Badge>
            ) : (
              <Badge tone="blue">Coming up</Badge>
            )}
            {c.mine && (
              <Btn size="sm" aria-label={`Change ${f.title}`} onClick={() => setFixture(f)}>
                Change
              </Btn>
            )}
          </Card>
        ))}
      </section>
      {manager && (
        <Btn
          variant="danger"
          size="sm"
          onClick={async () => {
            const r = await run(
              "delete",
              async () => {
                await sb(`activities/clubs/${id}`, { method: "DELETE" });
                return true;
              },
              "Group removed",
            );
            if (r) onBack();
          }}
        >
          Remove this group
        </Btn>
      )}
    </div>
  );
}

/** An instant as the value of a date-time input, in India time. */
function localInput(iso: string) {
  return new Date(new Date(iso).getTime() + 330 * 60000).toISOString().slice(0, 16);
}
