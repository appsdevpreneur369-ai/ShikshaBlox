import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { BillingPage } from "./billing-page";

export const metadata: Metadata = { title: "Schools & billing" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.platformAdmin) redirect("/dashboard");
  return <BillingPage />;
}
