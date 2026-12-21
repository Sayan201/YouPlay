# YouPlay Privacy Policy

**Last updated:** December 21, 2026

YouPlay is an open-source, privacy-first music player maintained by **Sayan ([@Sayan201](https://github.com/Sayan201))**. We do not operate tracking servers, collect analytics, serve ads, or sell your personal data.

## 1. Data Stored Locally on Your Device
By default, all of your YouPlay data stays strictly on your device:
- **App Settings & Preferences** (theme, dock style, audio quality, playback preferences, and SponsorBlock options).
- **YouPlay Identity** (your chosen display name and deterministic Wave Identity Pass).
- **Listening History & Replay Stats** (play counts, listening duration, and monthly/yearly summaries).
- **Local Backups** (exported backup files saved when you choose to export them).

## 2. Google Drive Backup (Optional)
If you choose to connect **Google Drive Backup** in **Settings → Your Data → Google Drive backup**, YouPlay requests only the narrow, non-sensitive scope:
- `https://www.googleapis.com/auth/drive.appdata`

### How Google Drive data is used
- **Hidden App Folder Only:** YouPlay can only read and write its own private `appDataFolder` in your Google Drive. It **cannot** view, list, modify, or delete any of your other Google Drive files or folders.
- **What is backed up:** Your YouPlay Identity (name and code), app settings, and monthly Replay listening statistics so you can restore or sync them across your own devices.
- **No Third-Party Sharing:** Your Google Drive data is transmitted directly between your device and Google's servers. YouPlay does not send your Google account token or backup data to any third-party server.
- **Revoking Access & Deleting Backups:** You can disconnect Google Drive or delete any device's cloud backup at any time from **Settings → Your Data → Google Drive backup**, or revoke YouPlay's access from your Google Account permissions page.

YouPlay's use and transfer of information received from Google APIs adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements.

## 3. Optional Third-Party Services
If you explicitly sign in or enable optional integrations, YouPlay communicates directly with those services on your behalf:
- **YouTube Music** (to stream music and access your playlists/library).
- **Spotify / Last.fm / ListenBrainz / Discord Rich Presence** (only if enabled by you in Settings).
- **SponsorBlock** (opt-in; sends only a 4-character SHA-256 hash prefix of the YouTube video ID to `sponsor.ajay.app`).
- **Lyrics Providers** (song title/artist metadata is queried only to fetch synced lyrics).

## 4. Children's Privacy
YouPlay does not knowingly collect personal information from children under 13.

## 5. Contact
Maintainer: **Sayan ([@Sayan201](https://github.com/Sayan201))**

For privacy questions or data inquiries, please open an issue on GitHub or reach out by email:
- GitHub: https://github.com/Sayan201/YouPlay/issues
- Email: `53sayanchakraborty@gmail.com`
