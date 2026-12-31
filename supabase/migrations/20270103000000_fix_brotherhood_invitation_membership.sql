-- Use the Brotherhood-owned membership table. The previous invitation function
-- queried public.profiles, which is not present in every deployed project.
create table if not exists public.brotherhood_members (
  user_id uuid primary key references auth.users(id) on delete cascade,
  access_status text not null default 'pending'
    check (access_status in ('pending', 'active', 'suspended')),
  activated_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.brotherhood_members enable row level security;
revoke all on public.brotherhood_members from anon, authenticated;

create or replace function public.brotherhood_is_active_member(member_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.brotherhood_members m
    where m.user_id = member_id and m.access_status = 'active'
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
  join public.brotherhood_members m on m.user_id = u.id and m.access_status = 'active'
  where u.id <> auth.uid()
    and u.email_confirmed_at is not null
    and public.brotherhood_is_active_member(auth.uid())
  order by u.email;
$$;

revoke all on function public.brotherhood_list_members() from public, anon;
grant execute on function public.brotherhood_list_members() to authenticated;
