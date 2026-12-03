# ShikshaBlox: School ERP (CLAUDE.md)

Multi-tenant, modular School ERP and school website platform by Aurora Blossom, for Indian schools (small and
medium first, international later). Each module (M01–M46) is licensed per plan. Product spec:
`docs/ShikshaBlox-Schools-ERP-v2.md` (module catalogue §5). Prices: `docs/PRICING-MATH.md`.

**Last updated: 2026-12-01** (all 46 modules built: 17 on `main`, 29 on stacked branches awaiting the owner's
check; `feat/m37-counselling` contains all of them; see `docs/PENDING-TESTING.md`). Update the module tables below
whenever a module changes.

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 3.5.16, Spring Modulith 1.4.14, Spring Security (JWT), Spring JDBC (`JdbcClient`, no JPA), virtual threads |
| Database | PostgreSQL 16 with Row-Level Security; Flyway migrations |
| Other backend libs | springdoc-openapi 2.10, AWS SDK v2 (S3), Google Cloud Storage, BouncyCastle (Argon2), json-schema-validator, OWASP HTML sanitizer |
| Frontend | Next.js 16.4.6 (App Router), React 19, TypeScript 5.9, Tailwind CSS 4, lucide-react |
| Monorepo | pnpm 10 workspace (Node 22+), Prettier, ESLint 9, Vitest 4 |
| Tests | JUnit 5 + Spring Modulith tests, Testcontainers (needs Docker), Playwright + axe |
| Build / format | Maven (`backend/mvnw`), Spotless (google-java-format) |
| Local stack | Docker Compose: postgres, redis, minio, mailpit, backend, site, admin, Caddy |
| Cloud | Google Cloud Run, Cloud SQL, Cloud Storage, Secret Manager, Cloud Build, Artifact Registry; Firebase Hosting (product website) |

## Repository layout

```
backend/                 Spring Boot modular monolith (com.shikshablox)
  platform/*             tenancy, identity, entitlement, config, audit, files, consent, notification, shared
  modules/*              one package per product module
  seed/                  demo data seeders (fictional schools), ordered with @Order
  resources/db/migration Flyway V2026_MM_DD_NNNN__name.sql
apps/site                Public school websites + parent portal (multi-tenant by host), port 3000
apps/admin               ShikshaBlox Studio (staff app + CMS), port 3001
apps/www                 shikshablox.com product website (static), port 3002
packages/ui              design system + CSS tokens (--sb-*)
packages/blocks          page block schemas (zod -> JSON Schema, shared with backend)
packages/api-client      TypeScript client generated from docs/api/openapi.json
packages/config          shared tsconfig / ESLint
infra/                   Caddy, Postgres/MinIO init, Next.js Dockerfile, gcp/ deploy scripts
scripts/                 helper scripts, incl. local-stack/ (testing without Docker)
e2e/                     Playwright specs and per-module staging check scripts (*-check.mjs)
docs/                    spec, ADRs 0001-0008, OpenAPI, pricing math, progress notes
```

## Architecture

- **Modular monolith** (ADR 0001). Modules are declared with `@ApplicationModule` in `package-info.java`;
  `ModularityTests` fails on illegal dependencies. Cross-module Java calls go through the other module's public
  top-level package. Note: student-facing modules read SIS tables (`student`, `class_section`,
  `student_enrolment`, `guardian`) directly in SQL, although ADR 0001 asks for table ownership.
- **Tenancy** (ADR 0002). Every tenant table has `organization_id` and `ENABLE` + `FORCE ROW LEVEL SECURITY`
  with `organization_id = sb_current_org() OR sb_is_system()`. Runtime DB role `sb_app` cannot bypass RLS;
  `sb_owner` runs Flyway. `TenantContext` sets the DB session variables on every connection checkout. The
  tenant is resolved server-side only (Host header for public pages, JWT membership for staff).
- **Auth** (ADR 0005). 15-minute JWT access + rotating refresh tokens in httpOnly SameSite=Strict cookies held by
  the Studio server (BFF). Email+password or email OTP; TOTP MFA for platform admins. Permissions are re-read
  from the DB on each request. Rate limits are in memory (single API instance).
- **Entitlements** (ADR 0007). `module_catalogue` + `plan` (WEB_FREE, WEB_PRO, LITE, STANDARD, GLOBAL) produce
  per-school `entitlement` rows. Services call `entitlements.requireModule(CODE)` / `hasModule(CODE)`.
- **Audit**: append-only `audit_log`, written through `AuditService`.
- **Files** (ADR 0006): private and public buckets, type detected from file signature, images re-encoded to WebP.
- **Visitor address**: `ClientAddressFilter` takes the address the hosting platform appended to `X-Forwarded-For`;
  `X-Client-IP` is believed only with `X-SB-Proxy` = `SB_PROXY_SECRET`. Web servers call `visitorHeaders()`.
- **Studio -> API**: client components call `sb()` (`apps/admin/src/lib/studio.ts`) -> `/api/backend/*` bridge ->
  `/api/admin/v1/*`. Writes need the `X-Studio: 1` header.
- **Parent portal**: phone + PIN accounts; `apps/site/src/app/api/portal/[...path]/route.ts` is an allow-list
  bridge to `/api/public/v1/portal/*` (token in an httpOnly cookie, writes need `X-Portal: 1`).
