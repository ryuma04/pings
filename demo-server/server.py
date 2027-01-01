#!/usr/bin/env python3
"""
Pings — Zero-Dependency Demo Sync Server & Live Web Command Dashboard (PS25)

Proves the connectivity-return ("data mule") half of PS25:
  - POST /api/sync/push   : accepts batches from online gateway phones, runs CRDT merge, saves to disk
  - GET  /api/sync/pull   : returns official advisories & status updates since `since` epoch ms
  - POST /api/advisory    : responder on web dashboard posts advisory or updates status -> syncs to mesh!
  - GET  /api/records     : live JSON snapshot
  - GET  /                : sleek dark-mode responder dashboard (auto-refreshes every 3s)

Run:
  python demo-server/server.py [port]   (default port: 8080)
"""
from __future__ import annotations

import json
import os
import sys
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Lock
from urllib.parse import parse_qs, urlparse

DATA_FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "synced_records.json")
LOCK = Lock()
RECORDS: dict[str, dict] = {}
SYNC_EVENTS: list[dict] = []


def load_store() -> None:
    if not os.path.exists(DATA_FILE):
        return
    try:
        with open(DATA_FILE, "r", encoding="utf-8") as f:
            data = json.load(f)
            if isinstance(data, dict):
                RECORDS.update(data)
    except Exception:
        pass


def save_store() -> None:
    with open(DATA_FILE, "w", encoding="utf-8") as f:
        json.dump(RECORDS, f, indent=2)


def is_terminal(status: str) -> bool:
    return status in ("FULFILLED", "CANCELLED")


def merge_record(incoming: dict) -> tuple[dict, bool, str]:
    rid = incoming.get("recordId")
    if not rid:
        return incoming, False, "NO_ID"
    existing = RECORDS.get(rid)
    if existing is None:
        rec = dict(incoming)
        rec["syncState"] = "SYNCED"
        RECORDS[rid] = rec
        return rec, True, "NEW"

    merged_priority = (
        "CRITICAL"
        if existing.get("priority") == "CRITICAL" or incoming.get("priority") == "CRITICAL"
        else "NORMAL"
    )
    path_a = existing.get("relayPath") or []
    path_b = incoming.get("relayPath") or []
    best_path = path_b if len(path_b) >= len(path_a) else path_a

    e_ver = int(existing.get("version", 1))
    i_ver = int(incoming.get("version", 1))
    e_stat = existing.get("status", "OPEN")
    i_stat = incoming.get("status", "OPEN")

    if is_terminal(e_stat) and not is_terminal(i_stat):
        existing["priority"] = merged_priority
        existing["relayPath"] = best_path
        return existing, False, "TERMINAL_HELD"

    wins = (
        (is_terminal(i_stat) and not is_terminal(e_stat))
        or i_ver > e_ver
        or (i_ver == e_ver and i_stat == "CLAIMED" and e_stat == "OPEN")
        or (
            i_ver == e_ver
            and i_stat == e_stat
            and int(incoming.get("updatedAt", 0)) > int(existing.get("updatedAt", 0))
        )
    )
    if wins:
        rec = dict(incoming)
        rec["priority"] = merged_priority
        rec["relayPath"] = best_path
        rec["version"] = max(e_ver, i_ver)
        rec["syncState"] = "SYNCED"
        RECORDS[rid] = rec
        return rec, True, f"MERGED_V{rec['version']}"

    existing["priority"] = merged_priority
    existing["relayPath"] = best_path
    return existing, False, "STALE_IGNORED"


