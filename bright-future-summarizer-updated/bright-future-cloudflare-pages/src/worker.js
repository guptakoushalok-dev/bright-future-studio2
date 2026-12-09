// Bright Future AI Learning Studio - backend (Cloudflare Worker)
//
// Secrets (Cloudflare -> Settings -> Variables and Secrets):
//   GEMINI_API_KEY          Google AI Studio key
//   GROQ_API_KEY            (optional) Groq key - used as fallback, or primary if AI_PROVIDER=groq
//   RAZORPAY_KEY_ID         Razorpay key id        (rzp_live_... or rzp_test_...)
//   RAZORPAY_KEY_SECRET     Razorpay key secret
//   RAZORPAY_WEBHOOK_SECRET (optional) secret you set on the Razorpay webhook
//   SESSION_SECRET          (recommended) any long random string; falls back to RAZORPAY_KEY_SECRET
// Optional variables: AI_PROVIDER (groq|gemini; default groq when GROQ_API_KEY exists), GROQ_MODEL, GEMINI_MODEL, GEMINI_TTS_MODEL
// KV binding: CREDITS (see wrangler.jsonc)

// ---------------- Business settings (edit here) ----------------
const FREE_CREDITS = 2;                      // free chapters per student
const FREE_REFRESH_MS = 24 * 60 * 60 * 1000; // free chapters refill 24h after the first one is used
const OFFER_PERCENT = 90;                    // launch offer: 90% off every pack
const SESSION_MS = 3 * 60 * 60 * 1000;       // one credit unlocks all modules of a chapter for 3 hours
const PLANS = {
  crash_15: { name: 'Exam Crash Pack', desc: '15 Full Chapters + Unlimited MCQs', credits: 15, mrp: 149, pro: false },
  pro_40:   { name: 'Pro Topper Pack', desc: '40 Chapters + AI Audio (.wav) + Word Export', credits: 40, mrp: 299, pro: true },
};
const priceOf = (p) => Math.max(1, Math.round((p.mrp * (100 - OFFER_PERCENT)) / 100)); // rupees
// ---------------------------------------------------------------

const GEMINI_BASE = 'https://generativelanguage.googleapis.com/v1beta/models/';
const enc = new TextEncoder();

const json = (obj, status = 200) =>
  new Response(JSON.stringify(obj), {
    status,
    headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' },
  });

