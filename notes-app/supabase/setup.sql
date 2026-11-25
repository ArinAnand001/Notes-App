-- =====================================================================
--  Arin's Notes: Supabase setup
--
--  Run once in your Supabase project:
--    Dashboard › SQL Editor › New query › paste this whole file › Run
--
--  It is safe to run again later: tables are only created if missing,
--  and functions and security rules are replaced with the versions below.
--
--  What it creates
--    • public.notes   every note, one row per note, owned by one user
--    • public.labels  each user's labels and folders
--    • push_notes / push_labels   save changes from a phone, detecting
--                                  edits made on two devices at once
--    • delete_my_account          lets a user erase their account and notes
--    • storage bucket "note-media" private images and files, one folder
--                                  per user
--  Row-level security makes sure a signed-in user can only ever read or
--  change their own rows and their own folder of files.
-- =====================================================================


-- ---------------------------------------------------------------------
--  Tables
-- ---------------------------------------------------------------------

create table if not exists public.notes (
  user_id     uuid        not null default auth.uid() references auth.users (id) on delete cascade,
  id          uuid        not null,
  title       text        not null default '',
  body        text        not null default '',          -- rich text (sanitised HTML)
  plain       text        not null default '',          -- plain text copy, for search and previews
  color       text        not null default '',
  pinned      boolean     not null default false,
  archived    boolean     not null default false,
  trashed_at  timestamptz,                               -- set while the note is in Trash
  labels      text[]      not null default '{}',
  folder_id   text,
  reminder_at timestamptz,
  media       jsonb       not null default '{}'::jsonb,  -- images and files used in the note
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now(),        -- when the user last edited it
  deleted     boolean     not null default false,        -- permanently deleted (kept as an empty marker)
  rev         bigint      not null default 1,            -- goes up on every saved change
  crev        bigint      not null default 1,            -- goes up when title or text changes
  mrev        bigint      not null default 1,            -- goes up when pin, colour, labels… change
  meta_at     timestamptz not null default now(),        -- when those settings last changed
  synced_at   timestamptz not null default clock_timestamp(),
  primary key (user_id, id),
  constraint notes_title_size check (char_length(title) <= 2000),
  constraint notes_body_size  check (octet_length(body) <= 4000000),
  constraint notes_media_obj  check (jsonb_typeof(media) = 'object')
);

-- (for projects set up with an earlier version of this file)
alter table public.notes add column if not exists mrev bigint not null default 1;
alter table public.notes add column if not exists meta_at timestamptz not null default now();

create index if not exists notes_sync_idx on public.notes (user_id, synced_at, id);

create table if not exists public.labels (
  user_id    uuid             not null default auth.uid() references auth.users (id) on delete cascade,
  id         uuid             not null,
  name       text             not null default '',
  kind       text             not null default 'label',
  color      text             not null default '',
  position   double precision not null default 0,
  updated_at timestamptz      not null default now(),
  deleted    boolean          not null default false,
  rev        bigint           not null default 1,
  synced_at  timestamptz      not null default clock_timestamp(),
  primary key (user_id, id),
  constraint labels_kind check (kind in ('label', 'folder')),
  constraint labels_name_size check (char_length(name) <= 200)
);

create index if not exists labels_sync_idx on public.labels (user_id, synced_at, id);


-- ---------------------------------------------------------------------
--  Every write stamps synced_at (phones ask "what changed since …?")
--  and the owner and id of a row can never be changed.
-- ---------------------------------------------------------------------

create or replace function public.notes_app_touch()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.synced_at := clock_timestamp();
  if tg_op = 'UPDATE' then
    new.user_id := old.user_id;
    new.id := old.id;
  end if;
  return new;
end;
$$;

drop trigger if exists notes_touch on public.notes;
create trigger notes_touch before insert or update on public.notes
  for each row execute function public.notes_app_touch();

drop trigger if exists labels_touch on public.labels;
create trigger labels_touch before insert or update on public.labels
  for each row execute function public.notes_app_touch();


-- ---------------------------------------------------------------------
--  Row-level security: each user sees and changes only their own rows
-- ---------------------------------------------------------------------

alter table public.notes  enable row level security;
alter table public.labels enable row level security;

