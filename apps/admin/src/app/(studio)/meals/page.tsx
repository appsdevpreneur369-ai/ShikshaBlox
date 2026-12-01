import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { MealsPage } from "./meals-page";

export const metadata: Metadata = { title: "Canteen" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  if (!session.me.permissions?.includes("canteen:serve")) redirect("/dashboard");
  return <MealsPage />;
}
