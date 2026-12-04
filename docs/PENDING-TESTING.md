# Pending testing (owner's tasks)

Testing that needs you, one section per module. Test in this order: each module is built on top of the one before it.

**How to record a result:** tick the box and add the date, or paste the output to Claude. A module is merged into
`main` only after its staging check passes. Until then it stays on its own branch (each branch includes the ones
before it).

## Test everything in one go

All 46 modules are built. Staging runs release v63, which contains every module below.

1. In a normal terminal (not with `!`, it takes more than an hour), from `D:\ShikshaBlox-Schools-ERP`:

   ```
   node e2e/staging-check-all.mjs
   ```

   It runs the 29 pending checks, pauses for the sign-in limits and ends with a list of passed and failed modules.
   Run it between 07:00 and 21:00 India time if you add `--all` (the attendance check needs school hours).
2. Paste the final list (and any failure text) to Claude.
3. Do the walkthroughs below in your own time, in order.
4. When all is well, the newest branch `feat/m37-counselling` is merged into `main`; it contains all the others.

All 46 module checks passed on the development machine on 2026-12-01. That is not a staging result.

### Fixed on 2026-12-01 (release v63)

- Sign-in and public form limits can no longer be got round by faking the visitor's address. Checked on staging.
- The problems that would have failed GitHub's automatic checks are fixed. Every step passes on the development
  machine except starting the Docker version, which it cannot run. GitHub has not run the checks on this branch yet.

### Yours to do or decide (none of these blocks your testing)

- [ ] After your testing, open a pull request from `feat/m37-counselling` to `main` so GitHub runs its checks before
      the merge.
- [ ] Moriah's website: redeploy it when you are happy for it to change. Until then its public forms behave as before.
- [ ] shikshablox.com: same. Before that release the address setting for Firebase Hosting must be checked.
- [ ] Separate production database for live schools, when you want it (added 2026-12-04). Moriah School is live on
      https://moriaheducation.in, but it still runs on the staging API and the staging database `sb-staging-pg`, as
      does the demo form on shikshablox.com. Until a production stack exists: never delete `sb-staging-pg`, and remember
      that every staging API deploy (and any staging test data) also touches Moriah's live site. A production
      database and API would add a monthly bill (Cloud SQL), so tell us when to set it up; Moriah's data would then be
      moved across and its website pointed at the new API.

## Platform billing (onboarding form, plan dates, GST invoices), built 2026-12-03

Branch `feat/platform-billing` (on top of `feat/m37-counselling`). Passed on the development machine. On staging since v64 (API and Studio, 2026-12-03); the database change was applied there.

- [ ] Give Claude: your GSTIN and registered state, the SAC code your CA wants, whether Moriah gets the founding
      price (₹5,999 for year 1), and Moriah's GSTIN if it has one.
- [ ] After it is deployed: Studio > Schools & billing > Our invoice details: fill them in.
- [ ] Onboard Moriah: Schools & billing > Moriah > Onboard (Web Pro, start and end date, price).
- [ ] Issue the first invoice from Moriah's term, open Print / PDF and check it with your CA before sending it.
      An issued invoice can only be cancelled, never deleted, and its number stays used.

## Status at a glance

