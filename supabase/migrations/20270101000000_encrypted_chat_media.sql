-- Encrypted attachments: storage contains AES-256-GCM ciphertext only.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('brotherhood-encrypted-media', 'brotherhood-encrypted-media', false, 26214400,
        array['application/octet-stream'])
on conflict (id) do update set public = false, file_size_limit = 26214400,
  allowed_mime_types = array['application/octet-stream'];

create table if not exists public.brotherhood_media (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.brotherhood_conversations(id) on delete cascade,
  sender_id uuid not null references auth.users(id) on delete cascade,
  object_path text not null unique,
  media_kind text not null check (media_kind in ('image','audio')),
  original_mime text not null,
  original_name text not null,
  encryption_nonce text not null,
  sender_wrapped_key text not null,
  recipient_wrapped_key text not null,
  created_at timestamptz not null default now()
);
create index if not exists brotherhood_media_conversation_created
  on public.brotherhood_media(conversation_id, created_at);

alter table public.brotherhood_media enable row level security;
drop policy if exists "conversation members read media metadata" on public.brotherhood_media;
create policy "conversation members read media metadata" on public.brotherhood_media
for select to authenticated using (
  exists (select 1 from public.brotherhood_conversations c
    where c.id = conversation_id and auth.uid() in (c.user_a,c.user_b))
);
drop policy if exists "conversation members insert own media metadata" on public.brotherhood_media;
create policy "conversation members insert own media metadata" on public.brotherhood_media
for insert to authenticated with check (
  sender_id = auth.uid() and
  exists (select 1 from public.brotherhood_conversations c
    where c.id = conversation_id and auth.uid() in (c.user_a,c.user_b))
);
grant select, insert on public.brotherhood_media to authenticated;

drop policy if exists "conversation members read encrypted media objects" on storage.objects;
create policy "conversation members read encrypted media objects" on storage.objects
for select to authenticated using (
  bucket_id = 'brotherhood-encrypted-media' and exists (
    select 1 from public.brotherhood_media m
    join public.brotherhood_conversations c on c.id = m.conversation_id
    where m.object_path = name and auth.uid() in (c.user_a,c.user_b)
  )
);
drop policy if exists "conversation members upload encrypted media objects" on storage.objects;
create policy "conversation members upload encrypted media objects" on storage.objects
for insert to authenticated with check (
  bucket_id = 'brotherhood-encrypted-media' and
  (storage.foldername(name))[1] = auth.uid()::text
);
