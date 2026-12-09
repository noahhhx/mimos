-- Recipe sharing (ADR-0037). A recipe has at most one share: the secret link
-- that lets anyone read it, and the sub-recipes it uses, without an account.
-- The token is stored as is, so the owner can copy the link again; it grants
-- reading only. Deleting the recipe, or the share, ends the link.
create table recipe_share (
    recipe_id uuid primary key references recipe (id) on delete cascade,
    token text not null unique,
    created_at timestamptz not null
);
