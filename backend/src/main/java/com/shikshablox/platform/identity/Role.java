package com.shikshablox.platform.identity;

import static com.shikshablox.platform.identity.Permission.ACTIVITIES_MANAGE;
import static com.shikshablox.platform.identity.Permission.ACTIVITIES_TAKE;
import static com.shikshablox.platform.identity.Permission.ADMISSIONS_MANAGE;
import static com.shikshablox.platform.identity.Permission.AFTERCARE_MANAGE;
import static com.shikshablox.platform.identity.Permission.AFTERCARE_RUN;
import static com.shikshablox.platform.identity.Permission.AI_MANAGE;
import static com.shikshablox.platform.identity.Permission.AI_USE;
import static com.shikshablox.platform.identity.Permission.ALUMNI_MANAGE;
import static com.shikshablox.platform.identity.Permission.ANALYTICS_VIEW;
import static com.shikshablox.platform.identity.Permission.APPRAISAL_MANAGE;
import static com.shikshablox.platform.identity.Permission.ATTENDANCE_MANAGE;
import static com.shikshablox.platform.identity.Permission.ATTENDANCE_MARK;
import static com.shikshablox.platform.identity.Permission.AUDIT_VIEW;
import static com.shikshablox.platform.identity.Permission.BEHAVIOUR_LOG;
import static com.shikshablox.platform.identity.Permission.BEHAVIOUR_MANAGE;
import static com.shikshablox.platform.identity.Permission.CANTEEN_MANAGE;
import static com.shikshablox.platform.identity.Permission.CANTEEN_SERVE;
import static com.shikshablox.platform.identity.Permission.CERTIFICATES_MANAGE;
import static com.shikshablox.platform.identity.Permission.COMMS_MANAGE;
import static com.shikshablox.platform.identity.Permission.COMPLIANCE_MANAGE;
import static com.shikshablox.platform.identity.Permission.CONTENT_EDIT;
import static com.shikshablox.platform.identity.Permission.CONTENT_PUBLISH;
import static com.shikshablox.platform.identity.Permission.CONTENT_VIEW;
import static com.shikshablox.platform.identity.Permission.CURRICULUM_MANAGE;
import static com.shikshablox.platform.identity.Permission.ENGAGEMENT_MANAGE;
import static com.shikshablox.platform.identity.Permission.ENQUIRY_MANAGE;
import static com.shikshablox.platform.identity.Permission.EXAMS_MANAGE;
import static com.shikshablox.platform.identity.Permission.FACILITIES_MANAGE;
import static com.shikshablox.platform.identity.Permission.FEES_APPROVE;
import static com.shikshablox.platform.identity.Permission.FEES_COLLECT;
import static com.shikshablox.platform.identity.Permission.FEES_MANAGE;
import static com.shikshablox.platform.identity.Permission.FRONT_OFFICE_MANAGE;
import static com.shikshablox.platform.identity.Permission.GATE_MANAGE;
import static com.shikshablox.platform.identity.Permission.GATE_OPERATE;
import static com.shikshablox.platform.identity.Permission.GROUP_MANAGE;
import static com.shikshablox.platform.identity.Permission.GUIDANCE_MANAGE;
import static com.shikshablox.platform.identity.Permission.HEALTH_MANAGE;
import static com.shikshablox.platform.identity.Permission.HOMEWORK_POST;
import static com.shikshablox.platform.identity.Permission.HOSTEL_MANAGE;
import static com.shikshablox.platform.identity.Permission.HOSTEL_RUN;
import static com.shikshablox.platform.identity.Permission.HR_MANAGE;
import static com.shikshablox.platform.identity.Permission.IDCARDS_MANAGE;
import static com.shikshablox.platform.identity.Permission.INTEGRATIONS_MANAGE;
import static com.shikshablox.platform.identity.Permission.INTL_MANAGE;
import static com.shikshablox.platform.identity.Permission.INTL_TEACH;
import static com.shikshablox.platform.identity.Permission.INVENTORY_MANAGE;
import static com.shikshablox.platform.identity.Permission.IT_MANAGE;
import static com.shikshablox.platform.identity.Permission.LIBRARY_MANAGE;
import static com.shikshablox.platform.identity.Permission.LMS_MANAGE;
import static com.shikshablox.platform.identity.Permission.LMS_TEACH;
import static com.shikshablox.platform.identity.Permission.MARKS_ENTER;
import static com.shikshablox.platform.identity.Permission.PAYROLL_APPROVE;
import static com.shikshablox.platform.identity.Permission.PAYROLL_MANAGE;
import static com.shikshablox.platform.identity.Permission.PLATFORM_MANAGE;
import static com.shikshablox.platform.identity.Permission.PURCHASE_APPROVE;
import static com.shikshablox.platform.identity.Permission.RECRUITMENT_APPROVE;
import static com.shikshablox.platform.identity.Permission.RECRUITMENT_MANAGE;
import static com.shikshablox.platform.identity.Permission.SCHOOL_MANAGE;
import static com.shikshablox.platform.identity.Permission.STAFF_SELF;
import static com.shikshablox.platform.identity.Permission.STORE_MANAGE;
import static com.shikshablox.platform.identity.Permission.STORE_SELL;
import static com.shikshablox.platform.identity.Permission.STUDENTS_MANAGE;
import static com.shikshablox.platform.identity.Permission.SUPPORT_MANAGE;
import static com.shikshablox.platform.identity.Permission.TIMETABLE_MANAGE;
import static com.shikshablox.platform.identity.Permission.TRANSPORT_MANAGE;
import static com.shikshablox.platform.identity.Permission.TRANSPORT_RIDE;
import static com.shikshablox.platform.identity.Permission.TRIPS_APPROVE;
import static com.shikshablox.platform.identity.Permission.TRIPS_RUN;

