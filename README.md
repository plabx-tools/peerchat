# PeerChat

A simple, private chat app for Android, built on [Matrix](https://matrix.org) with
[matrix-rust-sdk](https://github.com/matrix-org/matrix-rust-sdk). It's made for small private groups on their own
Matrix server. It is **invite only**: nobody can sign up without an invite from the server's admin.

- **Sign up in under a minute.** Scan an invite, type your name, done. No email address, no phone number and no password to remember.
- **Find people easily.** The People tab lists everyone on your server. Search by name or scan someone's code.
- **Three tabs:** Chats, People, Settings. **Settings has three sections:** Profile, Notifications, Privacy & security.
- **End-to-end encrypted** chats, photos, files, replies and reactions. Photos and files are only sent in encrypted chats, and a chat that isn't encrypted shows a warning with a **Turn on** button.
- **Voice and video calls**, end-to-end encrypted, in private chats and groups. A private-chat call rings the other phone; a group call shows a **Join** banner. Calls run on your own servers (see [Calls](#calls)).
- **Safety phrase and safety card**: six words plus a QR card. Together they let you sign in on a new phone and keep your old messages.

Screens (drawn from the real code with made-up people): see `app/src/test/snapshots/images/`.

## Status

Version 1.0.0. It builds and its tests pass, but **it hasn't been tried against a real Matrix server yet**, and calls
haven't been tried against a real LiveKit server. The build machine has no Android emulator, so the first real test is
installing it on a phone.

Not in this version:
- Push notifications when the app is closed (UnifiedPush). Notifications, including incoming calls, only work while
  PeerChat runs in the background.
- Voice messages and editing messages.
- Chat details (group members, leaving a group from inside the chat).

## The server

PeerChat expects a private Synapse server that you run. Settings in `homeserver.yaml`:

```yaml
server_name: "chat.example.org"

# Invite only: sign-up needs a token (an invite), made by an admin. With no invites, nobody can join,
# so a new server starts closed. Never set enable_registration without registration_requires_token.
enable_registration: true
registration_requires_token: true

# Lets the panel's "Mute" work (signed in and can read, can't post).
experimental_features:
  msc3823_account_suspension: true

# Everyone joins one room, which feeds the People tab. PeerChat hides it from the chat list.
auto_join_rooms:
  - "#everyone:chat.example.org"
autocreate_auto_join_rooms: true
autocreate_auto_join_room_preset: public_chat   # joinable by local users; federation is off below

# Let people search for everyone on the server, not only people they share a room with.
user_directory:
  enabled: true
  search_all_users: true

# A private server: no federation with other Matrix servers.
federation_domain_whitelist: []

# Every new room is end-to-end encrypted, whichever app creates it. PeerChat creates encrypted
# rooms itself; this makes the server enforce the same default for other apps and auto-created rooms.
encryption_enabled_by_default_for_room_type: all

# Largest photo or file people can send (PeerChat refuses files over 100 MB).
max_upload_size: 100M
```

The encryption setting applies to rooms created after it's set; it doesn't change existing rooms. matrix-panel's
Overview warns about any room that isn't encrypted.

Synapse needs to be recent enough for **simplified sliding sync** (Synapse 1.114 or later). Serve
`https://chat.example.org/.well-known/matrix/client` if Synapse runs on a different host name.

Make your own account an admin (on the server):

```sh
register_new_matrix_user -c homeserver.yaml --admin http://localhost:8008
```

Then sign up in PeerChat with an invite (make one with `matrix-panel` or the admin API) and make that account an admin, or use
the account created above.

### Invites

Invites are one-person registration tokens with an expiry, shown as a QR code and a `peerchat://join?...` link. They're
made in `matrix-panel` (Sign-up page), or in the app by a **server admin**:

- Make someone a server admin in the panel's Users page. Next time they open Settings, an **Admin** section appears at
  the bottom with **Invites**: make an invite (1, 3 or 7 days), send it, see the ones waiting to be used, cancel one.
  Take admin away and the section disappears.
- Sign-up itself is opened and closed only in the panel. While it's locked the panel deletes every invite within about
  30 seconds; the app notices and tells the admin to ask for sign-up to be opened.
- The app reaches Synapse's `/_synapse/admin/v1/registration_tokens` for this, so that one path must be published (it is
  in the Caddyfile from `matrix-node/server`). Synapse refuses it to anyone who isn't a server admin, which is also how the app
  decides whether to show the Admin section.

A person's **My code** in the People tab is not an invite: it only holds their account, so someone already on the
server can scan it to open their profile and start a chat.

### More than one server

One phone can be on several servers, with one account on each (one server per group, for example
`alpha.boxi.io` and `tango.boxi.io`).
- **Adding a server:** use **Settings → Servers → Add a server**, then scan that server's invite or use a safety card
  from it. Opening an invite link while already signed in does the same. An invite for a server the phone is already
  on is refused.
- **Switching:** with two or more servers, the server's name sits at the top of the home screen. Tap it to switch.
  A dot means another server has something new. Settings lists the servers too.
- **Notifications:** every account stays signed in and syncs, so messages and calls arrive from all servers.
  Notifications from a server that isn't open name it ("New message from Mary on tango.boxi.io"). Tapping one, or
  answering a call, opens the right server first.
- **Codes from other servers:** scanning someone's code from another of your servers opens that server and their card.
- **Signing out or deleting the account:** this only affects the open server. The app moves on to another server if
  there is one.
- **Storage:** accounts are kept in the encrypted store as a list. A phone upgraded from 1.0.6 or older keeps its one
  account.

### Updates

**Settings → Check for updates** asks GitHub for the latest release of `plabx-tools/peerchat` and compares its tag
(`v1.0.4`) with the installed version. If it's newer, **Download** opens the APK for the phone's processor in the
browser (or the releases page if there isn't one). It only checks when tapped; nothing runs in the background.

To publish an update: raise `versionCode` and `versionName`, build with the same release key, make a GitHub release
tagged `vX.Y.Z` (not a draft or pre-release, which the check skips), and attach the APKs named
`peerchat-vX.Y.Z-<abi>.apk` (`arm64-v8a`, `armeabi-v7a`, `x86_64`).

## Calls

PeerChat calls use **MatrixRTC**, the current Matrix standard for calls (it also handles one-to-one calls).
The call screen is [Element Call](https://github.com/element-hq/element-call), bundled inside the APK
(`io.element.android:element-call-embedded`) and served to a WebView from the app's own files, so no outside call
website is used. Analytics, crash reporting and optional downloads inside it are blocked. Calls are end-to-end
encrypted with a key per person, shared only with the people in the call.

Calls, like photos and files, only start in encrypted chats.

### What the server needs

Media goes through a **LiveKit** server (an SFU), not phone to phone, and an **authorization service** turns a
Matrix sign-in into a LiveKit ticket. Nothing here is public: keep federation off and only your own server's users
can start calls.

1. **LiveKit server** ([livekit-server](https://github.com/livekit/livekit)), for example `livekit.example.org`.
   Turn on its built-in TURN so calls work on strict mobile and office networks.
   ```yaml
   # livekit.yaml
   port: 7880                    # HTTP/WebSocket, behind your TLS reverse proxy as wss://livekit.example.org
   rtc:
     tcp_port: 7881
     port_range_start: 50100
     port_range_end: 50200
     use_external_ip: true
   turn:
     enabled: true
     udp_port: 3478
     tls_port: 5349
     domain: livekit.example.org
   keys:
     peerchat: "<a long random secret>"   # keep this out of git
   ```
2. **MatrixRTC authorization service** ([lk-jwt-service](https://github.com/element-hq/lk-jwt-service)) 0.11 or
   newer, with Synapse 1.167 or newer. It runs as a Synapse **application service**: Synapse forwards call-ticket
   requests to it and it checks that the caller is in the room. Keep its legacy route public at
   `https://livekit.example.org/livekit/jwt`, which the Element Call inside PeerChat uses. Follow its
   `docs/deployment.md` ("Supporting older clients" included). A complete working setup (compose file, registration,
   `matrix_rtc` transports, LiveKit webhook) is in `plabx-tools/matrix-node/server`.
3. **Tell the app where calls go**: add `rtc_foci` to `https://chat.example.org/.well-known/matrix/client`:
   ```json
   {
     "m.homeserver": { "base_url": "https://chat.example.org" },
     "org.matrix.msc4143.rtc_foci": [
       { "type": "livekit", "livekit_service_url": "https://livekit.example.org/livekit/jwt" }
     ]
   }
   ```
4. **Synapse** (`homeserver.yaml`):
   ```yaml
   experimental_features:
     msc3266_enabled: true   # room summaries: see who's in a call before joining
     msc4222_enabled: true   # reliable call membership in sync
   # Delayed events (MSC4140): someone whose phone drops leaves the call cleanly.
   max_event_delay_duration: 24h

   # Calls send more events than chat; raise the limits so they aren't cut off.
   rc_message:
     per_second: 0.5
     burst_count: 30
   rc_delayed_event_mgmt:
     per_second: 1
     burst_count: 20
   ```
5. **Firewall**: open 443/tcp (reverse proxy), 7881/tcp, 50100–50200/udp, 3478/udp and 5349/tcp to the LiveKit server.
6. **Check it** with matrix-panel's **Calls** page: it tests each of these pieces and shows calls in progress.

## Building

Needs JDK 21 and the Android SDK (platform 37.2, build-tools 37.0.0).

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
./gradlew testDebugUnitTest    # unit tests and screenshot checks
./gradlew recordPaparazziDebug # redraw the screenshots after changing a screen
```

Set a default server for invites that don't name one in `gradle.properties`: `peerchat.defaultServer=chat.example.org`.

### Release APKs

The build makes one APK per phone type. **Most phones need `app-arm64-v8a-release.apk`** (about 25 MB).
`armeabi-v7a` is for old phones, and `x86_64` is for emulators and Chromebooks.

Create a signing key once, keep it safe and **never commit it**. Every update must be signed with the same key:

```sh
keytool -genkeypair -v -keystore ~/peerchat.jks -alias peerchat -keyalg RSA -keysize 4096 -validity 10000
```

Add this to `~/.gradle/gradle.properties` (not the project's):

```properties
peerchat.keystore=/home/you/peerchat.jks
peerchat.keystorePassword=...
peerchat.keyAlias=peerchat
peerchat.keyPassword=...
```

Then `./gradlew assembleRelease`.

## Who can read what

- **The server can't read** messages, photos, files or calls: they're end-to-end encrypted, and the keys stay on phones.
  Key backup is encrypted with the safety phrase.
- **The server can see** who is in which chat, when messages are sent, group names and photos, people's names and
  profile pictures, read receipts and typing (Matrix doesn't encrypt these).
- **Signed devices only.** Every account gets signing keys (cross-signing) at sign-up, and a new phone signs itself
  when you sign in with your safety card and phrase. PeerChat only shares message keys with signed devices
  (`CollectStrategy.IDENTITY_BASED_STRATEGY`) and hides messages from unsigned ones
  (`TrustRequirement.CROSS_SIGNED_OR_LEGACY`). So a device that someone with server access adds to an account gets
  nothing: they can't sign it without the owner's keys.
- **Key changes are flagged.** Each phone remembers the first security key it sees for each person. If it changes, the
  chat shows a warning until you accept it or verify again. If you had verified the person, new messages aren't shared
  with them until you check.
- **Verify** (on a person's profile): both phones show seven emoji; compare them on a call or in person. A match proves
  nobody, including the server, is in the middle. Verified people get a badge, and a later key change is a serious
  warning.

## How sign-in works

- **Sign-up:** the invite's token goes to Synapse's token registration. The app picks a hidden username from your
  name (`rosa-delgado-k3f9`) and a long random password. Both are stored only in the phone's Android Keystore.
- **Safety phrase:** six words from the EFF short word list (about 62 bits). Setting it does two things:
  1. It turns on Matrix secret storage and key backup with the phrase as the passphrase, so old encrypted messages can be unlocked on a new phone.
  2. It changes the account password to one **derived** from the phrase (PBKDF2-HMAC-SHA256, 310,000 rounds, salted with the user ID). The server never sees the phrase itself.
- **Safety card:** a QR code with the server and user ID. Card plus phrase signs you in on a new phone. Neither works alone.
- The local message database is encrypted with a random key kept in the Android Keystore. App data is excluded from Android backups.

## Code layout

```
app/src/main/kotlin/social/peerthings/chat/
  core/auth      sign-up, safety phrase, secure storage
  core/links     peerchat:// links (invites, people's codes, safety cards)
  core/matrix    the matrix-rust-sdk wrapper (MatrixSession) and accounts
  core/media     photo shrinking (removes location data)
  core/notify    notifications and settings
  feature/…      the screens: onboarding, chats, chat, people, settings
  ui/            navigation, theme, shared components
```

Screens never call the Matrix SDK directly. They take plain data and callbacks, which is how the screenshot tests draw
them with made-up people.

## Credits

- Calls: [Element Call](https://github.com/element-hq/element-call), embedded (AGPL-3.0). Its source is public at that
  link; PeerChat doesn't change it.
- Word list: [EFF short word list](https://www.eff.org/dice) (CC BY 3.0).
- [matrix-rust-sdk](https://github.com/matrix-org/matrix-rust-sdk) (Apache 2.0).
- [Element X Android](https://github.com/element-hq/element-x-android) was read as a reference for using the SDK. One
  file is copied from it: `org/rustls/platformverifier/CertificateVerifier.kt`, the Android side of the SDK's HTTPS
  certificate checks ([rustls-platform-verifier](https://github.com/rustls/rustls-platform-verifier), MIT, © 1Password
  and Element; licence header kept). Element's copy leaves out certificate revocation checks, which also fail for
  Let's Encrypt certificates since Let's Encrypt ended OCSP.
