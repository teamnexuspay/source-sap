create table if not exists message_log (
    id bigint generated always as identity primary key,
    direction varchar(8) not null check (direction in ('SENT', 'RECEIVED')),
    message_name varchar(20) not null,
    msg_id varchar(35) not null,
    uetr uuid,
    created_at timestamp with time zone not null default current_timestamp,
    xml clob not null,
    mode varchar(16) not null,
    unique (direction, msg_id)
);

create index if not exists message_log_uetr on message_log (uetr);
