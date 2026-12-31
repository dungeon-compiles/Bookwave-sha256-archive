# Contributing to Bookwave

Thanks for your interest. Bookwave is a small Android app written in Java
with no Gradle build; please read this before opening a pull request.

## Build and test

Requirements: JDK 21, Android SDK platform 35, Android SDK build-tools
35.0.0, bash, curl, unzip, zip, sha256sum and openssl.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh   # signed APK is written to out/Bookwave-1.3.apk
bash test.sh    # local smoke tests, no phone required
```

`build.sh` downloads dependencies from Maven Central and verifies them
against `dependencies.sha256`. If you add or update a dependency, update
that file in the same pull request.

A fresh build signs with your own key, so it cannot update an installation
signed with a different key. Never commit signing keys, passwords or
`private.p12` / `private.pass` files.

## Pull requests

- Keep changes focused; one fix or feature per pull request.
- Run `bash test.sh` before submitting and mention the result.
- If you change search sources or download behaviour, update the
  "Sources and limitations" section of the README to match.
- Only add sources that offer recordings users are entitled to download.
  Bookwave does not bypass paywalls, DRM or access controls, and
  contributions that do will not be merged.

## Reporting bugs

Use the bug report issue template and include your Bookwave version,
Android version, the source you searched, and what you expected to happen.
