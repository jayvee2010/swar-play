import OpenAI from "openai";

export const MODELS = Object.freeze({
  smart: "deepseek/deepseek-v4-pro",
  fast: "deepseek/deepseek-v4-flash",
  alternative: "z-ai/glm-5.3-flash",
  premium: "openai/gpt-5"
});

export function createClient(apiKey) {
  if (!apiKey?.trim()) throw Error("Missing server credential");
  return new OpenAI({
    baseURL: "https://creditclaim.reskilll.com/llm/v1",
    apiKey,
    timeout: 12000,
    maxRetries: 0,
    logLevel: "off",
    fetchOptions: { redirect: "error" }
  });
}

export async function generatePack(client) {
  const response = await client.chat.completions.create({
    model: MODELS.smart,
    max_tokens: 640,
    stream: false,
    messages: [{
      role: "system",
      content: "Return only valid flat JSON. For each household object give a short concrete clue about its use. Simple English and natural Hindi in Devanagari. Maximum twelve words each. Never include the answer, instructions, medical content, game advice, numbers or markup."
    }, {
      role: "user",
      content: 'Objects are scissors (कैंची) and book (किताब). Return {"scissorsEn":"...","scissorsHi":"...","bookEn":"...","bookHi":"..."}.'
    }]
  });
  const choice = response.choices?.[0];
  if (choice?.finish_reason !== "stop") throw Error("Incomplete response");
  return { content: choice.message?.content, usage: response.usage };
}
