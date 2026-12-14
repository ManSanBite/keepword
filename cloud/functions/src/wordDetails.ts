/**
 * The fixed JSON shape the cloud AI model must return for a saved word.
 * Mirrors WordDetails in the Android wordhelper-client module.
 */
export type Tone = "FORMAL" | "NEUTRAL" | "CASUAL" | "SLANG";

export interface WordDetails {
  meaning: Record<string, string>; // language -> meaning, e.g. { en: "...", ar: "..." }
  tone: Tone;
  topics: string[];
  replaces: string[];
  explanations: Record<string, string>; // replaced phrase -> one short line
  example: string;
}

export interface PrepareWordRequest {
  word: string;
  language: "en" | "ar";
  explanationLanguage: "en" | "ar";
}

const TONES: readonly string[] = ["FORMAL", "NEUTRAL", "CASUAL", "SLANG"];
const LANGS: readonly string[] = ["en", "ar"];
const MAX_WORD_LENGTH = 60;

const isStringArray = (v: unknown): v is string[] =>
  Array.isArray(v) && v.every((x) => typeof x === "string");

const isStringRecord = (v: unknown): v is Record<string, string> =>
  typeof v === "object" && v !== null && !Array.isArray(v) &&
  Object.values(v).every((x) => typeof x === "string");

/** Rejects anything that is not one short saved word or phrase. */
export function parseRequest(data: unknown): PrepareWordRequest | null {
  if (typeof data !== "object" || data === null) return null;
  const { word, language, explanationLanguage } = data as Record<string, unknown>;
  if (typeof word !== "string") return null;
  const trimmed = word.trim();
  if (trimmed.length === 0 || trimmed.length > MAX_WORD_LENGTH) return null;
  if (typeof language !== "string" || !LANGS.includes(language)) return null;
  if (typeof explanationLanguage !== "string" || !LANGS.includes(explanationLanguage)) return null;
  return {
    word: trimmed,
    language: language as PrepareWordRequest["language"],
    explanationLanguage: explanationLanguage as PrepareWordRequest["explanationLanguage"],
  };
}

/** Checks the model's answer before it is cached and returned. */
export function isWordDetails(v: unknown): v is WordDetails {
  if (typeof v !== "object" || v === null) return false;
  const d = v as Record<string, unknown>;
  return isStringRecord(d.meaning) &&
    typeof d.tone === "string" && TONES.includes(d.tone) &&
    isStringArray(d.topics) &&
    isStringArray(d.replaces) &&
    isStringRecord(d.explanations) &&
    typeof d.example === "string";
}

/** Cache key: the same word in the same languages is prepared only once for everyone. */
export function cacheKey(req: PrepareWordRequest): string {
  return `${req.language}|${req.explanationLanguage}|${req.word.toLowerCase()}`;
}
