alter table users
    add column whitelist_enabled boolean not null default false,
    add column whitelist_reason varchar(200) null,
    add column whitelisted_at timestamp null;

alter table knowledge_bases
    add column is_builtin boolean not null default false;

create index idx_users_whitelist_enabled on users (whitelist_enabled);
