import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { CheckCircle2, Sparkles } from "lucide-react";
import { api, currentUser } from "@/lib/session";
import { SubscriptionPanel } from "./subscription-panel";

export const metadata: Metadata = { title: "Plan & usage" };

const LIMIT_LABEL: Record<string, string> = {
  custom_pages: "Custom pages (the 14 standard pages are always included)",
  storage_bytes: "Storage",
  languages: "Website languages",
  custom_domains: "Custom domains",
  contacts: "Message contacts",
  custom_fields: "Custom student fields",
};

const FEATURE_LABEL: Record<string, string> = {
  notices: "Notices & circulars",
  events: "Events calendar",
  gallery: "Photo & video gallery",
  staff: "Staff directory",
  news: "News",
  faqs: "FAQs",
  careers: "Careers",
  analytics: "Analytics",
  approval_workflow: "Approval workflow",
  custom_domain: "Custom domain",
  remove_branding: "Remove ShikshaBlox badge",
  export_import: "Site export & import",
  review_reminders: "Review reminders",
  csv_export: "CSV export",
  email_alerts: "Email alerts",
  pipeline: "Lead pipeline",
  follow_ups: "Follow-up reminders",
  walk_ins: "Walk-in & phone leads",
  counsellors: "Counsellor assignment",
  seat_matrix: "Seats per class",
  funnel_analytics: "Funnel analytics",
  online_application: "Online application form",
  calendar: "Compliance calendar",
  evidence_vault: "Evidence vault",
  reminders: "Reminders",
  owners: "Item owners",
  export_pack: "Inspection export pack",
  register: "Walk-in & call register",
  appointments: "Appointments",
  post: "Post & couriers",
  lost_found: "Lost & found",
  ptm: "PTM slot booking",
  helpdesk: "Parent helpdesk",
  surveys: "Feedback surveys",
  sla: "Helpdesk SLA tracking",
  assignment: "Request assignment",
  broadcasts: "Circulars & alerts",
  templates: "Message templates",
  consent_register: "Opt-in register",
  acknowledgements: "Read receipts & acknowledgements",
  multilingual: "Multilingual templates",
  scheduling: "Scheduling & quiet hours",
  profiles: "Student 360 profiles",
  guardians: "Guardians & pickup rules",
  documents: "Student documents",
  import: "CSV import",
  promotion: "Year-end promotion",
  apaar: "APAAR tracking",
  custom_fields: "Custom fields",
  children: "Children's details",
  circulars: "Circulars & acknowledgements",
  requests: "Helpdesk requests",
  preferences: "Message preferences",
  daily: "Daily attendance on a phone",
  alerts: "Absence alerts to parents",
  leave: "Leave applications",
  corrections: "Corrections with approval",
  registers: "Monthly registers",
  periods: "Period-wise attendance",
  reasons: "Absence reason codes",
  concerns: "Chronic-absence alerts",
  marks: "Marks entry",
  grading: "Grade scales",
  coscholastic: "Co-scholastic grades",
  report_cards: "Report cards",
  publish: "Publish results to parents",
  timetable: "Exam timetable",
  hall_tickets: "Hall tickets",
  moderation: "Marks approval (moderation)",
  analysis: "Result analysis",
  standard_certificates: "TC, bonafide, character & study certificates",
  issue_register: "Issue register",
  qr_verification: "QR verification",
  custom_templates: "Your own templates",
  approval: "Principal approval",
  parent_requests: "Requests from parents",
  homework_post: "Post homework",
  attachments: "Attachments",
  homework_alerts: "Homework alerts to parents",
  submissions: "Hand in online",
  rubrics: "Rubrics",
  feedback: "Marks & feedback",
  grid: "Class timetables",
  clash_check: "Teacher & room clash checks",
  timetable_parent_view: "Timetable in the parent portal",
  generator: "Timetable generator",
  substitutions: "Daily substitutions",
  syllabus: "Syllabus by unit and month",
  coverage: "Syllabus coverage meter",
  lesson_plans: "Lesson plans with review",
  observations: "Classroom observations",
  diary: "Daily diary",
  milestones: "Developmental milestones",
  ey_observations: "Observations",
  parent_feed: "Daily parent feed",
  photos: "Photos",
  learning_stories: "Learning stories",
  pickup: "Pickup authorisation",
  entries: "Board registration & candidate lists",
  entry_file: "Entry file download",
  results_import: "Roll number & results import",
  fee_plans: "Fee heads & class plans",
  collection: "Counter collection & receipts",
  dues_reminders: "Dues list & reminders",
  upi_link: "UPI payment link",
  late_fees: "Late fee rules",
  concessions: "Concessions with approval",
  refunds: "Refunds with approval",
  cashier_closing: "Cashier day closing",
  accounting_export: "Accounting export",
  directory: "Staff records & qualifications",
  staff_documents: "Private staff documents",
  staff_attendance: "Staff attendance & register",
  staff_leave: "Leave with balances & approval",
  self_checkin: "Self check-in near school",
  verifications: "Verification checks with expiry",
  leave_substitutions: "Leave feeds substitutions",
  payroll_inputs: "Payroll inputs export",
  salary_structures: "Salary structures",
  payroll_runs: "Monthly pay runs with approval",
  payslips: "Payslips",
  statutory_deductions: "PF, ESI, professional tax & TDS",
  tax_statement: "Annual salary & tax statement",
  bank_advice: "Bank transfer list",
  payroll_journal: "Accounts journal",
  vacancies: "Vacancies with approval",
  careers_apply: "Online applications on the careers page",
  applicant_tracking: "Applicant pipeline",
  interviews: "Interviews & panel scorecards",
  offers: "Offer letters with approval",
  joining_checklist: "Joining checklist to staff record",
  training_catalogue: "Training catalogue & required courses",
  cpd_records: "Training records & certificates",
  certification_alerts: "Expiry alerts",
  appraisal_cycles: "Appraisal cycles with sign-off",
  staff_goals: "Goals",
  peer_reviews: "Peer comments",
  routes: "Routes, stops, vehicles & crew",
  seat_allocation: "Student seats with capacity check",
  vehicle_compliance: "Vehicle & driver expiry alerts",
  boarding: "Boarding on the attendant's phone",
  boarding_alerts: "Bus alerts to parents",
  tracking_link: "Tracking link during trips",
  route_billing: "Route fees into Fees",
  visitor_passes: "Visitor passes at the gate",
  watch_list: "Watch list",
  pickup_release: "Safe pick-up & release records",
  collection_requests: "Early collection requests & codes",
  gate_incidents: "Gate incident log",
  emergency_muster: "Emergency headcount",
  health_records: "Student health records",
  nurse_visits: "Health room visit log",
  medication_consent: "Medicines with parent consent",
  immunisations: "Immunisation records",
  health_checks: "Periodic health checks",
  health_notices: "Health room notices to parents",
  catalogue: "Library catalogue",
  circulation: "Book issue & return",
  reservations: "Book reservations",
  library_fines: "Library fines",
  barcode_labels: "Accession labels",
  e_resources: "Online learning resources",
  id_design: "ID card designs & photographs",
  id_batches: "ID card print batches",
  id_verification: "Card checks by QR or chip",
  id_replacement: "Lost card blocking & replacement",
  digital_id: "Digital ID cards",
  houses: "Houses",
  house_points: "House points",
  achievements: "Achievements",
  clubs: "Clubs & teams",
  club_signup: "Parent sign-up",
  fixtures: "Fixtures & results",
  activity_certificates: "Achievement certificates",
  behaviour_log: "Behaviour records",
  behaviour_categories: "Own categories",
  pastoral_actions: "Follow-up actions",
  pastoral_notes: "Pastoral notes",
  escalation_steps: "Follow-up steps",
  safeguarding_cases: "Restricted cases",
  referrals: "Referrals",
  named_access: "Named access",
  policy_ack: "Policy acknowledgements",
  support_referrals: "Staff referrals",
  support_plans: "Support plans",
  support_sessions: "Sessions and reviews",
  support_family: "Family sharing",
  trips: "Trips",
  trip_consent: "Consent slips",
  trip_risk: "Risk assessments",
  trip_billing: "Trip charges",
  trip_headcount: "Trip headcounts",
  care_programs: "Programmes",
  care_booking: "Booking and waiting lists",
  care_attendance: "Check-in and collection",
  care_billing: "Care charges",
  vendors: "Vendors",
  stock: "Stock",
  requisitions: "Staff requests",
  purchase_orders: "Purchase orders",
  asset_register: "Asset register",
  asset_service: "Asset maintenance",
  purchase_export: "Purchase export",
  store_catalogue: "Products and sizes",
  store_pos: "Counter sales",
  store_returns: "Returns",
  store_preorders: "Parent pre-orders",
  meal_menu: "Menu",
  meal_allergy: "Diet and allergy flags",
  meal_wallet: "Canteen wallet",
  meal_register: "Serving and meal register",
  hostel_rooms: "Rooms and beds",
  hostel_rollcall: "Roll calls",
  hostel_outings: "Outings and leave",
  hostel_visitors: "Boarder visitors",
  hostel_messages: "House-parent messages",
  hostel_billing: "Boarding charges",
  fac_tickets: "Repair requests",
  fac_bookings: "Room and ground booking",
  fac_inspections: "Inspections and certificates",
  it_register: "Device register",
  it_loans: "Device loans",
  it_byod: "Personal devices",
  it_helpdesk: "IT help desk",
  command_centre: "Command centre",
  report_builder: "Report builder",
  report_export: "Report export",
  lms_courses: "Course spaces",
  lms_live: "Live classes",
  lms_quizzes: "Quizzes",
  lms_progress: "Learner progress",
  api_access: "API keys",
  webhooks: "Webhooks",
  oneroster_export: "Learning-system export",
  group_reports: "Shared totals",
  group_policies: "Group policies",
  group_transfers: "Student transfers",
  ai_drafting: "Notices and messages",
  ai_report_comments: "Report comments",
  ai_lesson_support: "Lesson outlines",
  alumni_directory: "Alumni directory",
  alumni_events: "Alumni events",
  alumni_mentoring: "Mentoring",
  alumni_giving: "Gifts and pledges",
  intl_assessment: "Programme assessment",
  intl_predictions: "Predicted grades",
  intl_core: "Core, projects and service",
  intl_transcript: "Transcripts",
  guidance_profiles: "Career profiles and meetings",
  guidance_applications: "Applications and documents",
  guidance_outcomes: "Outcome reports",
};

