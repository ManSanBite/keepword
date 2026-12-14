import { strict as assert } from "node:assert";
import { test } from "node:test";
import { cacheKey, isWordDetails, parseRequest } from "../src/wordDetails";

test("accepts one saved word", () => {
  const req = parseRequest({ word: " Exhausted ", language: "en", explanationLanguage: "ar" });
  assert.deepEqual(req, { word: "Exhausted", language: "en", explanationLanguage: "ar" });
  assert.equal(cacheKey(req!), "en|ar|exhausted");
});

test("rejects long text, so typed messages cannot be sent", () => {
  assert.equal(parseRequest({ word: "x".repeat(200), language: "en", explanationLanguage: "en" }), null);
});

test("rejects unknown languages", () => {
  assert.equal(parseRequest({ word: "hi", language: "fr", explanationLanguage: "en" }), null);
});

test("validates the model answer", () => {
  assert.ok(isWordDetails({
    meaning: { en: "very tired", ar: "مُرهَق جدًا" }, tone: "NEUTRAL", topics: ["feelings"],
    replaces: ["very tired"], explanations: { "very tired": "Stronger and shorter." }, example: "I'm exhausted.",
  }));
  assert.ok(!isWordDetails({ meaning: {}, tone: "LOUD" }));
});
