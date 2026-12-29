create view discrepancies as
with totals as (
    select account_id, sum(case when debit='CUSTOMER' then -cents else cents end) balance,
        count(*) filter (where kind='OPENING') openings from journal group by account_id
), activity as (
    select d.id, d.account_id, d.cents, d.reason, r.state,
        j.entry_id settlement, c.entry_id correction
    from decision d left join reservation r on r.decision_id=d.id
    left join journal j on j.decision_id=d.id and j.kind='SETTLEMENT'
    left join journal c on c.decision_id=d.id and c.kind='CORRECTION'
), holds as (
    select account_id, sum(cents) reserved from activity where state='HELD' group by account_id
)
select a.id as account, 'POSTED' as discrepancy, null::uuid as decision
from account a left join totals t on t.account_id=a.id
where a.posted is distinct from t.balance or t.openings<>1
union all
select a.id, 'HELD', null from account a left join holds h on h.account_id=a.id
where a.held<>coalesce(h.reserved,0)
union all
select account_id, 'RESERVATION', id from activity
where (reason='APPROVED')<>(state is not null)
union all
select account_id, 'POSTING', id from activity
where (state is not distinct from 'SETTLED')<>(settlement is not null)
   or (correction is not null and settlement is null);
