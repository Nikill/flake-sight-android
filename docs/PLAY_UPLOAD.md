# Sending a version to Google Play

The `Play upload` workflow builds the release bundle, signs it with the upload key, and sends it to a Play track.
It runs only when started by hand, from `main`:

1. On GitHub, open **Actions**, then **Play upload**, then **Run workflow**.
2. Keep the branch on `main`, pick the track (`alpha` is the closed test, `internal` the internal test) and,
   if you like, type what's new in French.
3. The release is rolled out to the track's testers as soon as the run ends. The run's summary gives the
   versionCode, and the signed bundle stays attached to the run for 30 days.

## versionCode

Play refuses a versionCode it has already received. The workflow sets it to the run number plus 100, so each
run gets a higher one than the last and stays above the versions uploaded by hand. The `versionCode` written in
`app/build.gradle.kts` now only applies to builds made on a developer's machine: once the workflow has been used,
a bundle built by hand in Android Studio has a lower versionCode and Play turns it down. The `versionName` the
testers see still comes from `app/build.gradle.kts`.

## Repository secrets

Set once, in **Settings > Secrets and variables > Actions > New repository secret**. Secrets are not given to
pull requests opened from forks, and only people with write access to the repository can start the workflow.

| Secret | Value |
|---|---|
| `UPLOAD_KEYSTORE_BASE64` | The upload keystore file (`.jks`), encoded in base64 |
| `UPLOAD_STORE_PASSWORD` | Same as `UPLOAD_STORE_PASSWORD` in `local.properties` |
| `UPLOAD_KEY_ALIAS` | Same as `UPLOAD_KEY_ALIAS` in `local.properties` |
| `UPLOAD_KEY_PASSWORD` | Same as `UPLOAD_KEY_PASSWORD` in `local.properties` |
| `MAPS_API_KEY` | Same as `MAPS_API_KEY` in `local.properties` |
| `PLAY_SERVICE_ACCOUNT_JSON` | The whole JSON key file of the Play service account |

Encoding the keystore in PowerShell (copies the result to the clipboard):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("C:\path\to\upload.jks")) | Set-Clipboard
```

On macOS: `base64 -i upload.jks | pbcopy`.

## Play service account

The workflow signs in to Google Play with a service account, a Google identity made for programs.

1. In the Google Cloud console (console.cloud.google.com), create a project or pick one, then enable the
   **Google Play Android Developer API** in **APIs & Services > Library**.
2. In **IAM & Admin > Service accounts**, create a service account (no role needed in Google Cloud), open it,
   and in **Keys > Add key > Create new key** download a JSON key. That file is `PLAY_SERVICE_ACCOUNT_JSON`.
   Keep it out of the repository and delete the downloaded copy once the secret is saved.
3. In Play Console, open **Users and permissions > Invite new users**, paste the service account's email
   address (it ends in `iam.gserviceaccount.com`), and under **App permissions** add Flake Sight with
   **Release apps to testing tracks** (and **View app information**). Send the invitation; a service account
   needs no acceptance.

New permissions can take a few minutes, sometimes up to a day, before the API accepts them. Until then the
upload step fails with a permission error and can simply be run again later.
