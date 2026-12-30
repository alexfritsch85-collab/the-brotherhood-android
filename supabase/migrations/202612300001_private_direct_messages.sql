-- THE BROTHERHOOD: additive private one-to-one chat foundation.
-- Safe for the existing brotherhood_messages table: legacy rows and attachment columns are retained.

create extension if not exists pgcrypto;

create table if not exists public.brotherhood_conversations (
  id uuid primary key default gen_random_uuid(),
  user_a uuid not null references auth.users(id) on delete cascade,
  user_b uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  constraint brotherhood_distinct_members check (user_a <> user_b),
  constraint brotherhood_canonical_pair check (user_a < user_b),
  constraint brotherhood_unique_pair unique (user_a, user_b)
);

-- Keep the existing message table and all its legacy columns/data.
-- Old messages remain unassigned (conversation_id NULL); new DM messages get a conversation ID.
alter table public.brotherhood_messages
  add column if not exists conversation_id uuid;

alter table public.brotherhood_messages
  add column if not exists created_at timestamptz not null default now();

do $$
begin
  if not exists (
    select 1
    from pg_constraint
    where conname = 'brotherhood_messages_conversation_id_fkey'
      and conrelid = 'public.brotherhood_messages'::regclass
  ) then
    alter table public.brotherhood_messages
      add constraint brotherhood_messages_conversation_id_fkey
      foreign key (conversation_id)
      references public.brotherhood_conversations(id)
      on delete cascade;
  end if;
end $$;

create index if not exists brotherhood_messages_conversation_created
  on public.brotherhood_messages (conversation_id, created_at)
  where conversation_id is not null;

alter table public.brotherhood_conversations enable row level security;
alter table public.brotherhood_messages enable row level security;

drop policy if exists "members can read their conversations" on public.brotherhood_conversations;
create policy "members can read their conversations"
  on public.brotherhood_conversations for select to authenticated
  using (auth.uid() = user_a or auth.uid() = user_b);

drop policy if exists "members can read conversation messages" on public.brotherhood_messages;
create policy "members can read conversation messages"
  on public.brotherhood_messages for select to authenticated
  using (
    conversation_id is not null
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
    and exists (
      select 1 from public.brotherhood_conversations c
      where c.id = conversation_id and auth.uid() in (c.user_a, c.user_b)
    )
  );

create or replace function public.brotherhood_list_members()
returns table (user_id uuid, email text)
language sql
security definer
set search_path = ''
as $$
  select u.id, u.email::text
  from auth.users u
  where u.id <> auth.uid()
    and u.email_confirmed_at is not null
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

grant select on public.brotherhood_conversations to authenticated;
grant select, insert on public.brotherhood_messages to authenticated;