| # | Module | Branch | Automated staging check | Your walkthrough | Merged to `main` |
|---|---|---|---|---|---|
| 1 | M05 Staff & HR | `feat/m05-staff-hr` | [ ] | [ ] | [ ] |
| 2 | M22 Payroll | `feat/m22-payroll` | [ ] | [ ] | [ ] |
| 3 | M39 Recruitment | `feat/m39-recruitment` | [ ] | [ ] | [ ] |
| 4 | M40 Staff growth & appraisal | `feat/m40-growth` | [ ] | [ ] | [ ] |
| 5 | M14 Transport | `feat/m14-transport` | [ ] | [ ] | [ ] |
| 6 | M15 Gate & visitor safety | `feat/m15-gate` | [ ] | [ ] | [ ] |
| 7 | M17 Health room | `feat/m17-health` | [ ] | [ ] | [ ] |
| 8 | M18 Library | `feat/m18-library` | [ ] | [ ] | [ ] |
| 9 | M44 Digital ID cards | `feat/m44-idcards` | [ ] | [ ] | [ ] |
| 10 | M19 Activities, sports & houses | `feat/m19-activities` | [ ] | [ ] | [ ] |
| 11 | M33 Behaviour & pastoral care | `feat/m33-behaviour` | [ ] | [ ] | [ ] |
| 12 | M34 Safeguarding | `feat/m34-safeguarding` | [ ] | [ ] | [ ] |
| 13 | M24 Counselling & inclusion | `feat/m24-support` | [ ] | [ ] | [ ] |
| 14 | M35 Trips & permissions | `feat/m35-trips` | [ ] | [ ] | [ ] |
| 15 | M36 After-school & day-care | `feat/m36-aftercare` | [ ] | [ ] | [ ] |
| 16 | M21 Procurement & inventory | `feat/m21-inventory` | [ ] | [ ] | [ ] |
| 17 | M46 School store | `feat/m46-store` | [ ] | [ ] | [ ] |
| 18 | M16 Meals & canteen | `feat/m16-meals` | [ ] | [ ] | [ ] |
| 19 | M20 Hostel & boarding | `feat/m20-hostel` | [ ] | [ ] | [ ] |
| 20 | M41 Facilities & bookings | `feat/m41-facilities` | [ ] | [ ] | [ ] |
| 21 | M42 IT assets & devices | `feat/m42-itassets` | [ ] | [ ] | [ ] |
| 22 | M27 Analytics & command centre | `feat/m27-analytics` | [ ] | [ ] | [ ] |
| 23 | M23 Learning (LMS) | `feat/m23-lms` | [ ] | [ ] | [ ] |
| 24 | M29 Integrations | `feat/m29-integrations` | [ ] | [ ] | [ ] |
| 25 | M30 Multi-campus & group | `feat/m30-campus` | [ ] | [ ] | [ ] |
| 26 | M28 AI co-pilots | `feat/m28-assistant` | [ ] | [ ] | [ ] |
| 27 | M25 Alumni & community | `feat/m25-alumni` | [ ] | [ ] | [ ] |
| 28 | M38 International programmes | `feat/m38-international` | [ ] | [ ] | [ ] |
| 29 | M37 University & career counselling | `feat/m37-counselling` | [ ] | [ ] | [ ] |

Already tested and merged: everything up to M45 External exams and M06 Fees (checks passed on staging).

## Before you start

- Run commands from the repository folder `D:\ShikshaBlox-Schools-ERP` (type them in Claude Code with a leading `!`).
- The checks read the demo password from Secret Manager with your gcloud sign-in. They never print it.
- Each check creates its own test records and removes them at the end.
- Staging Studio: https://shikshablox-studio-914241661718.asia-south1.run.app
- Parent portal (Greenfield Demo School): https://greenfield-914241661718.asia-south1.run.app/parent
- Sign in as `<role>@greenfield.test` with the usual demo password.
- The first page can take a few seconds while staging wakes up.

---

## 1. M05 Staff & HR

### Automated check

```
node e2e/staging-check.mjs staff
```

Expected last line: `All checks passed.`

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `hr@greenfield.test` | Open **Staff** > **Staff list**, open a person | Details, qualifications, documents, verifications, leave this year |
| `hr@greenfield.test` | Add a staff member without a sign-in, upload a small document, download it | Employee code is given automatically; download works |
| `hr@greenfield.test` | **Register & alerts** | Alerts for the sample driver (verification and contract expiring) and attendant (training pending); monthly register and CSV download |
| `hr@greenfield.test` | **Attendance**: mark yesterday, save | Marks stay after reload |
| `teacher@greenfield.test` (phone) | **My work**: apply for casual leave next week | Shows as waiting; balance shows "waiting" |
| `hr@greenfield.test` | **Leave**: approve it | Balance reduces; the teacher shows as away for those dates under Timetable substitutions |
| `hr@greenfield.test` | Apply for your own leave, then try to approve it | You cannot approve your own leave |

### Phone check-in with a real phone (optional)

The demo school location is a made-up point, so check-in is refused until you set yours.

1. On your phone, sign in as `hr@greenfield.test` > **Staff** > **HR setup** > **Use where I am now** > **Save settings**.
2. Sign in as `teacher@greenfield.test` > **My work** > **Check in**, allow location, then **Check out**.

- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 2. M22 Payroll

### Automated check

```
node e2e/staging-check.mjs payroll
```

Expected last line: `All checks passed.`

- [ ] Passed on: ________

### Walkthrough (about 20 minutes)

The demo school has sample salaries and made-up bank details, and last month already approved and paid.