- **Site rendering** (ADR 0003): `apps/site/src/proxy.ts` rewrites to `/h/<host>/<path>`; ISR with signed
  on-demand revalidation.
- **Product website** (ADR 0008): static; the demo form posts to the public enquiry API as tenant `sb-sales`.

## Roles and permissions

`platform/identity/Role.java`, `Permission.java`. Roles: PLATFORM_SUPER_ADMIN, SCHOOL_ADMIN, CONTENT_APPROVER,
CONTENT_EDITOR, VIEWER, ADMISSIONS_COUNSELLOR, FRONT_OFFICE, TEACHER, EXAM_CELL, ACCOUNTANT, HR_MANAGER,
TRANSPORT_MANAGER, TRANSPORT_STAFF, SECURITY, NURSE, LIBRARIAN.

## Modules done (coded, on `main`, deployed to staging)

Depth built: small and medium school. International depth is not started.

### Platform foundations
Tenancy + RLS, identity/auth/MFA, entitlements, config hierarchy, audit log, media/storage, consent,
email notification (no SMTP on staging).

**Platform billing** (branch `feat/platform-billing`, on top of `feat/m37-counselling`; on staging since v64, 2026-12-03): package
`platform/billing`, `V2026_12_03_0052`, Studio `/billing` ("Schools & billing", platform admins only),
`/print/tax-invoice`, a "Subscription" panel on `/plan` for school admins, check `billing-check.mjs`. Platform API
`/api/platform/v1/billing/*` (`platform:manage`); the Studio bridge maps `platform/...` to it. School read API
`/api/admin/v1/billing` (`school:manage`). Records: our seller details (one row), each school's billing details,
subscription terms (plan, cycle, start and end date, list and agreed price, onboarding fee), GST tax invoices with
lines, and payments (with TDS). Rules: `TermRules` puts a school on the plan of its running term (daily at 06:05 IST
and after every change); 15 days' grace after the end date, then Web Free; a school without terms is never touched.
Terms of one school never overlap. `GstRules`: CGST + SGST when the school's state equals ours, else IGST (half-up
to the paisa); invoice numbers `<prefix>/26-27/0001`, gap-free per April-March year, at most 16 characters, dated in
order; GSTIN check character verified. Invoices and their lines cannot be changed or deleted (triggers, DELETE
revoked), only cancelled with a reason when unpaid; payments only voided; a period of a term is invoiced once.
Invoices need our details (legal name, GSTIN, state, address, SAC) filled in `/billing` first.
**Issued invoices are permanent and staging holds the real ones: the check issues invoices only with
`BILLING_LOCAL=1` on a throwaway database.**
Not in billing yet: credit notes, e-invoicing (IRN/QR, needed above ₹5 crore turnover), emailing invoices, online
payment, automatic renewal reminders by email, custom domain set-up from the form.

### Front door & engagement

| ID | Module | Package | Flyway | Studio | Public site / portal | Staging check (`e2e/`) |
|---|---|---|---|---|---|---|
| M01 | School Website & CMS | `website` | 0004, 0005 | Pages, Content, Media, Enquiries, Design | school site, preview | `tests/cms.spec.ts`, `site-audit.mjs` |
| M02 | Disclosure & compliance calendar | `disclosure` | 0008 | Compliance | disclosure pages | `compliance-check.mjs` |
| M03 | Admissions CRM + online applications | `admissions` | 0006, 0007 | Admissions | `/apply` | `applications-check.mjs`, `assignment-check.mjs` |
| M43 | Front office | `frontoffice` | 0009 | Front office | — | `front-office-check.mjs` |
| M26 | PTM, helpdesk, surveys | `engagement` | 0010 | Parents | `/ptm`, `/help`, `/survey/<slug>` | `engagement-check.mjs` |
| M13 | Communication hub | `comms` | 0011 | Messages | `/c/<token>` | `comms-check.mjs` |
| M12 | Parent portal | `portal` | 0013 | Students > Guardians | `/parent`, `/parent/setup` | `portal-check.mjs` |

### Student & academic core

| ID | Module | Package | Flyway | Studio | Portal / public | Staging check |
|---|---|---|---|---|---|---|
| M04 | Student information system | `sis` | 0012 | Students | children cards | `sis-check.mjs` |
| M07 | Attendance & leave | `attendance` | 0014 | Attendance | attendance, leave | `attendance-check.mjs` |
| M11 | Exams & report cards | `exams` | 0015 | Exams, print pages | results | `exams-check.mjs` |
| M32 | Certificates | `certificates` | 0016 | Certificates | requests, `/verify/<code>` | `certificates-check.mjs` |
| M10 | Homework | `homework` | 0017 | Homework | hand-in | `homework-check.mjs` |
| M08 | Timetable & substitutions | `timetable` | 0018 | Timetable | timetable | `timetable-check.mjs` |
| M09 | Curriculum & lesson plans | `curriculum` | 0019 | Curriculum | — | `curriculum-check.mjs` |
| M31 | Early years | `earlyyears` | 0020 | Early years | "Today at school" | `early-years-check.mjs` |
| M45 | External exam entries (Standard/Global) | `externalexams` | 0021 | Board entries | "Board & external exams" | `external-exams-check.mjs` |

