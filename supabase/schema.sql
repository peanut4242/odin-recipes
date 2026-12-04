-- =====================================================================
-- Dreamscape: Lucid Dreaming - community backend for Supabase (accounts, leaderboards,
-- daily challenges).  Paste this whole file into
--   Supabase dashboard > SQL Editor > New query > Run.
-- It is safe to run again later (it only creates or replaces things).
--
-- Privacy: only a username and a few numbers are stored. Dream text is
-- NEVER sent to the server.
-- Security: clients cannot write to any table directly. Every change goes
-- through the functions below, which validate the input.
-- =====================================================================

-- ---------- tables ----------
create table if not exists public.profiles (
  id          uuid primary key references auth.users(id) on delete cascade,
  username    text not null check (username ~ '^[A-Za-z0-9_]{3,20}$'),
  created_at  timestamptz not null default now()
);
create unique index if not exists profiles_username_lower on public.profiles (lower(username));

create table if not exists public.stats (
  user_id          uuid primary key references public.profiles(id) on delete cascade,
  xp               int  not null default 0 check (xp >= 0),
  xp_week_base     int  not null default 0,
  lucid            int  not null default 0 check (lucid >= 0),
  lucid_week_base  int  not null default 0,
  lucid_month_base int  not null default 0,
  month_start      date,
  week_start       date not null,
  streak           int  not null default 0 check (streak >= 0),
  best_streak      int  not null default 0 check (best_streak >= 0),
  dreams           int  not null default 0 check (dreams >= 0),
  checks           int  not null default 0 check (checks >= 0),
  challenges       int  not null default 0 check (challenges >= 0),
  updated_at       timestamptz not null default now()
);
create index if not exists stats_week on public.stats (week_start);

-- Upgrade for databases created before the monthly lucid board (safe to re-run).
alter table public.stats add column if not exists lucid_month_base int not null default 0;
alter table public.stats add column if not exists month_start date;
update public.stats
   set month_start = date_trunc('month', (now() at time zone 'utc'))::date,
       lucid_month_base = lucid
 where month_start is null;
create index if not exists stats_month on public.stats (month_start);

create table if not exists public.challenge_completions (
  user_id     uuid not null references public.profiles(id) on delete cascade,
  day         date not null,
  kind        text not null,
  created_at  timestamptz not null default now(),
  primary key (user_id, day)
);
create index if not exists completions_day on public.challenge_completions (day);

create table if not exists public.reports (
  id                 bigserial primary key,
  reporter           uuid not null references public.profiles(id) on delete cascade,
  reported_username  text not null,
  reason             text not null default '',
  created_at         timestamptz not null default now()
);

-- ---------- row level security: users may only READ their own rows ----------
alter table public.profiles              enable row level security;
alter table public.stats                 enable row level security;
alter table public.challenge_completions enable row level security;
alter table public.reports               enable row level security;

drop policy if exists "read own profile" on public.profiles;
create policy "read own profile" on public.profiles
  for select to authenticated using (id = (select auth.uid()));
drop policy if exists "read own stats" on public.stats;
create policy "read own stats" on public.stats
  for select to authenticated using (user_id = (select auth.uid()));
drop policy if exists "read own completions" on public.challenge_completions;
create policy "read own completions" on public.challenge_completions
  for select to authenticated using (user_id = (select auth.uid()));

revoke all on public.profiles, public.stats, public.challenge_completions, public.reports from public, anon, authenticated;
grant select on public.profiles, public.stats, public.challenge_completions to authenticated;
revoke all on sequence public.reports_id_seq from public, anon, authenticated;

-- ---------- helpers ----------
create or replace function public.week_monday(d date) returns date
language sql immutable set search_path = '' as $$
  select d - (extract(isodow from d)::int - 1)
$$;

-- ---------- functions (all writes go through these) ----------

-- Choose or change your public username.
create or replace function public.set_username(p_name text) returns text
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  n   text := btrim(coalesce(p_name, ''));
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if n !~ '^[A-Za-z0-9_]{3,20}$' then raise exception 'bad_username'; end if;
  -- very small blocklist: impersonation + the worst words. Extend as needed.
  if lower(n) ~ '(admin|moderator|support|official|fuck|shit|nazi|rape|cunt|nigg|fag)' then
    raise exception 'blocked_username';
  end if;
  insert into public.profiles (id, username) values (uid, n)
  on conflict (id) do update set username = excluded.username;
  return n;