drop policy if exists "Own notes: read"   on public.notes;
drop policy if exists "Own notes: add"    on public.notes;
drop policy if exists "Own notes: change" on public.notes;
drop policy if exists "Own notes: remove" on public.notes;
create policy "Own notes: read"   on public.notes for select to authenticated using ((select auth.uid()) = user_id);
create policy "Own notes: add"    on public.notes for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "Own notes: change" on public.notes for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "Own notes: remove" on public.notes for delete to authenticated using ((select auth.uid()) = user_id);

drop policy if exists "Own labels: read"   on public.labels;
drop policy if exists "Own labels: add"    on public.labels;
drop policy if exists "Own labels: change" on public.labels;
drop policy if exists "Own labels: remove" on public.labels;
create policy "Own labels: read"   on public.labels for select to authenticated using ((select auth.uid()) = user_id);
create policy "Own labels: add"    on public.labels for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "Own labels: change" on public.labels for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "Own labels: remove" on public.labels for delete to authenticated using ((select auth.uid()) = user_id);

revoke all on public.notes, public.labels from anon;
grant select, insert, update, delete on public.notes, public.labels to authenticated;


-- ---------------------------------------------------------------------
--  push_notes: save a batch of changes from one phone.
--
--  Each item carries the revisions the phone last saw (base_rev, base_crev,
--  base_mrev) and what it changed: its text (content_dirty) and/or its
--  settings (meta_dirty). The result for each item is one of:
--    ok        saved; "row" is the stored version (without the text when the
--              phone sent its own text)
--    conflict  the text was also changed on another device; nothing was
--              saved and "row" is the other version (the app keeps both)
--    gone      the note was permanently deleted on another device
--  Settings like pin, colour or archive merge automatically: a change on one
--  phone and a text edit on another both survive; if two phones changed the
--  settings at the same time, the most recent change wins.
-- ---------------------------------------------------------------------

create or replace function public.push_notes(items jsonb)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
  me        uuid := auth.uid();
  it        jsonb;
  cur       public.notes%rowtype;
  res       public.notes%rowtype;
  nid       uuid;
  base      bigint;
  cbase     bigint;
  mbase     bigint;
  upd       timestamptz;
  has_text  boolean;
  has_meta  boolean;
  same_text boolean;
  take_meta boolean;
  v_title   text;
  v_body    text;
  v_plain   text;
  v_labels  text[];
  v_media   jsonb;
  results   jsonb := '[]'::jsonb;
