/**
 * Cloud word helper (Phase 3 of the coding plan).
 *
 * Flow: the app sends one saved word -> check the Firestore cache -> if missing,
 * ask a cloud AI model for the fixed JSON in wordDetails.ts -> validate -> cache -> return.
 * Firebase App Check makes sure only the real app can call it.
 *
 * The AI model call is not wired yet; until then the function answers "unimplemented".
 */
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { cacheKey, isWordDetails, parseRequest, WordDetails } from "./wordDetails";

initializeApp();

export const prepareWord = onCall(
  { enforceAppCheck: true, region: "europe-west1", maxInstances: 10 },
  async (request): Promise<WordDetails> => {
    const req = parseRequest(request.data);
    if (!req) {
      throw new HttpsError("invalid-argument", "Send one saved word, its language and the explanation language.");
    }

    const cacheRef = getFirestore().collection("wordCache").doc(encodeURIComponent(cacheKey(req)));
    const cached = await cacheRef.get();
    if (cached.exists && isWordDetails(cached.data())) {
      return cached.data() as WordDetails;
    }

    // TODO(Phase 3): call the cloud AI model with a fixed JSON prompt, validate with
    // isWordDetails, then: await cacheRef.set(details); return details;
    throw new HttpsError("unimplemented", "The word helper model call is not built yet.");
  },
);
