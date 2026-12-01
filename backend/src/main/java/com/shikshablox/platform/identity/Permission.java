package com.shikshablox.platform.identity;

/**
 * Fine-grained permissions (Spring Security authorities). Endpoints check permissions, never role
 * names, so roles can be re-shaped without touching controllers.
 */
public enum Permission {
  /** Platform administration: schools, plans, platform users. */
  PLATFORM_MANAGE("platform:manage"),
  /** School settings, users and roles, domains, entitlements view. */
  SCHOOL_MANAGE("school:manage"),
  /** Create and edit pages, content and media (drafts). */
  CONTENT_EDIT("content:edit"),
  /** Approve and publish content. */
  CONTENT_PUBLISH("content:publish"),
  /** Read-only access to the studio. */
  CONTENT_VIEW("content:view"),
  /** Read and manage admissions enquiries. */
  ENQUIRY_MANAGE("enquiry:manage"),
  /** Work the admissions CRM: leads, follow-ups, seats (M03). */
  ADMISSIONS_MANAGE("admissions:manage"),
  /** Compliance calendar, evidence vault and export packs (M02). */
  COMPLIANCE_MANAGE("compliance:manage"),
  /** Front office: walk-in and call register, appointments, post, lost & found (M43). */
  FRONT_OFFICE_MANAGE("frontoffice:manage"),
  /** PTM bookings, parent helpdesk and surveys (M26). */
  ENGAGEMENT_MANAGE("engagement:manage"),
  /** Communication hub: contacts, templates, broadcasts, messaging settings (M13). */
  COMMS_MANAGE("comms:manage"),
  /** Students, guardians, classes, enrolments and promotion (M04). */
  STUDENTS_MANAGE("students:manage"),
  /** Take attendance and decide leave for the sections a teacher is assigned to (M07). */
  ATTENDANCE_MARK("attendance:mark"),
  /** All sections' attendance, settings, corrections approval, registers and reports (M07). */
  ATTENDANCE_MANAGE("attendance:manage"),
  /** Enter marks, co-scholastic grades and remarks for assigned subjects and classes (M11). */
  MARKS_ENTER("marks:enter"),
  /** Subjects, exams, timetable, moderation, publishing and report cards for all classes (M11). */
  EXAMS_MANAGE("exams:manage"),
  /**
   * Prepare and issue certificates (TC, bonafide, character, study) and keep the register (M32).
   */
  CERTIFICATES_MANAGE("certificates:manage"),
  /** Post homework to own classes, see and mark submissions (M10). */
  HOMEWORK_POST("homework:post"),
  /** Bell schedule, class timetables, generator and daily substitutions (M08). */
  TIMETABLE_MANAGE("timetable:manage"),
  /** Syllabus, coverage overview, lesson-plan review and classroom observations (M09). */
  CURRICULUM_MANAGE("curriculum:manage"),
  /** Take fee payments, issue receipts and close the day's cash (M06). */
  FEES_COLLECT("fees:collect"),
  /** Fee plans, charges, receipt cancellation, concession and refund requests, reports (M06). */
  FEES_MANAGE("fees:manage"),
  /** Approve fee concessions and refunds (M06). */
  FEES_APPROVE("fees:approve"),
  /** Staff records, staff attendance, leave approval and registers (M05). */
  HR_MANAGE("hr:manage"),
  /** Own attendance check-in, leave balance and leave applications (M05). */
  STAFF_SELF("staff:self"),
  /** Salaries, bank details, pay runs and payroll reports (M22). */
  PAYROLL_MANAGE("payroll:manage"),
  /** Confirm statutory rates, approve pay runs and record payment (M22). */
  PAYROLL_APPROVE("payroll:approve"),
  /** Vacancies, applicants, interviews, offers and joining (M39). */
  RECRUITMENT_MANAGE("recruitment:manage"),
  /** Publish vacancies, approve offers and waive joining checks (M39). */
  RECRUITMENT_APPROVE("recruitment:approve"),
  /** Training catalogue and records, appraisal cycles and who reviews whom (M40). */
  APPRAISAL_MANAGE("appraisal:manage"),
  /** Vehicles, crew, routes, seats and the day's trips (M14). */
  TRANSPORT_MANAGE("transport:manage"),
  /** Run trips and mark boarding on one's own routes (M14). */
  TRANSPORT_RIDE("transport:ride"),
  /** Visitor passes, releasing children and headcounts at the gate (M15). */
  GATE_OPERATE("gate:operate"),
  /** Watch list, custody cases, early collection decisions and incidents (M15). */
  GATE_MANAGE("gate:manage"),
  /** Student health records, nurse visits and medicines (M17). */
  HEALTH_MANAGE("health:manage"),
  /** Library catalogue, lending and fines (M18). */
  LIBRARY_MANAGE("library:manage"),
  /** ID card designs, photographs, issue and replacement (M44). */
  IDCARDS_MANAGE("idcards:manage"),
  /** Award house points, run one's own clubs and record achievements (M19). */
  ACTIVITIES_TAKE("activities:take"),
  /** Houses, clubs, teams, fixtures and every record of them (M19). */
  ACTIVITIES_MANAGE("activities:manage"),
  /** Record behaviour and see a student's record (M33). */
  BEHAVIOUR_LOG("behaviour:log"),
  /** Categories, follow-up steps, detentions and every pastoral note (M33). */
  BEHAVIOUR_MANAGE("behaviour:manage"),
  /** Referrals, support plans, sessions and reviews (M24). */
  SUPPORT_MANAGE("support:manage"),
  /** Propose trips and run the ones one is on (M35). */
  TRIPS_RUN("trips:run"),
  /** Approve trips and see every trip (M35). */
  TRIPS_APPROVE("trips:approve"),
  /** Check children in and out of after-school care (M36). */
  AFTERCARE_RUN("aftercare:run"),
  /** After-school programmes, bookings and charges (M36). */
  AFTERCARE_MANAGE("aftercare:manage"),
  /** Vendors, stock, purchase orders and assets (M21). */
  INVENTORY_MANAGE("inventory:manage"),
  /** Approve staff requests and purchase orders (M21). */
  PURCHASE_APPROVE("purchase:approve"),
  /** Sell at the school store counter and handle orders (M46). */
  STORE_SELL("store:sell"),
  /** Store products, sizes and prices (M46). */
  STORE_MANAGE("store:manage"),
  /** Serve meals, sell at the canteen and take wallet top-ups (M16). */
  CANTEEN_SERVE("canteen:serve"),
  /** Canteen items, menu, refunds and the meal register (M16). */
  CANTEEN_MANAGE("canteen:manage"),
  /** Roll calls, outings, visitors and messages of boarders (M20). */
  HOSTEL_RUN("hostel:run"),
  /** Hostels, rooms, beds and boarding charges (M20). */
  HOSTEL_MANAGE("hostel:manage"),
  /** Repairs, inspections, spaces and booking decisions (M41). */
  FACILITIES_MANAGE("facilities:manage"),
  /** Devices, loans, personal devices and IT requests (M42). */
  IT_MANAGE("it:manage"),
  /** Command centre and reports; each figure also needs the right to see it (M27). */
  ANALYTICS_VIEW("analytics:view"),
  /** One's own course spaces, lessons and quizzes (M23). */
  LMS_TEACH("lms:teach"),
  /** Every course space (M23). */
  LMS_MANAGE("lms:manage"),
  /** API keys, webhooks and data export to other systems (M29). */
  INTEGRATIONS_MANAGE("integrations:manage"),
  /** Group membership, sharing, policies and transfers between campuses (M30). */
  GROUP_MANAGE("group:manage"),
  /** Ask for drafts and approve one's own (M28). */
  AI_USE("ai:use"),
  /** Switch drafting help on or off and set its monthly limit (M28). */
  AI_MANAGE("ai:manage"),
  /** Alumni records, events, mentoring and gifts (M25). */
  ALUMNI_MANAGE("alumni:manage"),
  /** Programme setup, enrolment, approvals and transcripts (M38). */
  INTL_MANAGE("intl:manage"),
  /** Assess own programme courses and supervise projects (M38). */
  INTL_TEACH("intl:teach"),
  /** University and career counselling records (M37). */
  GUIDANCE_MANAGE("guidance:manage"),
  /** Read the audit log. */
  AUDIT_VIEW("audit:view");

  private final String authority;

  Permission(String authority) {
    this.authority = authority;
  }

  public String authority() {
    return authority;
  }
}
