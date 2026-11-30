// LinguaAI backend proxy (Cloudflare Worker). Holds the API keys so the Android app never does.
//
//   POST /translate          {q, source, target}  -> {translatedText}   (Google Cloud Translation v2)
//   POST /chat/completions   OpenAI-compatible request -> forwarded to OpenAI
//
// Secrets:  wrangler secret put GOOGLE_TRANSLATE_KEY
//           wrangler secret put OPENAI_API_KEY
// Vars:     OPENAI_MODEL (default gpt-4o-mini)
//
// The server pins the model and caps sizes so a leaked URL can't be used as a general LLM.
// Before going public, add caller authentication (e.g. Firebase App Check) and rate limiting.

const MAX_TEXT = 5000;
const json = (body, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8" } });

export default {
  async fetch(request, env) {
    if (request.method !== "POST") return json({ error: "POST only" }, 405);
    const path = new URL(request.url).pathname.replace(/\/+$/, "");
    let body;
    try {
      body = await request.json();
    } catch {
      return json({ error: "invalid JSON" }, 400);
    }

    if (path.endsWith("/translate")) {
      const { q, source, target } = body;
      const langs = ["en", "de", "ne"];
      if (typeof q !== "string" || !q.trim() || q.length > MAX_TEXT || !langs.includes(source) || !langs.includes(target)) {
        return json({ error: "bad request" }, 400);
      }
      const r = await fetch(`https://translation.googleapis.com/language/translate/v2?key=${env.GOOGLE_TRANSLATE_KEY}`, {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ q, source, target, format: "text" }),
      });
      if (!r.ok) return json({ error: `upstream ${r.status}` }, r.status >= 500 ? 502 : r.status);
      const data = await r.json();
      return json({ translatedText: data.data.translations[0].translatedText });
    }

    if (path.endsWith("/chat/completions")) {
      const messages = Array.isArray(body.messages) ? body.messages.slice(-4) : [];
      if (!messages.length || JSON.stringify(messages).length > MAX_TEXT * 2) return json({ error: "bad request" }, 400);
      const r = await fetch("https://api.openai.com/v1/chat/completions", {
        method: "POST",
        headers: { "content-type": "application/json", authorization: `Bearer ${env.OPENAI_API_KEY}` },
        body: JSON.stringify({
          model: env.OPENAI_MODEL || "gpt-4o-mini",
          messages,
          temperature: 0.3,
          max_tokens: 1200,
          response_format: { type: "json_object" },
        }),
      });
      return new Response(r.body, { status: r.status, headers: { "content-type": "application/json" } });
    }

    return json({ error: "not found" }, 404);
  },
};