| Sign in as | Do | Expect |
|---|---|---|
| `accounts@greenfield.test` | **Payroll** > **Salaries**, open a person, change basic pay, **Estimate TDS**, save | Gross updates; history shows the new month |
| `accounts@greenfield.test` | **Pay runs**: start this month | Payslips are calculated; notices list anything missing |
| `accounts@greenfield.test` | On one person, **Change this month**: add a bonus, then loss of pay days | Figures recalculate each time |
| `accounts@greenfield.test` | Try to approve | No approve button: only the school administrator approves |
| `admin@greenfield.test` | Open the month, **Approve month** | Month locks; bank list, PF, ESI and journal downloads appear |
| `admin@greenfield.test` | Open a **Payslip** and print it to PDF | Fits one page; amounts and words match |
| `admin@greenfield.test` | **Mark paid**, then **Financial year** > a **Statement** | Month shows as paid; statement totals the approved months |
| `teacher@greenfield.test` (phone) | **My work** > **My payslips** | Only their own payslips |
| `admin@greenfield.test` | Afterwards: remove the payment record, reopen and delete this month's test run | Back to how you started |

### Please have an accountant confirm

These are starting values built into the software, **not verified legal advice**. A school must check them before real use
(Payroll > Payroll setup):

- [ ] Provident fund: 12% + 12% (8.33% of it pension), wage ceiling 15,000 rupees. Administration and insurance charges
      are not calculated.
- [ ] ESI: 0.75% + 3.25%, covered up to 21,000 rupees a month, rounded up to the next rupee.
- [ ] Professional tax: the demo bands (nil to 15,000; 150 to 20,000; 200 above) are an example for one state only.
- [ ] Income tax estimate: new regime slabs from nil up to 4 lakh to 30% above 24 lakh, standard deduction 75,000,
      rebate up to 12 lakh, cess 4%. Surcharge and the old regime are not covered.
- [ ] The effect of the new labour codes on what counts as "wages" for PF and gratuity.
- [ ] Your bank's upload format and the PF / ESI portal formats (the downloads are plain spreadsheets).

- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 3. M39 Recruitment & onboarding

### Automated check

```
node e2e/staging-check.mjs recruitment
```

Expected last line: `All checks passed.` It takes a few minutes, because it waits for the website to show and hide a
test vacancy. It sends one online application; the website accepts only a few in half an hour, so don't run it
repeatedly.

- [ ] Passed on: ________

### Walkthrough (about 20 minutes)

The demo school has recruitment as an add-on, with two open positions, one waiting for approval and sample applicants.

| Sign in as / open | Do | Expect |
|---|---|---|
| `hr@greenfield.test` | **Recruitment** > **New vacancy**, save, **Send for approval** | Shows "Waiting for approval"; no Approve button for HR |
| `admin@greenfield.test` | **Approve** it | Status "Open" |
| School website `/careers` (phone) | Wait a minute or two, refresh, **View and apply**, attach a PDF, send | An application number appears |
| `hr@greenfield.test` | **Applicants**, open it, download the résumé, set **Shortlisted** | File opens; history records the change |
| `hr@greenfield.test` | **Schedule interview** with the teacher on the panel | Stage becomes "Interview" |
| `teacher@greenfield.test` (phone) | **My work** > **My interviews** > **Score** | Sees the résumé, not the phone number; saves the scorecard |
| `hr@greenfield.test` | Set **Selected**, prepare the offer | Letter is filled in; print shows "DRAFT" |
| `admin@greenfield.test` | **Approve offer**, open **Offer letter** | Prints cleanly |
| `hr@greenfield.test` | **They accepted**, tick the checklist | HR cannot waive a required check |
| `admin@greenfield.test` | Waive one with a reason | Recorded with the reason |
| `hr@greenfield.test` | **Create staff record**, then open **Staff** | New person with the verifications; filled vacancy closes |

- [ ] Review the offer letter wording and checklist in **Hiring setup** (they are starting text).
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

### Your decision

Recruitment is included in the **Global** plan. The product spec calls it optional for **Standard**, but there is no price
for it on shikshablox.com and no screen to sell an add-on. The demo school was given it directly. Decide the Standard
add-on price (or include it in Standard).

- [ ] Decided: ________

---

## 4. M40 Staff growth & appraisal

### Automated check

```
node e2e/staging-check.mjs growth
```

Expected last line: `All checks passed.`

- [ ] Passed on: ________

### Walkthrough (about 20 minutes)

The demo school has this as an add-on, with sample courses, training records and an open appraisal cycle.

