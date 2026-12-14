# Cloud word helper

One Firebase Cloud Function (`prepareWord`) that prepares the details of a saved word:
meaning in English and Arabic, tone, topics, the phrases it replaces, one short explanation
for each, and one example. Results are cached in Firestore, so each word is prepared once.

It receives **only the saved word**, its language and the explanation language. Typed text
never reaches it (requests over 60 characters are refused).

## Run locally

```bash
cd cloud/functions
npm install
npm test              # builds and runs the unit tests
npm run serve         # Firebase emulators (needs firebase-tools, see docs/dev-setup.md)
```

## Not done yet (Phase 3)

- Create the Firebase project and connect it (`firebase use --add`).
- Wire the cloud AI model call in `src/index.ts`. Its API key goes in Firebase secrets
  (`firebase functions:secrets:set`), never in this repo.
- Turn on App Check in the Firebase console with Play Integrity.

This folder can stay private even if the app is open source (GPL), because it is a separate
program the app calls over the network.
