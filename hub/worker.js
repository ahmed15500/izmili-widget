// إزميلي ويدجت hub — Cloudflare Worker.
// ChatGPT talks MCP to /mcp (create_widget / update_widget / list_widgets);
// specs queue in KV; the phone app polls /api/queue with its bridge token
// and applies them after local validation. Specs only — never personal data.
// Secrets: CHAT_TOKEN (ChatGPT OAuth/queue auth) — set via wrangler, never in repo.
// MCP auth: OAuth 2.1 (same pattern as izmilidive-hub) because ChatGPT's
// custom-MCP UI accepts OAuth or no auth only — Ahmed authorizes by typing
// the chat secret once; access tokens are HMAC-signed with a key derived
// from CHAT_TOKEN (stateless, 30-day expiry, refresh supported). The raw
// Bearer CHAT_TOKEN and /mcp/<token> path keep working for existing clients.

const TOOLS = [
  {
    name: "create_widget",
    description:
      "Create a home-screen widget on Ahmed's phone from a declarative spec. " +
      "Templates: big-number, list, progress-ring, chips, buttons, countdown, chart. " +
      "Styles: glass, dark, soft, colorful, simple. " +
      "Sources: static, ahly (Al Ahly matches), prayer (next prayer), myday, weather, battery, countdown (config.target yyyy-MM-dd), " +
      "http-json (https URL + dotted paths headlinePath/bigPath/sublinePath/pointsPath/progressPath/deltaPath). " +
      "Chart: data.points = number array (sparkline, delta auto). Countdown: source countdown + config.target. " +
      "Buttons only: open-app, refresh, open-url (https). No delete, no personal data.",
    inputSchema: {
      type: "object",
      required: ["spec"],
      properties: {
        spec: {
          type: "object",
          required: ["title", "template"],
          properties: {
            id: { type: "string" },
            title: { type: "string" },
            template: { type: "string", enum: ["big-number", "list", "progress-ring", "chips", "buttons", "countdown", "chart"] },
            style: { type: "string", enum: ["glass", "dark", "soft", "colorful", "simple"] },
            source: { type: "string", enum: ["static", "ahly", "prayer", "myday", "http-json", "weather", "battery", "countdown"] },
            primary: { type: "string", description: "#RRGGBB" },
            accent: { type: "string", description: "#RRGGBB" },
            refreshMinutes: { type: "number" },
            opacity: { type: "number" },
            data: { type: "object" },
            config: { type: "object" },
          },
        },
      },
    },
  },
  {
    name: "update_widget",
    description: "Replace an existing widget spec by id (same shape as create_widget).",
    inputSchema: {
      type: "object",
      required: ["spec"],
      properties: { spec: { type: "object" } },
    },
  },
  {
    name: "get_widget",
    description: "Get the full spec of a known widget by id (to edit it precisely with update_widget).",
    inputSchema: { type: "object", required: ["id"],
      properties: { id: { type: "string" } } },
  },
  {
    name: "list_widgets",
    description: "List widget specs queued/known to the hub (id + title only).",
    inputSchema: { type: "object", properties: {} },
  },
];

const CORS = { "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Authorization, Content-Type, Mcp-Session-Id, MCP-Protocol-Version",
  "Access-Control-Expose-Headers": "Mcp-Session-Id, WWW-Authenticate" };

function json(obj, status = 200) {
  return new Response(JSON.stringify(obj), {
    status, headers: { "content-type": "application/json; charset=utf-8", ...CORS },
  });
}
function authorized(req, env) {
  const auth = req.headers.get("authorization") || "";
  return env.CHAT_TOKEN && auth === `Bearer ${env.CHAT_TOKEN}`;
}

// ---- OAuth 2.1 for ChatGPT custom MCP server (mirrors izmilidive-hub) ----
const b64url = (buf) => btoa(String.fromCharCode(...new Uint8Array(buf)))
  .replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const b64urlStr = (str) => b64url(new TextEncoder().encode(str));
