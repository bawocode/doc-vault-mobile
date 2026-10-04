"""P1 exit evidence, step 1 (G-1): put 100 fixture documents into a real local backend.

Each 3-page PDF shares most of its wording with the others (so ranking matters) and carries one
distinctive sentence on page 2. The script signs in through the API (code from Mailpit), uploads every
file through the normal resumable-upload flow, waits until all are Ready, and writes a manifest
(tokens + phrase → documentId) that the instrumented test P1ExitTest reads on the emulator.

Run with the backend worker's venv (reportlab), backend stack + Mailpit running:
    ../doc-vault-backend/apps/worker/.venv/bin/python scripts/evidence/p1_exit_prepare.py
then push the manifest:
    adb push build/p1exit/manifest.json /data/local/tmp/p1exit-manifest.json
"""

from __future__ import annotations

import hashlib
import io
import json
import random
import re
import time
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas

API = "http://localhost:3000"
MAILPIT = "http://localhost:58025"
EMAIL = "p1-exit@example.com"
OUT = Path(__file__).resolve().parents[2] / "build" / "p1exit"
COUNT = 100

ADJ = ["amber", "brisk", "copper", "dusky", "ember", "frosty", "gilded", "hollow", "ivory", "jade"]
NOUN = ["harbour", "lantern", "meadow", "orchard", "quarry", "saddle", "thicket", "vessel", "willow", "zephyr"]
BOILER = (
    "Payment is due within thirty days of the invoice date. Late payments accrue interest at two percent per "
    "month. The tenant must keep the premises in good repair. Either party may end this agreement with sixty "
    "days written notice. Notices must be delivered by registered post or email."
)


def call(method: str, path: str, body: dict | None = None, token: str | None = None) -> dict:
    req = urllib.request.Request(API + path, method=method, data=json.dumps(body).encode() if body is not None else None)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(req, timeout=30) as r:
        raw = r.read()
        return json.loads(raw) if raw else {}


def sign_in() -> dict:
    call("POST", "/v1/auth/email/start", {"email": EMAIL})
    time.sleep(1.5)
    with urllib.request.urlopen(f"{MAILPIT}/api/v1/search?query=to:{EMAIL}", timeout=10) as r:
        subject = json.load(r)["messages"][0]["Subject"]
    code = re.match(r"(\d{6})", subject).group(1)  # type: ignore[union-attr]
    device = {"id": str(uuid.uuid4()), "platform": "android"}
    return call("POST", "/v1/auth/email/verify", {"email": EMAIL, "code": code, "device": device})


def make_pdf(i: int, phrase: str) -> bytes:
    buf = io.BytesIO()
    c = canvas.Canvas(buf, pagesize=A4)
    for page in range(3):
        c.setFont("Helvetica-Bold", 16)
        c.drawString(60, 790, f"Agreement {i:03d} — section {page + 1}")
        c.setFont("Helvetica", 10)
        y = 760
        for line in range(18):
            text = BOILER[(line * 37) % 120:][:95]
            if page == 1 and line == 9:
                text = f"The {phrase} applies to this agreement only."
            c.drawString(60, y, text)
            y -= 16
        c.showPage()
    c.save()
    return buf.getvalue()


def upload(token: str, name: str, data: bytes) -> str:
    doc_id = str(uuid.uuid4())
    init = call("POST", "/v1/uploads", {
        "documentId": doc_id, "filename": name, "mimeType": "application/pdf", "sizeBytes": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
    }, token)
    size = init["partSize"]
    for part in init["parts"]:
        chunk = data[(part["partNumber"] - 1) * size: part["partNumber"] * size]
        # Presigned for the emulator's host alias (10.0.2.2). From this machine the same S3 is on
        # localhost; the signed Host header is kept so the signature still verifies.
        signed = urllib.parse.urlsplit(part["url"])
        url = part["url"].replace(signed.hostname or "", "localhost", 1)
        req = urllib.request.Request(url, method="PUT", data=chunk, headers={"Host": signed.netloc})
        urllib.request.urlopen(req, timeout=60).read()
    call("POST", f"/v1/uploads/{init['uploadId']}/complete", {}, token)
    return doc_id


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    session = sign_in()
    token = session["accessToken"]
    rng = random.Random(42)
    combos = [(a, n) for a in ADJ for n in NOUN]
    rng.shuffle(combos)
    docs = []
    for i in range(COUNT):
        adj, noun = combos[i]
        phrase = f"{adj} {noun} clause {1000 + i * 7}"
        data = make_pdf(i, phrase)
        doc_id = upload(token, f"Agreement {i:03d}.pdf", data)
        docs.append({"documentId": doc_id, "phrase": phrase, "title": f"Agreement {i:03d}"})
        if (i + 1) % 10 == 0:
            print(f"uploaded {i + 1}/{COUNT}", flush=True)
    deadline = time.time() + 1800
    while time.time() < deadline:
        sync = call("GET", "/v1/sync?limit=500", token=token)
        ready = {d["id"] for d in sync["documents"] if d["status"] == "ready"}
        failed = [d["id"] for d in sync["documents"] if d["status"] == "failed"]
        print(f"ready {len(ready & {d['documentId'] for d in docs})}/{COUNT}, failed {len(failed)}", flush=True)
        if failed:
            raise SystemExit(f"documents failed: {failed}")
        if all(d["documentId"] in ready for d in docs):
            break
        time.sleep(15)
    else:
        raise SystemExit("not all documents became ready in 30 minutes")
    manifest = {
        "apiBaseUrl": "http://10.0.2.2:3000",
        "accessToken": session["accessToken"],
        "refreshToken": session["refreshToken"],
        "documents": docs,
    }
    (OUT / "manifest.json").write_text(json.dumps(manifest, indent=1))
    print(f"wrote {OUT / 'manifest.json'}")


if __name__ == "__main__":
    main()
