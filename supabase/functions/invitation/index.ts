import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json" },
  });

const codeAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

function makeCode(): string {
  const bytes = new Uint8Array(10);
  crypto.getRandomValues(bytes);
  const raw = Array.from(bytes, (b) => codeAlphabet[b % codeAlphabet.length]).join("");
  return `BRO-${raw.slice(0, 5)}-${raw.slice(5)}`;
}

async function hashCode(code: string): Promise<string> {
  const data = new TextEncoder().encode(code.trim().toUpperCase());
  const digest = await crypto.subtle.digest("SHA-256", data);
  return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, "0")).join("");
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);

  const url = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anonKey || !serviceKey) return json({ error: "Server configuration missing" }, 500);

  const authHeader = req.headers.get("Authorization");
  if (!authHeader?.startsWith("Bearer ")) return json({ error: "Anmeldung erforderlich" }, 401);

  const userClient = createClient(url, anonKey, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: userData, error: userError } = await userClient.auth.getUser();
  const user = userData.user;
  if (userError || !user) return json({ error: "Ungültige Sitzung" }, 401);

  const admin = createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  let payload: { action?: string; code?: string };
  try {
    payload = await req.json();
  } catch {
    return json({ error: "Ungültige Anfrage" }, 400);
  }

  if (payload.action === "create") {
    const { count, error: countError } = await admin
      .from("profiles")
      .select("id", { count: "exact", head: true })
      .eq("access_status", "active");
    if (countError) return json({ error: "Mitgliederstatus konnte nicht geprüft werden" }, 500);

    // Bootstrap: the first authenticated account may create the first invitation.
    // Once a member is active, only active members may create further invitations.
    if ((count ?? 0) > 0) {
      const { data: profile, error: profileError } = await admin
        .from("profiles")
        .select("access_status")
        .eq("id", user.id)
        .maybeSingle();
      if (profileError || profile?.access_status !== "active") {
        return json({ error: "Nur aktive Mitglieder dürfen Einladungen erstellen" }, 403);
      }
    } else {
      // Bootstrap the first signed-in account as the founding member.
      const { error: activateFounderError } = await admin
        .from("profiles")
        .update({ access_status: "active" })
        .eq("id", user.id);
      if (activateFounderError) {
        return json({ error: "Gründerkonto konnte nicht aktiviert werden. Bitte Profilanlage prüfen." }, 409);
      }
    }

    const code = makeCode();
    const tokenHash = await hashCode(code);
    const expiresAt = new Date(Date.now() + 24 * 60 * 60 * 1000).toISOString();
    const { error } = await admin.from("invitations").insert({
      email: "anyone",
      token_hash: tokenHash,
      created_by: user.id,
      expires_at: expiresAt,
    });
    if (error) return json({ error: "Einladung konnte nicht erstellt werden" }, 500);
    return json({ code, expires_at: expiresAt });
  }

  if (payload.action === "redeem") {
    const code = (payload.code ?? "").trim().toUpperCase();
    if (!/^BRO-[A-HJ-NP-Z2-9]{5}-[A-HJ-NP-Z2-9]{5}$/.test(code)) {
      return json({ error: "Einladungscode ist ungültig oder abgelaufen" }, 400);
    }
    const tokenHash = await hashCode(code);
    const now = new Date().toISOString();

    const { data: invitation, error: findError } = await admin
      .from("invitations")
      .select("id")
      .eq("token_hash", tokenHash)
      .is("used_at", null)
      .gt("expires_at", now)
      .maybeSingle();
    if (findError || !invitation) return json({ error: "Einladungscode ist ungültig, abgelaufen oder bereits benutzt" }, 400);

    const { data: profile, error: profileReadError } = await admin
      .from("profiles")
      .select("id")
      .eq("id", user.id)
      .maybeSingle();
    if (profileReadError || !profile) {
      return json({ error: "Dein Profil ist noch nicht angelegt. Bitte bestätige zuerst deine E-Mail und melde dich erneut an." }, 409);
    }

    // Conditional update makes redemption one-time even if two devices submit together.
    const { data: consumed, error: consumeError } = await admin
      .from("invitations")
      .update({ used_at: now, accepted_user_id: user.id })
      .eq("id", invitation.id)
      .is("used_at", null)
      .gt("expires_at", now)
      .select("id")
      .maybeSingle();
    if (consumeError || !consumed) return json({ error: "Einladungscode wurde bereits verwendet oder ist abgelaufen" }, 409);

    const { error: activateError } = await admin
      .from("profiles")
      .update({ access_status: "active" })
      .eq("id", user.id);
    if (activateError) return json({ error: "Einladung eingelöst, aber Profilaktivierung fehlgeschlagen. Bitte Support kontaktieren." }, 500);

    return json({ success: true });
  }

  return json({ error: "Unbekannte Aktion" }, 400);
});
