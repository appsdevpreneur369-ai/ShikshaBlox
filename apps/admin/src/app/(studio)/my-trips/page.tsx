import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { MyTrips } from "./my-trips";

export const metadata: Metadata = { title: "My trips" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!(session.me.permissions ?? []).includes("transport:ride")) redirect("/dashboard");
  return <MyTrips />;
}
