create table if not exists public.brotherhood_push_tokens (
    user_id uuid primary key references auth.users(id) on delete cascade,
    fcm_token text not null,
    updated_at timestamptz not null default now()
);

alter table public.brotherhood_push_tokens enable row level security;

drop policy if exists "Users manage their own push token" on public.brotherhood_push_tokens;
create policy "Users manage their own push token"
    on public.brotherhood_push_tokens
    for all
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

grant select, insert, update, delete on public.brotherhood_push_tokens to authenticated;
