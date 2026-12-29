insert into merchant values ('shop_books','BOOKS'), ('shop_arcade','GAMING');
insert into account(id, active, posted) values
    (1,true,100000),(2,true,100000),(3,true,100000),(4,false,100000);
insert into instrument values
    ('fake_alpha',1,true),('fake_beta',2,true),('fake_gamma',3,true),
    ('fake_blocked',3,false),('fake_inactive',4,true);
insert into journal(account_id, kind, cents) select id, 'OPENING', posted from account;
