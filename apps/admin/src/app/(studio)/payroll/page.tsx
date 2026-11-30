import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { PayrollPage } from "./payroll-page";

export const metadata: Metadata = { title: "Payroll" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  if (!permissions.includes("payroll:manage")) redirect("/dashboard");
  return <PayrollPage canApprove={permissions.includes("payroll:approve")} />;
}
