#!/usr/bin/env python
"""Puts Moriah School's website on moriaheducation.in through Firebase Hosting.

Same set-up as publish-www.py: a second Hosting site in the ShikshaBlox Firebase project (free allowance)
gives the CDN, SSL and custom domain, and rewrites every request to the Cloud Run service "moriah".
Firebase sends the domain in X-Forwarded-Host; the API knows it as Moriah's domain through
SEED_EXTRA_DOMAINS in deploy-staging.sh. Run after each deploy of "moriah": a new release clears the cache.

Usage:  python -I infra/gcp/publish-moriah.py            release + ensure both domains + print DNS records
        python -I infra/gcp/publish-moriah.py status     only print domain status and DNS records
"""
import json
import shutil
import subprocess
import sys
import urllib.error
import urllib.request

PROJECT = "project-87cd233e-951b-43e4-886"
SITE = "moriah-school"  # Hosting site id (https://moriah-school.web.app)
SERVICE = "moriah"
REGION = "asia-south1"
APEX = "moriaheducation.in"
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


def ensure_site():
    if call("GET", f"projects/{PROJECT}/sites/{SITE}", ok_missing=True) is None:
        call("POST", f"projects/{PROJECT}/sites?siteId={SITE}", {})
        print(f"Created Hosting site {SITE}")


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
        ensure_site()
        release()
    domains(create=not status_only)
