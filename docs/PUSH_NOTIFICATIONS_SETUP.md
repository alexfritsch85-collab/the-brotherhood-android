# Push notifications setup (THE BROTHERHOOD)

The Android client and Edge Function source are in this branch. Push delivery is not active until the database migration, Edge Function secrets, and Database Webhook below are configured.

## 1. Apply the database migration

In Supabase Dashboard → SQL Editor, run the complete contents of:
`supabase/migrations/20270102000000_brotherhood_push_tokens.sql`

This stores one current FCM registration token per authenticated user. RLS restricts access to the token owner.

## 2. Create Firebase service-account credentials

In Firebase Console for project `the-brotherhood-c4e70`:
Project settings → Service accounts → Generate new private key.

Download the JSON key. **Do not commit it to GitHub or send it in chat.** Keep it private on your computer. The Edge Function uses it only on the server to obtain an OAuth access token for Firebase Cloud Messaging HTTP v1.

## 3. Deploy the Edge Function

Install and authenticate the Supabase CLI, then run from the repository root:

```bash
supabase login
supabase functions deploy send-brotherhood-push --project-ref xvlbauusqnvvtnprfcdn --no-verify-jwt
```

The function intentionally disables Supabase JWT verification because it is called by a Database Webhook. It independently checks a long random shared secret in the `x-brotherhood-webhook-secret` header.

Generate a random secret locally (do not reuse a password):

```bash
openssl rand -hex 32
```

Set the Edge Function secrets. Replace the placeholders locally; keep the service-account JSON in a file and pass its contents as the value. Do not paste either secret into GitHub or chat.

```bash
supabase secrets set --project-ref xvlbauusqnvvtnprfcdn BROTHERHOOD_WEBHOOK_SECRET='YOUR_RANDOM_64_HEX_SECRET' FIREBASE_SERVICE_ACCOUNT_JSON='PASTE_THE_COMPLETE_SERVICE_ACCOUNT_JSON_HERE'
```

The service-account JSON must contain `project_id`, `client_email`, and `private_key`. The project ID must be `the-brotherhood-c4e70`. Ensure the service account has permission to send Firebase Cloud Messaging messages and that the Firebase Cloud Messaging API is enabled for the project.

## 4. Create a Supabase Database Webhook

Supabase Dashboard → Database → Webhooks → Create a new webhook:

- Name: `brotherhood-message-push`
- Table: `public.brotherhood_messages`
- Events: INSERT only
- Type: Supabase Edge Function / HTTP request
- URL: `https://xvlbauusqnvvtnprfcdn.supabase.co/functions/v1/send-brotherhood-push`
- Method: POST
- Header: `x-brotherhood-webhook-secret: YOUR_RANDOM_64_HEX_SECRET` (same value set above)
- Content-Type: `application/json`

Save and enable the webhook. The function resolves the recipient from the conversation and sends a generic notification only. It never includes message plaintext or ciphertext in the push payload, preserving the E2E chat privacy.

## 5. Build and test

Install a new build on both phones, open the app and allow notifications. Each signed-in phone registers its FCM token. Send a new message from one account while the other app is in the background, then test with the app fully closed.

Android 13+ requires notification permission. Battery restrictions or device vendor settings can delay delivery. The app must have been opened at least once after installation to register its token.
