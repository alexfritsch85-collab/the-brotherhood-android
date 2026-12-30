-- THE BROTHERHOOD: invite-only membership foundation
-- Apply only after reviewing in the Supabase SQL editor.
-- Invitations are created/validated by a trusted Edge Function using the service-role key.
-- Never expose the service-role key in the Android app.

alter table public.profiles
  add column if not exists access_status text not null default 'pending'
  check (access_status in ('pending', 'active', 'suspended'));

create table if not exists public.invitations (
  id uuid primary key default gen_random_uuid(),
  email text not null,
  token_hash text not null unique,
  created_by uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  used_at timestamptz,
  accepted_user_id uuid references auth.users(id) on delete set null,
  constraint invitations_email_lowercase check (email = lower(email)),
  constraint invitations_expiry_after_creation check (expires_at > created_at)
);

create index if not exists invitations_email_idx on public.invitations (email);
alter table public.invitations enable row level security;

-- A SECURITY DEFINER helper avoids recursive profiles RLS policy evaluation.
create or replace function public.is_active_brotherhood_member(member_id uuid)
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

revoke all on function public.is_active_brotherhood_member(uuid) from public;
grant execute on function public.is_active_brotherhood_member(uuid) to authenticated;

-- Invitation records have no client policies: trusted server code only.
drop policy if exists "Profiles readable by authenticated" on public.profiles;
create policy "Active members read active profiles"
on public.profiles for select to authenticated
using (
  access_status = 'active'
  and public.is_active_brotherhood_member((select auth.uid()))
);

drop policy if exists "Users update own profile" on public.profiles;
drop policy if exists "Users update own profile fields" on public.profiles;
create policy "Users update own active profile"
on public.profiles for update to authenticated
using (id = (select auth.uid()) and access_status = 'active')
with check (id = (select auth.uid()) and access_status = 'active');

drop policy if exists "Members read conversations" on public.conversations;
drop policy if exists "Active members read conversations" on public.conversations;
create policy "Active members read conversations"
on public.conversations for select to authenticated
using (
  public.is_active_brotherhood_member((select auth.uid()))
  and exists (
    select 1 from public.conversation_members cm
    where cm.conversation_id = conversations.id
      and cm.user_id = (select auth.uid())
  )
);

drop policy if exists "Members read membership" on public.conversation_members;
drop policy if exists "Active members read own membership" on public.conversation_members;
create policy "Active members read own membership"
on public.conversation_members for select to authenticated
using (
  user_id = (select auth.uid())
  and public.is_active_brotherhood_member((select auth.uid()))
);

drop policy if exists "Members read messages" on public.messages;
drop policy if exists "Active members read messages" on public.messages;
create policy "Active members read messages"
on public.messages for select to authenticated
using (
  public.is_active_brotherhood_member((select auth.uid()))
  and exists (
    select 1 from public.conversation_members cm
    where cm.conversation_id = messages.conversation_id
      and cm.user_id = (select auth.uid())
  )
);

drop policy if exists "Members send messages" on public.messages;
drop policy if exists "Active members send messages" on public.messages;
create policy "Active members send messages"
on public.messages for insert to authenticated
with check (
  sender_id = (select auth.uid())
  and public.is_active_brotherhood_member((select auth.uid()))
  and exists (
    select 1 from public.conversation_members cm
    where cm.conversation_id = messages.conversation_id
      and cm.user_id = (select auth.uid())
  )
);

-- Only already accepted members can create direct conversations.
create or replace function public.create_direct_conversation(other_user uuid)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  new_conversation uuid;
begin
  if auth.uid() is null or other_user is null or other_user = auth.uid() then
    raise exception 'Invalid users';
  end if;

  if not public.is_active_brotherhood_member(auth.uid())
     or not public.is_active_brotherhood_member(other_user) then
    raise exception 'Both users must be active members';
  end if;

  insert into public.conversations default values returning id into new_conversation;
  insert into public.conversation_members (conversation_id, user_id)
  values (new_conversation, auth.uid()), (new_conversation, other_user);
  return new_conversation;
end;
$$;

revoke all on function public.create_direct_conversation(uuid) from public;
grant execute on function public.create_direct_conversation(uuid) to authenticated;
