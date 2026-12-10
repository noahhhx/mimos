-- The tags a tab offers as filters (ADR-0036). None chosen means every tag of
-- its recipes. Stored lowercased, like recipe_collection_tag.
create table recipe_collection_filter_tag (
    collection_id uuid not null references recipe_collection (id) on delete cascade,
    tag text not null check (tag = lower(tag)),
    primary key (collection_id, tag)
);
