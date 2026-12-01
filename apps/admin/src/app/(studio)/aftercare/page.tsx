import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { AftercarePage } from "./aftercare-page";

export const metadata: Metadata = { title: "After school" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("aftercare:run")) redirect("/dashboard");
  return <AftercarePage />;
}
