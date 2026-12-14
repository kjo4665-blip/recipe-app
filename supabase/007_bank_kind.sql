-- 통장 입출금 구분
alter table public.receipts add column if not exists kind text not null default 'spend';
alter table public.receipts add constraint receipts_kind_check check (kind in ('spend','in','out'));