// ---------- crypto helpers ----------
async function hmacHex(secret, data) {
  const key = await crypto.subtle.importKey('raw', enc.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const sig = await crypto.subtle.sign('HMAC', key, enc.encode(data));
  return [...new Uint8Array(sig)].map((b) => b.toString(16).padStart(2, '0')).join('');
}
function safeEqual(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string' || a.length !== b.length) return false;
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}
const b64u = (s) => btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const unb64u = (s) => atob(s.replace(/-/g, '+').replace(/_/g, '/'));
const sessionSecret = (env) => env.SESSION_SECRET || env.RAZORPAY_KEY_SECRET || '';

async function makeToken(env, deviceId) {
  const exp = Date.now() + SESSION_MS;
  const payload = b64u(JSON.stringify({ d: deviceId, exp }));
  return { token: payload + '.' + (await hmacHex(sessionSecret(env), payload)), exp };
}
async function checkToken(env, token, deviceId) {
  if (!token || !sessionSecret(env)) return false;
  const [payload, sig] = token.split('.');
  if (!payload || !sig) return false;
  if (!safeEqual(sig, await hmacHex(sessionSecret(env), payload))) return false;
  try {
    const p = JSON.parse(unb64u(payload));
    return p.d === deviceId && p.exp > Date.now();
  } catch { return false; }
}

// ---------- credits (stored in KV, per student key) ----------
const validDevice = (id) => typeof id === 'string' && /^[A-Za-z0-9_-]{20,64}$/.test(id);

function refreshFree(u) {
  if (u.resetAt && Date.now() >= u.resetAt) { u.free = FREE_CREDITS; u.resetAt = 0; }
}
async function loadUser(env, id) {
  const raw = await env.CREDITS.get('u:' + id, 'json');
  const u = raw || { free: FREE_CREDITS, resetAt: 0, paid: 0, pro: false };
  refreshFree(u);
  return { u, exists: !!raw };
}
const saveUser = (env, id, u) => env.CREDITS.put('u:' + id, JSON.stringify(u));
const publicUser = (u) => ({ free: u.free, paid: u.paid, pro: !!u.pro, resetAt: u.resetAt || 0, total: u.free + u.paid, freeDaily: FREE_CREDITS });
const publicPlans = () =>
  Object.entries(PLANS).map(([id, p]) => ({ id, name: p.name, desc: p.desc, credits: p.credits, mrp: p.mrp, price: priceOf(p), pro: p.pro }));

function requireSetup(env, deviceId) {
  if (!env.CREDITS) return json({ error: 'Server setup incomplete: KV binding "CREDITS" is missing (see README).' }, 500);
  if (!validDevice(deviceId)) return json({ error: 'Invalid or missing student key. Please refresh the page.' }, 400);
  return null;
}

// ---------- AI providers ----------
function extractJson(text) {
  let t = text.trim().replace(/^```(?:json)?\s*/i, '').replace(/\s*```$/, '');
  const a = t.search(/[\[{]/);
  const end = Math.max(t.lastIndexOf(']'), t.lastIndexOf('}'));
  return a >= 0 && end > a ? t.slice(a, end + 1) : t;
}

async function callGemini(env, prompt, expectJson) {
  const model = env.GEMINI_MODEL || 'gemini-2.5-flash';
  const r = await fetch(`${GEMINI_BASE}${model}:generateContent`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'x-goog-api-key': env.GEMINI_API_KEY },
    body: JSON.stringify({
      contents: [{ role: 'user', parts: [{ text: prompt }] }],
      generationConfig: { temperature: 0.4, ...(expectJson ? { responseMimeType: 'application/json' } : {}) },
    }),
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) return { error: data?.error?.message || `Gemini error (${r.status})`, status: r.status };
  const text = (data?.candidates?.[0]?.content?.parts || []).map((p) => p.text || '').join('');
  return text ? { text } : { error: 'Gemini returned an empty answer.', status: 502 };
}

async function callGroq(env, prompt, expectJson, keyOverride) {
  const model = env.GROQ_MODEL || 'llama-3.3-70b-versatile';
  const content = expectJson ? prompt + '\n\nIMPORTANT: Reply with valid JSON only. No markdown fences, no extra text.' : prompt;
  const r = await fetch('https://api.groq.com/openai/v1/chat/completions', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + (keyOverride || env.GROQ_API_KEY) },
    body: JSON.stringify({ model, messages: [{ role: 'user', content }], temperature: 0.4, max_tokens: 8000 }),
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) return { error: data?.error?.message || `Groq error (${r.status})`, status: r.status };
  let text = data?.choices?.[0]?.message?.content || '';
  if (expectJson) text = extractJson(text);
  return text ? { text } : { error: 'Groq returned an empty answer.', status: 502 };
}

async function callAI(env, prompt, expectJson, userGroqKey) {
  const hasGroq = !!(userGroqKey || env.GROQ_API_KEY);
  const hasGemini = !!env.GEMINI_API_KEY;
  const geminiFirst = (env.AI_PROVIDER || '').toLowerCase() === 'gemini';
  const groq = hasGroq ? [(e, p, j) => callGroq(e, p, j, userGroqKey)] : [];
  const gemini = hasGemini ? [callGemini] : [];
  const providers = geminiFirst ? [...gemini, ...groq] : [...groq, ...gemini]; // Groq is the default engine
  if (!providers.length) return { error: 'No AI key set on the server. Add GROQ_API_KEY (and optionally GEMINI_API_KEY).', status: 500 };

  let last = { error: 'AI request failed', status: 502 };
  for (const fn of providers) {
    try {
      const res = await fn(env, prompt, expectJson);
      if (res.text) return res;
      last = res;
    } catch (e) {
      last = { error: e.message || 'AI request failed', status: 502 };
    }
  }
  return { error: last.error, status: last.status === 429 ? 429 : 502 };
}

// ---------- API handlers ----------
async function handleCredits(request, env) {
  const deviceId = request.headers.get('X-Device-Id');
  const bad = requireSetup(env, deviceId);
  if (bad) return bad;
  const { u, exists } = await loadUser(env, deviceId);
  return json({
    credits: publicUser(u),
    exists,
    plans: publicPlans(),
    offerPercent: OFFER_PERCENT,
    paymentsReady: !!(env.RAZORPAY_KEY_ID && env.RAZORPAY_KEY_SECRET),
    paymentsMode: !(env.RAZORPAY_KEY_ID && env.RAZORPAY_KEY_SECRET) ? 'off' : String(env.RAZORPAY_KEY_ID).startsWith('rzp_test_') ? 'test' : 'live',
    engine: env.GROQ_API_KEY ? 'groq' : env.GEMINI_API_KEY ? 'gemini' : 'none',
  });
}

async function handleStartChapter(request, env) {
  const deviceId = request.headers.get('X-Device-Id');
  const bad = requireSetup(env, deviceId);
  if (bad) return bad;
  if (!sessionSecret(env)) return json({ error: 'Server setup incomplete: set SESSION_SECRET.' }, 500);

  const { u } = await loadUser(env, deviceId);
  if (u.free > 0) {
    u.free -= 1;
    if (!u.resetAt) u.resetAt = Date.now() + FREE_REFRESH_MS; // 24h clock starts on first free use
  } else if (u.paid > 0) {
    u.paid -= 1;
  } else {
    return json({ error: 'You have 0 chapter credits left.', credits: publicUser(u) }, 402);
  }
  await saveUser(env, deviceId, u);
  const { token, exp } = await makeToken(env, deviceId);
  return json({ token, expiresAt: exp, credits: publicUser(u) });
}

async function handleGenerate(request, env) {
  const deviceId = request.headers.get('X-Device-Id');
  const token = request.headers.get('X-Chapter-Token');
  if (!(await checkToken(env, token, deviceId))) {
    return json({ error: 'Chapter session expired. Please start again.', code: 'NO_SESSION' }, 401);
  }
  const { prompt, expectJson } = await request.json().catch(() => ({}));
  if (!prompt || typeof prompt !== 'string') return json({ error: 'Missing prompt.' }, 400);

  const ownKey = request.headers.get('X-Groq-Key') || '';
  const res = await callAI(env, prompt, !!expectJson, /^gsk_[A-Za-z0-9]{20,100}$/.test(ownKey) ? ownKey : '');
  if (res.error) return json({ error: res.error }, res.status === 429 ? 429 : res.status === 500 ? 500 : 502);
  return json({ text: res.text });
}

async function handleTts(request, env) {
  const deviceId = request.headers.get('X-Device-Id');
  const bad = requireSetup(env, deviceId);
  if (bad) return bad;
  const { u } = await loadUser(env, deviceId);
  if (!u.pro) return json({ error: 'AI audio is part of the Pro Topper Pack. Upgrade to unlock it.' }, 402);
  if (!env.GEMINI_API_KEY) return json({ error: 'GEMINI_API_KEY is not set on the server.' }, 500);

  const { text, voice } = await request.json().catch(() => ({}));
  if (!text || typeof text !== 'string') return json({ error: 'Missing text.' }, 400);

  const r = await fetch(`${GEMINI_BASE}${env.GEMINI_TTS_MODEL || 'gemini-3.1-flash-tts-preview'}:generateContent`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'x-goog-api-key': env.GEMINI_API_KEY },
    body: JSON.stringify({
      contents: [{ parts: [{ text }] }],
      generationConfig: {
        responseModalities: ['AUDIO'],
        speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName: voice || 'Kore' } } },
      },
    }),
  });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) return json({ error: data?.error?.message || `Google API error (${r.status})` }, r.status === 429 ? 429 : 502);
  const part = (data?.candidates?.[0]?.content?.parts || []).find((p) => p.inlineData);
  if (!part) return json({ error: 'No audio returned.' }, 502);
  return json({ audioBase64: part.inlineData.data, sampleRate: 24000 });
}

