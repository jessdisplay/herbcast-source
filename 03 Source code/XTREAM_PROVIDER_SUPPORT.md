# Xtream-compatible provider support

Development branch: `feature/xtream-provider-support`

## Integration contract

The provider adapter uses the standard Xtream Codes-compatible `player_api.php` interface:

- Authenticate with a server URL, username and password supplied in separate fields.
- Read account status from `user_info`.
- Read live categories from `action=get_live_categories`.
- Read live streams from `action=get_live_streams`, optionally filtered by category.
- Build stream URLs only inside the app. Provider usernames and passwords must not be embedded in channel JSON, web responses, logs, screenshots or test artifacts.

## Current implementation status

`Xtream.java` contains the initial API client and response models. It handles the common JSON-object authentication response and JSON-array category/stream responses, URL-encodes credentials, applies connection/read timeouts, and limits response size.

This is an integration foundation, not a finished user-facing provider login. Remaining work includes encrypted credential storage using Android Keystore, provider add/remove UI, channel/category integration, playback resolution without exposing credentials to the local web remote, mock-provider tests, and emulator playback verification.

## Compatibility notes

Xtream-compatible services are not perfectly standardised. Some providers differ in URL paths, authentication responses, stream extensions, category metadata, and TLS configuration. Real-provider compatibility must be verified with a provider account that the user is authorised to use.

Only use services and streams the account holder is authorised to access. No provider credentials are included in this repository.
