"use client";

import { useCallback, useEffect, useState } from "react";
import { Badge, Btn, Card, Empty, Loading, PageHeader, useAction } from "@/components/kit";
import { sb, StudioError } from "@/lib/studio";
import { LeaveForm } from "../staff/leave-form";
import { GrowthLink } from "./growth-link";
import { MyInterviews } from "./my-interviews";
import { MyIdCard } from "./my-id";
import { MyLibrary } from "./my-library";
import { MyPayslips } from "./my-payslips";
import { MyRequests } from "./my-requests";
import { MyVisitors } from "./my-visitors";
import { MARK_LABEL, clock, day, range, type Application, type Balance } from "../staff/types";

type Me = {
  name: string;
  employeeCode: string;
  designation?: string | null;
  leave: boolean;
  today: {
    date: string;
    selfCheckin: boolean;
    workingDay: boolean;
    status?: string | null;
    checkIn?: string | null;
    checkOut?: string | null;
    late: boolean;
  };
  recent: { date: string; status: string; late: boolean }[];
  balances: Balance[];
  applications: Application[];
  holidays: { date: string; name: string }[];
};

const position = () =>
  new Promise<{ latitude: number; longitude: number }>((resolve, reject) => {
    if (!navigator.geolocation) {
      reject(new Error("This device can't share its location."));
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (p) =>
        resolve({
          latitude: Number(p.coords.latitude.toFixed(6)),
          longitude: Number(p.coords.longitude.toFixed(6)),
        }),
      () => reject(new Error("Allow location access so that we can see you are at school.")),
      { enableHighAccuracy: true, timeout: 15000, maximumAge: 0 },
    );
  });

export function MyWorkPage() {
  const [me, setMe] = useState<Me | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const { busy, run } = useAction();
  const load = useCallback(async () => {
    try {
      setMe(await sb<Me>("my-staff"));
    } catch (e) {
      setMessage(
        e instanceof StudioError && e.status === 403
          ? "Attendance and leave are not part of your school's plan yet."
          : e instanceof Error
            ? e.message
            : "Something went wrong.",
      );
    }
  }, []);
  useEffect(() => {
    const t = setTimeout(() => void load(), 0);
    return () => clearTimeout(t);
  }, [load]);

  if (message)
    return (
      <div>
        <PageHeader title="My work" />
        <Empty>{message}</Empty>
      </div>
    );
  if (!me) return <Loading />;
  const t = me.today;
  const shown = me.applications.filter((a) => a.status !== "CANCELLED").slice(0, 12);
  const punch = async (kind: "check-in" | "check-out") => {
    const r = await run(
      kind,
      async () => sb<Me>(`my-staff/${kind}`, { body: await position() }),
      kind === "check-in" ? "Checked in" : "Checked out",
    );
    if (r) setMe(r);
  };

  return (
    <div className="space-y-5">
      <PageHeader
        title="My work"
        subtitle={`${me.name} · ${me.employeeCode}${me.designation ? ` · ${me.designation}` : ""}`}
      />
      <Card className="space-y-3">
        <h2 className="font-semibold">Today, {day(t.date)}</h2>
        <p className="text-sm">
          {t.status ? (
            <>
              {MARK_LABEL[t.status]}
              {t.late ? " (late)" : ""}
              {t.checkIn ? ` · in at ${clock(t.checkIn)}` : ""}
              {t.checkOut ? ` · out at ${clock(t.checkOut)}` : ""}
            </>
          ) : t.workingDay ? (
            "Not marked yet."
          ) : (
            "Not a working day."
          )}
        </p>
        {t.selfCheckin && (
          <div className="flex flex-wrap gap-2">
            {!t.status && (
              <Btn
                variant="primary"
                busy={busy === "check-in"}
                onClick={() => void punch("check-in")}
              >
                Check in
              </Btn>
            )}
            {t.checkIn && !t.checkOut && (
              <Btn busy={busy === "check-out"} onClick={() => void punch("check-out")}>
                Check out
              </Btn>
            )}
          </div>
        )}
      </Card>
      {me.leave && (
        <>
          <ul className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
            {me.balances.map((b) => (
              <li key={b.typeId}>
                <Card className="p-4">
                  <p className="text-ink-muted text-xs">{b.name}</p>
                  <p className="text-lg font-bold">{b.paid ? `${b.available} left` : "Unpaid"}</p>
                  <p className="text-ink-muted text-xs">
                    {b.used} used{b.pending ? ` · ${b.pending} waiting` : ""}
                  </p>
                </Card>
              </li>
            ))}
          </ul>
          <Card className="space-y-3">
            <h2 className="font-semibold">Apply for leave</h2>
            <LeaveForm
              types={me.balances.map((b) => ({ id: b.typeId, name: b.name }))}
              onSubmit={async (body) => {
                const r = await run(
                  "apply",
                  () => sb<Me>("my-staff/leave", { body }),
                  "Sent for approval",
                );
                if (r) setMe(r);
                return !!r;
              }}
            />
          </Card>
          {shown.length > 0 && (
            <Card className="space-y-2">
              <h2 className="font-semibold">My applications</h2>
              <ul className="divide-y divide-black/5">
                {shown.map((a) => (
                  <li key={a.id} className="flex flex-wrap items-center gap-2 py-2 text-sm">
                    <span className="min-w-[11rem] flex-1">
                      {a.type} · {range(a.from, a.to)} · {a.days} day(s)
                      <span className="text-ink-muted block text-xs">
                        {a.reason}
                        {a.decisionNote ? ` · ${a.decisionNote}` : ""}
                      </span>
                    </span>
                    <Badge
                      tone={
                        a.status === "APPROVED"
                          ? "green"
                          : a.status === "PENDING"
                            ? "amber"
                            : "gray"
                      }
                    >
                      {a.status.toLowerCase()}
                    </Badge>
                    {(a.status === "PENDING" || (a.status === "APPROVED" && a.from > t.date)) && (
                      <Btn
                        size="sm"
                        variant="ghost"
                        aria-label={`Withdraw ${a.type} from ${day(a.from)}`}
                        onClick={async () => {
                          const r = await run(
                            "cancel",
                            () => sb<Me>(`my-staff/leave/${a.id}/cancel`, { method: "POST" }),
                            "Withdrawn",
                          );
                          if (r) setMe(r);
                        }}
                      >
                        Withdraw
                      </Btn>
                    )}
                  </li>
                ))}
              </ul>
            </Card>
          )}
        </>
      )}
      <MyInterviews />
      <MyRequests />
      <GrowthLink />
      <MyVisitors />
      <MyIdCard />
      <MyLibrary />
      <MyPayslips />
      <div className="grid gap-4 lg:grid-cols-2">
        <Card>
          <h2 className="mb-2 font-semibold">Last 30 days</h2>
          {me.recent.length === 0 ? (
            <p className="text-ink-muted text-sm">No attendance yet.</p>
          ) : (
            <ul className="space-y-1 text-sm">
              {me.recent.map((r) => (
                <li key={r.date} className="flex justify-between gap-3">
                  <span>{day(r.date)}</span>
                  <span>
                    {MARK_LABEL[r.status]}
                    {r.late ? " (late)" : ""}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Card>
        {me.holidays.length > 0 && (
          <Card>
            <h2 className="mb-2 font-semibold">Coming holidays</h2>
            <ul className="space-y-1 text-sm">
              {me.holidays.map((h) => (
                <li key={h.date} className="flex justify-between gap-3">
                  <span>{h.name}</span>
                  <span>{day(h.date)}</span>
                </li>
              ))}
            </ul>
          </Card>
        )}
      </div>
    </div>
  );
}