// ---------- Razorpay ----------
async function handleCreateOrder(request, env) {
  const deviceId = request.headers.get('X-Device-Id');
  const bad = requireSetup(env, deviceId);
  if (bad) return bad;
  if (!env.RAZORPAY_KEY_ID || !env.RAZORPAY_KEY_SECRET) {
    return json({ error: 'Payments are not set up yet (RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET missing).' }, 500);
  }
  const { plan } = await request.json().catch(() => ({}));
  const p = PLANS[plan];
  if (!p) return json({ error: 'Unknown plan.' }, 400);

  const r = await fetch('https://api.razorpay.com/v1/orders', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Basic ' + btoa(env.RAZORPAY_KEY_ID + ':' + env.RAZORPAY_KEY_SECRET),
    },
    body: JSON.stringify({
      amount: priceOf(p) * 100, // paise
      currency: 'INR',
      receipt: 'bf_' + Date.now().toString(36) + Math.random().toString(36).slice(2, 8),
      notes: { plan },
    }),
  });
  const order = await r.json().catch(() => ({}));
  if (!r.ok || !order.id) {
    return json({ error: order?.error?.description || `Razorpay error (${r.status}). Check your key id/secret.` }, 502);
  }
  await env.CREDITS.put('o:' + order.id, JSON.stringify({ d: deviceId, plan, status: 'created' }), { expirationTtl: 7 * 24 * 3600 });
  return json({ orderId: order.id, amount: order.amount, currency: order.currency, keyId: env.RAZORPAY_KEY_ID, name: p.name });
}

