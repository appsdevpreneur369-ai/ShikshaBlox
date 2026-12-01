import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { InventoryPage } from "./inventory-page";

export const metadata: Metadata = { title: "Stores" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  if (!permissions.includes("staff:self")) redirect("/dashboard");
  return (
    <InventoryPage
      manage={permissions.includes("inventory:manage")}
      approve={permissions.includes("purchase:approve")}
    />
  );
}