| Sign in as | Do | Expect |
|---|---|---|
| `teacher@greenfield.test` (phone) | **My work** > **Open training and appraisal** > **Add training I attended**, attach a PDF | Shows "Waiting to be checked"; hours unchanged |
| `hr@greenfield.test` | **Appraisal** > **Training records** > **Verify** it | Teacher's verified hours rise |
| `hr@greenfield.test` | **Record training for staff** for several people | They leave the "needs attention" list |
| `teacher@greenfield.test` | Open the annual appraisal, add a goal, score yourself, **Send self-assessment** | Cannot be changed after sending |
| `admin@greenfield.test` | **My work** > training and appraisal > **Reviews I owe**, save a draft | The teacher cannot see the draft |
| `admin@greenfield.test` | **Send review** | Overall score is worked out from the weights |
| `teacher@greenfield.test` | Open it again, **I have read this appraisal** | Signed off with the comment |
| `accounts@greenfield.test` | Try the **Appraisal** menu | Not there |

- [ ] Review the sample criteria, weights, required courses and the 50-hour yearly target (**Courses & target**).
      The 50 hours reflects common guidance for teachers; confirm what your board requires.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

The Standard add-on price decision under M39 applies to this module too.

---

## 5. M14 Transport

### Automated check

```
node e2e/staging-check.mjs transport
```

Expected last line: `All checks passed.` It sets up one test parent account, which the website allows only a few times
in a quarter of an hour.

- [ ] Passed on: ________

### Walkthrough (about 20 minutes, use a real phone for the attendant)

The demo school has two routes, vehicles, drivers, an attendant sign-in and seats (including the demo parent's
children on route R1). The sample driver for R2 has no police verification, to show the alert.

| Sign in as | Do | Expect |
|---|---|---|
| `transport@greenfield.test` | **Transport** > **Today** | Alerts for expiring insurance, licence and missing police check |
| `transport@greenfield.test` | **Routes & stops**, **Vehicles & crew**, **Children**: move a child to another stop | Saves; a full vehicle refuses another child |
| `attendant@greenfield.test` (phone) | **My trips** > **Start to school** on R1, mark children **Boarded** / **Not travelling** | Counts update |
| same phone | Turn on **aeroplane mode**, mark two more, then turn it off | Marks are kept on the phone and sent when signal returns |
| same phone | Try **Finish trip** early | Refused until every child has got off or is not travelling and you tick the empty-vehicle box |
| Parent portal (demo parent) | During and after the trip | Bus status for the child; no delay or tracking link once they are off |
| `transport@greenfield.test` | **Today** | The trip with counts |
| `accounts@greenfield.test` | **Transport** > **Route fees**, name a period, show the list, raise | Charges appear under **Fees**; running again adds none |

- [ ] Before real use: confirm your vehicle compliance list (fitness, permit, insurance, pollution, tax) matches your
      state's school bus rules.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 6. M15 Gate, visitor & pickup safety

### Automated check

```
node e2e/staging-check.mjs gate
```

Expected last line: `All checks passed.` It sets up one test parent account (limited to a few times in a quarter of an
hour). Incident entries cannot be deleted by design, so each run leaves a few closed test entries in the log.

- [ ] Passed on: ________

### Walkthrough (about 20 minutes, use a real phone for the gate)

| Sign in as | Do | Expect |
|---|---|---|
| `security@greenfield.test` (phone) | **Gate & safety** > **New visitor**, **Make pass**, **Let in**, later **Has left** | Pass code shown; printable pass with QR |
| `reception@greenfield.test` | **Watch list**: add a test name and number | Saved |
| `security@greenfield.test` | Register a visitor with that number and try to let them in | Refused; logged under **Incidents** for the office |
| `teacher@greenfield.test` | **My work** > **Expect a visitor** | The guard sees it under "Expected today" |
| Parent portal (demo parent) | **Collecting your child** > **Ask to collect early** | "Waiting for the school" |
| `reception@greenfield.test` | **Collect a child** > approve the request | Parent portal shows a 6-character code |
| `security@greenfield.test` | **Collect a child**, find the child, **Release with code** | Recorded; a second release the same day is refused |
| `security@greenfield.test` | Try releasing a child to someone not listed | Not possible for the guard |
| `admin@greenfield.test` | Add a custody note to a student (**Students**), then check them at the gate as security | Guard sees a warning without the note; only the office can release, with a reason |
| `security@greenfield.test` | **Headcount** > **Start a drill** | Lists students on site, staff and visitors |
| `teacher@greenfield.test` (phone) | **Headcount**: mark a class safe | Counts update for everyone |
| `reception@greenfield.test` | **End headcount** | Needs a note if anyone is unaccounted for |

- [ ] Decide who in the school may handle custody cases, and keep the custody notes in **Students** up to date.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 7. M17 Health room

### Automated check

```
node e2e/staging-check.mjs health
```

Expected last line: `All checks passed.` It sets up one test parent account (limited to a few times in a quarter of an
hour, so leave a gap after the `gate` check).

- [ ] Passed on: ________

