export async function onRequestPost(context) {
  const { request, env } = context;

  try {
    if (!env.GEMINI_API_KEY) {
      return jsonResponse({ error: 'Server missing GEMINI_API_KEY environment variable.' }, 500);
    }

    const { prompt, expectJson } = await request.json();
    if (!prompt || typeof prompt !== 'string') {
      return jsonResponse({ error: 'Missing prompt text.' }, 400);
    }

    // TODO: Verify Supabase JWT from request.headers.get('Authorization')
    // and check/deduct user credits in Supabase before calling Gemini.

    const models = ['gemini-2.5-flash-lite', 'gemini-2.5-flash'];
    const payload = {
      contents: [{ parts: [{ text: prompt }] }],
      generationConfig: { temperature: 0.55 }
    };
    if (expectJson) {
      payload.generationConfig.responseMimeType = 'application/json';
    }

    let lastError = 'Gemini request failed';
    for (const model of models) {
      const geminiRes = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${encodeURIComponent(env.GEMINI_API_KEY)}`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(payload)
        }
      );

      const data = await geminiRes.json().catch(() => ({}));
      if (geminiRes.ok) {
        const parts = data?.candidates?.[0]?.content?.parts || [];
        const text = parts.map(p => p.text || '').join('').trim();
        if (text) {
          return jsonResponse({ text }, 200);
        }
      }
      lastError = data?.error?.message || `Upstream status ${geminiRes.status}`;
    }

    return jsonResponse({ error: lastError }, 502);
  } catch (err) {
    return jsonResponse({ error: err.message || 'Unexpected server error.' }, 500);
  }
}

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' }
  });
}
