import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { TransportPage } from "./transport-page";

export const metadata: Metadata = { title: "Transport" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  const office = permissions.includes("transport:manage");
  const billing = permissions.includes("fees:manage");
  if (!office && !billing) redirect("/dashboard");
  return <TransportPage office={office} billing={billing} />;
}