import java.util.EnumSet;
import java.util.Set;

/**
 * School and platform roles. {@link #PLATFORM_SUPER_ADMIN} is platform-wide (no organization) and
 * requires TOTP MFA; every other role is scoped to one organization.
 */
public enum Role {
  PLATFORM_SUPER_ADMIN(
      true,
      EnumSet.of(
          GUIDANCE_MANAGE,
          INTL_TEACH,
          INTL_MANAGE,
          ALUMNI_MANAGE,
          AI_MANAGE,
          AI_USE,
          GROUP_MANAGE,
          INTEGRATIONS_MANAGE,
          LMS_MANAGE,
          LMS_TEACH,
          ANALYTICS_VIEW,
          IT_MANAGE,
          FACILITIES_MANAGE,
          HOSTEL_MANAGE,
          HOSTEL_RUN,
          CANTEEN_MANAGE,
          CANTEEN_SERVE,
          STORE_MANAGE,
          STORE_SELL,
          PURCHASE_APPROVE,
          INVENTORY_MANAGE,
          AFTERCARE_MANAGE,
          AFTERCARE_RUN,
          TRIPS_APPROVE,
          TRIPS_RUN,
          SUPPORT_MANAGE,
          BEHAVIOUR_MANAGE,
          BEHAVIOUR_LOG,
          ACTIVITIES_MANAGE,
          ACTIVITIES_TAKE,
          PLATFORM_MANAGE,
          SCHOOL_MANAGE,
          CONTENT_EDIT,
          CONTENT_PUBLISH,
          CONTENT_VIEW,
          ENQUIRY_MANAGE,
          ADMISSIONS_MANAGE,
          COMPLIANCE_MANAGE,
          FRONT_OFFICE_MANAGE,
          ENGAGEMENT_MANAGE,
          COMMS_MANAGE,
          STUDENTS_MANAGE,
          ATTENDANCE_MARK,
          ATTENDANCE_MANAGE,
          MARKS_ENTER,
          EXAMS_MANAGE,
          CERTIFICATES_MANAGE,
          HOMEWORK_POST,
          TIMETABLE_MANAGE,
          CURRICULUM_MANAGE,
          FEES_COLLECT,
          FEES_MANAGE,
          FEES_APPROVE,
          HR_MANAGE,
          PAYROLL_MANAGE,
          PAYROLL_APPROVE,
          RECRUITMENT_MANAGE,
          RECRUITMENT_APPROVE,
          APPRAISAL_MANAGE,
          TRANSPORT_MANAGE,
          TRANSPORT_RIDE,
          GATE_OPERATE,
          GATE_MANAGE,
          HEALTH_MANAGE,
          LIBRARY_MANAGE,
          IDCARDS_MANAGE,
          STAFF_SELF,
          AUDIT_VIEW)),
  SCHOOL_ADMIN(
      false,
      EnumSet.of(
          GUIDANCE_MANAGE,
          INTL_TEACH,
          INTL_MANAGE,
          ALUMNI_MANAGE,
          AI_MANAGE,
          AI_USE,
          GROUP_MANAGE,
          INTEGRATIONS_MANAGE,
          LMS_MANAGE,
          LMS_TEACH,
          ANALYTICS_VIEW,
          IT_MANAGE,
          FACILITIES_MANAGE,
          HOSTEL_MANAGE,
          HOSTEL_RUN,
          CANTEEN_MANAGE,
          CANTEEN_SERVE,
          STORE_MANAGE,
          STORE_SELL,
          PURCHASE_APPROVE,
          INVENTORY_MANAGE,
          AFTERCARE_MANAGE,
          AFTERCARE_RUN,
          TRIPS_APPROVE,
          TRIPS_RUN,
          SUPPORT_MANAGE,
          BEHAVIOUR_MANAGE,
          BEHAVIOUR_LOG,
          ACTIVITIES_MANAGE,
          ACTIVITIES_TAKE,
          SCHOOL_MANAGE,
          CONTENT_EDIT,
          CONTENT_PUBLISH,
          CONTENT_VIEW,
          ENQUIRY_MANAGE,
          ADMISSIONS_MANAGE,
          COMPLIANCE_MANAGE,
          FRONT_OFFICE_MANAGE,
          ENGAGEMENT_MANAGE,
          COMMS_MANAGE,
          STUDENTS_MANAGE,
          ATTENDANCE_MARK,
          ATTENDANCE_MANAGE,
          MARKS_ENTER,
          EXAMS_MANAGE,
          CERTIFICATES_MANAGE,
          HOMEWORK_POST,
          TIMETABLE_MANAGE,
          CURRICULUM_MANAGE,
          FEES_COLLECT,
          FEES_MANAGE,
          FEES_APPROVE,
          HR_MANAGE,
          PAYROLL_MANAGE,
          PAYROLL_APPROVE,
          RECRUITMENT_MANAGE,
          RECRUITMENT_APPROVE,
          APPRAISAL_MANAGE,
          TRANSPORT_MANAGE,
          TRANSPORT_RIDE,
          GATE_OPERATE,
          GATE_MANAGE,
          HEALTH_MANAGE,
          LIBRARY_MANAGE,
          IDCARDS_MANAGE,
          STAFF_SELF,
          AUDIT_VIEW)),
  CONTENT_APPROVER(false, EnumSet.of(STAFF_SELF, CONTENT_EDIT, CONTENT_PUBLISH, CONTENT_VIEW)),
  CONTENT_EDITOR(false, EnumSet.of(AI_USE, STAFF_SELF, CONTENT_EDIT, CONTENT_VIEW)),
  VIEWER(false, EnumSet.of(CONTENT_VIEW)),
  /** Works admission leads and the enquiry inbox; read-only elsewhere. */
  ADMISSIONS_COUNSELLOR(
      false, EnumSet.of(STAFF_SELF, ADMISSIONS_MANAGE, ENQUIRY_MANAGE, CONTENT_VIEW)),
  /** Reception: front desk registers, appointments, post, lost & found. */
  FRONT_OFFICE(
      false,
      EnumSet.of(
          ALUMNI_MANAGE,
          AI_USE,
          AFTERCARE_RUN,
          STAFF_SELF,
          FRONT_OFFICE_MANAGE,
          GATE_OPERATE,
          IDCARDS_MANAGE,
          GATE_MANAGE,
          ENGAGEMENT_MANAGE,
          CERTIFICATES_MANAGE,
          CONTENT_VIEW)),
  /** Teacher: attendance and leave for their assigned sections. */
  TEACHER(
      false,
      EnumSet.of(
          INTL_TEACH,
          AI_USE,
          LMS_TEACH,
          AFTERCARE_RUN,
          TRIPS_RUN,
          BEHAVIOUR_LOG,
          ACTIVITIES_TAKE,
          STAFF_SELF,
          ATTENDANCE_MARK,
          MARKS_ENTER,
          HOMEWORK_POST,
          CONTENT_VIEW)),
  /** Exam cell / exams officer: exams, marks moderation, publishing, report cards. */
  EXAM_CELL(
      false,
      EnumSet.of(
          INTL_TEACH,
          AI_USE,
          LMS_TEACH,
          STAFF_SELF,
          EXAMS_MANAGE,
          MARKS_ENTER,
          TIMETABLE_MANAGE,
          CURRICULUM_MANAGE,
          CONTENT_VIEW)),
  /**
   * Accounts office: fee plans, collection, payroll preparation and reports; approvals stay with
   * the school admin.
   */
  ACCOUNTANT(
      false,
      EnumSet.of(
          ANALYTICS_VIEW,
          CANTEEN_SERVE,
          STORE_SELL,
          STAFF_SELF,
          FEES_COLLECT,
          FEES_MANAGE,
          PAYROLL_MANAGE,
          CONTENT_VIEW)),
  /** HR office: staff records, attendance, leave, payroll preparation, hiring and appraisals. */
  HR_MANAGER(
      false,
      EnumSet.of(
          HR_MANAGE,
          PAYROLL_MANAGE,
          RECRUITMENT_MANAGE,
          APPRAISAL_MANAGE,
          STAFF_SELF,
          CONTENT_VIEW)),
  /** Transport office: vehicles, routes, seats and every route's trips. */
  TRANSPORT_MANAGER(false, EnumSet.of(TRANSPORT_MANAGE, TRANSPORT_RIDE, STAFF_SELF, CONTENT_VIEW)),
  /** Driver or bus attendant: runs the trips of their own routes. */
  TRANSPORT_STAFF(false, EnumSet.of(TRANSPORT_RIDE, STAFF_SELF, CONTENT_VIEW)),
  /** Security guard at the gate: visitor passes, releasing children and headcounts. */
  SECURITY(false, EnumSet.of(GATE_OPERATE, STAFF_SELF, CONTENT_VIEW)),
  /** School nurse or health officer: health records, visits and medicines. */
  NURSE(false, EnumSet.of(HEALTH_MANAGE, STAFF_SELF, CONTENT_VIEW)),
  /** Librarian: catalogue, lending and fines. */
  LIBRARIAN(false, EnumSet.of(LIBRARY_MANAGE, STAFF_SELF, CONTENT_VIEW)),
  /** Designated safeguarding lead: a sign-in for the person who handles concerns (M34). */
  SAFEGUARDING_LEAD(false, EnumSet.of(STAFF_SELF, CONTENT_VIEW)),
  /** School counsellor or special educator: referrals, support plans and sessions (M24). */
  COUNSELLOR(
      false,
      EnumSet.of(
          GUIDANCE_MANAGE,
          SUPPORT_MANAGE,
          BEHAVIOUR_LOG,
          BEHAVIOUR_MANAGE,
          STAFF_SELF,
          CONTENT_VIEW)),
  /** Store keeper: vendors, stock, purchase orders, assets and the school store. */
  STORE_KEEPER(
      false, EnumSet.of(STORE_MANAGE, STORE_SELL, INVENTORY_MANAGE, STAFF_SELF, CONTENT_VIEW)),
  /** Canteen or kitchen manager: menu, serving and the canteen counter (M16). */
  CANTEEN(false, EnumSet.of(CANTEEN_MANAGE, CANTEEN_SERVE, STAFF_SELF, CONTENT_VIEW)),
  /** Warden or house parent: boarders, roll calls, outings and visitors (M20). */
  WARDEN(false, EnumSet.of(HOSTEL_MANAGE, HOSTEL_RUN, STAFF_SELF, CONTENT_VIEW)),
  /** Facilities manager: repairs, inspections and bookings (M41). */
  FACILITIES_MANAGER(false, EnumSet.of(FACILITIES_MANAGE, STAFF_SELF, CONTENT_VIEW)),
  /** IT administrator: devices, loans, personal devices and the IT help desk (M42). */
  IT_ADMIN(false, EnumSet.of(IT_MANAGE, STAFF_SELF, CONTENT_VIEW)),
  /** Coordinates international programmes (M38). */
  PROGRAMME_COORDINATOR(false, EnumSet.of(INTL_MANAGE, INTL_TEACH, STAFF_SELF, CONTENT_VIEW));

  private final boolean platform;
  private final Set<Permission> permissions;

  Role(boolean platform, Set<Permission> permissions) {
    this.platform = platform;
    this.permissions = Set.copyOf(permissions);
  }

  public boolean platform() {
    return platform;
  }

  public Set<Permission> permissions() {
    return permissions;
  }
}
