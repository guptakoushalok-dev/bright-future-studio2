# Bright Future AI Learning Studio - Deploy guide

Folder layout (upload exactly like this to GitHub, branch `main`):

    wrangler.jsonc
    src/worker.js
    public/index.html

## Add the Google API key (Secret)
Cloudflare Dashboard -> Workers & Pages -> your project -> Settings
-> "Variables and Secrets" -> Add
   Type: Secret      Name: GEMINI_API_KEY      Value: (your key from aistudio.google.com/apikey)
-> Deploy.

## Test
Open https://YOUR-SITE/ , paste chapter text, click Generate.
