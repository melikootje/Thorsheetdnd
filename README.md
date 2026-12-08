# ThorSheet

A dual-screen [Archivist](https://archivist.gg) companion for the **AYN Thor** (or any Android device with a second display).

- **Top screen:** the real Archivist web app (`app.archivist.gg`), full screen.
- **Bottom screen:** a native panel built for the Thor's small, nearly square screen:
  - **Vitals:** HP with quick ±, damage (temp HP goes first), heal and temp HP; AC, initiative, speed, passive Perception; death saves at 0 HP; inspiration, exhaustion, and the 14 conditions.
  - **Roll:** d4–d100 pad and free notation (`2d6+3`), advantage/disadvantage, plus one-tap attacks, saves, ability checks and skills using the numbers Archivist works out.
  - **Spells:** save DC and spell attack, slot pips, concentration, and preparing spells.
  - **Log:** this session's rolls.

Changes made on the panel are saved to your character in Archivist, so they show up in the web app and on your other devices.

> Unofficial. Not affiliated with Archivist.

## How it talks to Archivist

Archivist has no public REST API, but it does run an **MCP server** (`https://api.archivist.gg/mcp`), the same one AI apps such as Claude connect to. ThorSheet is a small MCP client:

1. **Sign-in:** OAuth 2.1 with PKCE. The app registers itself through Archivist's dynamic client registration, then opens Archivist's sign-in page in a Custom Tab. Redirect: `dev.luniko.thorsheet:/oauth2redirect`. Tokens are refreshed automatically (`offline_access`).
2. **Reading:** `list_characters` and `get_character`. The answer is text: the worked-out numbers as lines, plus the raw note with its ```` ```pc ```` YAML block. Parsing lives in `data/CharacterParser.kt`.
3. **Saving:** the panel changes only live-play keys under `state` (HP, conditions, exhaustion, inspiration, death saves, spell slots, concentration) and `spells.known[].prepared`. Edits are queued, then replayed on a **fresh** copy of the note and sent with `update_character` and `baseRev`, so edits made in the web app meanwhile are never overwritten. Archivist refuses any note that doesn't read, so a bad edit can't land.

## Notes and limits

- **Slot counts:** `get_character` doesn't report how many slots you have, so set them once per character with the pencil on the Spells tab. They're stored on the device.
- **Weapon damage:** the attack list gives the to-hit bonus only. Roll damage with the dice pad.
- **Long notes:** if Archivist returns a character in several parts, the panel shows it **read-only**, to be safe.
- **Text format:** if Archivist changes the wording of its tool answers, update `CharacterParser.kt`. The unit tests cover the current format.
- **Two logins:** the top screen uses Archivist's normal web login and the panel uses its own OAuth token. Both are needed once.

## Using it on the Thor

1. Install the APK from the latest **Actions** run (artifact `ThorSheet-debug-apk`).
2. Launch **ThorSheet** on the top screen. It opens **ThorSheet Panel** on the bottom screen by itself.
   - If it doesn't, launch *ThorSheet Panel* from the Thor's bottom-screen launcher.
   - On a single-screen device, a **Panel** button appears instead.
3. Log in on top (web) and tap *Sign in to Archivist* on the panel.
4. Pick a character from the panel header. The top screen jumps to the same character.
5. Panel menu (⋮): show this character on top, reload the top screen, and an optional "reload top after each save" setting if the web app doesn't pick up changes live.

## Build

```sh
./gradlew testDebugUnitTest assembleDebug
```

Android SDK 35, JDK 17+. The committed `app/debug.keystore` is a throwaway debug key, kept so CI builds install over each other.

## Layout

```
app/src/main/java/dev/luniko/thorsheet/
  MainActivity.kt        top screen WebView, launches the panel on the other display
  PanelActivity.kt       bottom screen host
  auth/AuthManager.kt    OAuth (AppAuth): discovery, dynamic registration, PKCE, refresh
  mcp/McpClient.kt       Streamable HTTP MCP client (JSON and SSE responses)
  data/                  text parsing, pc YAML round-trip, edits, save logic
  dice/Dice.kt           dice notation and d20 tests
  ui/                    Compose panel
```
