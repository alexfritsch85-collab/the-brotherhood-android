-- End-to-end encrypted text messages for THE BROTHERHOOD.
-- Public keys are published by each authenticated member; private keys never leave Android Keystore.
-- Existing messages remain readable as legacy plaintext. New app versions write ciphertext only.

create table if not exists public.brotherhood_device_keys (
  user_id uuid primary key references auth.users(id) on delete cascade,
  public_key text not null,
  updated_at timestamptz not null default now()
);

alter table public.brotherhood_device_keys enable row level security;

drop policy if exists "Members can read active device keys" on public.brotherhood_device_keys;
create policy "Members can read active device keys"
  on public.brotherhood_device_keys for select to authenticated
  using (
    public.brotherhood_is_active_member(auth.uid())
    and public.brotherhood_is_active_member(user_id)
  );

drop policy if exists "Members register their own device key" on public.brotherhood_device_keys;
create policy "Members register their own device key"
  on public.brotherhood_device_keys for insert to authenticated
  with check (
    user_id = auth.uid()
    and public.brotherhood_is_active_member(auth.uid())
  );

drop policy if exists "Members update their own device key" on public.brotherhood_device_keys;
create policy "Members update their own device key"
  on public.brotherhood_device_keys for update to authenticated
  using (user_id = auth.uid() and public.brotherhood_is_active_member(auth.uid()))
  with check (user_id = auth.uid() and public.brotherhood_is_active_member(auth.uid()));

grant select, insert, update on public.brotherhood_device_keys to authenticated;

alter table public.brotherhood_messages
  add column if not exists encryption_nonce text,
  add column if not exists sender_wrapped_key text,
  add column if not exists recipient_wrapped_key text;

comment on column public.brotherhood_messages.body is
  'For new E2EE messages: Base64 AES-256-GCM ciphertext. Legacy rows may contain plaintext.';
comment on column public.brotherhood_messages.encryption_nonce is
  'AES-GCM nonce for encrypted message bodies; NULL means legacy plaintext.';
