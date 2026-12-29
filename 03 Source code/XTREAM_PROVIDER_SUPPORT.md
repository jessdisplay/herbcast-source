# Xtream-compatible provider support

Development branch: `feature/xtream-provider-support`

## Implemented

The TV-side **IPTV provider** screen is opened from the new control on the phone remote. Provider details are entered on the TV itself; they are not sent through the phone remote.

The adapter uses the common Xtream Codes-compatible `player_api.php` interface:

- Authenticate with the provider server address, username and password.
- Check the account's `user_info` authentication and status fields.
- Load live categories with `action=get_live_categories`.
- Load live channels with `action=get_live_streams`.
- Group channels by provider category and add them to Herbcast's existing channel catalogue.
- Build a **Top Picks** row from recognisable premium sports and movie networks (including Fox Sports and Showtime), de-duplicating SD/HD/FHD/4K variants and preferring the highest available quality.
- Play the provider stream from the TV's player.

Provider details and credential-bearing stream URLs are encrypted at rest using an AES-GCM key held by Android Keystore. Removing the provider deletes the encrypted data and its Keystore key. The phone's `/channels.json` response receives only the non-secret channel metadata and a `provider` marker, never the stream URL. Provider stream errors are logged without dumping the URL.

The adapter URL-encodes credentials, applies connect/read timeouts, limits response size, and accepts the common JSON response shapes.

## Current scope and limitations

This first integration supports **live TV categories and live streams**. It does not yet implement provider movies/VOD, series, catch-up, provider EPG, multi-provider profiles, or automatic credential renewal. The existing free M3U playlist flow remains separate.

Xtream-compatible services are not perfectly standardised. Providers can differ in authentication responses, URL paths, TLS, category metadata and stream formats. The current implementation supports the common `ts`, `m3u8` and `mp4` live-stream extensions. Compatibility with a real provider still needs to be confirmed using an account the user is authorised to use.

Prefer HTTPS provider endpoints. If a provider only offers HTTP, the provider login and stream credentials travel over that provider's unencrypted connection.

## Testing status

The CI workflow builds and signs the APK, then installs and launches it on an Android emulator. It also opens the provider setup screen and captures emulator evidence. This verifies compilation, installation and screen launch; it does not by itself prove authentication against a real IPTV provider or successful playback from a real stream.

No real provider credentials are included in this repository, build workflow, screenshots or test artifacts.
