# Pings — Offline-First Emergency Relay & Local Resource Coordination Network 

*"Let nearby phones exchange emergency information offline and synchronise when connectivity returns."*

## What's Included (Shortlisting MVP)
- **Lightweight Android App (~11.4 MB APK):** Pure Kotlin + Jetpack Compose + Material 3, zero large ML/speech models, zero NDK build requirements.
- **Persistent SQLite Store-and-Forward:** Emergency SOS alerts, resource requests/offers, advisories, peer sightings, and relay logs survive restarts and carry forward offline.
- **Multi-Transport Offline Mesh:**
  - **BLE Multi-Hop Mesh** (`BleMeshTransport.kt`): advertising, scanning, GATT Server/Client, MTU-aware chunking, TTL relay.
  - **UDP Hotspot / LAN Transport** (`UdpMeshTransport.kt`): port `47821` broadcast + peer learning (works when phones share a hotspot/router without Wi-Fi Aware).
  - **Wi-Fi Aware (NAN)** (`WifiAwareTransport.kt`): capability-gated direct Wi-Fi P2P discovery & messaging on supported Android 10+ phones.
  - **GCS Gossip Digest Sync** (`GCSFilter.kt`): compact Golomb-Coded Set reconciliation across peers.
- **Conflict-Safe CRDT Merge Engine** (`RecordMergeEngine.kt`): deduplicates relays, prevents stale `OPEN` packets from overwriting `CLAIMED`/`FULFILLED`, and guarantees `CRITICAL` priority is never downgraded.
- **Offline Local Resource Matcher** (`ResourceMatcher.kt`): pairs open `NEED` ↔ `OFFER` records by category, geohash/Haversine proximity, and urgency.
- **Zero-Model Multilingual Priority Triage** (`PriorityClassifier.kt`): deterministic ~1 KB keyword list across English and 9 Indian languages.
- **Zero-Install Hotspot Web Portal** (`HotspotPortalServer.kt`): NanoHTTPD server on port `9999` with scannable QR code — lets any phone (including iPhones) view/post emergency updates and download the Pings APK with zero internet.
- **Offline Survival Field Guides** (`assets/guides/*.json`): bundled static checklists for first aid/CPR, water sanitation, and disaster survival.
- **Connectivity-Return Gateway Sync + Demo Server** (`ConnectivitySyncManager.kt`, `SyncWorker.kt`, `demo-server/server.py`): automatically syncs queued offline records to a REST endpoint when internet returns and pulls official responder advisories back down to the mesh.

## Quick Commands

### 1. Build & Run Unit Tests
```powershell
cd "d:\Hackathon\Saboo webathon\pings"
.\gradlew.bat testDebugUnitTest assembleDebug
```
APK output: `app/build/outputs/apk/debug/app-debug.apk`

### 2. Install on Connected Android Phone(s)
```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Turn on **Bluetooth**, **Location**, and (optionally) **Wi-Fi / Mobile Hotspot** on each phone for live offline relaying.

### 3. Run the Demo Command & Sync Server (Laptop)
```powershell
python demo-server/server.py 8080
```
Open **http://localhost:8080** in a browser to see the live Command Hub dashboard, hop chains (`A -> B -> C -> CLOUD`), and publish official advisories back to phones.

- **Over USB (connected phone):** run `adb reverse tcp:8080 tcp:8080`, then set Sync Server URL in the **Relay** tab to `http://127.0.0.1:8080`.
- **Over same Wi-Fi / Hotspot:** set Sync Server URL in the **Relay** tab to `http://<your-laptop-lan-ip>:8080`.
- **On Android Emulator:** default `http://10.0.2.2:8080` reaches your laptop automatically.

### 4. Shortlisting Demo Flow (1 or 2+ Phones)
1. **Feed:** Hold **SOS (2.4s)** or tap **LOAD DEMO SCENARIO** to show structured alerts + auto-priority escalation.
2. **Resources:** Show **MATCH (N)** pairing nearby `NEED` ↔ `OFFER`, tap **CLAIM PAIR** or **MARK HANDED**.
3. **Relay:** Tap **SIM 3-HOP SOS** and **SIM CRDT MERGE** (or relay live between 2+ phones!), toggle **Hotspot Web Portal** to show the QR code & zero-install browser board, then tap **SYNC NOW** and watch records appear live on `http://localhost:8080`.
4. **Guide:** Show offline survival checklists, node ID, and live radio status (`BLE`, `UDP`, `Wi-Fi Aware`).
