-- V031: what the reminder job has already sent (THE-22 PY-03, PRD P3, FR-27, FR-30).
--
-- Each reminder is sent once, and the row it concerns says so, so a restart repeats nothing.
-- confirm_reminded_for holds the marking the creator was reminded of: a payment taken back and
-- marked again is reminded again.

alter table payments
    add column overdue_notified_at  timestamptz,
    add column due_reminded_at      timestamptz,
    add column confirm_reminded_for timestamptz;

-- When the brand was last emailed about new applications to the campaign; applications that
-- arrive while this is set wait for one grouped email.
alter table campaigns
    add column application_mail_window_at timestamptz;

create index campaigns_mail_window_idx on campaigns (application_mail_window_at)
    where application_mail_window_at is not null;

-- payment_overdue tells both sides, payment_due_soon the brand, payment_confirm_soon the creator.
-- actorName is the other side of the reader; detail is the date the notice is about.
create function app.payment_reminder(target uuid, notice_kind text, about_day text) returns void
    language plpgsql security definer
    set search_path = public, pg_temp
as $$
declare
    p payments%rowtype;
    d deals%rowtype;
    brand_user uuid;
    brand_name text;
    creator_user uuid;
    creator_name text;
    facts jsonb;
begin
    if not app.is_system() then
        raise exception 'only system code sends a payment reminder' using errcode = '42501';
    end if;
    select * into p from payments where id = target;
    select * into d from deals where id = p.deal_id;
    if not found then
        return;
    end if;
    select b.user_id, b.name into brand_user, brand_name from brand_profiles b where b.id = d.brand_profile_id;
    select c.user_id, c.display_name into creator_user, creator_name from creator_profiles c where c.id = d.creator_profile_id;
    facts := jsonb_build_object(
        'campaignTitle', (select c.title from campaigns c where c.id = d.campaign_id),
        'amount', p.amount, 'sequence', p.sequence, 'detail', about_day);
    if notice_kind in ('payment_overdue', 'payment_due_soon') then
        perform app.notify(brand_user, notice_kind, facts || jsonb_build_object('actorName', creator_name),
            d.campaign_id, null, d.id, p.id);
    end if;
    if notice_kind in ('payment_overdue', 'payment_confirm_soon') then
        perform app.notify(creator_user, notice_kind, facts || jsonb_build_object('actorName', brand_name),
            d.campaign_id, null, d.id, p.id);
    end if;
end
$$;

revoke all on function app.payment_reminder(uuid, text, text) from public;
grant execute on function app.payment_reminder(uuid, text, text) to ${app_role};
