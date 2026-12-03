import { redirect } from "next/navigation";
import type { ReactNode } from "react";
import { LogOut } from "lucide-react";
import { currentUser } from "@/lib/session";
import { StudioNav, type NavItem } from "@/components/studio-nav";
import { logout } from "../login/actions";
import { ToastProvider } from "@/components/kit";

function navItems(permissions: string[], hasSchool: boolean, platformAdmin: boolean): NavItem[] {
  const items: NavItem[] = [{ href: "/dashboard", label: "Dashboard" }];
  if (platformAdmin) items.push({ href: "/billing", label: "Schools & billing" });
  if (hasSchool) {
    items.push({ href: "/pages", label: "Pages" });
    items.push({ href: "/content", label: "Content" });
    items.push({ href: "/media", label: "Media" });
    if (permissions.includes("enquiry:manage"))
      items.push({ href: "/enquiries", label: "Enquiries" });
    if (permissions.includes("students:manage"))
      items.push({ href: "/students", label: "Students" });
    if (["fees:collect", "fees:manage", "fees:approve"].some((p) => permissions.includes(p)))
      items.push({ href: "/fees", label: "Fees" });
    if (permissions.includes("attendance:mark") || permissions.includes("attendance:manage"))
      items.push({ href: "/attendance", label: "Attendance" });
    if (permissions.includes("marks:enter") || permissions.includes("exams:manage"))
      items.push({ href: "/exams", label: "Exams" });
    if (permissions.includes("exams:manage"))
      items.push({ href: "/external-exams", label: "Board entries" });
    if (permissions.includes("homework:post")) items.push({ href: "/homework", label: "Homework" });
    if (
      ["timetable:manage", "attendance:mark", "marks:enter", "homework:post"].some((p) =>
        permissions.includes(p),
      )
    )
      items.push({ href: "/timetable", label: "Timetable" });
    if (permissions.includes("curriculum:manage") || permissions.includes("homework:post"))
      items.push({ href: "/curriculum", label: "Curriculum" });
    if (permissions.includes("homework:post") || permissions.includes("school:manage"))
      items.push({ href: "/early-years", label: "Early years" });
    if (permissions.includes("hr:manage")) items.push({ href: "/staff", label: "Staff" });
    if (permissions.includes("staff:self")) items.push({ href: "/my-work", label: "My work" });
    if (permissions.includes("payroll:manage")) items.push({ href: "/payroll", label: "Payroll" });
    if (permissions.includes("recruitment:manage"))
      items.push({ href: "/recruitment", label: "Recruitment" });
    if (permissions.includes("appraisal:manage"))
      items.push({ href: "/growth", label: "Appraisal" });
    if (permissions.includes("transport:manage") || permissions.includes("fees:manage"))
      items.push({ href: "/transport", label: "Transport" });
    if (permissions.includes("transport:ride"))
      items.push({ href: "/my-trips", label: "My trips" });
    if (permissions.includes("idcards:manage") || permissions.includes("gate:operate"))
      items.push({ href: "/id-cards", label: "ID cards" });
    if (permissions.includes("library:manage")) items.push({ href: "/library", label: "Library" });
    if (permissions.includes("health:manage"))
      items.push({ href: "/health", label: "Health room" });
    if (permissions.includes("gate:operate")) items.push({ href: "/gate", label: "Gate & safety" });
    else if (permissions.includes("attendance:mark"))
      items.push({ href: "/gate", label: "Headcount" });
    if (permissions.includes("activities:take"))
      items.push({ href: "/activities", label: "Activities" });
    if (permissions.includes("behaviour:log"))
      items.push({ href: "/behaviour", label: "Behaviour" });
    if (permissions.includes("staff:self"))
      items.push({ href: "/safeguarding", label: "Safeguarding" });
    if (permissions.includes("staff:self"))
      items.push({ href: "/support", label: "Student support" });
    if (permissions.includes("trips:run")) items.push({ href: "/trips", label: "Excursions" });
    if (permissions.includes("aftercare:run"))
      items.push({ href: "/aftercare", label: "After school" });
    if (permissions.includes("staff:self")) items.push({ href: "/inventory", label: "Stores" });
    if (permissions.includes("store:sell")) items.push({ href: "/store", label: "School store" });
    if (permissions.includes("canteen:serve")) items.push({ href: "/meals", label: "Canteen" });
    if (permissions.includes("hostel:run")) items.push({ href: "/hostel", label: "Hostel" });
    if (permissions.includes("staff:self"))
      items.push({ href: "/facilities", label: "Facilities" });
    if (permissions.includes("staff:self")) items.push({ href: "/it", label: "IT desk" });
    if (permissions.includes("analytics:view"))
      items.push({ href: "/analytics", label: "Analytics" });
    if (permissions.includes("lms:teach")) items.push({ href: "/learning", label: "Learning" });
    if (permissions.includes("integrations:manage"))
      items.push({ href: "/integrations", label: "Integrations" });
    if (permissions.includes("group:manage")) items.push({ href: "/group", label: "Group" });
    if (permissions.includes("ai:use")) items.push({ href: "/assistant", label: "Assistant" });
    if (permissions.includes("alumni:manage")) items.push({ href: "/alumni", label: "Alumni" });
    if (permissions.includes("intl:teach"))
      items.push({ href: "/programmes", label: "Programmes" });
    if (permissions.includes("guidance:manage"))
      items.push({ href: "/guidance", label: "Universities" });
    if (permissions.includes("certificates:manage"))
      items.push({ href: "/certificates", label: "Certificates" });
    if (permissions.includes("admissions:manage"))
      items.push({ href: "/admissions", label: "Admissions" });
    if (permissions.includes("frontoffice:manage"))
      items.push({ href: "/front-office", label: "Front office" });
    if (permissions.includes("comms:manage")) items.push({ href: "/messages", label: "Messages" });
    if (permissions.includes("engagement:manage"))
      items.push({ href: "/parents", label: "Parents" });
    if (permissions.includes("compliance:manage"))
      items.push({ href: "/compliance", label: "Compliance" });
    if (permissions.includes("school:manage"))
      items.push({ href: "/design", label: "Design & profile" });
    items.push({ href: "/plan", label: "Plan & usage" });
    items.push({ href: "/settings", label: "Settings" });
    if (permissions.includes("audit:view")) items.push({ href: "/audit", label: "Audit log" });
  }
  return items;
}

