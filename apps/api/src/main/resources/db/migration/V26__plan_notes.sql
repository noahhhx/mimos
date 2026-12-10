-- Plan notes (ADR-0038). A note covers one day or a run of days and belongs to
-- the household, not to a plan week, since a holiday crosses week boundaries.
-- Reading a week asks for the notes that overlap it.
create table plan_note (
    id uuid primary key,
    household_id uuid not null references household (id) on delete cascade,
    start_date date not null,
    end_date date not null,
    text text not null,
    created_at timestamptz not null,
    constraint plan_note_dates_ordered check (end_date >= start_date)
);

create index plan_note_household_start_idx on plan_note (household_id, start_date);
