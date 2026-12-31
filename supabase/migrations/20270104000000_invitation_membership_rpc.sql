-- Safely check the caller's Brotherhood membership and bootstrap the
-- first active member if the membership table is still empty.
create or replace function public.brotherhood_prepare_invitation_creator()
returns boolean
language plpgsql
security definer
set search_path = ''
as $$
declare
  caller_id uuid := auth.uid();
begin
  if caller_id is null then
    raise exception 'Authentication required';
  end if;

  if exists (
    select 1
    from public.brotherhood_members
    where access_status = 'active'
  ) then
    return exists (
      select 1
      from public.brotherhood_members
      where user_id = caller_id
        and access_status = 'active'
    );
  end if;

  insert into public.brotherhood_members (
    user_id, access_status, activated_at, updated_at
  )
  values (caller_id, 'active', now(), now())
  on conflict (user_id) do update
    set access_status = 'active',
        activated_at = coalesce(public.brotherhood_members.activated_at, now()),
        updated_at = now();

  return true;
end;
$$;

revoke all on function public.brotherhood_prepare_invitation_creator() from public, anon;
grant execute on function public.brotherhood_prepare_invitation_creator() to authenticated;