const MODULE_LABEL: Record<string, string> = {
  WEBSITE: "School website",
  DISCLOSURE: "Mandatory public disclosure",
  ADMISSIONS_ENQUIRY: "Admissions enquiries",
  ADMISSIONS_CRM: "Admissions CRM",
  COMPLIANCE: "Compliance calendar",
  FRONT_OFFICE: "Front office",
  ENGAGEMENT: "PTM, helpdesk & surveys",
  COMMS: "Communication hub",
  SIS: "Student information",
  PORTAL: "Parent portal",
  ATTENDANCE: "Attendance & leave",
  EXAMS: "Exams & report cards",
  CERTIFICATES: "Certificates",
  HOMEWORK: "Homework",
  TIMETABLE: "Timetable",
  CURRICULUM: "Curriculum & lesson plans",
  EARLY_YEARS: "Early years",
  EXTERNAL_EXAMS: "Board exam entries",
  FEES: "Fees & finance",
  STAFF_HR: "Staff & HR",
  PAYROLL: "Payroll",
  RECRUITMENT: "Recruitment & onboarding",
  STAFF_GROWTH: "Training & appraisal",
  TRANSPORT: "Transport",
  GATE_SAFETY: "Gate & visitor safety",
  HEALTH_ROOM: "Health room",
  LIBRARY: "Library",
  ID_CARDS: "ID cards",
  ACTIVITIES: "Activities & houses",
  BEHAVIOUR: "Behaviour & pastoral care",
  SAFEGUARDING: "Safeguarding",
  STUDENT_SUPPORT: "Counselling & inclusion",
  TRIPS: "Trips",
  AFTERCARE: "After-school & day-care",
  INVENTORY: "Procurement & inventory",
  SCHOOL_STORE: "School store",
  MEALS: "Meals & canteen",
  HOSTEL: "Hostel & boarding",
  FACILITIES: "Facilities & bookings",
  IT_ASSETS: "IT assets & devices",
  ANALYTICS: "Analytics",
  LMS: "Learning (LMS)",
  INTEGRATIONS: "Integrations",
  MULTI_CAMPUS: "Multi-campus",
  AI_COPILOT: "AI co-pilots",
  ALUMNI: "Alumni",
  INTL_PROGRAMMES: "International programmes",
  GUIDANCE: "University & careers",
};