### Walkthrough (about 20 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `nurse@greenfield.test` | **Health room** > **Student records**, open Aarav Sharma | Allergy shown in red; record, medicines, checks, immunisations |
| `nurse@greenfield.test` (phone) | **In the health room**: record an arrival, then **End visit** | Listed under "Seen today" |
| `nurse@greenfield.test` | **Send parents a notice** | Sent only if the guardian agreed to messages and a channel is ready; otherwise the reason is shown |
| `nurse@greenfield.test` | Open **Medicines** | The sample inhaler says "Do not give" until a parent agrees |
| Parent portal (demo parent) | **Health room** > **I agree** | The nurse can now record a dose, up to the daily limit |
| Parent portal | **Withdraw my agreement** | Further doses are refused |
| `teacher@greenfield.test` | Look for **Health room** in the menu | Not there; the address also goes back to the dashboard |

- [ ] Decide who may see health records. Today: the nurse and the school administrator.
- [ ] Have the school's rules on giving medicines checked (what staff may give, and what consent is needed locally).
- [ ] For notices on WhatsApp, approve the `health_room_notice` template under **Messages** > templates.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 8. M18 Library

### Automated check

```
node e2e/staging-check.mjs library
```

Expected last line: `All checks passed.` It sets up one test parent account (leave a gap after the `gate` and `health`
checks). It changes the lending rules while it runs and puts them back.

- [ ] Passed on: ________

### Walkthrough (about 20 minutes; try a USB or Bluetooth barcode / QR scanner if you have one)

| Sign in as | Do | Expect |
|---|---|---|
| `librarian@greenfield.test` | **Library** > **Catalogue** > **Add a title** with 3 copies, then **Print labels** | Copies numbered `LIB-…`; labels with QR codes |
| `librarian@greenfield.test` | **Issue & return**: find a student, type or scan an accession number, **Lend** | Listed with a due date; stops at the limit |
| `librarian@greenfield.test` | **Return** the same number | Returned; fine shown if late |
| `librarian@greenfield.test` | **Overdue & fines** > **Remind families**, settle the sample fine | Result of the reminder shown; fine paid, waived or added to fees (accountant / admin) |
| `teacher@greenfield.test` | **My work** > **My library**: search and reserve | "Ready for you" if a copy is free |
| Parent portal (demo parent) | **Library**: search and **Reserve** | Appears under the child |
| `admin@greenfield.test` | Try a transfer certificate for a student who still has a book | Blocked with the accession number |
| `librarian@greenfield.test` | **Catalogue** > **Import a spreadsheet** with a small CSV | Titles and copies added; bad rows listed |

- [ ] Set your lending limits, loan days and fine rate under **Lending rules** (the sample school charges ₹1 a day).
- [ ] If you have an existing book list, try importing it (columns: title, authors, isbn, publisher, year, category,
      language, shelf, copies).
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 9. M44 Digital ID cards

### Automated check

```
node e2e/staging-check.mjs idcards
```

Expected last line: `All checks passed.` It sets up one test parent account (leave a gap after the earlier checks that
do the same). It changes the student card design while it runs and puts it back.

- [ ] Passed on: ________

### Walkthrough (about 20 minutes; a real card printer or plain paper)

| Sign in as | Do | Expect |
|---|---|---|
| `reception@greenfield.test` | **ID cards** > **Card design**: change the colour and footer | Preview updates; saved |
| `reception@greenfield.test` (phone) | **Photos & cards**: choose a class, **Add photo** with the camera | Photograph shown beside the name |
| `reception@greenfield.test` | Upload several photos named by admission number | Matched ones saved, others listed |
| `reception@greenfield.test` | Choose students, **Issue cards**, then **Print** and **Spreadsheet for a printer** | Cards at 85.6 x 54 mm; CSV for a printing firm |
| Any phone camera | Scan the QR code on a printed card | School's page says whether the card is current; no name shown |
| `security@greenfield.test` | **ID cards** > **Check a card**: scan or type the number | Photo, name and status |
| Parent portal (demo parent) | **ID cards**: view the card, **Report lost** | Card stops working at once |
| `reception@greenfield.test` | Check the old card, **Issue a replacement** | New number; charge listed under **Replacement charges** |
| `teacher@greenfield.test` | **My work** > **My ID card** | Staff digital ID |
| `librarian@greenfield.test` | **Library**: scan a student's card in the borrower box | The student opens |

- [ ] Print one sheet at 100% scale and measure a card; tell me your card printer or printing firm if the layout needs
      to match their template.
- [ ] Test an RFID / NFC reader if you have one (type the chip number into **Check a card** with the reader).
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 10. M19 Activities, sports & houses

