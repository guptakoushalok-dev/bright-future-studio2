// Bright Future AI Learning Studio - backend (Cloudflare Worker)
// Secret needed:  GEMINI_API_KEY   (add in Cloudflare -> Settings -> Variables and Secrets)
// Optional:       GEMINI_MODEL, GEMINI_TTS_MODEL

const GEMINI_BASE = 'https://generativelanguage.googleapis.com/v1beta/models/';

const json = (obj, status = 200) =>
  new Response(JSON.stringify(obj), {
    status,
    headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' },
  });

async function callGemini(env, model, body) {
  if (!env.GEMINI_API_KEY) {
    return { error: 'GEMINI_API_KEY is not set on the server. Add it in Cloudflare > Settings > Variables and Secrets, then redeploy.', status: 500 };
  }
  const r = await fetch(`${GEMINI_BASE}${model}:generateContent`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'x-goog-api-key': env.GEMINI_API_KEY },
    body: JSON.stringify(body),
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) {
    const msg = data?.error?.message || `Google API error (${r.status})`;
    return { error: msg, status: r.status === 429 ? 429 : 502 };
  }
  return { data };
}

async function handleGenerate(request, env) {
  const { prompt, expectJson } = await request.json().catch(() => ({}));
  if (!prompt || typeof prompt !== 'string') return json({ error: 'Missing prompt.' }, 400);

  const body = {
    contents: [{ role: 'user', parts: [{ text: prompt }] }],
    generationConfig: { temperature: 0.4, ...(expectJson ? { responseMimeType: 'application/json' } : {}) },
  };
  const model = env.GEMINI_MODEL || 'gemini-2.5-flash';
  const res = await callGemini(env, model, body);
  if (res.error) return json({ error: res.error }, res.status);

  const text = (res.data?.candidates?.[0]?.content?.parts || []).map(p => p.text || '').join('');
  if (!text) return json({ error: 'Gemini returned an empty answer. Please try again.' }, 502);
  return json({ text });
}

async function handleTts(request, env) {
  const { text, voice } = await request.json().catch(() => ({}));
  if (!text || typeof text !== 'string') return json({ error: 'Missing text.' }, 400);

  const body = {
    contents: [{ parts: [{ text }] }],
    generationConfig: {
      responseModalities: ['AUDIO'],
      speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName: voice || 'Kore' } } },
    },
  };
  const model = env.GEMINI_TTS_MODEL || 'gemini-3.1-flash-tts-preview';
  const res = await callGemini(env, model, body);
  if (res.error) return json({ error: res.error }, res.status);

  const part = (res.data?.candidates?.[0]?.content?.parts || []).find(p => p.inlineData);
  if (!part) return json({ error: 'No audio returned.' }, 502);
  return json({ audioBase64: part.inlineData.data, sampleRate: 24000 });
}

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url);
    if (pathname.startsWith('/api/')) {
      if (request.method !== 'POST') return json({ error: 'Use POST.' }, 405);
      try {
        if (pathname === '/api/generate') return await handleGenerate(request, env);
        if (pathname === '/api/tts') return await handleTts(request, env);
        return json({ error: 'Not found.' }, 404);
      } catch (e) {
        return json({ error: 'Server error: ' + (e.message || e) }, 500);
      }
    }
    return env.ASSETS.fetch(request);
  },
};
