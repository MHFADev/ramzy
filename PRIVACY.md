# Privacy Policy — Ramzy

Ramzy (package `id.vyrja.fokusi`) is developed by Hilmi (MHFADev).

_Last updated: 20 December 2026 (Bubble Apps feature, v4.16.2)._

## Data collection

Ramzy does not collect, store on a server, or transmit personal data to
the developer. There are no accounts, no ads, no analytics, and no
trackers. RAM monitoring, task management, and Focus Mode processing
happens locally on your device.

## Bubble Apps (optional)

Bubble Apps is off until you enable it and grant the permissions it asks
for. It has two parts:

- **Chat bubble.** If you grant notification access, Ramzy reads incoming
  WhatsApp / WhatsApp Business notifications on your device — sender name
  and message text — only to show the floating chat bubble, its preview,
  and the quick-reply window. Replies you send go through WhatsApp's own
  notification reply action. Conversations are kept **in memory only**
  (at most 30 conversations, 20 messages each), are never written to
  disk, and disappear when the app process ends. Nothing is uploaded.
- **Web bubble.** The floating web windows load third-party websites you
  choose (for example TikTok, YouTube, WhatsApp Web, Telegram, Instagram,
  X, Facebook) inside a WebView. Those sites receive the same data they
  would in a browser, may set cookies, and are governed by their own
  privacy policies. Login sessions and cookies stay in the app's local
  WebView storage on your device.

You can turn Bubble Apps off, or revoke notification access / overlay
permission, at any time in Ramzy's settings or Android settings.

## Permissions

Ramzy requests only the permissions needed for its features (for example,
usage access to detect the foreground app for Focus Mode, overlay
permission for the RAM capsule and bubble orb, notification permission
for the Focus service, and — only if you enable the chat bubble —
notification access as described above). Privileged actions use root or
Shizuku only when you set them up yourself.

## Network

Core features work offline. Network access is used only by features you
explicitly run: the built-in update checker (reads a static `update.json`
file from GitHub), speed test, public IP lookup, ping, DNS lookup, and
the Bubble Apps web windows described above. No personal data is sent to
the developer with these requests.

## Contact

Questions: https://github.com/MHFADev/ramzy/issues
