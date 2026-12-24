-- Recipe options (ADR-0045). A recipe may have groups of options, each with
-- a kind (VERSION, PICK_ONE, PICK_ANY), a name (none for VERSION), and
-- options in display order. An option's lines and steps live in
-- recipe_ingredient and recipe_step beside the recipe's own, marked by
-- option_id, so search, cycle checks, and sharing reach them as they reach
-- the recipe's lines; reading the recipe as written leaves them out. A step
-- of an option says which of the recipe's steps it comes after (0: before the
-- first), present exactly when option_id is. The line's and step's recipe
-- must be the option's, so a line cannot hang on another recipe's option.
-- A planned meal keeps the options it was planned with; an option deleted by
-- saving the recipe without it drops out of those meals. Every addition is
-- nullable or a new table, so existing rows and recipes are unchanged.
create table recipe_option_group (
    recipe_id uuid not null references recipe (id) on delete cascade,
    position integer not null,
    kind text not null,
    name text,
    primary key (recipe_id, position),
    constraint recipe_option_group_kind check (kind in ('VERSION', 'PICK_ONE', 'PICK_ANY'))
);

create table recipe_option (
    id uuid primary key,
    recipe_id uuid not null,
    group_position integer not null,
    position integer not null,
    name text not null,
    foreign key (recipe_id, group_position) references recipe_option_group (recipe_id, position) on delete cascade,
    unique (recipe_id, id)
);

alter table recipe_ingredient
    add column option_id uuid,
    add constraint recipe_ingredient_option foreign key (recipe_id, option_id)
        references recipe_option (recipe_id, id) on delete cascade;

alter table recipe_step
    add column option_id uuid,
    add column after_step integer,
    add constraint recipe_step_option foreign key (recipe_id, option_id)
        references recipe_option (recipe_id, id) on delete cascade,
    add constraint recipe_step_after_step check ((option_id is null) = (after_step is null)),
    add constraint recipe_step_after_step_not_negative check (after_step is null or after_step >= 0);

create index recipe_ingredient_option_idx on recipe_ingredient (option_id);
create index recipe_step_option_idx on recipe_step (option_id);

create table meal_plan_entry_option (
    entry_id uuid not null references meal_plan_entry (id) on delete cascade,
    option_id uuid not null references recipe_option (id) on delete cascade,
    primary key (entry_id, option_id)
);

create index meal_plan_entry_option_option_idx on meal_plan_entry_option (option_id);
