<img src="docs/icon.png" width="96" alt="Dekt app icon: a fireball bursting out of a card">

# Dekt

Dekt is an Android app that reads Magic: The Gathering cards with your camera, builds a decklist, and gets it where it needs to go: Moxfield, Archidekt, Melee, Magic Online, or a tournament registration form.

**[Download the latest version](https://github.com/tbirdind/dekt/releases/latest)** or see [what's changed](CHANGELOG.md).

## What it does

**Add cards**
- **Photos:** take one or choose up to 20. Single cards, spreads, overlapping rows and binder pages all work.
- **Live scan:** hold up one card at a time and Dekt adds each one.
- **Type or say a name:** spoken names are matched to real cards.
- **Automatic sideboard:** in 60-card decks, leave a clear gap between the main deck and sideboard and Dekt sorts them.

You check the names and quantities before anything from a photo is added. Dekt also points out wrong deck sizes and too many copies of a card.

**Send the deck somewhere**

| Where | How |
| --- | --- |
| Moxfield, Archidekt, Melee | Sign in on the site inside Dekt, and it fills in the new deck form and pastes the cards. You press the site's own create or save button. You can also copy, save or share the list. |
| Magic Online | Save or share a `.dek` or `.txt` file. Cards that aren't on Magic Online are left out of the `.dek` file and listed for you. |
| Anywhere else | Copy, save or share plain text. |

**Fill out registration forms**
- Use the official 60-card sheet or Dekt's own layout. Commander decks use Dekt's layout.
- Save it as a PDF, print it or share it.
- Your name, player ID and deck designer are remembered for every deck. Event, location and date are typed fresh.
- Tap **Speak to fill in** and read it out: "First name Sam, last name Rivera, event Friday Night Magic." Say "done" to finish.

## Install

You need Android 9 or newer.

1. On your phone, open the [latest release](https://github.com/tbirdind/dekt/releases/latest).
2. Tap **Dekt.apk** and open it once it downloads.
3. If Android asks, allow installs from your browser.
4. Open Dekt while you're online so it can download the card list.

Dekt looks for a new version about once a week when you open it, and asks before updating. You can also open Settings and tap **Check for updates**. New versions install over the old one and keep your decks.

**If the update to 1.0.16 won't install:** Dekt now only installs on internal storage, and Android won't update it while the old copy is on an SD card. Don't uninstall it, because that deletes your decks. Open your phone's Settings, then Apps, Dekt, Storage, tap **Change** and pick internal storage. Then install the update.

## Tips for better scans

- Use good, even light and keep every card name showing.
- Hold the phone straight above the cards. If a photo is sideways, tap **Rotate and rescan**.
- Check anything marked "Not sure".
- If a brand-new set is missing, open Settings and tap **Update card list**. Dekt also checks about once a week.
- For hard photos, add an API key in Settings for Claude, ChatGPT, Gemini, Grok, Mistral or OpenRouter. A "Read with" button then appears after each scan. The service may charge your account.

## Your information

- **Photos** are read on your phone. They're only sent to an AI service if you add a key and tap the "Read with" button. Dekt warns you first, unless you turn that off.
- **Site passwords** are typed on the site's own page. Dekt never sees or saves them. You can sign out of every site in Settings.
- **API keys and site sign-ins** stay on your phone and are left out of Android backups.
- **Speech** is handled by your phone's voice typing service, not by Dekt.
- **GitHub** is contacted to check for and download app updates. You can turn off the weekly check in Settings.
- **Scryfall** provides the card list. Making a Magic Online file can also send it the deck's card names.

## Limits

- Dekt reads English card names and doesn't record which printing you own.
- Moxfield, Archidekt and Melee can change their pages at any time, which can break form filling. **Copy list** is the backup.
- Always check a decklist or form before handing it in.

## For developers

Dekt is written in Kotlin with Jetpack Compose. Each push to `main` that changes the app runs the tests, builds the APK and publishes a release, with the commit message as its notes. Changes to only `.md` files or `docs/` don't trigger a build.

| Folder in `app/src/main/java/com/tbirdind/dekt` | What's in it |
| --- | --- |
| `core` | Card matching, deck rules, exports, form layout and speech parsing. No Android code. |
| `scan` | On-phone text recognition (ML Kit) and the optional AI services |
| `data` | Saved decks, the card list and Scryfall lookups |
| `form` | PDF and printing |
| `ui` | Screens |

`app/src/main/assets/fill_deck.js` fills in the deck sites' forms. Run the tests with `./gradlew testDebugUnitTest`.

**Before making this repo public or publishing the app:**
- Remove `app/src/main/assets/official_sheet.png`, which is © Wizards of the Coast, unless you have permission.
- Replace `app/debug.keystore` with a private signing key. It's only there so updates install over each other.

---

Dekt is unofficial fan content and is not approved by or affiliated with Wizards of the Coast, Scryfall, Moxfield, Archidekt or Melee.