export const dynamic = "force-dynamic";

const ROLE_LABEL: Record<string, string> = {
  PLATFORM_SUPER_ADMIN: "Platform admin",
  SCHOOL_ADMIN: "School admin",
  CONTENT_APPROVER: "Approver",
  ADMISSIONS_COUNSELLOR: "Admissions counsellor",
  FRONT_OFFICE: "Front office",
  TEACHER: "Teacher",
  EXAM_CELL: "Exam cell",
  ACCOUNTANT: "Accounts",
  HR_MANAGER: "HR",
  TRANSPORT_MANAGER: "Transport",
  TRANSPORT_STAFF: "Driver / attendant",
  SECURITY: "Security",
  NURSE: "School nurse",
  LIBRARIAN: "Librarian",
  SAFEGUARDING_LEAD: "Safeguarding lead",
  COUNSELLOR: "Counsellor / inclusion",
  STORE_KEEPER: "Store keeper",
  CANTEEN: "Canteen",
  WARDEN: "Warden",
  FACILITIES_MANAGER: "Facilities",
  IT_ADMIN: "IT admin",
  PROGRAMME_COORDINATOR: "Programme coordinator",
  CONTENT_EDITOR: "Editor",
  VIEWER: "Viewer",
};

function roleLabel(role: string) {
  return ROLE_LABEL[role] ?? role;
}

export default async function StudioLayout({ children }: { children: ReactNode }) {
  const session = await currentUser();
  if (!session) redirect("/login");
  const { me } = session;
  const initials = (me.displayName ?? "?")
    .split(/\s+/)
    .map((p) => p[0])
    .join("")
    .slice(0, 2)
    .toUpperCase();

  return (
    <div className="min-h-dvh">
      <header className="sticky top-0 z-10 border-b border-black/5 bg-white/80 backdrop-blur">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-4 px-4">
          <div className="flex items-center gap-3">
            <span className="bg-primary text-on-primary grid size-9 place-items-center rounded-xl text-sm font-bold">
              SB
            </span>
            <div className="leading-tight">
              <p className="text-sm font-semibold">ShikshaBlox Studio</p>
              <p className="text-ink-muted text-xs">{me.activeOrganization?.name ?? "Platform"}</p>
            </div>
          </div>
          <div className="flex items-center gap-3">
            <div className="hidden text-right leading-tight sm:block">
              <p className="text-sm font-medium">{me.displayName}</p>
              <p className="text-ink-muted text-xs">{me.roles?.map(roleLabel).join(", ")}</p>
            </div>
            <span
              aria-hidden
              className="grid size-9 place-items-center rounded-full bg-indigo-100 text-sm font-semibold text-indigo-800"
            >
              {initials}
            </span>
            <form action={logout}>
              <button
                type="submit"
                className="text-ink-muted hover:text-ink inline-flex h-9 items-center gap-1.5 rounded-full px-3 text-sm font-medium transition hover:bg-black/5"
              >
                <LogOut className="size-4" aria-hidden />
                <span>Sign out</span>
              </button>
            </form>
          </div>
        </div>
      </header>
      <StudioNav
        items={navItems(
          me.permissions ?? [],
          Boolean(me.activeOrganization),
          Boolean(me.platformAdmin),
        )}
      />
      <main className="mx-auto max-w-6xl px-4 py-8">
        <ToastProvider>{children}</ToastProvider>
      </main>
    </div>
  );
}
