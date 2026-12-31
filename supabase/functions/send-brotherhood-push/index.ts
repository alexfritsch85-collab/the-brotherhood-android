import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

type MessageRow = {
  id: string;
  sender_id: string;
  conversation_id: string;
};

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json" },
  });

function base64Url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function pemToBytes(pem: string): Uint8Array {
  const clean = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const binary = atob(clean);
  return Uint8Array.from(binary, (c) => c.charCodeAt(0));
}

async function getGoogleAccessToken(serviceAccount: {
  client_email: string;
  private_key: string;
  token_uri?: string;
}): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = base64Url(new TextEncoder().encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
  const claims = base64Url(new TextEncoder().encode(JSON.stringify({
    iss: serviceAccount.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: serviceAccount.token_uri ?? "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  })));
  const unsigned = header + "." + claims;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToBytes(serviceAccount.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = new Uint8Array(await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned),
  ));
  const assertion = unsigned + "." + base64Url(signature);
  const response = await fetch(serviceAccount.token_uri ?? "https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  const result = await response.json();
  if (!response.ok || !result.access_token) throw new Error("Google OAuth token request failed");
  return result.access_token as string;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "POST required" }, 405);
  const webhookSecret = Deno.env.get("BROTHERHOOD_WEBHOOK_SECRET");
  if (!webhookSecret || req.headers.get("x-brotherhood-webhook-secret") !== webhookSecret) {
    return json({ error: "Unauthorized" }, 401);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const serviceAccountRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!supabaseUrl || !serviceRoleKey || !serviceAccountRaw) {
    return json({ error: "Push server configuration missing" }, 500);
  }

  let payload: { type?: string; record?: MessageRow };
  try { payload = await req.json(); } catch { return json({ error: "Invalid JSON" }, 400); }
  const message = payload.record;
  if (payload.type !== "INSERT" || !message?.id || !message.sender_id || !message.conversation_id) {
    return json({ skipped: true, reason: "Not a message insert" });
  }

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: conversation, error: conversationError } = await admin
    .from("brotherhood_conversations")
    .select("user_a,user_b")
    .eq("id", message.conversation_id)
    .maybeSingle();
  if (conversationError || !conversation) return json({ error: "Conversation not found" }, 404);

  const recipientId = conversation.user_a === message.sender_id
    ? conversation.user_b
    : conversation.user_a;
  const { data: tokenRow, error: tokenError } = await admin
    .from("brotherhood_push_tokens")
    .select("fcm_token")
    .eq("user_id", recipientId)
    .maybeSingle();
  if (tokenError) return json({ error: "Push token lookup failed" }, 500);
  if (!tokenRow?.fcm_token) return json({ sent: false, reason: "Recipient has no registered device" });

  let serviceAccount: { client_email: string; private_key: string; project_id: string; token_uri?: string };
  try { serviceAccount = JSON.parse(serviceAccountRaw); }
  catch { return json({ error: "Firebase service account secret is invalid JSON" }, 500); }

  const accessToken = await getGoogleAccessToken(serviceAccount);
  const fcmResponse = await fetch(
    `https://fcm.googleapis.com/v1/projects/${serviceAccount.project_id}/messages:send`,
    {
      method: "POST",
      headers: {
        authorization: `Bearer ${accessToken}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({
        message: {
          token: tokenRow.fcm_token,
          data: {
            title: "THE BROTHERHOOD",
            body: "Du hast eine neue Nachricht.",
          },
          android: { priority: "HIGH", ttl: "86400s" },
        },
      }),
    },
  );
  const result = await fcmResponse.json().catch(() => ({}));
  if (!fcmResponse.ok) return json({ error: "FCM send failed", details: result }, 502);
  return json({ sent: true });
});