### Automated check

```
node e2e/staging-check.mjs activities
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `admin@greenfield.test` | **Activities**: look at the houses, **Share a class out**, change a house colour | Houses stay level |
| `teacher@greenfield.test` (phone) | Award points to a student; cancel the entry | Total moves both ways |
| `admin@greenfield.test` | Add a club with 1 place and parent sign-up; add two students | Second is **Waiting** |
| `teacher@greenfield.test` | Open a group you lead; take attendance; record a match result | Saved |
| Parent portal | **Activities and houses**: join and leave a club | Place or waiting list shown |
| `teacher@greenfield.test` | **Achievements**: add one and print the certificate | Certificate with number |

- [ ] Are the limits for teachers (1-10 points at a time, no deductions) right for your schools?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 11. M33 Behaviour & pastoral care

### Automated check

```
node e2e/staging-check.mjs behaviour
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `teacher@greenfield.test` (phone) | **Behaviour**: find a student, record praise with house points | Totals update |
| `teacher@greenfield.test` | Record two serious concerns, one shown to family | Student appears under **Follow-up** |
| `teacher@greenfield.test` | Plan a parent meeting; write a pastoral note | Saved; suggestion clears |
| Parent portal | **Praise and behaviour**: read and press **I have seen this** | Only shared items shown |
| `admin@greenfield.test` | **Set-up**: change categories and follow-up steps | Saved |

- [ ] Do your schools want teachers to see each other's behaviour entries for all students (they can today)?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 12. M34 Safeguarding

### Automated check

```
node e2e/staging-check.mjs safeguarding
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `teacher@greenfield.test` (phone) | **Safeguarding**: report a made-up concern | **Received** under *Concerns I reported* |
| `admin@greenfield.test` | **Safeguarding**: look for the case | No access; only the **Case register** (numbers) |
| `safeguarding@greenfield.test` | **My cases**: take it on, add a referral and an action, close it | Chronology builds up |
| `safeguarding@greenfield.test` | Give a named teacher access, then end it | Teacher can open it only meanwhile |
| `admin@greenfield.test` | **Team & policy**: emergency access with a reason; publish the policy | Entry visible in the case; staff asked to acknowledge |

- [ ] Have the school's counsel or POCSO committee check the wording on the screens (including 112 and 1098), who is in the team, and how long records must be kept. Use only made-up concerns while testing: records cannot be deleted.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 13. M24 Counselling & inclusion

### Automated check

```
node e2e/staging-check.mjs support
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `teacher@greenfield.test` | **Student support**: refer a student | Waiting under *My referrals* |
| `counsellor@greenfield.test` | Accept it, draft a plan, add goals, start it | Review date required |
| `counsellor@greenfield.test` | Record a confidential session; open the plan as admin | Admin cannot read that note |
| `teacher@greenfield.test` | Look at **In the classroom** | Adjustment only |
| Parent portal | **Learning support**: read and agree | Agreement date shown to the counsellor |

- [ ] Who besides the counsellor should see support plans? School admins can today.
- [ ] What should Standard schools pay to add this? It is in the Global plan only.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 14. M35 Trips & permissions

### Automated check

```
node e2e/staging-check.mjs trips
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `teacher@greenfield.test` | **Excursions**: propose a trip, add risks, invite a class | Waiting for approval |
| `admin@greenfield.test` | Approve it | Approved |
| Parent portal | **Trips and permission slips**: sign with a medical note | Recorded |
| `admin@greenfield.test` | **Charge those who consented**; check the fee account | One charge each |
| `teacher@greenfield.test` (phone) | Open **Contact & medical pack**, save as PDF; run a headcount | Missing names shown |

- [ ] Have the school check the permission-slip wording and whether a typed name is enough.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 15. M36 After-school & day-care

### Automated check

```
node e2e/staging-check.mjs aftercare
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `admin@greenfield.test` | **After school**: add an activity with 1 place, add two students | Second waits |
| Parent portal | **After school and day-care**: book a place / enter the draw | Status shown |
| `admin@greenfield.test` | After booking closes, **Draw places** on a lottery programme | Places and waiting numbers |
| `teacher@greenfield.test` (phone) | Day-care: **Check in**, then **Collected** with the person's name | Parent sees today's times |
| `admin@greenfield.test` | **Charges**: add to fees | One charge per child |

- [ ] Should day-care collection be limited to the gate module's authorised collectors?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 16. M21 Procurement & inventory

### Automated check

