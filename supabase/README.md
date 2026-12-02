# Dreamscape: Lucid Dreaming - community backend (Supabase)

Accounts, weekly leaderboards and a shared daily challenge. Everything is optional:
the app hides all community features unless the `SUPABASE_URL` and `SUPABASE_KEY`
repository secrets are set (they are inserted at build time by
`.github/scripts/inject_supabase.py`, which also refuses a secret/service_role key).

## One-time setup (works fine from a phone browser)
1. Create a free project at supabase.com (name it anything, pick the closest region).
2. Open **SQL Editor > New query**, paste all of `schema.sql`, tap **Run**.
   Running it again later is safe.
3. Open **Authentication > Sign In / Providers > Email** and turn **off "Confirm email"**
   (the free plan's built-in email sending is heavily rate-limited; with confirmation on,
   sign-ups will fail after a few emails an hour).
4. Open **Project Settings > API** and copy the **Project URL** and the **public key**
   (`sb_publishable_...` or the legacy `anon` key).
5. In GitHub open the repo > **Settings > Secrets and variables > Actions > New repository secret**
   and add two secrets: `SUPABASE_URL` (the project URL) and `SUPABASE_KEY` (the public key).
   The build inserts them into the app, so they are never stored in the source code.
   If they are missing, the app is built with all community features hidden.

**Never use or share the `service_role` / secret key.** The public key is meant to be
embedded in apps; the database rules in `schema.sql` are what protect your data.

## What is stored
Username, XP, weekly XP/lucid baselines, streak, lucid/dream/check counts and challenge
completions. Dream text is never sent. Accounts can delete everything from inside the app.

## Notes
- The app talks to Supabase through a native bridge limited to `https://*.supabase.co`.
- Anti-cheat is deliberately simple (growth caps, streak limited to account age).
- Reports are stored in the `reports` table; review them in the Table Editor.
- Unverified on a live project: deleting from `auth.users` inside `delete_my_account()`.
