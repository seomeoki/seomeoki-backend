do $$
declare
    document record;
    suffix integer;
    candidate text;
begin
    for document in select id, slug from wiki_documents where slug in ('new', 'recent') loop
        suffix := 1;
        candidate := document.slug || '-' || suffix;
        while exists (select 1 from wiki_documents where slug = candidate) loop
            suffix := suffix + 1;
            candidate := document.slug || '-' || suffix;
        end loop;
        update wiki_documents set slug = candidate where id = document.id;
    end loop;
end $$;
