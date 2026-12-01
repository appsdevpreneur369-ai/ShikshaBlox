import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { BehaviourPage } from "./behaviour-page";

export const metadata: Metadata = { title: "Behaviour" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("behaviour:log")) redirect("/dashboard");
  return <BehaviourPage />;
}