```
node e2e/staging-check.mjs inventory
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `teacher@greenfield.test` | **Stores**: ask for things | Waiting |
| `admin@greenfield.test` | Approve the request; approve the sample purchase order | Approved |
| `store@greenfield.test` | Hand out from stock; record goods received with an invoice number | Stock changes |
| `store@greenfield.test` | **Assets**: record maintenance on the projector | Next date moves on |
| `store@greenfield.test` | Download this month's purchases | CSV opens in a spreadsheet |

- [ ] Who should approve purchases (school admin today), and are there spending limits?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 17. M46 School store

### Automated check

```
node e2e/staging-check.mjs store
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `store@greenfield.test` | **School store**: sell two things at the counter and print the receipt | Stock falls |
| `store@greenfield.test` | **Day's sales**: return one item | Takings and stock change |
| Parent portal | **School store**: order for collection | **Received** |
| `store@greenfield.test` | **Pre-orders**: ready, then hand over and take payment | Receipt created |
| `store@greenfield.test` | **Products**: change a price; build a kit | Saved |

- [ ] Do the schools need GST invoices from the store?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 18. M16 Meals & canteen

### Automated check

```
node e2e/staging-check.mjs meals
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `canteen@greenfield.test` | **Canteen**: find a student, top up, sell from the wallet | Balance changes |
| `canteen@greenfield.test` | Try selling a peanut item to the child flagged for peanut | Refused with the reason |
| Parent portal | **Meals and canteen**: set diet, allergies and a daily limit | Counter shows it |
| `canteen@greenfield.test` | **Serving**: a class's lunch; tick who ate | Warnings in red |
| `canteen@greenfield.test` | **Menu & dishes** and **Register** | Week's menu; daily entry saved |

- [ ] Have the school confirm the allergen list and what the counter should do when allergy information is only in the health room (it is shown as a warning, not a refusal).
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 19. M20 Hostel & boarding

### Automated check

```
node e2e/staging-check.mjs hostel
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `warden@greenfield.test` | **Hostel > Hostels & rooms**: add a room; **Boarders**: give a bed | Bed shown taken |
| Parent portal | **Hostel**: ask for an outing; send a message | Warden sees both |
| `warden@greenfield.test` (phone) | Approve, **Leaving now**, later **Back now** | Status follows |
| `warden@greenfield.test` (phone) | **Roll call**: mark everyone and save | Out boarder preset |
| `admin@greenfield.test` | **Charges**: add the month's boarding charges | One per boarder |

- [ ] Should a warden see only their own house? Today every warden sees all.
- [ ] What is the price of this add-on?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 20. M41 Facilities & bookings

### Automated check

```
node e2e/staging-check.mjs facilities
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `teacher@greenfield.test` (phone) | **Facilities**: report a problem; book the hall | Request number; booking waiting |
| `facilities@greenfield.test` | **Work list**: assign, progress, close with a note | Teacher sees the note |
| `facilities@greenfield.test` | Approve the booking; try an overlapping one | Second refused |
| `facilities@greenfield.test` | **Inspections**: record the water test with a certificate | Next date moves on |

- [ ] Which inspections does each school's board or local authority require? The two samples are examples.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 21. M42 IT assets & devices

### Automated check

```
node e2e/staging-check.mjs it
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `itadmin@greenfield.test` | **IT desk > Devices & loans**: lend a tablet to a student | **not yet accepted** |
| Parent portal | **Devices**: accept the loan; register the child's own device | Accepted; waiting |
| `teacher@greenfield.test` | **IT desk**: ask for help; register own laptop | Request number |
| `itadmin@greenfield.test` | Answer the request; allow the personal device; record the return | Statuses change |
| `itadmin@greenfield.test` | **Rules**: publish the school's own text | New version shown |

- [ ] Replace the sample device rules with the school's own. Say which MDM product schools use.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 22. M27 Analytics & command centre

### Automated check

```
node e2e/staging-check.mjs analytics
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `admin@greenfield.test` | **Analytics**: read each figure and its definition; open one | Matches the module screen |
| `admin@greenfield.test` | **Report builder**: fee dues for one class; download the CSV | Opens in a spreadsheet |
| `admin@greenfield.test` | Save the report, reload and run it | Same settings |
| `accounts@greenfield.test` | **Analytics** | Fee figures only, no staff or admissions |

- [ ] Which reports from the spec's report list matter most to your first schools?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 23. M23 Learning (LMS)

### Automated check

```
node e2e/staging-check.mjs learning
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `teacher@greenfield.test` | **Learning**: open the sample course; add a live class with a link | Listed with time |
| `teacher@greenfield.test` | Create a quiz with two questions and publish it | Published |
| Parent portal (phone) | **Learning**: open the course, mark a lesson done, hand in the quiz | Score shown |
| `teacher@greenfield.test` | Look at **Progress** | Lessons and best score per learner |

