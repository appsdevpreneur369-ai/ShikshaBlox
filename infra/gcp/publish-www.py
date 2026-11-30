#!/usr/bin/env python
"""Puts the production product website on shikshablox.com through Firebase Hosting.

Firebase Hosting (free allowance) provides the CDN, SSL and custom domain; every request is rewritten
to the Cloud Run service in Mumbai. Run after each Cloud Run deploy: a new release clears the CDN cache.

One-time prerequisite (needs the account owner, because Firebase terms must be accepted):
console.firebase.google.com > Create project > "Add Firebase to Google Cloud project".

Usage:  python infra/gcp/publish-www.py            release + ensure both domains + print DNS records
        python infra/gcp/publish-www.py status     only print domain status and DNS records
"""
import json
import shutil
import subprocess
import sys
import urllib.error
import urllib.request

PROJECT = "project-87cd233e-951b-43e4-886"
SITE = PROJECT  # default Hosting site
SERVICE = "shikshablox-web"
REGION = "asia-south1"
APEX = "shikshablox.com"
DOMAINS = {APEX: None, f"www.{APEX}": APEX}  # domain -> redirect target
API = "https://firebasehosting.googleapis.com/v1beta1"

TOKEN = subprocess.run(
    [shutil.which("gcloud"), "auth", "print-access-token"], check=True, capture_output=True, text=True
).stdout.strip()


def call(method, path, body=None, ok_missing=False):
    req = urllib.request.Request(
        f"{API}/{path}",
        method=method,
        data=None if body is None else json.dumps(body).encode(),
        headers={
            "Authorization": f"Bearer {TOKEN}",
            "x-goog-user-project": PROJECT,
            "Content-Type": "application/json",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=60) as res:
            return json.load(res)
    except urllib.error.HTTPError as e:
        if ok_missing and e.code == 404:
            return None
        sys.exit(f"{method} {path} -> HTTP {e.code}\n{e.read().decode()}")


def release():
    version = call("POST", f"sites/{SITE}/versions", {
        "config": {"rewrites": [{"glob": "**", "run": {"serviceId": SERVICE, "region": REGION}}]}
    })["name"]
    call("PATCH", f"{version}?update_mask=status", {"status": "FINALIZED"})
    call("POST", f"sites/{SITE}/releases?versionName={version}", {})
    print(f"Released: https://{SITE}.web.app")


def domains(create):
    base = f"projects/{PROJECT}/sites/{SITE}/customDomains"
    for domain, redirect in DOMAINS.items():
        found = call("GET", f"{base}/{domain}", ok_missing=True)
        if found is None and create:
            body = {"redirectTarget": redirect} if redirect else {}
            call("POST", f"{base}?customDomainId={domain}", body)
            found = call("GET", f"{base}/{domain}", ok_missing=True)
        if found is None:
            print(f"\n== {domain}: not added yet")
            continue
        print(f"\n== {domain}")
        for key in ("hostState", "ownershipState", "requiredDnsUpdates", "issues"):
            if key in found:
                print(key, json.dumps(found[key], indent=2))
        print("certificate", found.get("cert", {}).get("state", "pending"))


if __name__ == "__main__":
    status_only = sys.argv[1:] == ["status"]
    if not status_only:
        release()
    domains(create=not status_only)
