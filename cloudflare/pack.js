const keys = ["scissorsEn","scissorsHi","bookEn","bookHi"];
const forbidden = /scissor|books?|कैंची|कैंच|किताब|पुस्तक|medicine|medical|treatment|therapy|dosage|swipe|click|password|दवा|इलाज|चिकित्सा|पासवर्ड|स्वाइप/iu;

export function validatePack(content) {
  if (typeof content !== "string" || content.length > 2048) throw Error("Invalid pack");
  // Flat JSON only. Count key occurrences before parsing to reject duplicates.
  const matches = [...content.matchAll(/"([^"\\]*)"\s*:/gu)].map(match => match[1]);
  if (matches.length !== keys.length || !keys.every(key => matches.includes(key)) ||
      content.includes("\\")) throw Error("Unexpected keys or escapes");
  const pack = JSON.parse(content);
  if (Object.keys(pack).length !== keys.length) throw Error("Unexpected field");
  for (const key of keys) {
    const text = pack[key];
    const alphabet = key.endsWith("Hi") ? /^[\p{Script=Devanagari} ।,.]+$/u : /^[a-zA-Z ',.]+$/u;
    if (typeof text !== "string" || text.length > 120 || !alphabet.test(text) ||
        text.trim() !== text || !/\p{L}/u.test(text) || forbidden.test(text) ||
        text.split(/\s+/).length > 12 || text.split(/\s+/).length < 2) throw Error("Unsafe clue");
  }
  if (new Set(Object.values(pack)).size !== 4) throw Error("Repeated clue");
  return pack;
}
