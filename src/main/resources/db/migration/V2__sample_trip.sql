-- A fictional trip. Explicit negative IDs leave the generated sequence untouched.
insert into trips (id, name) values (-1, 'Delhi Hackathon');
insert into trip_members (trip_id, position_in_trip, member_name) values
    (-1, 0, 'Aarav'), (-1, 1, 'Meera'), (-1, 2, 'Kabir'), (-1, 3, 'Riya');

insert into ledger_entries (id, trip_id, request_id, label, payer, amount_paise, recorded_at) values
    (-5, -1, '00000000-0000-4000-8000-000000000001', 'Train tickets', 'Aarav', 328000, '2026-03-27 03:30:00+00'),
    (-4, -1, '00000000-0000-4000-8000-000000000002', 'Hotel stay', 'Meera', 420000, '2026-03-27 08:00:00+00'),
    (-3, -1, '00000000-0000-4000-8000-000000000003', 'Team dinner', 'Riya', 118550, '2026-03-27 15:00:00+00'),
    (-2, -1, '00000000-0000-4000-8000-000000000004', 'Metro passes', 'Kabir', 36000, '2026-03-28 02:00:00+00'),
    (-1, -1, '00000000-0000-4000-8000-000000000005', 'Coffee at the venue', 'Aarav', 28500, '2026-03-28 04:00:00+00');

insert into entry_participants (entry_id, split_order, member_name)
select e.id, m.position_in_trip, m.member_name from ledger_entries e
join trip_members m on e.trip_id = m.trip_id
where e.trip_id = -1 and (e.id <> -1 or m.position_in_trip < 2);
