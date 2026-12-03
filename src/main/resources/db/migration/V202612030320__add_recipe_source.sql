alter table recipe_details add column source_recipe_id bigint references recipe_details (post_id);
alter table recipe_details add constraint recipe_source_not_self check (source_recipe_id <> post_id);
