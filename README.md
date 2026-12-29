# Dekt

An Android app that reads Magic: The Gathering cards from photos and turns them into decklists and tournament registration forms.

- Take a photo or choose existing ones: single cards, spreads, overlapping rows, binder pages.
- Use live scan to add cards one at a time as you show them to the camera.
- Leave a clear gap between a 60-card main deck and its sideboard, and Dekt sorts them for you.
- Check the names and quantities, then add them to the main deck, sideboard or commander slot.
- Create the deck on Moxfield, Archidekt or Melee from inside the app: sign in on the site once, and Dekt fills in the new deck form.
- Tap **Speak to fill in** and read out a form: "first name Sam, last name Rivera, event Friday Night Magic". Spoken card names are matched to real cards.
- Export a list for Moxfield, Archidekt or Magic Online (`.dek` or `.txt`), or as plain text.
- Fill out a 60-card or Commander registration form, then save it as a PDF or print it.

## Install

Each push to `main` builds an APK. On your phone, open the repo's **Releases** page, tap `Dekt.apk`, and allow your browser to install apps if Android asks. The first launch needs internet to download the card list.

## How it reads cards

Text recognition runs on the phone (ML Kit). Names are matched against Scryfall's card list, which is saved on the phone and refreshed weekly. To update it yourself, open Settings and tap **Update card list**. For hard photos you can add your own API key in Settings for Claude, ChatGPT, Gemini, Grok, Mistral or OpenRouter. A "Read with" button then appears after each scan and sends the photo to that service, billed to your account. Dekt warns you before sending a photo, unless you turn that off.

## Good to know

- 60-card decks can use the official deck registration sheet or Dekt's own layout. Commander uses Dekt's own layout.
- `app/src/main/assets/official_sheet.png` is © Wizards of the Coast. Remove it before making this repo public or publishing the app, unless you have permission.
- Names are read in English only, and the app doesn't record which printing you own.
- `app/debug.keystore` is a public signing key so updates install over each other. Use a private key before publishing to an app store.
- `core/` has no Android code, so its tests run anywhere with `./gradlew testDebugUnitTest`.

Dekt is unofficial fan content and is not approved by or affiliated with Wizards of the Coast, Scryfall, Moxfield, Archidekt or Melee.