Latest merged staging release: v50 (M06), staging check passed on 2026-11-30. Latest staging deployment: v64 (platform billing on top of v63: all 46
modules, from `feat/m37-counselling`, not merged).

### Finance & administration

| ID | Module | Package | Flyway | Studio | Portal | Check |
|---|---|---|---|---|---|---|
| M06 | Fees & finance | `fees` | V2026_11_30_0022 | Fees, `/print/fee-receipt` | "Fees" | `fees-check.mjs` |

Plans: LITE has plans, collection, dues, reminders and the UPI link; STANDARD/GLOBAL add late fees, concessions,
refunds, cashier closing and the accounting export. Permissions `fees:collect`, `fees:manage`, `fees:approve`; role
`ACCOUNTANT` (no approvals). Money rules: whole paise; `fee_charge` has a database check that concession + paid never
exceeds the amount; collection locks the student's charges and is idempotent by `requestId`; receipts are cancelled,
never deleted (DELETE is revoked); students with receipts can't be deleted. Late fee is fixed at the first payment
after the grace days. Concessions apply only to unpaid money.

Not in M06 yet: online payment gateway and auto-reconciliation (UPI payments are confirmed by staff), split
settlement, GST, TC / report-card holds for dues, Tally XML (CSV export only), deposits, multi-currency (international).

### Built, awaiting the owner's staging check

Branches are stacked (each contains the ones before it); fixes go on the newest branch, which is merged into
`main` once the checks pass. Owner's testing
tasks: `docs/PENDING-TESTING.md`. On 2026-11-30 the owner approved building further modules before testing.

| ID | Module | Package | Flyway | Studio | Check |
|---|---|---|---|---|---|
| M05 | Staff & HR (Standard/Global) | `staffhr` | V2026_11_30_0023 | Staff (`/staff`), My work (`/my-work`) | `staff-check.mjs` |

Permissions `hr:manage` (HR office, school admin) and `staff:self` (every school role except VIEWER). Staff records
may or may not be linked to a Studio sign-in. Approved full-day leave marks a teacher away in the timetable. The
monthly register and its CSV are the attendance/leave inputs for M22 payroll. Self check-in compares the phone's
location with the school's (it can be faked; biometrics are not connected). Lite gets HR only as a paid add-on
(spec §22.5), which has no purchase mechanism yet.

Not in M05 yet: biometric devices, geofence anti-spoofing, expat visas/permits (international), appraisal (M40).

**M22 Payroll** (Standard/Global): package `payroll`, `V2026_11_30_0024`, Studio `/payroll`, `/print/payslip`,
`/print/salary-statement`, "My payslips" on `/my-work`, check `payroll-check.mjs`. Needs M05 (calls
`StaffAttendanceService.payrollDays`). Permissions `payroll:manage` (admin, accountant, HR) and `payroll:approve`
(admin). Rules: paise; database triggers stop changes to payslips of approved months; approval requires confirmed
statutory settings and unchanged figures; bank changes after approval are flagged; account numbers are never sent back
to the screen in full. Statutory defaults are examples the school must confirm.
Not in M22 yet: salary advances/loans, full-and-final settlement, gratuity, PF admin charges, old tax regime and
surcharge, portal/bank upload formats, emailing payslips, expat pay (international).

**M39 Recruitment** (Global; add-on for Standard, granted to the demo school by `DemoRecruitmentSeeder` through
`EntitlementService.grantAddOn`, and removed if a plan is applied again): package `recruitment`,
`V2026_11_30_0025`, Studio `/recruitment`, `/print/offer-letter`, "My interviews" on `/my-work`, public careers
block plus `/jobs/<id>` and `/api/job-application/<id>` on school sites, check `recruitment-check.mjs`. Needs M05
(`StaffService` creates the staff record). Permissions `recruitment:manage` (admin, HR) and `recruitment:approve`
(admin: publish vacancies, approve offers, waive required joining checks). The careers list is cached for 60 s.
Not in M39 yet: emailing offer letters, e-signature, overseas hiring and work permits (international), automatic
erasure of old applications.

**M40 Staff growth & appraisal** (Global; add-on for Standard, granted to the demo school): package `growth`,
`V2026_11_30_0026`, Studio `/growth` (nav "Appraisal"), `/my-work/growth`, check `growth-check.mjs`. Needs M05;
shows M09 classroom observations when present. Permission `appraisal:manage` (admin, HR). Rules: nobody verifies
their own training or picks their own reviewer; drafts are private to their writer; peers are anonymous to the person
and shown only when at least two replied; a closed cycle is deleted only by a school admin typing its name.
Not in M40 yet: training sessions with enrolment, reminders by message, 360-degree questionnaires, IB workshop
categories (international).

