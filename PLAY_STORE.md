# Putting Breezy Assistant on Google Play

Checked January 2027. Only the standard app goes to Play. Canary never does.

## Already done
- Targets Android 16 (API 36), which new apps must since 31 August 2026.
- Builds a release bundle (.aab) once the upload key is added (step 3).
- The build checks native libraries for 16 KB memory pages.
- Privacy policy (PRIVACY.md), linked inside the app.

## Still open, before uploading
1. **Confirm the app ID**, `app.breezy.assistant`. It is permanent once uploaded. Today it is `app.breezy.test`.
2. **A way to report an AI answer from inside the app.** Play requires it for AI apps. It needs somewhere to receive reports: a form or address run by Breezy Labs.
3. **Upload key.** On your laptop, with Java installed:
   - `keytool -genkeypair -v -keystore upload.keystore -alias upload -keyalg RSA -keysize 2048 -validity 10000`
   - PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("upload.keystore")) | Set-Clipboard`
   - GitHub repo, Settings, Secrets and variables, Actions: add `UPLOAD_KEYSTORE_BASE64` (paste) and `UPLOAD_PASSWORD`.
   - Keep the file and password safe. Never put them in a chat or in the code.
4. **A contact email** for the store page and privacy policy.
5. **Licence.** The voice data (espeak-ng) is GPL 3.0. Adding a GPL-3.0 licence to this repo is the suggested choice.

## In the Play Console
1. Pay the one-time registration fee and verify your identity.
2. Create the app and upload the bundle to a closed test.
3. Personal accounts made after 13 November 2023 need **at least 12 testers opted in for 14 days in a row** before you can apply to publish.
4. Fill in Data safety, content rating, and the declarations for the microphone foreground service and "display over other apps".

## Store text (draft)
- **Name:** Breezy Assistant
- **Short:** A gentle voice assistant for your phone and laptop. Made by Breezy Labs.
- **Full:** Say "Hey Breezy" to set alarms, change volume, turn on the torch, open apps and more. Link your Windows laptop with a QR code and ask it from your phone. Risky actions wait for your tap. No accounts, ads or analytics. Add your own AI key if you want longer chats.
- **Screenshots:** take at least 4 on your phone.

## Data safety notes
Check each against PRIVACY.md when filling in the form.
- Text you say goes to your chosen AI service only if you add a key.
- Your phone's speech service may process your voice unless Offline hearing is on.
- Contacts, calendar and call numbers are used on the phone.
- The full log stays on the phone.
