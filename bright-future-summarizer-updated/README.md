# Bright Future – AI Document & Book Summarizer

Cloudflare Worker + static page (`bright-future-cloudflare-pages/`).

## Files
- `public/index.html` – the whole front end (landing page, summarizer, pricing, login, settings)
- `src/worker.js` – backend: AI (Groq first, Gemini fallback), credits, Razorpay, accounts
- `wrangler.jsonc` – config (creates the `CREDITS` KV namespace automatically on deploy)

## Setup (Cloudflare → your Worker → Settings → Variables and Secrets, type = Secret)
| Name | Needed | What |
|---|---|---|
| `GROQ_API_KEY` | yes (or Gemini) | from console.groq.com/keys |
| `GEMINI_API_KEY` | recommended | fallback engine + AI audio (.wav) |
| `RAZORPAY_KEY_ID` | for payments | `rzp_test_...` to test, `rzp_live_...` to go live |
| `RAZORPAY_KEY_SECRET` | for payments | matching secret |
| `SESSION_SECRET` | yes | any long random string |
| `RAZORPAY_WEBHOOK_SECRET` | recommended | see below |

Optional variables: `AI_PROVIDER=gemini` (make Gemini primary), `GROQ_MODEL`, `GEMINI_MODEL`.

### Razorpay webhook (adds credits even if the student closes the tab after paying)
Razorpay Dashboard → Settings → Webhooks → URL `https://<your-site>/api/razorpay-webhook`,
events `payment.captured` and `order.paid`, secret = `RAZORPAY_WEBHOOK_SECRET`.

### Business settings
Top of `src/worker.js`: `FREE_CREDITS`, `FREE_REFRESH_MS` (24h), `OFFER_PERCENT` (90), `PLANS`.
Prices on the page come from the server, so change them in one place.

## Redeploy
Push to GitHub (Workers Builds) or run `npx wrangler deploy`.
