# TopicSync

A local-first, **serverless** Android app for collaborative topics. You create a **Topic**
(heading + subheading + tags), fill it with **folders** (categories), each holding **questions**
(priority, tag, status) with **answers**, **cheers**, and **attachments**. Every topic has a short
**code**; anyone on the same Wi‑Fi who has the code syncs **peer‑to‑peer in real time — no server**.

This implements the model in `topic-sync-edge-cases-and-merge-design.md`.

## Status / honesty
- Written without a compiler/emulator in the loop. The **local‑first** half (onboarding, topics,
  folders, questions, answers, cheers, attachments, search, export, history) is the most likely to
  run as‑is. The **LAN sync** half (`sync/Sync.kt`) is a real implementation but **must be validated
  on two physical devices on the same Wi‑Fi** — mDNS/NSD behaviour varies by OEM and by AP client
  isolation. Treat first‑run sync as something to test and tune, not a guarantee.
- `gradle/wrapper/gradle-wrapper.jar` and the `gradlew` scripts are intentionally omitted. **Open the
  folder in Android Studio** (Giraffe+ / Koala) and it regenerates the wrapper, or run
  `gradle wrapper` once with a local Gradle 8.10.2.

## Open & run
1. Android Studio → *Open* → select this folder. Let it sync (downloads AGP 8.7.2, Kotlin 2.0.21,
   Room, Compose BOM 2024.10.01, Coil).
2. Run on a device/emulator (minSdk 26). On Android 13+ accept the **Nearby devices** prompt — it's
   needed for NSD discovery.
3. First launch: create a profile. Then create a topic or join one by code.

## How it maps to the design
- **Op‑log CRDT.** Every change is an `Op` (`core/crdt/Op.kt`) stamped with a Hybrid Logical Clock
  (`Hlc.kt`). State is the **fold** of the log (`Materializer.kt`) — so devices converge regardless of
  order or offline gaps. Scalars are LWW by HLC; liveness is "latest touch vs latest delete"
  (editing after a delete resurrects).
- **Cheers** are stored as fields `cheer:<userId>`; the count is the number of users currently set —
  one person counts once even across devices, and a counter never double‑counts on merge.
- **Tags** are `tag:<text>` fields on the topic; **order** is a double field, reordered by midpoint.
- **Attachments** keep metadata in the CRDT and bytes in a **content‑addressed blob store**
  (`BlobStore.kt`, sha256). Bytes transfer out‑of‑band over the sync socket, capped at 25 MB and
  verified against their hash on receipt.
- **Identity**: a per‑person `userId` (keys cheers/authorship) vs a per‑device `actorId` (keys op
  attribution + version vectors). Profile is required at onboarding.
- **History**: the topics list is your created/enrolled history (role + last opened); a per‑topic
  **activity feed** is derived from the attributed op log.
- **Sync**: NSD/mDNS discovery → TCP → **version‑vector anti‑entropy** (send only what a peer lacks)
  → **live op streaming**. The code is paired with the topic's ULID and **verified on handshake**, so
  two unrelated topics that happen to share a code refuse to merge.

## Defaults
One edit‑code per topic; 25 MB attachment cap; cheers keyed by userId; identity unverified
(no signing yet); blobs pulled on demand.

## Layout
```
core/crdt   Hlc, Ulid/Order, Op + VersionVector, Materializer (merge rules live here)
core/model  domain types
data/db     Room op‑log + topic metadata
data/repo   BlobStore, ProfileRepository, TopicRepository (actions -> ops)
sync        NSD + TCP + VV reconcile + live push + blob pull
feature/*   onboarding, topics(history), topicdetail, question, profile
```

## Build the APK from your phone (no computer needed)
This repo ships a GitHub Actions workflow (`.github/workflows/build.yml`) that compiles a debug APK in the cloud.

1. Create a new GitHub repository (GitHub mobile app or github.com in your browser).
2. Upload the contents of this project to it (keep the folder structure; the `.github`, `gradle/`,
   and `gradlew` files must be included).
3. On GitHub: open the **Actions** tab → **Build APK** → **Run workflow**. It also runs automatically
   on every push.
4. When the run finishes (green check), open it and download the **topicsync-debug-apk** artifact.
   Unzip it on your phone to get `app-debug.apk`, then tap to install (allow "install unknown apps").

If the first run fails, open the failed job's log (or the **build-reports** artifact). The error names
the exact file and line — paste that back and it's usually a one-line fix. A real Gradle wrapper
(8.10.2) is bundled, so `./gradlew assembleDebug` also works on any computer with the Android SDK.

## If two phones won't connect / enroll
Peer auto-discovery uses mDNS multicast, which **many home routers block between Wi‑Fi clients**
(client isolation). The app has a reliable fallback:

1. On the **host** phone, open the topic → the **Live sync** panel shows **THIS DEVICE  192.168.x.x:47820**.
2. On the **joining** phone, tap **Join by code**, enter the code, and in **Host address** type the
   host's IP (e.g. `192.168.1.5`). Tap Join.
3. They connect directly over TCP (no multicast needed) and sync. The Live sync panel shows
   "connected 1" and the status line goes "● live".

Both phones must be on the **same Wi‑Fi**, and the network must allow client‑to‑client TCP (most home
Wi‑Fi does; many guest/public networks don't). The on‑screen status line and "connected/seen" counters
tell you what's happening.
