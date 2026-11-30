import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { currentUser } from "@/lib/session";
import { LibraryPage } from "./library-page";

export const metadata: Metadata = { title: "Library" };

export default async function Page() {
  const session = await currentUser();
  if (!session?.me.activeOrganization) redirect("/dashboard");
  const permissions = session.me.permissions ?? [];
  if (!permissions.includes("library:manage")) redirect("/dashboard");
  return <LibraryPage billing={permissions.includes("fees:manage")} />;
}
