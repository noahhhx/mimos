-- A person's changes to a generated shopping-list item (ADR-0042).
-- `adjusted` marks a generated item whose amount was changed by hand or
-- which was removed. `planned_quantity` is what the plan said for the line
-- when it was adjusted (null: unmeasured); regeneration keeps the change
-- only while the plan still says that. `removed` keeps a removed item as a
-- row so regeneration remembers it; reads never return it. Every existing
-- item is unadjusted, so the defaults are right for existing rows.
alter table shopping_list_item add column adjusted boolean not null default false;
alter table shopping_list_item add column planned_quantity double precision;
alter table shopping_list_item add column removed boolean not null default false;
