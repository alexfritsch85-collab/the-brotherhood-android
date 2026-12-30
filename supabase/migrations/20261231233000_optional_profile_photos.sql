-- Optional member profile photos for THE BROTHERHOOD.
-- Avatars are public profile images; only the owning authenticated member can upload, replace, or delete their object.

create table if not exists public.brotherhood_profiles (
  user_id uuid primary key references auth.users(id) on delete cascade,
  avatar_url text,
  updated_at timestamptz not null default now()
);

alter table public.brotherhood_profiles enable row level security;

drop policy if exists "Active members can read profiles" on public.brotherhood_profiles;
create policy "Active members can read profiles"
  on public.brotherhood_profiles for select to authenticated
  using (
    public.brotherhood_is_active_member(auth.uid())
    and public.brotherhood_is_active_member(user_id)
  );

drop policy if exists "Members insert their own profile" on public.brotherhood_profiles;
create policy "Members insert their own profile"
  on public.brotherhood_profiles for insert to authenticated
  with check (
    user_id = auth.uid()
    and public.brotherhood_is_active_member(auth.uid())
  );

drop policy if exists "Members update their own profile" on public.brotherhood_profiles;
create policy "Members update their own profile"
  on public.brotherhood_profiles for update to authenticated
  using (user_id = auth.uid() and public.brotherhood_is_active_member(auth.uid()))
  with check (user_id = auth.uid() and public.brotherhood_is_active_member(auth.uid()));

grant select, insert, update on public.brotherhood_profiles to authenticated;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('brotherhood-avatars', 'brotherhood-avatars', true, 5242880, array['image/jpeg','image/png','image/webp'])
on conflict (id) do update
set public = true, file_size_limit = 5242880, allowed_mime_types = array['image/jpeg','image/png','image/webp'];

drop policy if exists "Active members can upload own avatar" on storage.objects;
create policy "Active members can upload own avatar"
  on storage.objects for insert to authenticated
  with check (
    bucket_id = 'brotherhood-avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
    and public.brotherhood_is_active_member(auth.uid())
  );

drop policy if exists "Active members can update own avatar" on storage.objects;
create policy "Active members can update own avatar"
  on storage.objects for update to authenticated
  using (
    bucket_id = 'brotherhood-avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
    and public.brotherhood_is_active_member(auth.uid())
  )
  with check (
    bucket_id = 'brotherhood-avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
    and public.brotherhood_is_active_member(auth.uid())
  );

drop policy if exists "Active members can delete own avatar" on storage.objects;
create policy "Active members can delete own avatar"
  on storage.objects for delete to authenticated
  using (
    bucket_id = 'brotherhood-avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
    and public.brotherhood_is_active_member(auth.uid())
  );

drop policy if exists "Public can view Brotherhood avatars" on storage.objects;
create policy "Public can view Brotherhood avatars"
  on storage.objects for select to public
  using (bucket_id = 'brotherhood-avatars');
