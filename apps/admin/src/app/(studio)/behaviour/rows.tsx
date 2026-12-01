import type { ReactNode } from "react";
import { Badge, Card } from "@/components/kit";
import { dayText, timeText } from "@/components/forms";
import { ACTION, ACTION_STATUS, type Action, type Entry } from "./types";

export function EntryRow({
  e,
  onOpen,
  children,
}: {
  e: Entry;
  onOpen?: () => void;
  children?: ReactNode;
}) {
  return (
    <Card className="flex flex-wrap items-center gap-2 p-3 text-sm">
      <Badge tone={e.kind === "POSITIVE" ? "green" : "amber"}>
        {e.kind === "POSITIVE" ? "Praise" : "Concern"}
      </Badge>
      <span className={`min-w-40 flex-1 ${e.cancelled ? "line-through" : ""}`}>
        {onOpen ? (
          <button type="button" className="text-left font-medium underline" onClick={onOpen}>
            {e.studentName}
          </button>
        ) : (
          <span className="font-medium">{e.category}</span>
        )}
        <span className="text-ink-muted block text-xs">
          {onOpen ? `${e.category} · ` : ""}
          {e.points} points · {dayText(e.happenedOn)}
          {e.recordedBy ? ` · ${e.recordedBy}` : ""}
          {e.familyVisible ? " · shown to family" : ""}
        </span>
        {e.note && <span className="block">{e.note}</span>}
      </span>
      {e.cancelled && <Badge>Cancelled: {e.cancelReason}</Badge>}
      {children}
    </Card>
  );
}

export function ActionRow({
  a,
  onOpen,
  children,
}: {
  a: Action;
  onOpen?: () => void;
  children?: ReactNode;
}) {
  return (
    <Card className="space-y-2 p-3 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        <span className="min-w-40 flex-1">
          {onOpen ? (
            <button type="button" className="text-left font-medium underline" onClick={onOpen}>
              {a.studentName} · {ACTION[a.kind]}
            </button>
          ) : (
            <span className="font-medium">{ACTION[a.kind]}</span>
          )}
          <span className="text-ink-muted block text-xs">
            {timeText(a.scheduledAt)}
            {a.venue ? ` · ${a.venue}` : ""} · {a.reason}
          </span>
          {a.outcome && <span className="block">{a.outcome}</span>}
        </span>
        <Badge tone={a.status === "DONE" ? "green" : a.status === "PLANNED" ? "blue" : "gray"}>
          {ACTION_STATUS[a.status]}
        </Badge>
        {a.acknowledgedAt && <Badge tone="green">Seen by family</Badge>}
      </div>
      {children}
    </Card>
  );
}
