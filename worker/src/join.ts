/**
 * What a friend sees when they tap the invite link: plain steps, the link to copy,
 * nothing that says whether the code is still live (so it can't be used to test codes).
 */
export function joinPage(link: string, wellFormed: boolean): string {
  const safe = link.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
  const body = wellFormed
    ? `<p>Someone invited you to use AI meal and workout plans in the fitness app.</p>
<ol>
  <li>Install the app from the APK you were sent, and open it.</li>
  <li>In the welcome tour, choose <b>Use an invite</b>. Or later: tap ⚙️ Settings → <b>AI</b> → <b>Invite / proxy</b>.</li>
  <li>Tap <b>Paste invite</b>. The app reads this link from your clipboard.</li>
</ol>
<p class="link" id="link">${safe}</p>
<button onclick="navigator.clipboard.writeText(document.getElementById('link').textContent).then(()=>{this.textContent='Copied'})">Copy invite link</button>
<p class="small">The invite works once, on one phone, and runs out after 7 days.</p>`
    : `<p>This doesn't look like a whole invite link. Ask for it to be sent again.</p>`;
  return `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="robots" content="noindex"><title>Your invite</title>
<style>
:root{color-scheme:light dark;--bg:#f7f8f7;--fg:#141a18;--muted:#5b6662;--accent:#0b6e62}
@media (prefers-color-scheme:dark){:root{--bg:#0d1211;--fg:#e8eeec;--muted:#9aa7a3;--accent:#5fd4c2}}
body{margin:0;background:var(--bg);color:var(--fg);font:17px/1.5 system-ui,sans-serif}
main{max-width:34rem;margin:0 auto;padding:2rem 1rem}
h1{font-size:1.6rem;margin:0 0 1rem}
li{margin:.4rem 0}
.link{word-break:break-all;font-family:ui-monospace,monospace;padding:.8rem;border:1px solid var(--muted);border-radius:.6rem}
button{font:inherit;font-weight:600;padding:.8rem 1.2rem;border:0;border-radius:2rem;background:var(--accent);color:var(--bg);min-height:48px}
.small{color:var(--muted);font-size:.9rem}
</style></head>
<body><main><h1>You're invited</h1>${body}</main></body></html>`;
}
