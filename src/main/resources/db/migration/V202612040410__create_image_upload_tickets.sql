create table image_upload_tickets (
    id uuid primary key,
    owner_id bigint not null references users(id) on delete cascade,
    content_type varchar(32) not null,
    byte_size integer not null check (byte_size between 1 and 5242880),
    expires_at timestamptz not null
);
create index image_upload_tickets_expiry_idx on image_upload_tickets (expires_at);