DASHBOARD_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>Pings — Command & Sync Hub</title>
<style>
  *{box-sizing:border-box;margin:0;padding:0}
  body{background:#000;color:#ededed;font-family:system-ui,-apple-system,sans-serif;padding:24px;max-width:1100px;margin:0 auto}
  header{display:flex;justify-content:space-between;align-items:end;border-bottom:1px solid #222;padding-bottom:16px;margin-bottom:24px}
  .brand{display:flex;align-items:center;gap:10px;font-size:24px;font-weight:600;letter-spacing:3px}
  .dot{width:10px;height:10px;border-radius:50%;background:#d71921}
  .meta{font-family:ui-monospace,monospace;font-size:11px;color:#888;text-transform:uppercase;letter-spacing:1px}
  .stats{display:grid;grid-template-columns:repeat(4,1fr);gap:12px;margin-bottom:24px}
  .stat{border:1px solid #222;border-radius:10px;padding:16px;background:#0a0a0a}
  .stat-num{font-family:ui-monospace,monospace;font-size:32px;margin-top:4px}
  .crit-num{color:#ff3b43}
  .grid{display:grid;grid-template-columns:1.6fr 1fr;gap:20px}
  .panel{border:1px solid #222;border-radius:12px;padding:18px;background:#080808}
  h2{font-family:ui-monospace,monospace;font-size:11px;color:#888;letter-spacing:1.5px;text-transform:uppercase;margin-bottom:14px}
  .rec{border:1px solid #222;border-radius:10px;padding:14px;margin-bottom:10px;background:#0d0d0d}
  .rec.crit{border-color:#d71921}
  .tag{display:inline-block;font-family:ui-monospace,monospace;font-size:10px;padding:2px 6px;border-radius:4px;border:1px solid #333;margin-right:6px;color:#ccc}
  .tag.crit{border-color:#d71921;color:#ff4d54}
  .tag.ok{border-color:#2f6;color:#4ade80}
  .hop{font-family:ui-monospace,monospace;font-size:11px;color:#777;margin-top:8px}
  .actions{margin-top:10px;display:flex;gap:8px}
  button.sm{font-family:ui-monospace,monospace;font-size:10px;padding:5px 10px;border-radius:6px;border:1px solid #444;background:#111;color:#eee;cursor:pointer}
  button.sm:hover{border-color:#fff}
  label{display:block;font-family:ui-monospace,monospace;font-size:10px;color:#888;text-transform:uppercase;margin:10px 0 4px}
  input,select,textarea{width:100%;background:#000;border:1px solid #333;color:#fff;padding:10px;border-radius:6px;font-size:13px}
  button.primary{width:100%;margin-top:12px;background:#d71921;color:#fff;border:0;padding:11px;border-radius:8px;font-weight:600;letter-spacing:1px;cursor:pointer}
  .ev{font-family:ui-monospace,monospace;font-size:11px;color:#aaa;border-bottom:1px solid #181818;padding:8px 0}
  @media(max-width:800px){.stats{grid-template-columns:1fr 1fr}.grid{grid-template-columns:1fr}}
</style>
</head>
<body>
<header>
  <div>
    <div class="brand"><span class="dot"></span>PINGS COMMAND HUB</div>
    <div class="meta" style="margin-top:6px">PS25 Gateway Sync Server &bull; Connectivity-Return Bridge</div>
  </div>
  <div class="meta" id="clock">LIVE</div>
</header>
<div class="stats">
  <div class="stat"><div class="meta">Synced Records</div><div class="stat-num" id="sTotal">0</div></div>
  <div class="stat"><div class="meta">Critical SOS</div><div class="stat-num crit-num" id="sCrit">0</div></div>
  <div class="stat"><div class="meta">Open Needs/Offers</div><div class="stat-num" id="sOpen">0</div></div>
  <div class="stat"><div class="meta">Gateway Uploads</div><div class="stat-num" id="sUploads">0</div></div>
</div>
<div class="grid">
  <div class="panel">
    <h2>Synced Mesh Records (Deduplicated / CRDT Merged)</h2>
    <div id="records"><div class="meta">Waiting for gateway phone sync...</div></div>
  </div>
  <div>
    <div class="panel" style="margin-bottom:16px">
      <h2>Broadcast Official Advisory to Mesh</h2>
      <label>Category</label>
      <select id="cat">
        <option value="SAFE_ZONE">Safe Zone</option>
        <option value="HAZARD">Hazard</option>
        <option value="SHELTER">Shelter</option>
        <option value="WATER">Water</option>
        <option value="MEDICAL">Medical</option>
      </select>
      <label>Title</label>
      <input id="title" placeholder="e.g. Relief truck at Main Gate in 15 min" />
      <label>Details</label>
      <textarea id="details" rows="2" placeholder="Official instructions pulled by gateway phones..."></textarea>
      <button class="primary" onclick="postAdvisory()">PUBLISH TO MESH</button>
      <div class="meta" id="advMsg" style="margin-top:8px"></div>
    </div>
    <div class="panel">
      <h2>Recent Gateway Sync Events</h2>
      <div id="events"><div class="meta">No uploads yet.</div></div>
    </div>
  </div>
</div>
<script>
function esc(s){return (s||'').replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]))}
async function refresh(){
  const r = await fetch('/api/dashboard');
  const d = await r.json();
  document.getElementById('clock').textContent = 'UPDATED ' + new Date().toLocaleTimeString();
  document.getElementById('sTotal').textContent = d.records.length;
  document.getElementById('sCrit').textContent = d.records.filter(x=>x.priority==='CRITICAL' && x.status==='OPEN').length;
  document.getElementById('sOpen').textContent = d.records.filter(x=>x.status==='OPEN' && (x.kind==='RESOURCE_NEED'||x.kind==='RESOURCE_OFFER')).length;
  document.getElementById('sUploads').textContent = d.events.length;
  const rbox = document.getElementById('records');
  if(!d.records.length){ rbox.innerHTML = '<div class="meta">No records synced yet. Tap Sync Now on the phone or simulate a hop.</div>'; }
  else {
    rbox.innerHTML = d.records.map(x => {
      const path = (x.relayPath||[]).concat(['CLOUD']).join(' -> ');
      const crit = x.priority==='CRITICAL';
      return '<div class="rec '+(crit?'crit':'')+'">'
        + '<div><span class="tag '+(crit?'crit':'')+'">'+esc(x.kind)+'</span>'
        + '<span class="tag">'+esc(x.category)+'</span>'
        + '<span class="tag '+(x.status==='FULFILLED'?'ok':'')+'">'+esc(x.status)+' v'+x.version+'</span></div>'
        + '<div style="margin-top:8px;font-weight:600">'+esc(x.title)+'</div>'
        + (x.details?'<div style="margin-top:4px;font-size:13px;color:#bbb">'+esc(x.details)+'</div>':'')
        + (x.quantity?'<div class="meta" style="margin-top:6px">QTY: '+esc(x.quantity)+'</div>':'')
        + '<div class="hop">FROM '+esc(x.originLabel||x.originNodeId)+' &bull; '+x.hopCount+' HOPS &bull; PATH: '+esc(path)+'</div>'
        + (x.status!=='FULFILLED'?'<div class="actions"><button class="sm" onclick="setStatus(\''+esc(x.recordId)+'\',\'CLAIMED\')">MARK CLAIMED</button><button class="sm" onclick="setStatus(\''+esc(x.recordId)+'\',\'FULFILLED\')">MARK FULFILLED</button></div>':'')
        + '</div>';
    }).join('');
  }
  const ebox = document.getElementById('events');
  ebox.innerHTML = d.events.length ? d.events.map(e=>'<div class="ev">'+esc(e.time)+' &bull; GW '+esc(e.gateway)+' &bull; +'+e.accepted+' accepted / '+e.received+' received</div>').join('') : '<div class="meta">No uploads yet.</div>';
}
async function postAdvisory(){
  const title = document.getElementById('title').value.trim();
  const msg = document.getElementById('advMsg');
  if(!title){ msg.textContent='Title required'; return; }
  const res = await fetch('/api/advisory',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({
    category:document.getElementById('cat').value,
    title:title,
    details:document.getElementById('details').value
  })});
  if(res.ok){
    document.getElementById('title').value='';
    document.getElementById('details').value='';
    msg.textContent='PUBLISHED — phones pull this on next sync.';
    refresh();
  }
}
async function setStatus(id, status){
  await fetch('/api/status',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({recordId:id,status:status})});
  refresh();
}
refresh(); setInterval(refresh, 3000);
</script>
</body>
</html>
"""


class PingsSyncHandler(BaseHTTPRequestHandler):
    def log_message(self, format: str, *args) -> None:
        sys.stdout.write(f"[{time.strftime('%H:%M:%S')}] {format % args}\n")

    def _send_json(self, code: int, obj: object) -> None:
        raw = json.dumps(obj).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(raw)

    def _read_json(self) -> dict:
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0:
            return {}
        return json.loads(self.rfile.read(length).decode("utf-8"))

    def do_GET(self) -> None:
        parsed = urlparse(self.path)
        if parsed.path == "/":
            raw = DASHBOARD_HTML.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)
        elif parsed.path == "/api/records":
            with LOCK:
                recs = sorted(RECORDS.values(), key=lambda r: (0 if r.get("priority") == "CRITICAL" else 1, -int(r.get("updatedAt", 0))))
            self._send_json(200, recs)
        elif parsed.path == "/api/dashboard":
            with LOCK:
                recs = sorted(RECORDS.values(), key=lambda r: (0 if r.get("priority") == "CRITICAL" else 1, -int(r.get("updatedAt", 0))))
                evs = list(reversed(SYNC_EVENTS[-20:]))
            self._send_json(200, {"records": recs, "events": evs})
        elif parsed.path == "/api/sync/pull":
            qs = parse_qs(parsed.query)
            since = int((qs.get("since") or ["0"])[0] or "0")
            with LOCK:
                recs = [r for r in RECORDS.values() if int(r.get("updatedAt", 0)) > since]
                now_ms = int(time.time() * 1000)
            self._send_json(200, {"serverTime": now_ms, "records": recs})
        else:
            self._send_json(404, {"error": "Not found"})

    def do_POST(self) -> None:
        parsed = urlparse(self.path)
        if parsed.path == "/api/sync/push":
            body = self._read_json()
            gw = body.get("gatewayLabel") or body.get("gatewayNodeId") or "unknown"
            incoming = body.get("records") or []
            accepted: list[str] = []
            changed_count = 0
            with LOCK:
                for rec in incoming:
                    rid = rec.get("recordId")
                    if not rid:
                        continue
                    _, changed, _ = merge_record(rec)
                    accepted.append(rid)
                    if changed:
                        changed_count += 1
                save_store()
                SYNC_EVENTS.append({
                    "time": time.strftime("%H:%M:%S"),
                    "gateway": gw,
                    "received": len(incoming),
                    "accepted": changed_count,
                })
                total = len(RECORDS)
            self._send_json(200, {"acceptedIds": accepted, "serverTime": int(time.time() * 1000), "totalStored": total})
        elif parsed.path == "/api/advisory":
            body = self._read_json()
            title = (body.get("title") or "").strip()
            if not title:
                self._send_json(400, {"error": "title required"})
                return
            now_ms = int(time.time() * 1000)
            cat = body.get("category") or "SAFE_ZONE"
            rec = {
                "recordId": f"cmd-{uuid.uuid4().hex[:8]}",
                "originNodeId": "CMDHUB01",
                "originLabel": "Command Hub",
                "kind": "ADVISORY",
                "category": cat,
                "priority": "CRITICAL" if cat in ("HAZARD", "FIRE", "FLOOD") else "NORMAL",
                "status": "OPEN",
                "title": title,
                "details": (body.get("details") or "").strip(),
                "quantity": "",
                "latitude": None,
                "longitude": None,
                "geohash": "",
                "batteryPct": 100,
                "createdAt": now_ms,
                "updatedAt": now_ms,
                "expiresAt": now_ms + 24 * 3600 * 1000,
                "version": 1,
                "ttl": 8,
                "hopCount": 0,
                "relayPath": ["CMDHUB01"],
                "claimedByNodeId": None,
                "claimedByLabel": None,
                "syncState": "SYNCED",
                "sourceTransport": "CLOUD",
            }
            with LOCK:
                RECORDS[rec["recordId"]] = rec
                save_store()
            self._send_json(200, rec)
        elif parsed.path == "/api/status":
            body = self._read_json()
            rid = body.get("recordId")
            status = body.get("status", "CLAIMED")
            with LOCK:
                rec = RECORDS.get(rid)
                if not rec:
                    self._send_json(404, {"error": "not found"})
                    return
                now_ms = int(time.time() * 1000)
                rec["status"] = status
                rec["version"] = int(rec.get("version", 1)) + 1
                rec["updatedAt"] = now_ms
                rec["claimedByNodeId"] = "CMDHUB01"
                rec["claimedByLabel"] = "Command Hub"
                save_store()
            self._send_json(200, rec)
        else:
            self._send_json(404, {"error": "Not found"})


def main() -> None:
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8080
    load_store()
    server = ThreadingHTTPServer(("0.0.0.0", port), PingsSyncHandler)
    print(f"Pings Command & Sync Hub listening on http://0.0.0.0:{port}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nShutting down.")


if __name__ == "__main__":
    main()
