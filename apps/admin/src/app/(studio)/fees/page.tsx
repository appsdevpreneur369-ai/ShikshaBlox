import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { FeesPage } from "./fees-page";

export const metadata: Metadata = { title: "Fees" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const p = session.me.permissions ?? [];
  const can = {
    collect: p.includes("fees:collect"),
    manage: p.includes("fees:manage"),
    approve: p.includes("fees:approve"),
  };
  if (!can.collect && !can.manage && !can.approve) redirect("/dashboard");
  return <FeesPage can={can} />;
}