// Adds the purchased credits exactly once per order (safe to call from verify + webhook).
async function fulfillOrder(env, orderId, paymentId) {
  const order = await env.CREDITS.get('o:' + orderId, 'json');
  if (!order) return { error: 'Order not found.' };
  const plan = PLANS[order.plan];
  const { u } = await loadUser(env, order.d);
  if (order.status !== 'paid') {
    u.paid += plan.credits;
    if (plan.pro) u.pro = true;
    await saveUser(env, order.d, u);
    await env.CREDITS.put('o:' + orderId, JSON.stringify({ ...order, status: 'paid', payment: paymentId }), { expirationTtl: 90 * 24 * 3600 });
  }
  return { user: u, plan, device: order.d };
}

async function handleVerify(request, env) {
  const deviceId = request.headers.get('X-Device-Id');
  const bad = requireSetup(env, deviceId);
  if (bad) return bad;
  const { razorpay_order_id: oid, razorpay_payment_id: pid, razorpay_signature: sig } = await request.json().catch(() => ({}));
  if (!oid || !pid || !sig) return json({ error: 'Missing payment details.' }, 400);

  const expected = await hmacHex(env.RAZORPAY_KEY_SECRET || '', oid + '|' + pid);
  if (!safeEqual(expected, sig)) return json({ error: 'Payment signature check failed.' }, 400);

  const res = await fulfillOrder(env, oid, pid);
  if (res.error) return json({ error: res.error }, 404);
  if (res.device !== deviceId) return json({ error: 'This payment belongs to a different student key.' }, 403);
  return json({ ok: true, added: res.plan.credits, credits: publicUser(res.user) });
}

// Razorpay -> Dashboard -> Webhooks: URL https://<your-site>/api/razorpay-webhook, events payment.captured + order.paid
// Safety net: credits the student even if they closed the browser right after paying.
async function handleWebhook(request, env) {
  if (!env.RAZORPAY_WEBHOOK_SECRET) return json({ error: 'Webhook secret not set.' }, 500);
  const raw = await request.text();
  const expected = await hmacHex(env.RAZORPAY_WEBHOOK_SECRET, raw);
  if (!safeEqual(expected, request.headers.get('x-razorpay-signature') || '')) return json({ error: 'Bad signature.' }, 400);
  let evt;
  try { evt = JSON.parse(raw); } catch { return json({ error: 'Bad JSON.' }, 400); }
  const pay = evt?.payload?.payment?.entity;
  if (['payment.captured', 'order.paid'].includes(evt.event) && pay?.order_id) {
    await fulfillOrder(env, pay.order_id, pay.id);
  }
  return json({ ok: true });
}

