# Google Cloud Sync for Sound Chem

Every play counted in Your Sound Chem (Your Music Chem on Android) is kept in the hidden app folder of the
listener's own Google Drive, so it is the same on their phone and PC and outlives an uninstall. Exhale asks for
one permission, `https://www.googleapis.com/auth/drive.appdata`: it can see its own folder and nothing else in
the Drive.

## Setting up the Google project

Once, by whoever builds Exhale. A build made without these ids leaves the sign-in out and keeps Export/Import.

1. <https://console.cloud.google.com/projectcreate>: create a project named `Exhale`.
2. <https://console.cloud.google.com/apis/library/drive.googleapis.com>: **Enable**.
3. <https://console.cloud.google.com/auth/overview>: **Get started**. App name `Exhale`, your email, audience
   **External**, finish.
4. **Data access** → **Add or remove scopes** → paste `https://www.googleapis.com/auth/drive.appdata` under
   *Manually add scopes* → **Add to table** → **Update** → **Save**. It is a non-sensitive scope.
5. **Audience** → **Publish app**. Left in *Testing*, Google ends every sign-in after seven days.
6. **Clients** → **Create client** → **Desktop app**, name `Exhale for Windows`. Copy the id and the secret.
7. **Clients** → **Create client** → **Android**, once for each package you install:

   | Build | Package name | SHA-1 |
   | --- | --- | --- |
   | release | `com.ozyern.exhale` | of your release keystore (below) |
   | preview | `com.ozyern.exhale.preview` | `72:32:2F:69:1B:49:99:4A:37:8E:FF:24:B3:6E:6E:F1:1D:B0:F5:30` |
   | debug | `com.ozyern.exhale.debug` | of `~/.android/debug.keystore`, different on every PC |

   `keytool -list -v -keystore <keystore> -alias <alias>` prints a keystore's SHA-1.

Then in `local.properties` (not in git), or as environment variables and repository secrets of the same names:

```properties
GOOGLE_DESKTOP_CLIENT_ID=….apps.googleusercontent.com
GOOGLE_DESKTOP_CLIENT_SECRET=…
GOOGLE_ANDROID_CLIENT_ID=….apps.googleusercontent.com
```

`GOOGLE_ANDROID_CLIENT_ID` can be any of the Android clients: Google recognises the app by its package and
signature, and the id only tells the build that one exists. The desktop secret ships inside the app, as Google
expects of installed apps; it is the PKCE check that protects a sign-in.

## How signing in works

- **Windows**: the system browser, PKCE, and a redirect to `http://127.0.0.1:<free port>`. The refresh token is
  sealed with Windows data protection (DPAPI).
- **Android, GMS builds**: Google Play services' own consent sheet (`AuthorizationClient`). No token is stored.
- **Android, FOSS builds**: the browser, as on Windows and with the same Desktop client, because Google no
  longer accepts custom URI schemes from Android clients. The refresh token is sealed with an Android Keystore key.

## What is in the folder

- `sound_chem_<yyyy-MM>_<device>.json.gz`: one month of plays, as filed by one device.
- `exhale_sound_chem_manifest_<device>.json`: what that device has filed, cleared and removed.

A device writes only its own files and reads everyone's, and the whole is the union of them all. Drive has no
"write only if unchanged", so a file shared by two devices could lose plays when both wrote at once. A play's id
comes from its song and the moment it started, so the same play arriving by Drive, over Exhale Connect or from
an exported file is one play. Clearing the listening history on the phone clears it everywhere.

The shared code is `connect/…/connect/soundchem`; the apps add their history, their vault and their settings
card (`SoundChemCloud.kt` in each).
