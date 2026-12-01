# WearTAK OpenVPN Plugin

Optional WearTAK plugin APK (`com.aitech.weartak.openvpn`) that provides an
OpenVPN3/lwIP userspace tunnel to the WearTAK host through the WearTAK plugin
host-services contract. It does not use Android `VpnService`.

Source was extracted from the WearTAK host repository `openvpn-plugin` module at
`5a6b6e9b3698d55c8971a87f7f889641aada2106` (WEARTAK-315). Until a production-signed
APK from this repository is verified, the host module remains the release source.

## Host compatibility

- The renamed host `com.weartak.wearos` and existing `com.aitech.weartak_civ`
  host variants are supported. The host must hold the signature-protected
  `com.weartak.plugin.permission.BIND_PLUGIN` permission and match the calling
  UID and declared host package.
- Application ID `com.aitech.weartak.openvpn` and namespace `com.aitech.weartak_civ`
  are fixed; the host's provider registry pins this identity.
- Release APKs must be signed with the WearTAK release certificate
  (SHA-256 `1579b600cd84e619e76a91c2db6b031938c999bc2aad926b9a51ec2b166d348d`)
  and be non-debuggable.
- Google Play App Signing must use a signing certificate compatible with the
  plugin's signature permission; an unrelated Play signing key prevents binding.
  The Play app-signing certificate has not been verified here.
- Builds compile against the pinned WearTAK plugin SDK and host-services SDK
  produced by `ci/prepare_pinned_plugin_sdk.sh` from host commit
  `5a6b6e9b3698d55c8971a87f7f889641aada2106`. The build verifies SDK and
  contract hashes before compiling.

## Build

```sh
GRADLE_ROOT="$(sh ci/prepare_gradle.sh)"
export GRADLE_USER_HOME="$GRADLE_ROOT/gradle-home"
SDK_AAR="$(sh ci/prepare_pinned_plugin_sdk.sh)"
gradle -PweartakPluginSdkAar="$SDK_AAR" \
  -PweartakHostServicesSdkAar="$(dirname "$SDK_AAR")/verified-weartak-plugin-host-services-sdk-release.aar" \
  :app:assembleDebug :app:testDebugUnitTest :app:testReleaseUnitTest
```

Both SDK paths must be absolute. The plugin SDK notices must be in
`verified-weartak-plugin-sdk-notices/` beside the plugin SDK AAR.

## CI and signing

- `plugin_tests` builds and runs unit tests without signing secrets.
- `signed_default_branch_build` runs only for pushes to the protected default
  branch. It decodes the group-level masked signing variables, builds with
  `verifyReleaseSigning`, checks the signer and non-debuggable flag, and keeps
  the APK and checksum as developer-only artifacts. Signing material is removed
  after the build.

The GitLab repository push-mirrors to `https://github.com/aegorsuch/weartak-plugin-openvpn`.

### Versioning

The base version matches WearTAK 5.9.0 and must be updated when WearTAK changes.
CI builds use versionCode `590 * 10000 + CI_PIPELINE_IID` and versionName
`5.9.0-p<IID>+<short sha>`, so every pipeline APK upgrades in place. IIDs must be
between 1 and 9999; increase the base version before this range is exhausted.
Local builds use `590` / `5.9.0`. The host only displays the plugin versionName.

### Rolling GitHub release

After all earlier jobs pass on a protected `main` push, `publish_github_main` runs
`ci/publish_github_release.py` (same model as MOPP/LACE/Sextant). It publishes the
verified `signed_default_branch_build` APK to the GitHub mirror release
**TAK.gov Forge CI/CD Pipeline Release (<version>)** on the fixed tag
`TAK.gov-Forge-CI-CD-Pipeline-Release`, as `WearTAK-Plugin-OpenVPN-<version>-p<IID>.apk`.
The release is not a prerelease and does not request GitHub's "Latest" flag.

- The script re-checks the protected-main gates and uploads only the APK that matches
  `verified-apk.sha256` and the release `output-metadata.json`.
- It re-downloads the upload and checks size and SHA-256 before publishing.
- It never pushes commits or creates/moves tags; the anchor tag must already exist.
- Older pipelines never replace newer ones; only older publisher-owned assets are
  deleted after verification. Resource group `openvpn-github-main` serializes writers.

Administrator setup:

1. Keep the anchor tag `TAK.gov-Forge-CI-CD-Pipeline-Release` on a mirrored commit.
2. Create a fine-grained GitHub token scoped only to `aegorsuch/weartak-plugin-openvpn`
   with **Contents: read and write**. Add it in TAK.gov CI/CD settings as project
   variable `OPENVPN_GITHUB_TOKEN` (masked, protected, hidden, no expansion). Never
   share it in chat, issues or logs.

Local validation: `python -m unittest discover -s ci/tests -v`.

## Licenses

The plugin is GPLv3 (`LICENSE`). Third-party native sources and their licenses
are in `app/src/main/cpp/third_party` (asio, fmt, lwIP, lz4, Mbed TLS, OpenVPN3).
Native and plugin SDK notices are packaged in the APK under `assets/licenses/`.

## Known gaps

- Real VPN connection and physical-watch acceptance are not verified.
- Native C++ tests build only for Linux CTest and are not run in CI.
- `lintDebug` reports pre-existing Wear lint errors inherited from the host
  module, so lint is not yet a CI gate.