exception when unique_violation then
  raise exception 'username_taken';
end $$;

-- Send your latest numbers (absolute snapshot, so repeating it is harmless).
create or replace function public.submit_stats(
  p_xp int, p_streak int, p_best int, p_lucid int, p_dreams int, p_checks int
) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  uid  uuid := auth.uid();
  prof public.profiles;
  st   public.stats;
  mon  date := public.week_monday((now() at time zone 'utc')::date);
  mm   date := date_trunc('month', (now() at time zone 'utc'))::date;
  age  int;
  days int;
  x int; l int; s int; b int; d int; c int;
  new_xp int; new_lucid int;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  select * into prof from public.profiles where id = uid;
  if not found then raise exception 'no_profile'; end if;

  x := least(greatest(coalesce(p_xp, 0), 0), 10000000);
  l := least(greatest(coalesce(p_lucid, 0), 0), 100000);
  d := least(greatest(coalesce(p_dreams, 0), 0), 1000000);
  c := least(greatest(coalesce(p_checks, 0), 0), 10000000);
  -- a streak cannot be longer than the account has existed (+1 day)
  age := greatest(0, (now() at time zone 'utc')::date - (prof.created_at at time zone 'utc')::date) + 1;
  s := least(greatest(coalesce(p_streak, 0), 0), age);
  b := least(greatest(coalesce(p_best, 0), s), age);

  select * into st from public.stats where user_id = uid for update;
  if not found then
    insert into public.stats (user_id, xp, xp_week_base, lucid, lucid_week_base, lucid_month_base,
                              month_start, week_start, streak, best_streak, dreams, checks, challenges)
    values (uid, x, x, l, l, l, mm, mon, s, b, d, c, 0);
    return jsonb_build_object('ok', true, 'created', true);
  end if;

  if now() - st.updated_at < interval '30 seconds' then
    return jsonb_build_object('ok', true, 'throttled', true);
  end if;

  -- limit how fast numbers may grow (anti-cheat, deliberately simple)
  days := least(30, greatest(1, ceil(extract(epoch from (now() - st.updated_at)) / 86400)::int));
  new_xp    := case when x <= st.xp    then x else least(x, st.xp + 800 * days) end;
  new_lucid := case when l <= st.lucid then l else least(l, st.lucid + 10 * days) end;

  update public.stats set
    xp              = new_xp,
    lucid           = new_lucid,
    xp_week_base    = case when st.week_start < mon then st.xp    else st.xp_week_base    end,
    lucid_week_base = case when st.week_start < mon then st.lucid else st.lucid_week_base end,
    lucid_month_base = case when st.month_start is null or st.month_start < mm then st.lucid else st.lucid_month_base end,
    month_start     = mm,
    week_start      = mon,
    streak          = s,
    best_streak     = greatest(st.best_streak, b),
    dreams          = d,
    checks          = c,
    updated_at      = now()
  where user_id = uid;
  return jsonb_build_object('ok', true);
end $$;

-- Leaderboard: kinds are weekly_xp, monthly_lucid, weekly_lucid (older apps), streak.
-- Returns only username, score and position (never ids or emails).
create or replace function public.leaderboard(p_kind text, p_limit int default 20)
returns table (pos int, uname text, score int, me boolean)
language plpgsql security definer stable set search_path = '' as $$
declare
  uid uuid := auth.uid();
  mon date := public.week_monday((now() at time zone 'utc')::date);
  mm  date := date_trunc('month', (now() at time zone 'utc'))::date;
  lim int  := least(greatest(coalesce(p_limit, 20), 1), 50);
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if p_kind not in ('weekly_xp', 'weekly_lucid', 'monthly_lucid', 'streak') then raise exception 'bad_kind'; end if;
  return query
  with v as (
    select pr.id as pid, pr.username as pname,
           case p_kind
             when 'weekly_xp'    then greatest(0, s.xp - s.xp_week_base)
             when 'weekly_lucid' then greatest(0, s.lucid - s.lucid_week_base)
             when 'monthly_lucid' then greatest(0, s.lucid - s.lucid_month_base)
             else s.streak
           end as val
    from public.stats s
    join public.profiles pr on pr.id = s.user_id
    where (p_kind = 'streak' and s.updated_at > now() - interval '3 days')
       or (p_kind = 'monthly_lucid' and s.month_start = mm)
       or (p_kind in ('weekly_xp', 'weekly_lucid') and s.week_start = mon)
  ),
  r as (
    select (rank() over (order by v.val desc))::int as rk, v.pname, v.val, v.pid
    from v where v.val > 0
  )
  select r.rk, r.pname, r.val, (r.pid = uid)
  from r
  where r.rk <= lim or r.pid = uid
  order by r.rk, r.pname;