**M14 Transport** (Standard/Global): package `transport`, `V2026_11_30_0027`, Studio `/transport` and `/my-trips`
(attendant's phone, marks queued offline in `localStorage`), "School transport" on the parent portal, check
`transport-check.mjs`. Needs M04; uses M06 (`FeeService.addCharge`) and M13 (`BroadcastService.alert`) when present.
Roles `TRANSPORT_MANAGER`, `TRANSPORT_STAFF`; permissions `transport:manage`, `transport:ride` (own routes only);
route fees need `fees:manage`. Rules: seats within vehicle capacity; expired fitness, permit, insurance or licence
stops a trip unless a manager gives a reason; a trip ends only when every child is accounted for and the vehicle is
confirmed empty; delay and tracking link are shown to a parent only while their child is waiting or on board.
Not in M14 yet: live GPS (only a vendor tracking link), RFID, speed / route alerts, route optimisation.

**M15 Gate, visitor & pickup safety** (Standard/Global): package `gate`, `V2026_11_30_0028`, Studio `/gate`,
`/print/visitor-pass`, "Visitors I'm expecting" on `/my-work`, "Collecting your child" on the parent portal, check
`gate-check.mjs`. Needs M04; reads M07 attendance and leave, M05 staff attendance and M31 pickup adults. Role
`SECURITY`; permissions `gate:operate` (security, front office, admin), `gate:manage` (front office, admin); teachers
mark headcounts with `attendance:mark`. Rules: a child leaves once a day; release needs a pass code or an authorised
adult whose identity was checked; custody restrictions and unlisted collectors need the office and a reason; watch
list matches are refused and logged; incident entries cannot be edited or deleted (database trigger).
Not in M15 yet: camera QR scanning (the code is typed or read by a keyboard scanner), visitor photos, host
notifications, offline gate log, biometric or RFID gates.

**M17 Health room** (Standard/Global): package `health`, `V2026_11_30_0029`, Studio `/health`, "Health room" on the
parent portal, check `health-check.mjs`. Needs M04; uses M13 (`BroadcastService.alert`) when present. Role `NURSE`;
permission `health:manage` (nurse, school admin). Rules: a dose needs standing parent consent (portal, or paper
recorded with where the form is kept), within its dates and daily limit; dose rows cannot be updated or deleted by
the application; parent notices never state the complaint; opening records is audited. Lite gets it only as a paid
add-on (spec §22.5), which has no purchase mechanism yet.
Not in M17 yet: health-check campaigns for a whole class, immunisation schedules and due reminders, document
uploads, medicine stock (M21), showing allergies to teachers beyond the SIS medical alert.

**M18 Library** (Standard/Global): package `library`, `V2026_11_30_0030`, Studio `/library`,
`/print/library-labels`, "My library" on `/my-work`, "Library" on the parent portal, check `library-check.mjs`. Needs
M04; uses M05 (staff borrowers), M06 (fines to fees) and M13 (overdue reminders) when present; M32 transfer
certificates are held while a book is out or a fine is due (`ReaderService.clearance`). Role `LIBRARIAN`; permission
`library:manage` (librarian, school admin); adding a fine to fees needs `fees:manage`. Rules: a copy is with one
borrower at a time (unique index); out / held is derived from loans and reservations; free copies are held for the
oldest reservation; limits and overdue books block lending; titles with lending history are not deleted.
Not in M18 yet: RFID, ISBN lookup, camera scanning (a keyboard scanner or typing is used), stock-taking, periodical
issue tracking, MARC import.

**M44 Digital ID cards** (Standard/Global): package `idcards`, `V2026_11_30_0031`, Studio `/id-cards`,
`/print/id-cards`, "My ID card" on `/my-work`, "ID cards" on the parent portal, public `/id/<code>` on school sites,
check `idcards-check.mjs`. Needs M04; uses M05 (staff cards), M06 (replacement fee) and M18 (the library desk accepts a
card). Permission `idcards:manage` (front office, school admin); `gate:operate` may check a card. Rules: one working
card per person and one per chip number (unique indexes); the public QR page never names the holder; photographs are in
private storage; a parent can block their own child's card.
Not in M44 yet: writing RFID/NFC chips, vendor-specific print templates, photo cropping, visitor cards (M15 passes cover
visitors).

**M19 Activities, sports & houses** (all plans; Lite has houses, points and achievements): package `activities`,
`V2026_12_01_0032`, Studio `/activities`, `/print/achievement-certificate`, portal section via `x/activities`, check
`activities-check.mjs`. Permissions `activities:take` (teachers: points 1-10, own groups, achievements) and
`activities:manage` (admin: houses, groups, any points -50..100). Rules: points are cancelled, never deleted (own
entry, same day, unless manager); a full group has a waiting list and the longest wait gets the next place; parents sign
up only where sign-up is open.
Not in M19 yet: term-wise registration windows, fees for activities (M36), M32 certificate templates, galleries.

**M33 Behaviour & pastoral care** (all plans; Lite records only): package `behaviour`, `V2026_12_01_0033`, Studio
`/behaviour`, portal section `x/behaviour`, check `behaviour-check.mjs`. Uses M19 (`HouseService.credit`) when present.
Permissions `behaviour:log` (teachers, admin) and `behaviour:manage` (admin). Rules: entries are cancelled with a
reason, never edited; praise is shared with families unless switched off, concerns only when chosen; follow-up steps
only suggest; detentions need the office; pastoral notes are read by their writer and managers and never by families.
Not in M33 yet: parent messages, term reports, class-wide entry, links to attendance.

**M34 Safeguarding & child protection** (all plans; Lite: reporting and cases): package `safeguarding`,
`V2026_12_01_0034`, Studio `/safeguarding` (every staff member), check `safeguarding-check.mjs`. Role
`SAFEGUARDING_LEAD` is only a sign-in: access comes from the appointed team (`safeguarding_member`) and per-case
grants, never from a role (`AccessRules`). Rules: whoever a concern is about never sees it; others get "not found";
every opening is audited; reports and chronology cannot be rewritten or deleted (triggers, DELETE revoked); an
administrator outside the team sees numbers only and may take one hour of emergency access, written into the case; a
student with a record cannot be deleted; nothing is shown to parents.
Not in M34 yet: alerts to the lead's phone, body maps and attachments, retention schedule and export for transfers,
staff safeguarding training records (use M40), committee minutes templates.

**M24 Counselling, inclusion & student support** (Global; add-on elsewhere, granted to the demo school): package
`support`, `V2026_12_01_0035`, Studio `/support`, portal section `x/support`, check `support-check.mjs`. Role
`COUNSELLOR` (also behaviour logging and management); permission `support:manage` (counsellor, admin). Rules: any
staff member refers; teachers see only the classroom adjustment of running non-counselling plans; a confidential
session note is read only by its writer (database refuses updates to sessions); the family sees only a plan marked as
shared, with its own summary, and their agreement is cleared when the wording changes.
Not in M24 yet: plan templates, document attachments, timetable of sessions, M34 restricted referrals, exam-board
access arrangement exports.

**M35 Trips, excursions & permissions** (Standard/Global): package `trips` (`Excursion*` classes; M14 has bus
"trips"), `V2026_12_01_0036`, Studio `/trips` (menu "Excursions"), `/print/trip-pack`, portal section `x/trips`, check
`trips-check.mjs`. Uses M06 (`FeeService.addCharge`) and reads M17 health profiles when present. Permissions
`trips:run` (teachers) and `trips:approve` (admin). Rules: approval needs a leader, a risk assessment and an emergency
number; a change of place, time or charge cancels approval and consent; only consented students are counted, charged
and put in the medical pack; only the trip's staff or an approver open it, and each pack opening is audited; the log
cannot be edited.
Not in M35 yet: offline headcounts (print or save the pack instead), online payment, overseas passport and visa
details, drawn signatures (a typed name is recorded).

**M36 After-school & day-care** (Global; add-on elsewhere, granted to the demo school): package `aftercare`,
`V2026_12_01_0037`, Studio `/aftercare`, portal section `x/aftercare`, check `aftercare-check.mjs`. Uses M06 for
charges. Permissions `aftercare:run` (teachers, front office: check-in and collection) and `aftercare:manage` (admin).
Rules: first-come or one draw after booking closes; waiting lists move up automatically; a collection records who
collected; day-care hours round up to half hours per day and are charged only after the month ends; one charge per
student, programme and period.
Not in M36 yet: external provider sign-in, authorised-collector check against the M15 list, late-collection fees,
online payment.

**M21 Procurement & inventory** (Standard: vendors, stock, requests, orders; Global adds assets, maintenance and the
purchase export): package `inventory`, `V2026_12_01_0038`, Studio `/inventory` (menu "Stores"), check
`inventory-check.mjs`. Role `STORE_KEEPER`; permissions `inventory:manage` (store keeper, admin) and
`purchase:approve` (admin); every staff member can ask for things. Rules: stock is the sum of movements, which cannot
be changed or deleted, and never goes below zero (item row locked); orders are approved before goods are received and
over-receipt is refused; a disposed asset is frozen. CSV cells are protected against spreadsheet formulas.
Not in M21 yet: quotations comparison, vendor payments and ledger, stock locations, barcode scanning, depreciation,
Tally XML.

**M46 School store & POS** (Global; add-on elsewhere, granted to the demo school): package `store`,
`V2026_12_01_0039`, Studio `/store`, `/print/store-receipt`, portal section `x/store`, check `store-check.mjs`. Needs
M21 (sales are stock movements); uses M06 to add a sale to a fee account. Permissions `store:sell` (store keeper,
accountant, admin) and `store:manage` (store keeper, admin). Rules: a size takes one or more stock items (kits); a
sale is idempotent by `requestId` and never oversells; receipts and returns cannot be deleted; pre-orders keep the
price shown to the parent and are paid at the counter.
Not in M46 yet: online payment, barcode scanning, GST invoices, exchanges in one step, wallet payment (M16),
automatic fee credit when a fees sale is returned (adjust it in Fees).

**M16 Meals & canteen** (Global; add-on elsewhere, granted to the demo school): package `meals`,
`V2026_12_01_0040`, Studio `/meals`, portal section `x/meals`, check `meals-check.mjs`. Role `CANTEEN`; permissions
`canteen:serve` (canteen, accountant, admin) and `canteen:manage` (canteen, admin). Rules: a dish with an allergen the
child must avoid is refused; the wallet is the sum of entries that cannot be changed, never goes below zero, is
idempotent by `requestId` and respects the parent's daily limit; only today's purchase can be undone; serving screens
warn per child (including health-room allergies); a student with wallet history cannot be deleted.
Not in M16 yet: online top-up, meal-plan subscriptions and their billing, kitchen stock from M21, government
PM POSHAN report formats, offline counter.

**M20 Hostel & boarding** (add-on; listed under Global so it can be granted, as the demo school has it): package
`hostel`, `V2026_12_01_0041`, Studio `/hostel`, portal section `x/hostel`, check `hostel-check.mjs`. Needs M04; uses
M06 for charges. Role `WARDEN`; permissions `hostel:run` and `hostel:manage` (warden, admin). Rules: one bed per
boarder and one boarder per bed (unique indexes); boys' / girls' houses refuse the other; outings go asked, approved,
out, back and cannot overlap; a roll call is saved only when everyone is marked; one boarding charge per boarder and
month.
Not in M20 yet: night alerts for unaccounted boarders, gate (M15) link for sign-out, mess menus and billing, health
rounds, a limit of wardens to their own house.

**M41 Facilities, maintenance & bookings** (Global; add-on elsewhere, granted to the demo school): package
`facilities`, `V2026_12_01_0042`, Studio `/facilities`, check `facilities-check.mjs`. Uses M21 vendors when present.
Role `FACILITIES_MANAGER`; permission `facilities:manage`; every staff member reports and books. Rules: due time by
priority (4 h, 1, 3, 7 days) counted from when it was raised; a space is never double booked (space row locked);
spaces can require approval; inspection records cannot be changed; a failed inspection stays due.
Not in M41 yet: parent or student reports, photos, reminders by message, recurring bookings, external hire billing.

**M42 IT assets & devices** (Global; add-on elsewhere, granted to the demo school): package `itassets`,
`V2026_12_01_0043`, Studio `/it` ("IT desk"), portal section `x/devices`, check `it-check.mjs`. Role `IT_ADMIN`;
permission `it:manage`; every staff member sees their loans, registers a device and asks for help. Rules: a device is
with one borrower (unique index); only a working device is lent; the borrower (staff or parent) accepts the current
rules; personal devices need accepted rules (four at most); a student with loan history cannot be deleted.
Not in M42 yet: MDM integration (Google Admin, Intune, Jamf), damage charges, network access control from the BYOD
list.

**M27 Analytics & command centre** (all plans; Lite: command centre only): package `analytics`, `V2026_12_01_0044`,
Studio `/analytics`, check `analytics-check.mjs`. Reads other modules' tables. Permission `analytics:view` (admin,
accountant); every figure, chart and dataset also needs its own module and permission. Rules: each figure carries its
definition; the report builder runs only the fixed datasets and columns in `Datasets.java` (no free SQL), returns at
most 5,000 rows, audits each run and protects CSV cells against formulas.
Not in M27 yet: scheduled reports by email, charts inside custom reports, subject and teacher trends, campus
comparison (M30), BI warehouse export.

