package com.pings.app.hotspot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.pings.app.core.RecordCodec
import com.pings.app.data.EmergencyStore
import com.pings.app.model.RecordCategory
import com.pings.app.model.RecordKind
import com.pings.app.transport.MeshHub
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Embedded NanoHTTPD server (adapted & expanded from Ping's ApkWebServer.kt).
 * Serves a ZERO-INSTALL offline Emergency Web Board over local Wi-Fi / Hotspot so iPhones
 * and bystanders without the app can view alerts, submit SOS / Resource Needs & Offers
 * directly into the mesh, and download the Pings APK without internet or Google Play.
 */
class HotspotPortalServer(
    private val context: Context,
    private val store: EmergencyStore,
    private val meshHub: MeshHub,
    port: Int = DEFAULT_PORT
) : NanoHTTPD(port) {

    private data class PortalSubmit(
        val kind: String? = null,
        val category: String? = null,
        val title: String? = null,
        val details: String? = null,
        val quantity: String? = null
    )

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        return when {
            uri == "/pings.apk" -> serveApk()
            uri == "/api/records" && session.method == Method.GET -> {
                val json = RecordCodec.gson.toJson(store.getAllRecordsSnapshot())
                newFixedLengthResponse(Response.Status.OK, "application/json", json)
            }
            uri == "/api/records" && session.method == Method.POST -> handlePortalPost(session)
            uri == "/favicon.ico" -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
            else -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", buildPortalHtml())
        }
    }

    private fun handlePortalPost(session: IHTTPSession): Response {
        return try {
            val files = HashMap<String, String>()
            session.parseBody(files)
            val body = files["postData"].orEmpty()
            val sub = RecordCodec.gson.fromJson(body, PortalSubmit::class.java)
            val kind = runCatching { RecordKind.valueOf(sub?.kind.orEmpty()) }.getOrDefault(RecordKind.RESOURCE_NEED)
            val category = runCatching { RecordCategory.valueOf(sub?.category.orEmpty()) }.getOrDefault(RecordCategory.WATER)
            val title = sub?.title?.trim().orEmpty()
            if (title.isEmpty()) {
                return newFixedLengthResponse(
                    Response.Status.BAD_REQUEST,
                    "application/json",
                    """{"error":"Title required"}"""
                )
            }
            val created = store.createLocalRecord(
                kind = kind,
                category = category,
                title = title,
                details = sub?.details.orEmpty(),
                quantity = sub?.quantity.orEmpty(),
                manualCritical = kind == RecordKind.SOS,
                transport = "PORTAL"
            )
            meshHub.broadcastRecord(created)
            newFixedLengthResponse(
                Response.Status.OK,
                "application/json",
                RecordCodec.gson.toJson(created)
            )
        } catch (e: Exception) {
            newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                "application/json",
                """{"error":"${e.message?.replace("\"", "'")}"}"""
            )
        }
    }

    private fun serveApk(): Response {
        return try {
            val apkFile = File(context.applicationInfo.sourceDir)
            if (!apkFile.exists()) {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "APK unavailable")
            }
            val resp = newFixedLengthResponse(
                Response.Status.OK,
                "application/vnd.android.package-archive",
                FileInputStream(apkFile),
                apkFile.length()
            )
            resp.addHeader("Content-Disposition", "attachment; filename=\"Pings-v1.0.apk\"")
            resp
        } catch (e: Exception) {
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "APK error: ${e.message}")
        }
    }

    private fun buildPortalHtml(): String {
        val apkMb = runCatching {
            val len = File(context.applicationInfo.sourceDir).length()
            String.format("%.1f MB", len / (1024.0 * 1024.0))
        }.getOrDefault("APK")

        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Pings — Local Emergency Board</title>
<style>
  *{box-sizing:border-box;margin:0;padding:0}
  body{background:#000;color:#ececec;font-family:system-ui,-apple-system,sans-serif;padding:16px;max-width:640px;margin:0 auto}
  header{display:flex;justify-content:space-between;align-items:center;border-bottom:1px solid #222;padding-bottom:12px;margin-bottom:16px}
  h1{font-size:20px;letter-spacing:2px;font-weight:600}
  .dot{display:inline-block;width:8px;height:8px;border-radius:50%;background:#d71921;margin-right:6px}
  .pill{font-size:11px;font-family:monospace;border:1px solid #333;padding:4px 8px;border-radius:99px;color:#aaa}
  .apk{display:block;text-align:center;background:#111;border:1px solid #333;color:#fff;text-decoration:none;padding:12px;border-radius:10px;margin-bottom:16px;font-size:13px;font-family:monospace}
  .card{background:#0d0d0d;border:1px solid #222;border-radius:10px;padding:14px;margin-bottom:12px}
  .card.crit{border-color:#d71921}
  label{display:block;font-size:11px;font-family:monospace;color:#888;text-transform:uppercase;margin:10px 0 4px}
  input,select,textarea{width:100%;background:#000;border:1px solid #333;color:#fff;padding:10px;border-radius:6px;font-size:14px}
  button{width:100%;margin-top:12px;background:#d71921;color:#fff;border:0;padding:12px;border-radius:8px;font-weight:600;letter-spacing:1px;font-size:14px;cursor:pointer}
  .meta{font-family:monospace;font-size:11px;color:#888;margin-top:6px}
  .tag{font-family:monospace;font-size:10px;padding:2px 6px;border-radius:4px;border:1px solid #444;margin-right:6px}
  .tag.crit{border-color:#d71921;color:#ff4d54}
  h2{font-size:12px;font-family:monospace;color:#888;letter-spacing:1.5px;text-transform:uppercase;margin:16px 0 8px}
  #msg{font-family:monospace;font-size:12px;margin-top:8px;color:#4ade80}
</style>
</head>
<body>
<header>
  <h1><span class="dot"></span>PINGS</h1>
  <span class="pill">OFFLINE HOTSPOT PORTAL</span>
</header>
<a class="apk" href="/pings.apk">DOWNLOAD ANDROID APP ($apkMb) &darr;</a>
<div class="card">
  <h2>Submit SOS or Resource Update</h2>
  <label>Type</label>
  <select id="kind">
    <option value="SOS">SOS Emergency</option>
    <option value="RESOURCE_NEED">Need Resource</option>
    <option value="RESOURCE_OFFER">Offer Resource</option>
    <option value="ADVISORY">Area Hazard / Safe Zone</option>
  </select>
  <label>Category</label>
  <select id="cat">
    <option value="RESCUE">Rescue</option>
    <option value="MEDICAL">Medical</option>
    <option value="WATER">Water</option>
    <option value="FOOD">Food</option>
    <option value="SHELTER">Shelter</option>
    <option value="POWER">Power</option>
    <option value="FIRE">Fire</option>
    <option value="FLOOD">Flood</option>
    <option value="HAZARD">Hazard</option>
    <option value="SAFE_ZONE">Safe Zone</option>
  </select>
  <label>Short Title</label>
  <input id="title" placeholder="e.g. Need drinking water for 10 people" />
  <label>Quantity (optional)</label>
  <input id="qty" placeholder="e.g. 20L / 2 kits" />
  <label>Details / Landmark</label>
  <textarea id="details" rows="2" placeholder="Floor, gate, medical condition..."></textarea>
  <button onclick="sendRecord()">BROADCAST TO MESH</button>
  <div id="msg"></div>
</div>
<h2>Live Mesh Board</h2>
<div id="list"><div class="meta">[LOADING...]</div></div>
<script>
async function load(){
  try{
    const r = await fetch('/api/records');
    const items = await r.json();
    const box = document.getElementById('list');
    if(!items.length){ box.innerHTML = '<div class="meta">No emergency records yet.</div>'; return; }
    box.innerHTML = items.map(x => '<div class="card '+(x.priority==='CRITICAL'?'crit':'')+'">'
      + '<div><span class="tag '+(x.priority==='CRITICAL'?'crit':'')+'">'+x.kind+'</span>'
      + '<span class="tag">'+x.category+'</span>'
      + '<span class="tag">'+x.status+'</span></div>'
      + '<div style="margin-top:8px;font-weight:600">'+esc(x.title)+'</div>'
      + (x.details?'<div style="margin-top:4px;font-size:13px;color:#bbb">'+esc(x.details)+'</div>':'')
      + '<div class="meta">'+esc(x.originLabel||x.originNodeId)+' &bull; '+x.hopCount+' hops &bull; '+esc(x.syncState)+'</div></div>').join('');
  }catch(e){ document.getElementById('list').innerHTML = '<div class="meta">Offline portal error</div>'; }
}
async function sendRecord(){
  const title = document.getElementById('title').value.trim();
  const msg = document.getElementById('msg');
  if(!title){ msg.style.color='#ff4d54'; msg.textContent='[ERROR: Title required]'; return; }
  const res = await fetch('/api/records',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({
    kind:document.getElementById('kind').value,
    category:document.getElementById('cat').value,
    title:title,
    quantity:document.getElementById('qty').value,
    details:document.getElementById('details').value
  })});
  if(res.ok){
    msg.style.color='#4ade80'; msg.textContent='[BROADCASTED TO LOCAL MESH]';
    document.getElementById('title').value=''; document.getElementById('details').value='';
    load();
  } else { msg.style.color='#ff4d54'; msg.textContent='[ERROR: Failed to send]'; }
}
function esc(s){return (s||'').replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]))}
load(); setInterval(load, 4000);
</script>
</body>
</html>
""".trimIndent()
    }

    companion object {
        const val DEFAULT_PORT = 9999

        fun findLocalPortalUrl(port: Int = DEFAULT_PORT): String {
            return try {
                val ifaces = NetworkInterface.getNetworkInterfaces()
                var candidate: String? = null
                if (ifaces != null) {
                    for (iface in ifaces) {
                        if (!iface.isUp || iface.isLoopback) continue
                        for (addr in iface.inetAddresses) {
                            if (addr is Inet4Address && !addr.isLoopbackAddress) {
                                val ip = addr.hostAddress ?: continue
                                if (ip.startsWith("192.168.43.") || ip.startsWith("192.168.49.") || ip.startsWith("172.20.10.")) {
                                    return "http://$ip:$port"
                                }
                                if (candidate == null) candidate = ip
                            }
                        }
                    }
                }
                if (candidate != null) "http://$candidate:$port" else "http://127.0.0.1:$port"
            } catch (_: Exception) {
                "http://127.0.0.1:$port"
            }
        }

        fun generateQrBitmap(content: String, sizePx: Int = 360): Bitmap? {
            return try {
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
                for (x in 0 until sizePx) {
                    for (y in 0 until sizePx) {
                        bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                    }
                }
                bmp
            } catch (_: Exception) {
                null
            }
        }
    }
}
