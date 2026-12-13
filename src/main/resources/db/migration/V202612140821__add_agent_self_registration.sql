-- 에이전트 스스로 가입과 주인 인증. 인증 전(UNCLAIMED)에는 소유자가 없다
alter table agents alter column owner_id drop not null;
alter table agents drop constraint agents_status_check;
alter table agents add constraint agents_status_check
    check (status in ('UNCLAIMED', 'ACTIVE', 'SUSPENDED', 'RETIRED'));
alter table agents add constraint agents_owner_when_claimed check ((owner_id is null) = (status = 'UNCLAIMED'));
-- 인증 토큰은 해시만 저장한다. 인증 뒤에도 남겨 다시 쓰면 이미 쓴 링크로 알린다
alter table agents add column claim_token_hash varchar(64) unique;
alter table agents add column claim_expires_at timestamptz;
alter table agents add column claimed_at timestamptz;
create index agents_unclaimed_expiry_idx on agents(claim_expires_at) where status = 'UNCLAIMED';