// ---------- Accounts (email + password; credits follow the account across devices) ----------
const EMAIL_RE = /^[^\s@]{1,64}@[^\s@]{1,255}\.[^\s@]{2,}$/;

async function hashPassword(password, saltHex) {
  const salt = Uint8Array.from(saltHex.match(/../g).map((h) => parseInt(h, 16)));
  const key = await crypto.subtle.importKey('raw', enc.encode(password), 'PBKDF2', false, ['deriveBits']);
  const bits = await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt, iterations: 100000 }, key, 256);
  return [...new Uint8Array(bits)].map((b) => b.toString(16).padStart(2, '0')).join('');
}
const cleanEmail = (e) => String(e || '').trim().toLowerCase();

async function handleSignup(request, env) {
  const deviceId = request.headers.get('X-Device-Id');
  const bad = requireSetup(env, deviceId);
  if (bad) return bad;
  const b = await request.json().catch(() => ({}));
  const email = cleanEmail(b.email);
  const name = String(b.name || '').trim().slice(0, 60);
  if (!EMAIL_RE.test(email)) return json({ error: 'Please enter a valid email.' }, 400);
  if (typeof b.password !== 'string' || b.password.length < 8) return json({ error: 'Password must be at least 8 characters.' }, 400);
  if (await env.CREDITS.get('a:' + email)) return json({ error: 'An account with this email already exists. Please log in.' }, 409);

  const saltHex = [...crypto.getRandomValues(new Uint8Array(16))].map((x) => x.toString(16).padStart(2, '0')).join('');
  // The account adopts the credits this device already has (free + paid).
  await env.CREDITS.put('a:' + email, JSON.stringify({ name, salt: saltHex, hash: await hashPassword(b.password, saltHex), d: deviceId }));
  return json({ ok: true, name, email, deviceId });
}

async function handleLogin(request, env) {
  const deviceId = request.headers.get('X-Device-Id');
  const bad = requireSetup(env, deviceId);
  if (bad) return bad;
  const b = await request.json().catch(() => ({}));
  const email = cleanEmail(b.email);
  if (!EMAIL_RE.test(email) || typeof b.password !== 'string') return json({ error: 'Invalid email or password.' }, 401);

  const tries = parseInt((await env.CREDITS.get('t:' + email)) || '0', 10);
  if (tries >= 8) return json({ error: 'Too many attempts. Please wait 15 minutes and try again.' }, 429);

  const acc = await env.CREDITS.get('a:' + email, 'json');
  const ok = acc && safeEqual(await hashPassword(b.password, acc.salt), acc.hash);
  if (!ok) {
    await env.CREDITS.put('t:' + email, String(tries + 1), { expirationTtl: 900 });
    return json({ error: 'Invalid email or password.' }, 401);
  }
  return json({ ok: true, name: acc.name, email, deviceId: acc.d });
}

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url);
    if (pathname.startsWith('/api/')) {
      if (request.method !== 'POST') return json({ error: 'Use POST.' }, 405);
      try {
        switch (pathname) {
          case '/api/credits': return await handleCredits(request, env);
          case '/api/start-chapter': return await handleStartChapter(request, env);
          case '/api/generate': return await handleGenerate(request, env);
          case '/api/tts': return await handleTts(request, env);
          case '/api/signup': return await handleSignup(request, env);
          case '/api/login': return await handleLogin(request, env);
          case '/api/create-order': return await handleCreateOrder(request, env);
          case '/api/verify-payment': return await handleVerify(request, env);
          case '/api/razorpay-webhook': return await handleWebhook(request, env);
          default: return json({ error: 'Not found.' }, 404);
        }
      } catch (e) {
        return json({ error: 'Server error: ' + (e.message || e) }, 500);
      }
    }
    return env.ASSETS.fetch(request);
  },
};
