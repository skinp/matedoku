# Releasing Matedoku

Releases are signed APKs published on GitHub Releases by
`.github/workflows/release.yml` when a `v*` tag is pushed. The signing
keystore and its passwords live **only** in GitHub Actions secrets and in
your own backup — never in this repository.

## One-time setup

### 1. Create the release keystore

With JDK 21 installed (`keytool` comes with it), pick strong passwords and
a key alias, then run — **outside the repo directory**, so the keystore can
never be committed by accident:

```sh
keytool -genkeypair -v \
  -keystore ~/matedoku-release.keystore \
  -alias matedoku \
  -keyalg RSA -keysize 4096 -validity 10000
```

`keytool` will prompt for a keystore password, your name/org details (these
end up in the signing certificate — a name or handle you're happy to have
public), and a key password (press Enter to reuse the keystore password).

> **Back this file and its passwords up somewhere safe and offline**
> (password manager + an offline copy). **If you lose the release keystore,
> you can never sign an update that existing installs will accept** —
> every user would have to uninstall (losing their boards and stats) and
> reinstall a build signed with a new key. There is no recovery.

### 2. Add the GitHub Actions secrets

In the GitHub repo: **Settings → Secrets and variables → Actions → New
repository secret**. Add all four:

| Secret | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | base64 of the keystore file (command below) |
| `RELEASE_KEYSTORE_PASSWORD` | the keystore password |
| `RELEASE_KEY_ALIAS` | the alias, e.g. `matedoku` |
| `RELEASE_KEY_PASSWORD` | the key password |

```sh
base64 -w0 ~/matedoku-release.keystore   # Linux; on macOS: base64 -i ~/matedoku-release.keystore
```

Paste the output as the `RELEASE_KEYSTORE_BASE64` value. The workflow
decodes it into a temp file on the runner, signs, and discards it.

### 3. (Optional) Local release build

```sh
export ANDROID_HOME=/path/to/android-sdk
export RELEASE_KEYSTORE_PATH=~/matedoku-release.keystore
export RELEASE_KEYSTORE_PASSWORD='...'
export RELEASE_KEY_ALIAS=matedoku
export RELEASE_KEY_PASSWORD='...'
./build.sh release    # -> build/matedoku-release.apk
```

`build.sh release` refuses to run if any of the four variables is missing;
it never falls back to debug signing.

## Cutting a release

1. Bump `android:versionCode` (+1) and `android:versionName` in
   `AndroidManifest.xml`, and add a `CHANGELOG.md` entry. Commit.
2. Run `./test.sh` and `./build.sh debug` locally (CI also runs both).
3. Tag and push — the tag must match `versionName` exactly:

   ```sh
   git tag v1.13
   git push origin main v1.13
   ```

4. The Release workflow runs the tests, builds the signed APK, generates
   `matedoku-release.apk.sha256`, and publishes a GitHub Release with both
   files and generated release notes. Edit the release notes afterwards if
   you want a friendlier summary (the CHANGELOG entry is a good source).
5. Smoke-test the published APK on a real device before announcing it:
   install over the previous release build (data must survive), open both
   Daily and Endless, confirm the version in Settings → Apps → Matedoku.

## Notes

- **Debug vs release signatures:** a locally built debug APK and an
  official release APK have different signatures; Android refuses to
  install one over the other. Switching requires an uninstall, which
  deletes saved boards/stats. Test release builds on a spare device or
  accept the data loss.
- Never commit the keystore, passwords, or a `keystore.properties` file —
  `.gitignore` blocks `*.keystore`/`*.jks`, but the real protection is
  keeping the file outside the repo.
- If a secret is ever exposed, rotate it immediately. Note that rotating
  the *keystore itself* is not possible without breaking updates for
  existing installs (see the backup warning above) — guard it accordingly.