end $$;

-- Today's shared challenge (same for everyone) + how many people finished.
-- The day is sent by the phone; it must be within one day of the server's UTC date.
create or replace function public.daily_challenge(p_day date)
returns table (kind text, title text, target int, completed int, done boolean)
language plpgsql security definer stable set search_path = '' as $$
declare
  uid   uuid := auth.uid();
  today date := (now() at time zone 'utc')::date;
  idx   int;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if p_day is null or p_day < today - 1 or p_day > today + 1 then raise exception 'bad_day'; end if;
  idx := (((p_day - date '2024-01-01') % 6) + 6) % 6;
  return query
  select d.kind, d.title, d.target,
         (select count(*)::int from public.challenge_completions c where c.day = p_day),
         exists (select 1 from public.challenge_completions c where c.day = p_day and c.user_id = uid)
  from (values
    (0, 'checks', 'Do 8 reality checks', 8),
    (1, 'log',    'Log a dream or "no recall"', 1),
    (2, 'intent', 'Set tonight''s intention', 1),
    (3, 'tag',    'Tag a dream sign', 1),
    (4, 'read',   'Read a technique', 1),
    (5, 'checks', 'Do 12 reality checks', 12)
  ) as d(i, kind, title, target)
  where d.i = idx;
end $$;

-- Mark today's challenge as done (once per day).
create or replace function public.complete_challenge(p_day date) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  uid uuid := auth.uid();
  k   text;
  n   int;
  total int;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if not exists (select 1 from public.profiles where id = uid) then raise exception 'no_profile'; end if;
  select c.kind into k from public.daily_challenge(p_day) c;
  insert into public.challenge_completions (user_id, day, kind) values (uid, p_day, k)
  on conflict do nothing;
  get diagnostics n = row_count;
  if n > 0 then
    update public.stats set challenges = challenges + 1 where user_id = uid;
  end if;
  select count(*)::int into total from public.challenge_completions where day = p_day;
  return jsonb_build_object('done', true, 'completed', total);
end $$;

-- Report a username (max 5 reports per day per person).
create or replace function public.report_user(p_username text, p_reason text) returns void
language plpgsql security definer set search_path = '' as $$
declare uid uuid := auth.uid();
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if not exists (select 1 from public.profiles where id = uid) then raise exception 'no_profile'; end if;
  if (select count(*) from public.reports where reporter = uid and created_at > now() - interval '1 day') >= 5 then
    raise exception 'rate_limited';
  end if;
  insert into public.reports (reporter, reported_username, reason)
  values (uid, left(btrim(coalesce(p_username, '')), 20), left(coalesce(p_reason, ''), 300));
end $$;

-- Delete my account and everything stored about me.
create or replace function public.delete_my_account() returns void
language plpgsql security definer set search_path = '' as $$
declare uid uuid := auth.uid();
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  delete from auth.users where id = uid;  -- cascades to profile, stats, completions, reports
end $$;

-- Tiny query used by the keep-alive job so the free project never pauses.
create or replace function public.ping() returns timestamptz
language sql security definer set search_path = '' as $$ select now() $$;

-- ---------- who may call what ----------
revoke execute on function
  public.set_username(text),
  public.submit_stats(int, int, int, int, int, int),
  public.leaderboard(text, int),
  public.daily_challenge(date),
  public.complete_challenge(date),
  public.report_user(text, text),
  public.delete_my_account(),
  public.ping()
from public, anon, authenticated;

grant execute on function
  public.set_username(text),
  public.submit_stats(int, int, int, int, int, int),
  public.leaderboard(text, int),
  public.daily_challenge(date),
  public.complete_challenge(date),
  public.report_user(text, text),
  public.delete_my_account()
to authenticated;

grant execute on function public.ping() to anon, authenticated;