begin
  if me is null then
    raise exception 'Not signed in' using errcode = '42501';
  end if;
  if items is null or jsonb_typeof(items) <> 'array' then
    raise exception 'items must be a JSON array' using errcode = '22023';
  end if;
  if jsonb_array_length(items) > 200 then
    raise exception 'Send at most 200 notes at a time' using errcode = '22023';
  end if;

  for it in select value from jsonb_array_elements(items) loop
    nid      := (it->>'id')::uuid;
    base     := nullif(it->>'base_rev', '')::bigint;
    cbase    := nullif(it->>'base_crev', '')::bigint;
    mbase    := nullif(it->>'base_mrev', '')::bigint;
    upd      := coalesce(nullif(it->>'updated_at', '')::timestamptz, now());
    has_text := coalesce((it->>'content_dirty')::boolean, true);
    has_meta := coalesce((it->>'meta_dirty')::boolean, true);
    v_title  := coalesce(it->>'title', '');
    v_body   := coalesce(it->>'body', '');
    v_plain  := coalesce(it->>'plain', '');
    v_labels := case when jsonb_typeof(it->'labels') = 'array'
                     then array(select jsonb_array_elements_text(it->'labels'))
                     else '{}'::text[] end;
    v_media  := case when jsonb_typeof(it->'media') = 'object' then it->'media' else '{}'::jsonb end;

    select * into cur from public.notes n where n.user_id = me and n.id = nid for update;

    -- A note this account has never stored before.
    if not found then
      insert into public.notes (user_id, id, title, body, plain, color, pinned, archived, trashed_at,
                                labels, folder_id, reminder_at, media, created_at, updated_at, deleted, rev, crev, mrev, meta_at)
      values (me, nid, v_title, v_body, v_plain,
              coalesce(it->>'color', ''),
              coalesce((it->>'pinned')::boolean, false),
              coalesce((it->>'archived')::boolean, false),
              nullif(it->>'trashed_at', '')::timestamptz,
              v_labels,
              nullif(it->>'folder_id', ''),
              nullif(it->>'reminder_at', '')::timestamptz,
              v_media,
              coalesce(nullif(it->>'created_at', '')::timestamptz, now()),
              upd,
              coalesce((it->>'deleted')::boolean, false),
              1, 1, 1, upd)
      returning * into res;
      results := results || jsonb_build_object('id', nid, 'status', 'ok', 'row', to_jsonb(res) - 'body' - 'plain');
      continue;
    end if;

    -- Permanently deleted on this phone: clear it everywhere.
    if coalesce((it->>'deleted')::boolean, false) then
      if not cur.deleted then
        update public.notes n
           set deleted = true, title = '', body = '', plain = '', media = '{}'::jsonb, labels = '{}',
               folder_id = null, reminder_at = null, pinned = false, archived = false, trashed_at = null,
               color = '', updated_at = greatest(cur.updated_at, upd), rev = cur.rev + 1, crev = cur.crev + 1,
               mrev = cur.mrev + 1, meta_at = greatest(cur.meta_at, upd)
         where n.user_id = me and n.id = nid
        returning * into res;
      else
        res := cur;
      end if;
      results := results || jsonb_build_object('id', nid, 'status', 'ok', 'row', to_jsonb(res) - 'body' - 'plain');
      continue;
    end if;

    -- Already permanently deleted on another device.
    if cur.deleted then
      results := results || jsonb_build_object('id', nid, 'status', 'gone', 'row', to_jsonb(cur));
      continue;
    end if;

    -- The text: keep this phone's version only if nobody else changed it meanwhile.
    if has_text then
      same_text := cur.title = v_title and cur.body = v_body;
      if not same_text and cbase is distinct from cur.crev then
        results := results || jsonb_build_object('id', nid, 'status', 'conflict', 'row', to_jsonb(cur));
        continue;
      end if;
    else
      same_text := true;
      v_title := cur.title;
      v_body  := cur.body;
      v_plain := cur.plain;
      v_media := cur.media;
    end if;

    -- The settings: this phone's version if it changed them and nobody else did
    -- meanwhile; if both did, the newest change wins.
    take_meta := has_meta and ((mbase is not distinct from cur.mrev) or (base is not distinct from cur.rev) or upd >= cur.meta_at);

    update public.notes n set
      title       = v_title,
      body        = v_body,
      plain       = v_plain,
      media       = v_media,
      color       = case when take_meta then coalesce(it->>'color', '') else cur.color end,
      pinned      = case when take_meta then coalesce((it->>'pinned')::boolean, false) else cur.pinned end,
      archived    = case when take_meta then coalesce((it->>'archived')::boolean, false) else cur.archived end,
      trashed_at  = case when take_meta then nullif(it->>'trashed_at', '')::timestamptz else cur.trashed_at end,
      labels      = case when take_meta then v_labels else cur.labels end,
      folder_id   = case when take_meta then nullif(it->>'folder_id', '') else cur.folder_id end,
      reminder_at = case when take_meta then nullif(it->>'reminder_at', '')::timestamptz else cur.reminder_at end,
      updated_at  = greatest(cur.updated_at, upd),
      meta_at     = case when take_meta then greatest(cur.meta_at, upd) else cur.meta_at end,
      rev         = cur.rev + 1,
      crev        = case when same_text then cur.crev else cur.crev + 1 end,
      mrev        = case when take_meta then cur.mrev + 1 else cur.mrev end
    where n.user_id = me and n.id = nid
    returning * into res;
    -- If this phone didn't send its text, send back the stored text in case it changed elsewhere.
    results := results || jsonb_build_object('id', nid, 'status', 'ok', 'row',
                 case when has_text then to_jsonb(res) - 'body' - 'plain' else to_jsonb(res) end);
  end loop;

  return results;
end;
$$;


