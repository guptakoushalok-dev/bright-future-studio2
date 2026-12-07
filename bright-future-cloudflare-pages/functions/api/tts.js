export async function onRequestPost(context) {
  const { request, env } = context;

  try {
    if (!env.GEMINI_API_KEY) {
      return jsonResponse({ error: 'Server missing GEMINI_API_KEY environment variable.' }, 500);
    }

    const { text, voice } = await request.json();
    if (!text || typeof text !== 'string') {
      return jsonResponse({ error: 'Missing text for audio generation.' }, 400);
    }

    // TODO: Verify paid plan / credits before allowing AI TTS generation

    const payload = {
      contents: [{ parts: [{ text: 'Read the following study material clearly, at a calm teaching pace:\n\n' + text }] }],
      generationConfig: {
        responseModalities: ['AUDIO'],
        speechConfig: {
          voiceConfig: {
            prebuiltVoiceConfig: { voiceName: voice || 'Kore' }
          }
        }
      }
    };

    const geminiRes = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-preview-tts:generateContent?key=${encodeURIComponent(env.GEMINI_API_KEY)}`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload)
      }
    );

    const data = await geminiRes.json().catch(() => ({}));
    if (!geminiRes.ok) {
      return jsonResponse({ error: data?.error?.message || 'TTS service error' }, 502);
    }

    const part = (data?.candidates?.[0]?.content?.parts || []).find(p => p.inlineData?.data);
    if (!part) {
      return jsonResponse({ error: 'No audio returned by model.' }, 502);
    }

    const sampleRate = parseInt((part.inlineData.mimeType || '').match(/rate=(\d+)/)?.[1] || '24000', 10);
    return jsonResponse({
      audioBase64: part.inlineData.data,
      sampleRate
    }, 200);
  } catch (err) {
    return jsonResponse({ error: err.message || 'Unexpected TTS server error.' }, 500);
  }
}

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' }
  });
}
