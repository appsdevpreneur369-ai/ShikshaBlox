# Module build plan: dependencies and order

**Status 2026-12-01: all 29 modules in this plan are built** on stacked branches, waiting for the owner's check
(`docs/PENDING-TESTING.md`). The table is kept as the record of dependencies.

Written 2026-11-30. 17 of 46 modules are on `main` (see `CLAUDE.md`). This is the order for the remaining 29,
following the owner's rule (small and medium schools first; international last) and the activation rules in spec
§22.10. **Hard** dependencies must exist before a module is built; **soft** ones add features when present.

Already available to everything: tenancy and roles, entitlements, audit, files, consent, M04 students and guardians,
M12 parent portal, M13 messages, M06 fees.

| Wave | Order | Module | Hard dependencies | Soft dependencies (what they add) |
|---|---|---|---|---|
| A. People | 1 | M05 Staff & HR | identity | M08 (approved leave raises a substitution need) |
| A | 2 | M22 Payroll & accounting | M05 (staff, attendance, leave) | M06 (shared accounting export) |
| A | 3 | M39 Recruitment & onboarding | M05, M01 careers page | M32 (offer letters) |
| A | 4 | M40 Staff growth & appraisal | M05 | M09 (classroom observations) |
| B. Daily operations | 5 | M14 Transport & fleet | M04 | M05 (drivers, attendants), M06 (route fees), M13 (alerts) |
| B | 6 | M15 Gate, visitor & pickup safety | M04, M43 | M05 (hosts), M31 (pickup adults) |
| B | 7 | M17 Health room | M04 | M13 (parent notice) |
| B | 8 | M18 Library | M04 | M05 (staff borrowers), M06 (fines), M32 (no-dues) |
| B | 9 | M44 Digital ID cards | M04 | M05 (staff cards), M18 (library barcode) |
| C. Student life & welfare | 10 | M19 Activities, sports & houses | M04 | M32 (certificates) |
| C | 11 | M33 Behaviour & pastoral care | M04 | M19 (house points) |
| C | 12 | M34 Safeguarding | M04, M05 (designated lead) | M33 |
| C | 13 | M24 Counselling & inclusion | M04 | M34 (restricted referrals) |
| C | 14 | M35 Trips & permissions | M04 | M06 (payments), M17 (medical pack) |
| C | 15 | M36 After-school & day-care | M04 | M06 (billing), M19 |
| D. Campus & stores | 16 | M21 Procurement & inventory | M05 (requesters) | M06 (accounting) |
| D | 17 | M46 School store & POS | M21 (stock), M06 | M04 |
| D | 18 | M16 Meals & canteen | M04 | M17 (allergies), M06 (wallet) |
| D | 19 | M20 Hostel & boarding | M04, M07 | M06 (boarding fees), M17 |
| D | 20 | M41 Facilities & bookings | M05 | M21 (vendors) |
| D | 21 | M42 IT assets & devices | M05, M04 | M21 |
| E. Learning & enterprise | 22 | M27 Analytics & command centre | data modules above | richer as more modules exist |
| E | 23 | M23 LMS & virtual classroom | M04, M05, M10 | M09 |
| E | 24 | M29 Integrations & APIs | stable module APIs | payment, biometric, accounting connectors |
| E | 25 | M30 Multi-campus & group control | platform campus model | M27 (consolidated reports) |
| E | 26 | M28 AI co-pilots | M27 | AI provider account (owner), human approval |
| F. International & community (last) | 27 | M25 Alumni | M04 | M13 |
| F | 28 | M38 International programmes | M11, M09 | M45 |
| F | 29 | M37 University & career counselling | M04, M11, M38 | |

M38 moves earlier only if another module turns out to depend on it.

Placeholders the owner is arranging (build around them, in test mode): WhatsApp and SMS providers, e-sign,
biometric / RFID devices, payment gateway, AI provider, live GPS hardware.

Definition of done for each module: Flyway migration with row-level security, plan entitlements, permissions, Studio
screens, parent portal or public pages where relevant, demo data, unit tests, `e2e/<module>-check.mjs` passing locally
(`scripts/local-stack/`) and on staging (`node e2e/staging-check.mjs <module>`, run by the owner), then merge.