**M23 LMS & virtual classroom** (Global; add-on elsewhere, granted to the demo school): package `lms`,
`V2026_12_01_0045`, Studio `/learning`, portal section `x/learning`, check `learning-check.mjs`. Learners use the
family portal (students have no sign-in). Permissions `lms:teach` (teachers, exam cell: own courses) and `lms:manage`
(admin). Rules: only `https://` links; a quiz is published only with questions; right answers are sent only when no
attempt is left or it has closed; questions are locked once answered; a course with attempts is not deleted.
Not in M23 yet: student sign-ins, file uploads (use M10 homework), built-in video calls (a link to the school's tool),
question banks, written-answer questions, LTI and OneRoster (OneRoster export comes with M29).

**M29 Integrations & developer platform** (Global; add-on elsewhere, granted to the demo school): package
`integrations`, `V2026_12_01_0046`, Studio `/integrations`, data API `/api/public/v1/integrations/*` (header
`X-Api-Key`), check `integrations-check.mjs`. Permission `integrations:manage` (admin). Rules: keys are stored only
as hashes and shown once, with scopes, revocation and a rate limit; webhooks are `https` to public hosts only
(`WebhookGuard`, rechecked at every send, no redirects), signed with HMAC-SHA256, carry the event and record id with
no personal data, are queued from the audit log and retried; the OneRoster-style CSV export is audited.
Not in M29 yet: payment, biometric, accounting and messaging connectors (need provider accounts), SSO, write APIs,
LTI, an API reference page. Webhooks are sent only while an API instance is running (Cloud Run may idle); a name that
changes its address between the check and the send is not defended against.

**M30 Multi-campus & group control** (add-on; listed under Global so it can be granted, as Greenfield has it):
package `campusgroup`, `V2026_12_01_0047`, Studio `/group`, check `group-check.mjs`. A group links separate school
organisations. Permission `group:manage` (admin). Demo: Greenfield leads a group with a second fictional school
`greenfield-north` (sign-in `admin@greenfield-north.test`). Rules: a school joins only by accepting an invitation made
with its code, and chooses what totals to share; the lead sees totals, never records; every cross-school read or write
goes through the `across` / `inSchool` helpers in `GroupService`, each limited to the caller's group; a transfer sends
name, class, birth date and parent contacts only, creates the student when the receiver accepts, and then marks them
withdrawn at the sender; leaving ends sharing, policies and open offers.
Not in M30 yet: campus-wide user roles and one sign-in across schools, central settings and website templates, staff
transfers, group fee or academic analytics beyond the totals, transfer of marks and attendance history.

**M28 AI co-pilots** (add-on; listed under Global so it can be granted, as the demo school has it): package
`assistant`, `V2026_12_01_0048`, Studio `/assistant`, check `assistant-check.mjs`. **No AI provider is connected:**
`TemplateWriter` (the test writer behind the `AiProvider` interface) arranges the person's points and records into
templates and calls nothing outside. Permissions `ai:use` (teachers, exam cell, front office, editors, admin) and
`ai:manage` (admin). Rules: nothing is sent or published from here; only the writer approves their draft; a report
comment shows the records it rests on and carries a first name only; the school can switch it off and caps drafts per
month; every request and decision is recorded.
Not in M28 yet: a real AI provider (needs the owner's account and a data-protection decision), search, anomaly
detection, natural-language analytics, translation, document reading, credit billing.

**M25 Alumni & community** (Global; add-on elsewhere, granted to the demo school): package `alumni`,
`V2026_12_01_0049`, Studio `/alumni`, school website `/alumni` (a CMS page with that name is kept above the forms),
check `alumni-check.mjs`. Permission `alumni:manage` (admin, front office). Rules: website registrations need consent,
are rate limited and wait for the office; the contact CSV lists only verified people who agreed; one reply per
telephone number per event, within its places; gifts are a record only, cancelled and never deleted; former students
brought in from the SIS carry a parent's contact and are not marked as contactable.
Not in M25 yet: alumni sign-in and member directory for alumni, emailing alumni, online giving and receipts (80G),
job board, class reunions pages.

**M38 International programmes** (Global; add-on elsewhere, granted to the demo school): package `programmes`,
`V2026_12_01_0050`, Studio `/programmes`, `/print/transcript`, portal section `x/programme`, check
`programmes-check.mjs`. Role `PROGRAMME_COORDINATOR`; permissions `intl:manage` (coordinator, admin) and
`intl:teach` (teachers, exam cell: own courses and supervision only). Grading models: four criteria with boundaries
to 1-7, 1-7, A*-G, 9-1, 1-5, A+-F with credits and GPA, narrative (`GradeRules`, unit tested). Rules: results are
drafts until the coordinator approves and families see only approved ones; a predicted grade is decided by someone
other than its proposer and its history cannot be rewritten (database trigger, DELETE revoked); the diploma check is
labelled indicative; nothing claims an IB, Cambridge or College Board endorsement.
Not in M38 yet: unit planners and programmes of inquiry (PYP/MYP planning), IB CP structure, Cambridge components
and tiers, evidence portfolios and file uploads, accreditation evidence library, grade-equivalence mapping, exam
board upload formats (M45 holds entries), student sign-ins.

**M37 University & career counselling** (Global; add-on elsewhere, granted to the demo school): package `guidance`,
`V2026_12_01_0051`, Studio `/guidance` (menu "Universities"), "Documents asked of me" on `/my-work`, portal section
`x/guidance`, check `guidance-check.mjs`. Permission `guidance:manage` (counsellor, admin); any staff member answers
the requests assigned to them. Rules: documents are marked sent only while the family's consent stands (portal, or a
signed form with where it is kept); private notes never reach families or the staff asked for documents; application
steps follow `GuidanceRules`; one accepted place per student; an application past the shortlist is kept; opening a
record is audited; the interest survey is our own 18 statements and is labelled as not psychometric.
Not in M37 yet: university database, application platform exports or integrations (Common App, UCAS: to validate),
storing or sending recommendation letters, reminders by message, student sign-ins.

### Product website
`apps/www` is **live at https://shikshablox.com** (since 2026-11-30).

## Build status

All 46 modules are built (2026-12-01). Depth that is still missing is listed per module under "Not in ... yet".
Dependencies and the order they were built in: `docs/MODULE-PLAN.md`.

Before merging to `main` (state on 2026-12-01):
- Fixed: the format check, the API document (nested records are now named `Outer.Inner`), spoofable visitor
  addresses, and out-of-date tests. Every CI step passes locally except starting the Docker stack, which needs Docker;
  CI itself runs only on a pull request or a push to `main`, so it has not run on this branch.
- Moriah's website and the production product website still run releases that do not send the proxy secret. The
  staging API lets their public forms keep naming the address (`SB_UNSIGNED_CLIENT_IP_HOSTS`). Remove each host from
  `infra/gcp/deploy-staging.sh` after redeploying that website.
- Before the next production website release, check how many `X-Forwarded-For` entries Firebase Hosting adds after
  the visitor's and set `TRUSTED_PROXY_HOPS` (see `infra/gcp/deploy-www-prod.sh`), or visitors share one limit.
- The proxy secret reuses `site-revalidate-secret` so that nothing new is billed.

Test-mode placeholders the owner is arranging (do not treat as blockers): WhatsApp Business + DLT SMS (comms runs
in TEST provider mode), certificate e-sign, QR/RFID/biometric attendance, question bank / OMR / seating / HPC.

## Adding a module (checklist)

1. Package `modules/<name>` with `package-info.java` (`@ApplicationModule`), service, controller.
2. Flyway migration: tables with RLS policies, `module_catalogue` row, plan entitlements, backfill for existing
   schools. Use `AS` when a column alias is a Postgres keyword (for example `DAY`).
3. Permission/role changes in `platform/identity` if needed.
4. Studio route `apps/admin/src/app/(studio)/<route>/{page.tsx,<route>-page.tsx}`; nav item in
   `(studio)/layout.tsx`; labels in `(studio)/plan/page.tsx` (`FEATURE_LABEL`, `MODULE_LABEL`).
5. Parent portal: API in `modules/portal`, add the path to the allow-list route, section in `Portal.tsx`.
6. Greenfield demo seeder in `seed/` (idempotent, tolerates partial runs).
7. Unit tests; `e2e/<name>-check.mjs` that cleans up after itself.
8. Branch `feat/mNN-name`, deploy to staging, run the check, then merge to `main`.

## Commands

```powershell
cd backend; .\mvnw spotless:apply      # format Java
cd backend; .\mvnw test                # unit + modularity tests (no Docker needed)
cd backend; .\mvnw verify              # adds Testcontainers integration tests (Docker)
pnpm lint; pnpm typecheck; pnpm test; pnpm build
docker compose up --build              # full local stack (see README.md)
```

Docker is not running on the development machine, so `*IT` tests fail there. `bash scripts/local-stack/run.sh it`
runs everything CI runs for the backend against a throwaway local PostgreSQL (it also rewrites
`docs/api/openapi.json`; follow with `pnpm api:generate` after API changes). Without a database, run
`.\mvnw test "-Dtest=!*IT" "-Dsurefire.failIfNoSpecifiedTests=false"`. To exercise migrations, seed data and the
`e2e/*-check.mjs` scripts before deploying, use the Docker-free stack in `scripts/local-stack/README.md`.

## Environments

GCP project `project-87cd233e-951b-43e4-886` (display name "ShikshaBlox"), region `asia-south1`. gcloud's default
project belongs to another product (ClinicFlow): **always pass `--project`, never touch that project.**

| What | Cloud Run service / URL |
|---|---|
| Production product website | `shikshablox-web` -> https://shikshablox.com (Firebase Hosting rewrite) |
| API | https://shikshablox-api-914241661718.asia-south1.run.app |
| Studio | https://shikshablox-studio-914241661718.asia-south1.run.app |
| Greenfield demo school | https://greenfield-914241661718.asia-south1.run.app |
| First customer site | https://moriah-914241661718.asia-south1.run.app |
| Staging product website | https://shikshablox-www-914241661718.asia-south1.run.app (noindex) |

**The staging API and database (`sb-staging-pg`) also serve production lead capture from shikshablox.com.** A
staging backend deploy affects the live demo form, and deleting that database breaks it.

```bash
# Staging (Git Bash)
gcloud builds submit --project <project> --region asia-south1 --config infra/gcp/cloudbuild.yaml --substitutions=_TAG=vN .
TAG=vN ONLY=api bash infra/gcp/deploy-staging.sh      # also: site | demo | studio | www

# Module check on staging (run by the owner: it reads the demo sign-in value from Secret Manager)
node e2e/staging-check.mjs <module>
node e2e/staging-check-all.mjs                        # all pending modules, paced; over an hour

# Production website
gcloud builds submit --project <project> --region asia-south1 --config infra/gcp/cloudbuild-www.yaml --substitutions=_TAG=prodN .
TAG=prodN bash infra/gcp/deploy-www-prod.sh
python -I infra/gcp/publish-www.py                    # required: releases and clears the CDN cache
```

The demo password is in Secret Manager (`seed-password`). Never commit secrets. Demo users are
`<role>@greenfield.test`; the demo parent is seeded by `DemoPortalSeeder`.

## Gotchas

- Staff sign-in is limited to 10 per account per 15 minutes and parent set-up to 10 per address: run module checks
  in groups of about six and restart the local stack between groups.
- Private files that belong to a student or staff member must be added to the key query in `SisService.delete` /
  `StaffService.delete`, or they stay in storage after the record is deleted.
- A route that calls the API for a visitor sends `visitorHeaders(request.headers)`; never read the first
  `X-Forwarded-For` entry. The Studio, the sites and the product website need `SB_PROXY_SECRET`, or all their
  visitors share one rate limit.
- A new controller record is named `Outer.Inner` in the API document; `SchemaNamesTest` keeps names unique.
- Never call `TenantContext.callAsSystem/runAsSystem` inside a transaction (it throws). RLS already lets a school
  read its own staff and role rows.
- `JdbcClient ... .query(mapper).optional()` with a mapper returning null gives an empty Optional.
- Studio `inputCls` includes `w-full`; width overrides need the `!` suffix (`w-auto!`).
- This Next.js version differs from older docs: see `apps/*/AGENTS.md` and `node_modules/next/dist/docs/`.
- Parent portal setup is rate limited (10 per 15 minutes per IP); back-to-back checks can trip it.
- Git Bash rewrites `/path` arguments: prefix `MSYS_NO_PATHCONV=1`.
- Tailwind v4: custom component CSS belongs in `@layer components`.
- JDK HttpClient must use HTTP/1.1 to call Next.js.

## Rules from the product owner

- shikshablox.com shows no release dates, roadmap, "pre-book" or "coming soon", and no real school's name or
  photos (use the fictional Greenfield Demo School). `e2e/tests/www.spec.ts` enforces this.
- Keep infrastructure spend minimal; ask before creating anything that bills. Prices must stay margin-positive.
- Test on phones and desktops before calling something ready.
- Git: `main` on GitHub `appsdevpreneur369-ai/ShikshaBlox`; feature commits use the author
  `ShikshaBlox Dev <dev@shikshablox.local>`.