function b64urlDecode(str) {
  str = str.replace(/-/g, "+").replace(/_/g, "/");
  while (str.length % 4) str += "=";
  return Uint8Array.from(atob(str), (c) => c.charCodeAt(0));
}
async function hmacKey(env) {
  const digest = await crypto.subtle.digest("SHA-256",
    new TextEncoder().encode("izmili-widget-oauth:" + env.CHAT_TOKEN));
  return crypto.subtle.importKey("raw", digest,
    { name: "HMAC", hash: "SHA-256" }, false, ["sign", "verify"]);
}
async function signToken(env, payload) {
  const body = b64urlStr(JSON.stringify(payload));
  const sig = await crypto.subtle.sign("HMAC", await hmacKey(env),
    new TextEncoder().encode(body));
  return body + "." + b64url(sig);
}
async function verifyToken(env, token, typ) {
  if (!token || !env.CHAT_TOKEN) return null;
  const [body, sig] = token.split(".");
  if (!body || !sig) return null;
  let ok = false;
  try {
    ok = await crypto.subtle.verify("HMAC", await hmacKey(env),
      b64urlDecode(sig), new TextEncoder().encode(body));
  } catch (e) { return null; }
  if (!ok) return null;
  let payload;
  try { payload = JSON.parse(new TextDecoder().decode(b64urlDecode(body))); }
  catch (e) { return null; }
  if (payload.typ !== typ || !payload.exp || payload.exp < Date.now() / 1000)
    return null;
  return payload;
}
const nowSec = () => Math.floor(Date.now() / 1000);

async function issueTokens(env, clientId, scope) {
  const access = await signToken(env,
    { typ: "access", cid: clientId, scope: scope || "", exp: nowSec() + 30 * 86400 });
  const refresh = await signToken(env,
    { typ: "refresh", cid: clientId, scope: scope || "", exp: nowSec() + 90 * 86400 });
  return { access_token: access, token_type: "Bearer", expires_in: 30 * 86400,
    refresh_token: refresh, scope: scope || "" };
}

