create table users (
    id bigint primary key auto_increment,
    username varchar(80) not null unique,
    password_hash varchar(255) not null,
    status varchar(20) not null,
    paid_enabled boolean not null default false,
    created_at timestamp not null default current_timestamp
);

create table roles (
    id bigint primary key auto_increment,
    code varchar(40) not null unique,
    name varchar(80) not null
);

create table user_roles (
    user_id bigint not null,
    role_id bigint not null,
    primary key (user_id, role_id),
    constraint fk_user_roles_user foreign key (user_id) references users (id),
    constraint fk_user_roles_role foreign key (role_id) references roles (id)
);

create table login_sessions (
    id bigint primary key auto_increment,
    user_id bigint not null,
    token_id varchar(80) not null unique,
    expires_at timestamp not null,
    revoked boolean not null default false,
    constraint fk_login_sessions_user foreign key (user_id) references users (id)
);