function formatValue(key: string, value: number) {
  if (key === "storage_bytes") {
    const gb = value / 1024 ** 3;
    return gb >= 1 ? `${gb.toFixed(gb >= 10 ? 0 : 1)} GB` : `${(value / 1024 ** 2).toFixed(1)} MB`;
  }
  return String(value);
}

export default async function PlanPage() {
  const session = await currentUser();
  if (!session) redirect("/login");
  const client = await api(session.accessToken);
  const { data } = await client.GET("/api/admin/v1/entitlements");
  if (!data) redirect("/dashboard");

  return (
    <div className="space-y-8">
      <section className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-ink-muted text-sm font-medium">Current plan</p>
          <h1 className="text-3xl font-bold tracking-tight">{data.planName ?? "No plan"}</h1>
        </div>
        {data.plan === "WEB_FREE" ? (
          <p className="inline-flex items-center gap-2 rounded-full bg-amber-50 px-4 py-2 text-sm font-medium text-amber-900 ring-1 ring-amber-200">
            <Sparkles className="size-4" aria-hidden /> Web Pro unlocks unlimited pages, 10 GB, two
            languages and your own domain.
          </p>
        ) : null}
      </section>

      {(session.me.permissions ?? []).includes("school:manage") ? <SubscriptionPanel /> : null}

      <section
        aria-labelledby="usage-heading"
        className="rounded-2xl bg-white p-6 shadow-sm ring-1 ring-black/5"
      >
        <h2 id="usage-heading" className="text-lg font-semibold">
          Usage
        </h2>
        <ul className="mt-5 space-y-6">
          {(data.limits ?? []).map((l) => {
            const unlimited = l.limit === -1;
            const notIncluded = l.limit === 0;
            const pct = l.percent ?? 0;
            const tone =
              l.state === "BLOCKED"
                ? "bg-red-500"
                : l.state === "WARNING"
                  ? "bg-amber-500"
                  : "bg-indigo-500";
            return (
              <li key={`${l.module}-${l.key}`}>
                <div className="flex flex-wrap items-baseline justify-between gap-2 text-sm">
                  <span className="font-medium">{LIMIT_LABEL[l.key!] ?? l.key}</span>
                  <span className="text-ink-muted">
                    {notIncluded
                      ? "Not included in this plan"
                      : unlimited
                        ? `${formatValue(l.key!, l.used ?? 0)} used · unlimited`
                        : `${formatValue(l.key!, l.used ?? 0)} of ${formatValue(l.key!, l.limit ?? 0)}`}
                  </span>
                </div>
                {!unlimited && !notIncluded ? (
                  <div
                    className="mt-2 h-2.5 overflow-hidden rounded-full bg-black/5"
                    role="progressbar"
                    aria-label={LIMIT_LABEL[l.key!] ?? l.key}
                    aria-valuemin={0}
                    aria-valuemax={100}
                    aria-valuenow={pct}
                  >
                    <div
                      className={`h-full rounded-full ${tone} transition-all`}
                      style={{ width: `${Math.max(pct, 2)}%` }}
                    />
                  </div>
                ) : null}
                {l.state === "WARNING" ? (
                  <p className="mt-1 text-xs text-amber-800">
                    You have used over 80% of this limit.
                  </p>
                ) : null}
                {l.state === "BLOCKED" && !notIncluded ? (
                  <p className="mt-1 text-xs text-red-700">
                    Limit reached — remove items or upgrade to add more.
                  </p>
                ) : null}
              </li>
            );
          })}
        </ul>
      </section>

      <section aria-labelledby="modules-heading">
        <h2 id="modules-heading" className="text-lg font-semibold">
          Included
        </h2>
        <div className="mt-4 grid gap-4 md:grid-cols-3">
          {(data.modules ?? []).map((m) => (
            <div key={m.module} className="rounded-2xl bg-white p-5 shadow-sm ring-1 ring-black/5">
              <p className="font-semibold">{MODULE_LABEL[m.module!] ?? m.module}</p>
              <p className="text-ink-muted text-xs tracking-wide uppercase">{m.depth}</p>
              <ul className="mt-3 space-y-1.5 text-sm">
                {(m.features ?? []).map((f) => (
                  <li key={f} className="flex items-center gap-2">
                    <CheckCircle2 className="size-4 text-emerald-600" aria-hidden />
                    {FEATURE_LABEL[f] ?? f}
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </div>
      </section>
    </div>
  );
}