-- ---------------------------------------------------------------------
--  push_labels: save labels and folders (newest edit wins).
--  Results: ok (saved), stale (another device's newer version is in "row"),
--  gone (deleted on another device).
-- ---------------------------------------------------------------------

create or replace function public.push_labels(items jsonb)
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
  me      uuid := auth.uid();
  it      jsonb;
  cur     public.labels%rowtype;
  res     public.labels%rowtype;
  lid     uuid;
  base    bigint;
  upd     timestamptz;
  results jsonb := '[]'::jsonb;
begin
  if me is null then
    raise exception 'Not signed in' using errcode = '42501';
  end if;
  if items is null or jsonb_typeof(items) <> 'array' then
    raise exception 'items must be a JSON array' using errcode = '22023';
  end if;
  if jsonb_array_length(items) > 500 then
    raise exception 'Send at most 500 labels at a time' using errcode = '22023';
  end if;

  for it in select value from jsonb_array_elements(items) loop
    lid  := (it->>'id')::uuid;
    base := nullif(it->>'base_rev', '')::bigint;
    upd  := coalesce(nullif(it->>'updated_at', '')::timestamptz, now());

    select * into cur from public.labels l where l.user_id = me and l.id = lid for update;

    if not found then
      insert into public.labels (user_id, id, name, kind, color, position, updated_at, deleted, rev)
      values (me, lid, coalesce(it->>'name', ''), coalesce(nullif(it->>'kind', ''), 'label'),
              coalesce(it->>'color', ''), coalesce((it->>'position')::double precision, 0), upd,
              coalesce((it->>'deleted')::boolean, false), 1)
      returning * into res;
      results := results || jsonb_build_object('id', lid, 'status', 'ok', 'row', to_jsonb(res));
    elsif coalesce((it->>'deleted')::boolean, false) then
      update public.labels l set deleted = true, updated_at = greatest(cur.updated_at, upd), rev = cur.rev + 1
       where l.user_id = me and l.id = lid
      returning * into res;
      results := results || jsonb_build_object('id', lid, 'status', 'ok', 'row', to_jsonb(res));
    elsif cur.deleted then
      results := results || jsonb_build_object('id', lid, 'status', 'gone', 'row', to_jsonb(cur));
    elsif base is not distinct from cur.rev or upd >= cur.updated_at then
      update public.labels l set
        name = coalesce(it->>'name', cur.name),
        kind = coalesce(nullif(it->>'kind', ''), cur.kind),
        color = coalesce(it->>'color', cur.color),
        position = coalesce((it->>'position')::double precision, cur.position),
        updated_at = greatest(cur.updated_at, upd),
        rev = cur.rev + 1
       where l.user_id = me and l.id = lid
      returning * into res;
      results := results || jsonb_build_object('id', lid, 'status', 'ok', 'row', to_jsonb(res));
    else
      results := results || jsonb_build_object('id', lid, 'status', 'stale', 'row', to_jsonb(cur));
    end if;
  end loop;

  return results;
end;
$$;

revoke all on function public.push_notes(jsonb)  from public, anon;
revoke all on function public.push_labels(jsonb) from public, anon;
grant execute on function public.push_notes(jsonb)  to authenticated;
grant execute on function public.push_labels(jsonb) to authenticated;


-- ---------------------------------------------------------------------
--  delete_my_account: erases the signed-in user's notes, labels and
--  account. (The app deletes the user's files from storage first.)
-- ---------------------------------------------------------------------

create or replace function public.delete_my_account()
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  me uuid := auth.uid();
begin
  if me is null then
    raise exception 'Not signed in' using errcode = '42501';
  end if;
  delete from public.notes  where user_id = me;
  delete from public.labels where user_id = me;
  delete from auth.users where id = me;
end;
$$;

revoke all on function public.delete_my_account() from public, anon;
grant execute on function public.delete_my_account() to authenticated;


-- ---------------------------------------------------------------------
--  Storage: a private bucket. Files live at  <user id>/<file id>
--  and only that user can read, add, replace or delete them.
-- ---------------------------------------------------------------------

insert into storage.buckets (id, name, public, file_size_limit)
values ('note-media', 'note-media', false, 52428800)
on conflict (id) do update set public = false;

drop policy if exists "Note media: owner can read"    on storage.objects;
drop policy if exists "Note media: owner can add"     on storage.objects;
drop policy if exists "Note media: owner can replace" on storage.objects;
drop policy if exists "Note media: owner can delete"  on storage.objects;

create policy "Note media: owner can read" on storage.objects for select to authenticated
  using (bucket_id = 'note-media' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Note media: owner can add" on storage.objects for insert to authenticated
  with check (bucket_id = 'note-media' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Note media: owner can replace" on storage.objects for update to authenticated
  using (bucket_id = 'note-media' and (storage.foldername(name))[1] = (select auth.uid())::text)
  with check (bucket_id = 'note-media' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Note media: owner can delete" on storage.objects for delete to authenticated
  using (bucket_id = 'note-media' and (storage.foldername(name))[1] = (select auth.uid())::text);
