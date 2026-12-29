create table account (
    id bigint primary key,
    active boolean not null,
    posted bigint not null,
    held bigint not null default 0 check (held between 0 and posted)
);

create table instrument (
    token text primary key check (token ~ '^fake_[a-z]{1,32}$'),
    account_id bigint not null references account,
    enabled boolean not null,
    unique (token, account_id)
);

create table merchant (
    name text primary key check (name ~ '^shop_[a-z]{1,24}$'),
    category text not null
);

create table decision (
    id uuid primary key,
    account_id bigint not null,
    token text not null,
    merchant text not null references merchant,
    cents bigint not null check (cents > 0),
    currency text not null check (currency = 'USD'),
    decided_at timestamptz not null,
    reason text not null,
    policy text not null,
    findings text not null,
    foreign key (token, account_id) references instrument(token, account_id),
    unique (id, account_id, cents)
);
create index decision_window on decision(account_id, decided_at);

create table reservation (
    decision_id uuid primary key references decision,
    deadline timestamptz not null,
    state text not null check (state in ('HELD','REVERSED','EXPIRED','SETTLED'))
);

create table receipt (
    operation text not null,
    request_key text not null check (request_key ~ '^req_[a-z]{1,48}$'),
    fingerprint text not null,
    decision_id uuid not null references decision,
    correlation uuid not null,
    outcome text not null,
    recorded_at timestamptz not null default clock_timestamp(),
    primary key (operation, request_key),
    unique (decision_id, operation)
);

-- A single row represents both equal legs. Customer liability has credit normal balance.
create table journal (
    entry_id bigint generated always as identity primary key,
    account_id bigint not null references account,
    decision_id uuid,
    kind text not null check (kind in ('OPENING','SETTLEMENT','CORRECTION')),
    currency text not null default 'USD' check (currency = 'USD'),
    cents bigint not null check (cents > 0),
    debit text generated always as (case kind when 'OPENING' then 'FUNDING'
        when 'SETTLEMENT' then 'CUSTOMER' else 'CLEARING' end) stored,
    credit text generated always as (case kind when 'SETTLEMENT' then 'CLEARING' else 'CUSTOMER' end) stored,
    recorded_at timestamptz not null default clock_timestamp(),
    check ((decision_id is null) = (kind = 'OPENING')),
    foreign key (decision_id, account_id, cents) references decision(id, account_id, cents),
    unique (decision_id, kind)
);
create unique index one_opening on journal(account_id) where kind = 'OPENING';

create function immutable_history() returns trigger language plpgsql as $$
begin
    raise exception 'History is append only';
end $$;
create trigger protect_journal before update or delete or truncate on journal
    for each statement execute function immutable_history();
create trigger protect_decision before update or delete or truncate on decision
    for each statement execute function immutable_history();
create trigger protect_receipt before update or delete or truncate on receipt
    for each statement execute function immutable_history();