function authorizePage(params, error) {
  const esc = (v) => String(v || "").replace(/&/g, "&amp;").replace(/"/g, "&quot;")
    .replace(/</g, "&lt;");
  const hidden = ["response_type", "client_id", "redirect_uri", "state", "scope",
    "code_challenge", "code_challenge_method"]
    .map((k) => `<input type="hidden" name="${k}" value="${esc(params.get(k))}">`).join("");
  const html = `<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>IzmiliWidget — تفويض</title>
<style>body{font-family:sans-serif;background:#0a1038;color:#fff;display:flex;
justify-content:center;padding:40px 16px}.card{background:#1b2566;border-radius:16px;
padding:28px;max-width:420px;width:100%}h1{font-size:20px}p{color:#bcd}
input[type=password]{width:100%;padding:12px;border-radius:10px;border:1px solid #2dd4bf;
background:#0a1038;color:#fff;box-sizing:border-box;margin:12px 0}
button{width:100%;padding:12px;border:0;border-radius:10px;background:#2dd4bf;
color:#06231f;font-weight:bold;font-size:16px}.err{color:#fda4af}</style></head>
<body><div class="card"><h1>تفويض إزميلي ويدجت</h1>
<p>ChatGPT بيطلب يعمل ويحدّث ويدجتس على شاشة تليفونك عبر IzmiliWidget
(مواصفات ويدجت بس — من غير بيانات شخصية ومن غير حذف). دخّل سر الشات
اللي ظاهر في البرنامج تحت «ربط شات» للتأكيد إنك أحمد.</p>
${error ? `<p class="err">${esc(error)}</p>` : ""}
<form method="POST" action="/authorize">${hidden}
<input type="password" name="secret" autocomplete="current-password"
 placeholder="سر الشات" required autofocus>
<button type="submit">تفويض</button></form></div></body></html>`;
  return new Response(html, { status: error ? 401 : 200,
    headers: { "Content-Type": "text/html; charset=utf-8",
      "Cache-Control": "no-store" } });
}

async function handleAuthorize(request, env, url) {
  const params = request.method === "POST"
    ? new URLSearchParams(await request.text()) : url.searchParams;
  if (params.get("response_type") !== "code" || !params.get("redirect_uri") ||
      !params.get("code_challenge") ||
      (params.get("code_challenge_method") || "S256") !== "S256")
    return json({ error: "invalid_request",
      error_description: "response_type=code, redirect_uri and PKCE S256 required" }, 400);
  if (request.method === "GET") return authorizePage(params, null);
  if (!env.CHAT_TOKEN || params.get("secret") !== env.CHAT_TOKEN)
    return authorizePage(params, "السر غلط، جرّب تاني.");
  const code = await signToken(env, { typ: "code", cid: params.get("client_id") || "",
    ru: params.get("redirect_uri"), cc: params.get("code_challenge"),
    scope: params.get("scope") || "", exp: nowSec() + 300 });
  const target = new URL(params.get("redirect_uri"));
  target.searchParams.set("code", code);
  if (params.get("state")) target.searchParams.set("state", params.get("state"));
  return Response.redirect(target.toString(), 302);
}

async function handleToken(request, env) {
  const params = new URLSearchParams(await request.text());
  const grant = params.get("grant_type");
  if (grant === "authorization_code") {
    const payload = await verifyToken(env, params.get("code"), "code");
    if (!payload) return json({ error: "invalid_grant" }, 400);
    if (params.get("redirect_uri") && params.get("redirect_uri") !== payload.ru)
      return json({ error: "invalid_grant", error_description: "redirect_uri mismatch" }, 400);
    const verifier = params.get("code_verifier") || "";
    const digest = await crypto.subtle.digest("SHA-256",
      new TextEncoder().encode(verifier));
    if (b64url(digest) !== payload.cc)
      return json({ error: "invalid_grant", error_description: "PKCE verification failed" }, 400);
    return json(await issueTokens(env, payload.cid, payload.scope));
  }
  if (grant === "refresh_token") {
    const payload = await verifyToken(env, params.get("refresh_token"), "refresh");
    if (!payload) return json({ error: "invalid_grant" }, 400);
    return json(await issueTokens(env, payload.cid, payload.scope));
  }
  return json({ error: "unsupported_grant_type" }, 400);
}

// Mirror of the app's Spec validation so ChatGPT gets a clear error at
// create time instead of the phone silently skipping a bad spec.
const TEMPLATES = ["big-number", "list", "progress-ring", "chips", "buttons", "countdown", "chart"];
const STYLES = ["glass", "dark", "soft", "colorful", "simple"];
const SOURCES = ["static", "ahly", "prayer", "myday", "http-json", "weather", "battery", "countdown"];
const ACTIONS = ["open-app", "refresh", "open-url"];
function validateSpec(spec) {
  if (!spec || typeof spec !== "object") return "spec لازم يكون object";
  if (!spec.title || typeof spec.title !== "string") return "title لازم";
  if (!TEMPLATES.includes(spec.template))
    return "template غير مدعوم: " + spec.template + " (المسموح: " + TEMPLATES.join(", ") + ")";
  if (spec.style && !STYLES.includes(spec.style))
    return "style غير مدعوم: " + spec.style + " (المسموح: " + STYLES.join(", ") + ")";
  if (spec.source && !SOURCES.includes(spec.source))
    return "source غير مدعوم: " + spec.source + " (المسموح: " + SOURCES.join(", ") + ")";
  for (const k of ["primary", "accent"])
    if (spec[k] && !/^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$/.test(spec[k]))
      return k + " لازم لون #RRGGBB: " + spec[k];
  if (spec.id && !/^[A-Za-z0-9_-]{1,64}$/.test(spec.id)) return "id حروف وأرقام و- _ بس";
  if (spec.source === "http-json") {
    const url = spec.config && spec.config.url;
    if (!url || !String(url).startsWith("https://")) return "http-json لازم config.url https";
  }
  if (spec.source === "countdown" || spec.template === "countdown") {
    const t = spec.config && spec.config.target;
    if (!t || !/^\d{4}-\d{2}-\d{2}([T ]\d{2}:\d{2}(:\d{2})?)?$/.test(t))
      return "countdown لازم config.target بصيغة yyyy-MM-dd";
  }
  if (spec.template === "chart") {
    const pts = spec.data && spec.data.points;
    const hasPath = spec.config && spec.config.pointsPath;
    if ((!Array.isArray(pts) || pts.length < 2) && !hasPath)
      return "chart لازم data.points (رقمين على الأقل) أو config.pointsPath";
  }
  const btns = (spec.data && spec.data.buttons) || [];
  if (Array.isArray(btns)) for (const b of btns) {
    if (b.action && !ACTIONS.includes(b.action))
      return "أكشن زرار غير مسموح: " + b.action + " (المسموح: " + ACTIONS.join(", ") + ")";
    if (b.action === "open-url" && !(b.url || "").startsWith("https://"))
      return "open-url لازم https";
  }
  if (JSON.stringify(spec).length > 20000) return "الوصف كبير زيادة (حد 20KB)";
  return null;
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (req.method === "OPTIONS") return new Response(null, { headers: CORS });

    if (url.pathname === "/health" || url.pathname === "/api/health")
      return json({ ok: true, service: "izmili-widget-hub" });

    // OAuth discovery + endpoints (ChatGPT custom MCP).
    if (url.pathname === "/.well-known/oauth-authorization-server")
      return json({ issuer: url.origin,
        authorization_endpoint: url.origin + "/authorize",
        token_endpoint: url.origin + "/token",
        registration_endpoint: url.origin + "/register",
        response_types_supported: ["code"],
        grant_types_supported: ["authorization_code", "refresh_token"],
        code_challenge_methods_supported: ["S256"],
        token_endpoint_auth_methods_supported: ["none"] });
    if (url.pathname === "/.well-known/oauth-protected-resource" ||
        url.pathname === "/.well-known/oauth-protected-resource/mcp")
      return json({ resource: url.origin + "/mcp",
        authorization_servers: [url.origin],
        bearer_methods_supported: ["header"] });
    if (url.pathname === "/register" && req.method === "POST") {
      let body = {};
      try { body = await req.json(); } catch (e) {}
      return json({ client_id: crypto.randomUUID(),
        client_id_issued_at: nowSec(),
        redirect_uris: body.redirect_uris || [],
        token_endpoint_auth_method: "none",
        grant_types: ["authorization_code", "refresh_token"],
        response_types: ["code"] }, 201);
    }
    if (url.pathname === "/authorize") return handleAuthorize(req, env, url);
    if (url.pathname === "/token" && req.method === "POST")
      return handleToken(req, env);

    // Phone pulls queued specs (and clears the queue).
    if (url.pathname === "/api/queue" && req.method === "GET") {
      if (!authorized(req, env)) return json({ ok: false, error: "bad token" }, 401);
      const raw = (await env.WIDGETS.get("queue")) || "[]";
      await env.WIDGETS.put("queue", "[]");
      return json({ ok: true, specs: JSON.parse(raw) });
    }

    // MCP endpoint for ChatGPT (JSON-RPC 2.0, tools/list + tools/call).
    if (url.pathname === "/mcp" || url.pathname.startsWith("/mcp/")) {
      if (req.method === "GET")
        return new Response(null, { status: 405, headers: CORS });
      if (req.method !== "POST")
        return json({ error: "method not allowed" }, 405);
      const pathToken = url.pathname.startsWith("/mcp/") ? decodeURIComponent(url.pathname.slice(5)) : "";
      const auth = req.headers.get("authorization") || "";
      const bearer = auth.startsWith("Bearer ") ? auth.slice(7) : "";
      const ok = authorized(req, env) ||
        (env.CHAT_TOKEN && pathToken === env.CHAT_TOKEN) ||
        !!(await verifyToken(env, bearer, "access"));
      if (!ok)
        return new Response(JSON.stringify({ jsonrpc: "2.0", id: null,
          error: { code: -32001, message: "unauthorized" } }), { status: 401,
          headers: { "content-type": "application/json; charset=utf-8", ...CORS,
            "WWW-Authenticate": `Bearer resource_metadata="${url.origin}/.well-known/oauth-protected-resource"` } });
      const body = await req.json().catch(() => ({}));
      if (typeof body.method === "string" && body.method.startsWith("notifications/"))
        return new Response(null, { status: 202, headers: CORS });
      const reply = (result) => json({ jsonrpc: "2.0", id: body.id ?? null, result });
      if (body.method === "tools/list") return reply({ tools: TOOLS });
      if (body.method === "ping") return reply({});
      if (body.method === "initialize") {
        const resp = reply({ protocolVersion: body.params?.protocolVersion || "2024-11-05",
          capabilities: { tools: {} },
          serverInfo: { name: "izmili-widget", version: "1.2.0" } });
        resp.headers.set("Mcp-Session-Id", crypto.randomUUID());
        return resp;
      }
      if (body.method === "tools/call") {
        const { name, arguments: args } = body.params || {};
        if (name === "create_widget" || name === "update_widget") {
          const spec = args?.spec;
          const err = validateSpec(spec);
          if (err)
            return reply({ content: [{ type: "text", text: "الوصف اترفض: " + err }], isError: true });
          spec.sourceLabel = spec.sourceLabel || "من شات";
          let queue = JSON.parse((await env.WIDGETS.get("queue")) || "[]");
          if (spec.id) queue = queue.filter((q) => q.id !== spec.id); // newest wins
          queue.push(spec);
          await env.WIDGETS.put("queue", JSON.stringify(queue.slice(-50)));
          const known = JSON.parse((await env.WIDGETS.get("known")) || "[]");
          const entry = { id: spec.id || "(auto)", title: spec.title,
            template: spec.template, source: spec.source || "static", spec };
          const i = known.findIndex((k) => k.id === entry.id);
          if (i >= 0) known[i] = entry; else known.push(entry);
          await env.WIDGETS.put("known", JSON.stringify(known.slice(-100)));
          return reply({ content: [{ type: "text",
            text: `اتعمل ويدجت «${spec.title}» واتحط في الطابور — هيظهر في البرنامج أول ما يفتح أو يسحب من الـhub، وأحمد يضيفه للشاشة بنفسه.` }] });
        }
        if (name === "list_widgets") {
          const known = JSON.parse((await env.WIDGETS.get("known")) || "[]");
          const slim = known.map(({ id, title, template, source }) =>
            ({ id, title, template, source }));
          return reply({ content: [{ type: "text", text: JSON.stringify(slim) }] });
        }
        if (name === "get_widget") {
          const known = JSON.parse((await env.WIDGETS.get("known")) || "[]");
          const found = known.find((k) => k.id === (args && args.id));
          if (!found)
            return reply({ content: [{ type: "text",
              text: "مفيش ويدجت بالـid ده في الـhub: " + (args && args.id) }], isError: true });
          return reply({ content: [{ type: "text",
            text: JSON.stringify(found.spec || found) }] });
        }
        return reply({ content: [{ type: "text", text: "أداة غير معروفة: " + name }], isError: true });
      }
      return json({ jsonrpc: "2.0", id: body.id ?? null,
                    error: { code: -32601, message: "method not found" } });
    }

    return json({ ok: true, app: "إزميلي ويدجت hub" });
  },
};
