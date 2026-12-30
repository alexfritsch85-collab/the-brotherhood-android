-- THE BROTHERHOOD online group chat, open member invitations and private media storage.
-- Apply in Supabase SQL Editor after reviewing. No service-role key is used by the Android app.

-- Existing accounts remain members; newly-created profiles default to pending until invited.
alter table public.profiles
  add column if not exists access_status text not null default 'pending';

alter table public.profiles
  alter column access_status set default 'pending';

alter table public.profiles
  drop constraint if exists profiles_access_status_check;

alter table public.profiles
  add constraint profiles_access_status_check
  check (access_status in ('pending', 'active', 'suspended'));

update public.profiles
set access_status = 'active'
where access_status is distinct from 'active';

create or replace function public.is_active_brotherhood_member(member_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1
    from public.profiles p
    where p.id = member_id
      and p.access_status = 'active'
  );
$$;

revoke all on function public.is_active_brotherhood_member(uuid) from public;
grant execute on function public.is_active_brotherhood_member(uuid) to authenticated;

-- One shared Brotherhood room. Only active members can read or post.
create table if not exists public.brotherhood_messages (
  id uuid primary key default gen_random_uuid(),
  sender_id uuid not null references auth.users(id) on delete cascade,
  body text,
  message_type text not null default 'text'
    check (message_type in ('text', 'image', 'audio', 'video', 'file')),
  attachment_path text,
  attachment_name text,
  attachment_mime text,
  created_at timestamptz not null default now(),
  constraint brotherhood_message_has_content
    check (
      (body is not null and length(trim(body)) > 0)
      or attachment_path is not null
    )
);

create index if not exists brotherhood_messages_created_at_idx
  on public.brotherhood_messages (created_at desc);

alter table public.brotherhood_messages enable row level security;

drop policy if exists "Active brothers read chat messages" on public.brotherhood_messages;
create policy "Active brothers read chat messages"
on public.brotherhood_messages
for select to authenticated
using (public.is_active_brotherhood_member((select auth.uid())));

drop policy if exists "Active brothers send chat messages" on public.brotherhood_messages;
create policy "Active brothers send chat messages"
on public.brotherhood_messages
for insert to authenticated
with check (
  sender_id = (select auth.uid())
  and public.is_active_brotherhood_member((select auth.uid()))
);

-- Every active brother may create single-use invitations for another brother.
create table if not exists public.brotherhood_invites (
  id uuid primary key default gen_random_uuid(),
  code text not null unique,
  created_by uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default (now() + interval '7 days'),
  accepted_by uuid references auth.users(id) on delete set null,
  accepted_at timestamptz,
  constraint brotherhood_invite_code_length check (length(code) = 32),
  constraint brotherhood_invite_expiry check (expires_at > created_at)
);

create index if not exists brotherhood_invites_created_by_idx
  on public.brotherhood_invites (created_by);

alter table public.brotherhood_invites enable row level security;
-- No direct table policies: invite codes are only returned by trusted RPC functions.

create or replace function public.create_brotherhood_invite()
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  new_code text;
begin
  if auth.uid() is null
     or not public.is_active_brotherhood_member(auth.uid()) then
    raise exception 'Only active brothers can invite members';
  end if;

  new_code := replace(gen_random_uuid()::text, '-', '');
  insert into public.brotherhood_invites (code, created_by)
  values (new_code, auth.uid());

  return new_code;
end;
$$;

revoke all on function public.create_brotherhood_invite() from public;
grant execute on function public.create_brotherhood_invite() to authenticated;

create or replace function public.accept_brotherhood_invite(invite_code text)
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  invite_id uuid;
begin
  if auth.uid() is null then
    raise exception 'Sign in before accepting an invitation';
  end if;

  if not exists (
    select 1 from public.profiles p
    where p.id = auth.uid()
      and p.access_status = 'pending'
  ) then
    raise exception 'This account is not awaiting an invitation';
  end if;

  update public.brotherhood_invites
  set accepted_by = auth.uid(),
      accepted_at = now()
  where code = lower(trim(invite_code))
    and accepted_at is null
    and expires_at > now()
  returning id into invite_id;

  if invite_id is null then
    raise exception 'Invitation code is invalid, expired or already used';
  end if;

  update public.profiles
  set access_status = 'active'
  where id = auth.uid();

  return true;
end;
$$;

revoke all on function public.accept_brotherhood_invite(text) from public;
grant execute on function public.accept_brotherhood_invite(text) to authenticated;

-- Private bucket: active members can read shared chat media; each member uploads
-- only into their own UID folder. Keep file size capped at 100 MiB.
insert into storage.buckets (id, name, public, file_size_limit)
values ('brotherhood-chat', 'brotherhood-chat', false, 104857600)
on conflict (id) do update
set public = false,
    file_size_limit = excluded.file_size_limit;

drop policy if exists "Active brothers upload own chat media" on storage.objects;
create policy "Active brothers upload own chat media"
on storage.objects
for insert to authenticated
with check (
  bucket_id = 'brotherhood-chat'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and public.is_active_brotherhood_member((select auth.uid()))
);

drop policy if exists "Active brothers read chat media" on storage.objects;
create policy "Active brothers read chat media"
on storage.objects
for select to authenticated
using (
  bucket_id = 'brotherhood-chat'
  and public.is_active_brotherhood_member((select auth.uid()))
);

drop policy if exists "Brothers delete own chat media" on storage.objects;
create policy "Brothers delete own chat media"
on storage.objects
for delete to authenticated
using (
  bucket_id = 'brotherhood-chat'
  and (storage.foldername(name))[1] = (select auth.uid())::text
  and public.is_active_brotherhood_member((select auth.uid()))
);

-- Enable database change events for the chat table when the standard publication exists.
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime')
     and not exists (
       select 1 from pg_publication_tables
       where pubname = 'supabase_realtime'
         and schemaname = 'public'
         and tablename = 'brotherhood_messages'
     ) then
    alter publication supabase_realtime add table public.brotherhood_messages;
  end if;
end;
$$;
