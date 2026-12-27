-- Moseyo: keep each profile's Trakt / Simkl / MDBList sign-in on the backend,
-- so a phone that loses it (app update, reinstall) gets it back by itself.
-- Run once in the Supabase SQL Editor. Safe to run again.

create table if not exists public.tracking_credentials (
  user_id    uuid        not null default auth.uid() references auth.users (id) on delete cascade,
  profile_id integer     not null,
  provider   text        not null check (provider in ('trakt', 'simkl', 'mdblist')),
  payload    text        not null,
  updated_at timestamptz not null default now(),
  primary key (user_id, profile_id, provider)
);

alter table public.tracking_credentials enable row level security;

drop policy if exists "own tracking credentials" on public.tracking_credentials;
create policy "own tracking credentials" on public.tracking_credentials
  for all to authenticated
  using (user_id = auth.uid())
  with check (user_id = auth.uid());

create or replace function public.sync_pull_tracking_credentials(p_profile_id integer)
returns table (provider text, payload text)
language sql
security invoker
set search_path = public
as $$
  select provider, payload
  from public.tracking_credentials
  where user_id = auth.uid() and profile_id = p_profile_id;
$$;

create or replace function public.sync_push_tracking_credential(
  p_profile_id integer, p_provider text, p_payload text)
returns void
language sql
security invoker
set search_path = public
as $$
  insert into public.tracking_credentials (user_id, profile_id, provider, payload, updated_at)
  values (auth.uid(), p_profile_id, p_provider, p_payload, now())
  on conflict (user_id, profile_id, provider)
  do update set payload = excluded.payload, updated_at = now();
$$;

create or replace function public.sync_delete_tracking_credential(
  p_profile_id integer, p_provider text)
returns void
language sql
security invoker
set search_path = public
as $$
  delete from public.tracking_credentials
  where user_id = auth.uid() and profile_id = p_profile_id and provider = p_provider;
$$;

grant execute on function public.sync_pull_tracking_credentials(integer) to authenticated;
grant execute on function public.sync_push_tracking_credential(integer, text, text) to authenticated;
grant execute on function public.sync_delete_tracking_credential(integer, text) to authenticated;
