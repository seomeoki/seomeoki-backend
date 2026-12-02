-- 온보딩에서 이용 약관, 개인정보 처리방침, 위키 공개 라이선스에 동의한 시각
alter table users add column agreed_at timestamptz;
