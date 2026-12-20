# Reseam Keyring

Patched apps use Reseam Keyring to sign in to your Google account. The first time you sign in, the patched app asks Reseam Manager to install it, or installs it itself when you don't have Reseam Manager. Its icon opens the list of your accounts, where you can see which apps use each one and remove it. You can hide the icon in Reseam Manager, under Settings > Advanced.

## What it does

You sign in on Google's own page, inside Reseam Keyring. It keeps the login, and gives each patched app only short-lived access to what that app needs. YouTube gets access to YouTube. It can't read your email or your files.

- **Your password:** you type it on Google's page. Patched apps never see it, and Reseam Keyring doesn't store it.
- **Your login:** Android stores it on your phone. It is only ever sent to Google.
- **Permissions:** internet access, to reach Google, and permission to ask Android to let it run in the background. Nothing else.
- **Which apps can use it:** only the ones listed in [Clients.kt](app/src/main/kotlin/app/reseam/keyring/Clients.kt), and only with an account you picked for them.

Reseam Keyring can't make a bad patch safe. A patch inside YouTube can use the access YouTube has, and any app can show a fake login page. Only install patches from people you trust.

## Remove it

Uninstall it like any other app, in Android's settings. Your patched apps are signed out and ask to set it up again the next time you sign in. YouTube and YouTube Music also delete what you downloaded in them. To also end the login on Google's side, remove the device at [myaccount.google.com/device-activity](https://myaccount.google.com/device-activity).

## How it works

It is an Android account authenticator for the account type `app.reseam.keyring.google`. Patched apps reach it only through Android's `AccountManager`, which tells it who is asking.

| Call | What it does |
|---|---|
| `addAccount` | Opens the account picker or Google's sign-in page, and makes the chosen account visible to the calling app |
| `getAuthToken` | Returns a token for a scope (`oauth2:…`), an ID token (`audience:server:client_id:…`, with an optional `nonce` option) or the account's ID (`^^_account_id_^^`) |

A token comes with `expiresAt`, in epoch seconds and absent when it doesn't expire, and `scopes`. A request from an unlisted app, for an account it wasn't given or for anything outside its list fails with `INVALID_SCOPE`.

Patched apps out there ship older copies, and the newest installed one serves them all, so these calls have to keep working as they are.

## Build

```shell
./gradlew :app:assembleDebug
```

To ship a local build in the patches, sign a release build and pass it to the patches build with `-Preseam.keyringApk=<path>`.

## Add an app

Add it to `Clients.kt` with the fewest scopes it works with, and to `<queries>` in the manifest.

## Release

Push a `vX.Y.Z` tag. CI builds the APK, signs it with the same key as Reseam Manager, which installs only helpers signed with its own key, and uploads it to `cdn.reseam.app/keyring/<tag>/`. Every version stays there, because each patches release downloads the one it pins. Then set the version and the APK's SHA-256 in the patches' `build.gradle.kts`.

## License

AGPL-3.0-or-later, with additional terms under section 7 in [NOTICE](NOTICE). The sign-in page and the token client come from [microG](https://github.com/microg/GmsCore) and stay under Apache-2.0.
