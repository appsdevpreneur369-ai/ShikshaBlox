import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { MyGrowth } from "./my-growth";

export const metadata: Metadata = { title: "My training and appraisal" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!(session.me.permissions ?? []).includes("staff:self")) redirect("/dashboard");
  return <MyGrowth />;
}
