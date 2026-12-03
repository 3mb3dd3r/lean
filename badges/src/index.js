// Lean badge service: tells Lean clients which of the players they can see are also on Lean.
//
// POST /v1/auth {name, serverId}
//   The client has just called Mojang's session "join" with a random serverId, the same check
//   every Minecraft server does at login. We ask Mojang whether that account joined with that id;
//   if so, the name is proven and we hand back a signed token. The game's access token never
//   reaches us.
// POST /v1/sync {token, hidden, names[]}
//   Marks the caller online (unless hidden) and answers which of `names` are online with Lean.
//
// Who is online lives in memory in one Durable Object. Nothing is stored: if the object restarts,
// every client fills it again on its next sync.

import { DurableObject } from "cloudflare:workers";

const MOJANG = "https://sessionserver.mojang.com/session/minecraft/hasJoined";
const NAME = /^[A-Za-z0-9_]{1,16}$/;
const SERVER_ID = /^[0-9a-f]{1,40}$/;
const TOKEN_SECONDS = 24 * 3600;
const ONLINE_MS = 90 * 1000; // clients sync every 30 s; three misses and the badge goes
const SYNC_SECONDS = 30;     // sent to clients, so the interval can change without a client update
const MAX_NAMES = 250;

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (request.method !== "POST") {
      return reply({ error: "POST only" }, 405);
    }
    let body;
    try {
      body = await request.json();
    } catch {
      return reply({ error: "bad json" }, 400);
    }
    if (path === "/v1/auth") return auth(body, env);
    if (path === "/v1/sync") return sync(body, env);
    return reply({ error: "not found" }, 404);
  },
};

async function auth(body, env) {
  const name = body && body.name;
  const serverId = body && body.serverId;
  if (typeof name !== "string" || !NAME.test(name) || typeof serverId !== "string" || !SERVER_ID.test(serverId)) {
    return reply({ error: "bad request" }, 400);
  }
  let proven = null;
  if (env.DEV_TRUST_NAMES === "1") {
    proven = name; // local `wrangler dev --var DEV_TRUST_NAMES:1` only; never set in production
  } else {
    const url = `${MOJANG}?username=${encodeURIComponent(name)}&serverId=${serverId}`;
    const res = await fetch(url);
    if (res.status === 200) {
      const profile = await res.json();
      if (profile && typeof profile.name === "string" && NAME.test(profile.name)) {
        proven = profile.name;
      }
    }
  }
  if (!proven) {
    return reply({ error: "not verified" }, 403);
  }
  const expires = Math.floor(Date.now() / 1000) + TOKEN_SECONDS;
  return reply({ token: await sign(env, `${proven}|${expires}`), name: proven, expires });
}

async function sync(body, env) {
  const self = body && typeof body.token === "string" ? await verify(env, body.token) : null;
  if (!self) {
    return reply({ error: "bad token" }, 401);
  }
  const names = [];
  if (Array.isArray(body.names)) {
    for (const n of body.names) {
      if (names.length >= MAX_NAMES) break;
      if (typeof n === "string" && NAME.test(n)) names.push(n);
    }
  }
  const stub = env.PRESENCE.get(env.PRESENCE.idFromName("global"));
  const online = await stub.sync(self, body.hidden === true, names);
  return reply({ online, next: SYNC_SECONDS });
}

export class Presence extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.seen = new Map(); // lower-case name -> last sync (ms)
    this.pruned = 0;
  }

  sync(self, hidden, names) {
    const now = Date.now();
    const key = self.toLowerCase();
    if (hidden) {
      this.seen.delete(key);
    } else {
      this.seen.set(key, now);
    }
    if (now - this.pruned > 60 * 1000) {
      for (const [k, t] of this.seen) {
        if (now - t > ONLINE_MS) this.seen.delete(k);
      }
      this.pruned = now;
    }
    const online = [];
    for (const n of names) {
      const t = this.seen.get(n.toLowerCase());
      if (t !== undefined && now - t <= ONLINE_MS) online.push(n); // as the client spelled it
    }
    return online;
  }
}

// ---- tokens: "<name>|<expires>.<hmac>", both parts base64url ---------------------------------

async function key(env) {
  if (!env.TOKEN_SECRET) throw new Error("TOKEN_SECRET is not set");
  return crypto.subtle.importKey("raw", new TextEncoder().encode(env.TOKEN_SECRET),
    { name: "HMAC", hash: "SHA-256" }, false, ["sign", "verify"]);
}

async function sign(env, payload) {
  const data = new TextEncoder().encode(payload);
  const mac = await crypto.subtle.sign("HMAC", await key(env), data);
  return `${b64(data)}.${b64(new Uint8Array(mac))}`;
}

/** The name in a valid, unexpired token, or null. */
async function verify(env, token) {
  const dot = token.indexOf(".");
  if (dot < 0 || token.length > 200) return null;
  let data, mac;
  try {
    data = unb64(token.slice(0, dot));
    mac = unb64(token.slice(dot + 1));
  } catch {
    return null;
  }
  if (!(await crypto.subtle.verify("HMAC", await key(env), mac, data))) return null;
  const [name, expires] = new TextDecoder().decode(data).split("|");
  if (!NAME.test(name) || !(Number(expires) > Date.now() / 1000)) return null;
  return name;
}

function b64(bytes) {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function unb64(s) {
  const bin = atob(s.replace(/-/g, "+").replace(/_/g, "/"));
  return Uint8Array.from(bin, (c) => c.charCodeAt(0));
}

function reply(obj, status = 200) {
  return new Response(JSON.stringify(obj), { status, headers: { "content-type": "application/json" } });
}
