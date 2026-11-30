import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { IdCardsPage } from "./id-cards-page";

export const metadata: Metadata = { title: "ID cards" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  const manage = permissions.includes("idcards:manage");
  if (!manage && !permissions.includes("gate:operate")) redirect("/dashboard");
  return <IdCardsPage manage={manage} billing={permissions.includes("fees:manage")} />;
}
