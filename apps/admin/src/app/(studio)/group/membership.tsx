"use client";

import { Badge, Btn, Card, Empty } from "@/components/kit";
import { RecordForm } from "@/components/forms";
import type { Home, Send } from "./types";

const shares = (s: { shareStudents: boolean; shareAttendance: boolean; shareFees: boolean }) =>
  [
    s.shareStudents && "student and staff numbers",
    s.shareAttendance && "attendance",
    s.shareFees && "fee totals",
  ]
    .filter(Boolean)
    .join(", ") || "nothing";

export function Membership({ h, send }: { h: Home; send: Send }) {
  return (
    <div className="space-y-5">
      {h.memberships.map((m) => (
        <Card key={m.id} className="space-y-3 p-4 text-sm">
          <p className="font-semibold">
            {m.groupName} · led by {m.leadName}
          </p>
          <p>
            {m.status === "INVITED"
              ? "You have been invited. Joining lets the lead school see the totals you tick below, offer you group policies, and send or receive student transfers."
              : `You are a member. You share: ${shares(m)}.`}
          </p>
          <RecordForm
            key={m.status + m.shareStudents + m.shareAttendance + m.shareFees}
            submit={m.status === "INVITED" ? "Join the group" : "Save what we share"}
            initial={m}
            fields={[
              { name: "shareStudents", label: "Share student and staff numbers", type: "checkbox" },
              { name: "shareAttendance", label: "Share attendance percentage", type: "checkbox" },
              { name: "shareFees", label: "Share fee totals", type: "checkbox" },
            ]}
            onSubmit={(v) =>
              send(
                `group/memberships/${m.id}`,
                "POST",
                {
                  accept: true,
                  students: v.shareStudents,
                  attendance: v.shareAttendance,
                  fees: v.shareFees,
                },
                "Saved",
              )
            }
          />
          <Btn
            variant="danger"
            size="sm"
            onClick={() =>
              void send(`group/memberships/${m.id}`, "POST", { accept: false }, "Done")
            }
          >
            {m.status === "INVITED" ? "Decline" : "Leave the group"}
          </Btn>
        </Card>
      ))}

      {h.group ? (
        <section aria-labelledby="mine" className="space-y-2">
          <h2 id="mine" className="text-lg font-semibold">
            {h.group.name} (you lead)
          </h2>
          {h.members.length === 0 && <Empty>No other school yet.</Empty>}
          {h.members.map((m) => (
            <Card key={m.id} className="flex flex-wrap items-center gap-2 p-3 text-sm">
              <span className="min-w-40 flex-1">
                <span className="font-medium">{m.school}</span>
                <span className="text-ink-muted block text-xs">
                  {m.status === "JOINED" ? `Shares ${shares(m)}` : "Has not answered"}
                </span>
              </span>
              <Badge tone={m.status === "JOINED" ? "green" : "amber"}>
                {m.status === "JOINED" ? "Member" : "Invited"}
              </Badge>
              <Btn
                size="sm"
                aria-label={`Remove ${m.school}`}
                onClick={() => void send(`group/members/${m.id}`, "DELETE", undefined, "Removed")}
              >
                Remove
              </Btn>
            </Card>
          ))}
          <RecordForm
            title="Invite a school"
            submit="Send invitation"
            fields={[
              {
                name: "code",
                label: "The school's code",
                required: true,
                maxLength: 63,
                hint: "Their administrator sees it at the top of this page.",
              },
            ]}
            onSubmit={(v) =>
              send("group/invitations", "POST", v, "If a school has that code, it has been invited")
            }
          />
        </section>
      ) : h.entitled ? (
        <RecordForm
          title="Lead a group"
          submit="Start the group"
          fields={[{ name: "name", label: "Group name", required: true, maxLength: 80 }]}
          onSubmit={(v) => send("group", "POST", v, "Group started")}
        />
      ) : (
        h.memberships.length === 0 && (
          <Empty>
            To join a group, give your school code to the school that leads it. Leading a group
            needs the multi-campus add-on.
          </Empty>
        )
      )}
    </div>
  );
}
