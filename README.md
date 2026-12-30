# THE BROTHERHOOD — Android

## Build a debug APK

The repository includes a GitHub Actions workflow that builds the Android debug APK on every push to `main`.

1. Open the **Actions** tab in GitHub.
2. Select **Android debug build**.
3. Open the latest successful run.
4. Download the `the-brotherhood-debug` artifact ZIP and extract the APK.

The launcher icon uses the black-and-gold Brotherhood crown emblem.

## Invite-only onboarding

The Android app's invitation flow uses the Supabase Edge Function in
`supabase/functions/invitation/index.ts`.

Before testing invitations:

1. Run `supabase/migrations/20261230200000_invite_only_onboarding.sql` in the Supabase SQL Editor.
2. Deploy the Edge Function named `invitation` from the source file above. With the Supabase CLI, run `supabase functions deploy invitation` after linking this project.
3. Keep the Supabase service-role key only in the Edge Function environment. Never add it to Android BuildConfig or the app.
4. Sign in with the founding account and generate the first invitation. The first signed-in account is activated as the founding member when no active member exists.

Codes are random, hashed before storage, expire after 24 hours, and can be redeemed once by any authenticated account that presents the code. A new account may need to confirm its email before signing in to redeem its pending code.
