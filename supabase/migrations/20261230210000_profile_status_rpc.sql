-- Let a signed-in user read only their own Brotherhood access status.
-- Needed because pending members are intentionally excluded from profiles SELECT RLS.

create or replace function public.get_brotherhood_access_status()
returns text
language sql
stable
security definer
set search_path = ''
as $$
  select p.access_status
  from public.profiles p
  where p.id = auth.uid()
  limit 1;
$$;

revoke all on function public.get_brotherhood_access_status() from public;
grant execute on function public.get_brotherhood_access_status() to authenticated;
