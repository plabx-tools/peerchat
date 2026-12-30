# PeerChat

A simple, private chat app for Android, built on [Matrix](https://matrix.org) with
[matrix-rust-sdk](https://github.com/matrix-org/matrix-rust-sdk). It's made for small private groups on their own
Matrix server. It is **invite only**: nobody can sign up without an invite from the server's admin.

- **Sign up in under a minute.** Scan an invite, type your name, done. No email address, no phone number and no password to remember.
- **Find people easily.** The People tab lists everyone on your server. Search by name or scan someone's code.
- **Three tabs:** Chats, People, Settings. **Settings has three sections:** Profile, Notifications, Privacy & security.
- **End-to-end encrypted** chats, photos, replies and reactions.
- **Safety phrase and safety card**: six words plus a QR card. Together they let you sign in on a new phone and keep your old messages.

Screens (drawn from the real code with made-up people): see `app/src/test/snapshots/images/`.

## Status

This is the first prototype (version 0.1.0). It builds and its tests pass, but **it hasn't been tried against a
real Matrix server yet**. The build machine has no Android emulator, so the first real test is installing it on a phone.

Not in this version:
- Push notifications when the app is closed (UnifiedPush). Notifications only work while PeerChat runs in the background.
- Voice messages, sending files other than photos, editing messages, and calls.
- Chat details (group members, leaving a group from inside the chat).

## The server

PeerChat expects a private Synapse server that you run. Settings in `homeserver.yaml`:

```yaml
server_name: "chat.example.org"

# Invite only: sign-up needs a single-use token, made by an admin.
enable_registration: true
registration_requires_token: true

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
```

Synapse needs to be recent enough for **simplified sliding sync** (Synapse 1.114 or later). Serve
`https://chat.example.org/.well-known/matrix/client` if Synapse runs on a different host name.

Make your own account an admin (on the server):

```sh
register_new_matrix_user -c homeserver.yaml --admin http://localhost:8008
```

Then sign up in PeerChat with an invite (make one with `matrix-panel` or the admin API) and make that account an admin, or use
the account created above.

### Invites

An admin sees **Invite someone** at the top of the People tab. It makes a single-use invite that expires after 7 days
and shows it as a QR code, or shares it as a `peerchat://join?...` link.

This uses Synapse's admin API (`/_synapse/admin/v1/registration_tokens/new`), so `/_synapse/admin/` must be reachable
from the phone for that one button. If you keep the admin API private (recommended), make invites with
`matrix-panel` instead. The QR code it shows works the same way.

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

- Word list: [EFF short word list](https://www.eff.org/dice) (CC BY 3.0).
- [matrix-rust-sdk](https://github.com/matrix-org/matrix-rust-sdk) (Apache 2.0).
- [Element X Android](https://github.com/element-hq/element-x-android) was read as a reference for using the SDK. No code was copied.