- [ ] Do your schools need students to have their own sign-ins, apart from the parent's?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 24. M29 Integrations

### Automated check

```
node e2e/staging-check.mjs integrations
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `admin@greenfield.test` | **Integrations > API keys**: create a key for students | Shown once |
| A terminal | Call `/api/public/v1/integrations/students` with header `X-Api-Key` | Student list; other paths refused |
| `admin@greenfield.test` | Revoke the key and call again | 401 |
| `admin@greenfield.test` | **Webhooks**: add an address you control, add a student, **Send waiting now** | Signed message received |
| `admin@greenfield.test` | **Export**: prepare and download the files | Open in a spreadsheet |

- [ ] Which systems do your first schools need connected (payment gateway, Tally, biometric, LMS)?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 25. M30 Multi-campus & group

### Automated check

```
node e2e/staging-check.mjs group
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `admin@greenfield.test` | **Group > Shared totals** | North shows only what it shares |
| `admin@greenfield-north.test` | **Group**: change what is shared | Lead's totals follow |
| `admin@greenfield.test` | **Policies**: publish one; North adopts it with a note | Adoption counted |
| `admin@greenfield.test` | **Transfers**: offer a made-up student to North | North sees the offer |
| `admin@greenfield-north.test` | Accept into a class | Student appears there, withdrawn at Greenfield |

- [ ] Is a group of separate schools the right shape for your multi-campus customers, or one school with several campuses sharing staff sign-ins? The second needs different work.
- [ ] What is the price of this add-on?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 26. M28 AI co-pilots

### Automated check

```
node e2e/staging-check.mjs assistant
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `teacher@greenfield.test` | **Assistant**: notice from three points; edit and approve | Approved text with Copy |
| `teacher@greenfield.test` | Report comment for a student | Records listed under the draft |
| `admin@greenfield.test` | **School settings**: switch off, then set a limit | Teacher is told why |

- [ ] Choose the AI provider and approve what may be sent to it; until then this is a template writer and must not be sold as AI.
- [ ] How many credits does each plan include, and at what price?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 27. M25 Alumni & community

### Automated check

```
node e2e/staging-check.mjs alumni
```

- [ ] Passed on: ________

### Walkthrough (about 15 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| Anyone | School site `/alumni` on a phone: register and reply to the event | Thank-you messages |
| `frontoffice@greenfield.test` | **Alumni**: check the registration, verify it | Appears on the contact CSV |
| `admin@greenfield.test` | **Events**, **Mentoring**, **Gifts** with made-up entries | Totals and replies right |

- [ ] May former students' records start with a parent's phone number, or should only the name and year be copied?
- [ ] Gifts: are online payment and tax receipts needed? Both need your accountant's advice first.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 28. M38 International programmes

### Automated check

```
node e2e/staging-check.mjs programmes
```

- [ ] Passed on: ________

### Walkthrough (about 25 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `coordinator@greenfield.test` | **Programmes > Setup**: add a course; put a student in a programme | Course on the student |
| `teacher@greenfield.test` | **Courses**: assess work, enter a term result, predict a grade | Suggestion shown; waits for approval |
| `coordinator@greenfield.test` | **Approvals**; core grades; **Transcript** | Only approved grades printed |
| Demo parent or a made-up one | Portal **Programme**: write a reflection | Coordinator sees it |

- [ ] Have an IB or Cambridge coordinator check the grade boundaries, the diploma conditions and the transcript before any school relies on them or the programme is advertised.
- [ ] Which programmes will your first international school run? Their planners are the next piece of work.
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:

---

## 29. M37 University & career counselling

### Automated check

```
node e2e/staging-check.mjs guidance
```

- [ ] Passed on: ________

### Walkthrough (about 20 minutes)

| Sign in as | Do | Expect |
|---|---|---|
| `counsellor@greenfield.test` | **Universities**: open a record; add universities and move one to an offer | Steps in order only |
| `counsellor@greenfield.test` | Ask `teacher@` for a recommendation | Appears on the teacher's **My work** |
| Demo parent or a made-up one | Portal **Universities and careers**: agree, answer the survey | Top interests shown |
| `teacher@greenfield.test` | **My work**: mark it sent | Only after consent |

- [ ] Should the platform ever hold recommendation letters? That needs confidential storage rules first.
- [ ] Which application platforms do your target schools use?
- [ ] Walkthrough done on: ________ (desktop / phone)
- Notes:
