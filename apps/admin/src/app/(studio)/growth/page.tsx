import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { GrowthPage } from "./growth-page";

export const metadata: Metadata = { title: "Training & appraisal" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!(session.me.permissions ?? []).includes("appraisal:manage")) redirect("/dashboard");
  return <GrowthPage />;
}
