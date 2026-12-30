-- Invite-only onboarding for THE BROTHERHOOD.
-- The invitation Edge Function uses the service-role key; it is never shipped in the Android app.

alter table public.profiles
  add column if not exists access_status text not null default 'pending';

do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conname = 'profiles_access_status_check'
      and conrelid = 'public.profiles'::regclass
  ) then
    alter table public.profiles
      add constraint profiles_access_status_check
      check (access_status in ('pending', 'active', 'suspended'));
  end if;
end $$;

create table if not exists public.invitations (
  id uuid primary key default gen_random_uuid(),
  email text not null default 'anyone',
  token_hash text not null unique,
  created_by uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  used_at timestamptz,
  accepted_user_id uuid references auth.users(id) on delete set null,
  constraint invitations_email_lowercase check (email = lower(email)),
  constraint invitations_expiry_after_creation check (expires_at > created_at)
);

create index if not exists invitations_expiry_idx
  on public.invitations (expires_at)
  where used_at is null;

alter table public.invitations enable row level security;
revoke all on public.invitations from anon, authenticated;

create or replace function public.brotherhood_is_active_member(member_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.profiles p
    where p.id = member_id and p.access_status = 'active'
  );
$$;

revoke all on function public.brotherhood_is_active_member(uuid) from public, anon;
grant execute on function public.brotherhood_is_active_member(uuid) to authenticated;

create or replace function public.brotherhood_list_members()
returns table (user_id uuid, email text)
language sql
security definer
set search_path = ''
as $$
  select u.id, u.email::text
  from auth.users u
  join public.profiles p on p.id = u.id and p.access_status = 'active'
  where u.id <> auth.uid()
    and u.email_confirmed_at is not null
    and public.brotherhood_is_active_member(auth.uid())
  order by u.email;
$$;

create or replace function public.brotherhood_get_or_create_dm(other_user uuid)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
  low_id uuid;
  high_id uuid;
  conversation uuid;
begin
  if me is null then raise exception 'Authentication required'; end if;
  if other_user is null or other_user = me then raise exception 'Choose another member'; end if;
  if not public.brotherhood_is_active_member(me)
     or not public.brotherhood_is_active_member(other_user) then
    raise exception 'Both users must be active invited members';
  end if;
  if not exists (
    select 1 from auth.users u
    where u.id = other_user and u.email_confirmed_at is not null
  ) then
    raise exception 'Member not found';
  end if;
  low_id := least(me, other_user);
  high_id := greatest(me, other_user);
  insert into public.brotherhood_conversations(user_a, user_b)
  values (low_id, high_id)
  on conflict (user_a, user_b) do nothing;
  select c.id into conversation
  from public.brotherhood_conversations c
  where c.user_a = low_id and c.user_b = high_id;
  return conversation;
end;
$$;

revoke all on function public.brotherhood_list_members() from public, anon;
revoke all on function public.brotherhood_get_or_create_dm(uuid) from public, anon;
grant execute on function public.brotherhood_list_members() to authenticated;
grant execute on function public.brotherhood_get_or_create_dm(uuid) to authenticated;

drop policy if exists "members can read their conversations" on public.brotherhood_conversations;
create policy "members can read their conversations"
  on public.brotherhood_conversations for select to authenticated
  using (
    public.brotherhood_is_active_member(auth.uid())
    and (auth.uid() = user_a or auth.uid() = user_b)
  );

drop policy if exists "members can read conversation messages" on public.brotherhood_messages;
create policy "members can read conversation messages"
  on public.brotherhood_messages for select to authenticated
  using (
    conversation_id is not null
    and public.brotherhood_is_active_member(auth.uid())
    and exists (
      select 1 from public.brotherhood_conversations c
      where c.id = conversation_id and auth.uid() in (c.user_a, c.user_b)
    )
  );

drop policy if exists "members can send as themselves" on public.brotherhood_messages;
create policy "members can send as themselves"
  on public.brotherhood_messages for insert to authenticated
  with check (
    sender_id = auth.uid()
    and conversation_id is not null
    and public.brotherhood_is_active_member(auth.uid())
    and exists (
      select 1 from public.brotherhood_conversations c
      where c.id = conversation_id and auth.uid() in (c.user_a, c.user_b)
    )
  );
