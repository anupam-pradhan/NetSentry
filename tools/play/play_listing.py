#!/usr/bin/env python3
"""Upload NetSentry's store listing (title, short and full description per language, icon, feature graphic)
from fastlane/metadata/android, without needing a build.

    python3 tools/play/play_listing.py [package] [service account json]
"""
import pathlib
import sys

import requests
from google.auth.transport.requests import Request
from google.oauth2 import service_account

API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications"
UPLOAD = "https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications"
ROOT = pathlib.Path(__file__).resolve().parents[2] / "fastlane" / "metadata" / "android"
DEFAULT_KEY = pathlib.Path.home() / ".config" / "quietly" / "play-service-account.json"
IMAGES = {"icon": "icon.png", "featureGraphic": "featureGraphic.png"}


def check(response, what):
    if response.status_code >= 300:
        sys.exit(f"{what}: HTTP {response.status_code}: {response.text[:1200]}")
    return response.json() if response.text else {}


def read(folder, name):
    return (folder / name).read_text(encoding="utf-8").strip()


def main():
    package = sys.argv[1] if len(sys.argv) > 1 else "com.netsentryfirewall.app"
    key = sys.argv[2] if len(sys.argv) > 2 else str(DEFAULT_KEY)
    credentials = service_account.Credentials.from_service_account_file(
        key, scopes=["https://www.googleapis.com/auth/androidpublisher"])
    credentials.refresh(Request())
    session = requests.Session()
    session.headers["Authorization"] = f"Bearer {credentials.token}"
    edit = check(session.post(f"{API}/{package}/edits", json={}), "open edit")["id"]
    base = f"{API}/{package}/edits/{edit}"
    for folder in sorted(p for p in ROOT.iterdir() if p.is_dir()):
        lang = folder.name
        body = {"language": lang, "title": read(folder, "title.txt"),
                "shortDescription": read(folder, "short_description.txt"),
                "fullDescription": read(folder, "full_description.txt")}
        check(session.put(f"{base}/listings/{lang}", json=body), f"{lang} listing")
        print(f"{lang}: {body['title']}")
    images = ROOT / "en-US" / "images"
    for kind, name in IMAGES.items():
        check(session.delete(f"{base}/listings/en-US/{kind}"), f"{kind} clear")
        check(session.post(f"{UPLOAD}/{package}/edits/{edit}/listings/en-US/{kind}",
                           params={"uploadType": "media"}, data=(images / name).read_bytes(),
                           headers={"Content-Type": "image/png"}), f"{kind} upload")
        print(f"en-US: {kind} uploaded")
    check(session.post(f"{base}:commit"), "commit")
    print("listing saved")


if __name__ == "__main__":
    main()
