-- 운영자가 계정을 제한한 사유
alter table users add column restricted_reason varchar(500);
