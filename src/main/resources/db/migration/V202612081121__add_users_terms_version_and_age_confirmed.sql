-- 가입 동의한 약관 버전과 만 14세 이상 확인
alter table users add column terms_version varchar(32);
alter table users add column age_confirmed boolean;
