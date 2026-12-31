'use strict';

const $ = (selector) => document.querySelector(selector);
const form = $('form');
const editor = $('#editor');
const api = '/api/trips';
const money = (paise) =>
  '₹' +
  (paise / 100).toLocaleString('en-IN', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  });
const date = new Intl.DateTimeFormat('en-IN', { day: 'numeric', month: 'short' });
let current, toastTimer;

function node(tag, text = '', style = '') {
  const element = document.createElement(tag);
  element.textContent = text;
  element.className = style;
  return element;
}

function notify(message) {
  clearTimeout(toastTimer);
  $('#toast').textContent = message;
  $('#toast').hidden = false;
  toastTimer = setTimeout(() => ($('#toast').hidden = true), 2600);
}

async function request(path, method = 'GET', payload, key) {
  const headers = {};
  if (key) headers['Idempotency-Key'] = key;
  if (payload) headers['Content-Type'] = 'application/json';
  const response = await fetch(api + path, { method, headers, body: JSON.stringify(payload) });
  const result = await response.json();
  if (!response.ok) throw new Error(result.detail || 'Could not save this entry. Check the fields.');
  return result;
}

function avatar(member) {
  const badge = node(
    'span',
    Array.from(member)[0].toUpperCase(),
    'avatar c' + (current.members.indexOf(member) % 4),
  );
  badge.title = member;
  badge.setAttribute('aria-hidden', 'true');
  return badge;
}

const icons = {
  rail: 'M5 17V6Q5 3 12 3T19 6V17Q19 19 17 19H7Q5 19 5 17ZM5 11H19M12 5V11M8 15H9M15 15H16M8 19L5 22M16 19L19 22',
  cup: 'M4 9H17V15Q17 21 11 21H10Q4 21 4 15ZM17 10H19A3 3 0 0 1 19 16H17M7 3V5M11 2V5M15 3V5',
  food: 'M4 3V9Q4 12 7 12T10 9V3M7 3V21M19 21V3Q14 6 15 14H19',
  bed: 'M3 5V20M21 20V13Q21 9 17 9H12V15M3 15H21M10 10A2.5 2.5 0 1 1 5 10A2.5 2.5 0 1 1 10 10',
  bill: 'M5 3H19V21L16 19L12 21L8 19L5 21ZM9 8H15M9 12H14',
  paid: 'M3 8H21L16 3M21 16H3L8 21',
};

function icon(item) {
  const tests = {
    rail: /train|rail|metro/i,
    cup: /coffee|tea\b|cafe/i,
    bed: /stay|hotel|hostel/i,
    food: /dinner|lunch|food|breakfast/i,
  };
  const kind = item.recipient
    ? 'paid'
    : Object.keys(tests).find((k) => tests[k].test(item.label)) || 'bill';
  const badge = node('span', '', 'icon ' + kind);
  // The SVG path comes exclusively from the static dictionary above.
  badge.innerHTML =
    '<svg aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8" ' +
    'stroke-linecap="round" stroke-linejoin="round" viewBox="0 0 24 24"><path d="' +
    icons[kind] +
    '"/></svg>';
  return badge;
}

function entry(item) {
  const details = node('details');
  const summary = node('summary');
  const description = node('div', '', 'detail');
  const paid = item.recipient ? item.payer + ' paid ' + item.recipient : 'Paid by ' + item.payer;
  description.append(
    node('b', item.label),
    node('small', paid + ' · ' + date.format(new Date(item.recordedAt))),
  );
  summary.append(icon(item), description, node('strong', money(item.amountPaise)));
  const split = node('div', '', 'breakdown');
  if (item.recipient)
    split.append(node('small', 'Recorded repayment. This does not change total spending.'));
  else {
    split.append(node('small', 'Individual shares'));
    for (const member of current.members) {
      if (!Object.hasOwn(item.shares, member)) continue;
      const line = node('div', member, 'line');
      line.append(node('strong', money(item.shares[member])));
      split.append(line);
    }
  }
  details.append(summary, split);
  return details;
}

function showHistory(filter) {
  document
    .querySelectorAll('#filters button')
    .forEach((button) => button.setAttribute('aria-pressed', button.textContent === filter));
  const items = current.entries.filter(
    (item) => filter === 'All' || (filter === 'Expenses' ? !item.recipient : !!item.recipient),
  );
  $('#history').replaceChildren(...items.map(entry));
  $('#undo').hidden = !items.length || items[0].id !== current.entries[0].id;
  if (!items.length) {
    $('#history').append(
      node(
        'p',
        filter === 'Repayments'
          ? 'No repayments recorded yet.'
          : 'Add an expense to start splitting costs.',
        'empty',
      ),
    );
  }
}

function render(trip) {
  current = trip;
  $('#trips').value = String(trip.id);
  $('#name').textContent = trip.name;
  $('#group').textContent =
    (trip.id === -1 ? 'Sample trip' : 'Group trip') + ' · ' + trip.members.length + ' people';
  $('#people').replaceChildren(...trip.members.map(avatar));
  $('#total').textContent = money(trip.ledger.totalPaise);
  showHistory('All');
  $('#balances').replaceChildren(
    ...trip.members.map((member) => {
      const net = trip.ledger.balances[member];
      const value = net > 0 ? 'Gets ' + money(net) : net < 0 ? 'Owes ' + money(-net) : 'Settled';
      const row = node('div', '', 'line');
      row.append(
        avatar(member),
        node('span', member),
        node('strong', value, net < 0 ? 'negative' : 'positive'),
      );
      return row;
    }),
  );
  const transfers = trip.ledger.transfers;
  $('#count').textContent = transfers.length + (transfers.length === 1 ? ' transfer' : ' transfers');
  $('#transfers').replaceChildren(
    ...transfers.map((t) => {
      const row = node('div', '', 'transfer');
      const pair = node('span', t.from);
      pair.append(node('i', ' → '), t.to);
      const button = node('button', 'Record');
      button.onclick = () => payment(t);
      row.append(pair, node('strong', money(t.amountPaise)), button);
      return row;
    }),
  );
  if (!transfers.length) $('#transfers').append(node('p', 'Everyone is settled up.', 'empty'));
  $('#status').hidden = true;
  $('main').hidden = false;
}

async function load(id) {
  $('#trips').disabled = true;
  $('#new').disabled = true;
  $('main').hidden = true;
  try {
    if (id == null) {
      const trips = await request('');
      $('#trips').replaceChildren(...trips.map((t) => new Option(t.name, t.id)));
      id = trips[0].id;
    }
    render(await request('/' + id));
  } catch (error) {
    $('#status').hidden = false;
    $('#status').textContent = 'Could not load this trip. Refresh the page to retry.';
  } finally {
    $('#trips').disabled = false;
    $('#new').disabled = false;
  }
}

function field(title, input) {
  const label = node('label', title);
  label.append(input);
  $('#fields').append(label);
  return input;
}

function input(title, name, placeholder, maxLength) {
  const el = node('input');
  Object.assign(el, { name, placeholder, maxLength, required: true });
  return field(title, el);
}

function amount(value = '') {
  const el = input('Amount (₹)', 'rupees', '0.00', 15);
  el.inputMode = 'decimal';
  el.value = value;
  return el;
}

function paise(text) {
  if (!/^\d{1,11}(\.\d{1,2})?$/.test(text))
    throw new Error('Enter rupees with up to two decimal places.');
  const [rupees, fraction = ''] = text.split('.');
  const result = Number(rupees) * 100 + Number(fraction.padEnd(2, '0'));
  if (result < 1) throw new Error('Enter an amount above zero.');
  return result;
}

function openForm(title, action, save) {
  $('#title').textContent = title;
  $('#submit').textContent = action;
  $('#error').textContent = '';
  $('#fields').replaceChildren();
  let previousBody, key;
  const post = (path, body) => {
    // A retry after a lost response keeps the key. Editing the form starts a new operation.
    const serialized = JSON.stringify(body);
    if (serialized !== previousBody) key = crypto.randomUUID();
    previousBody = serialized;
    return request('/' + current.id + path, 'POST', body, key);
  };
  form.onsubmit = async (event) => {
    event.preventDefault();
    $('#submit').disabled = $('#close').disabled = true;
    try {
      const result = await save(new FormData(form), post);
      render(result);
      editor.close();
      notify('Trip updated');
    } catch (error) {
      $('#error').textContent = error.message;
    } finally {
      $('#submit').disabled = $('#close').disabled = false;
    }
  };
}

$('#new').onclick = () => {
  openForm('New trip', 'Create trip', async (data) => {
    const members = data
      .get('members')
      .split(',')
      .map((name) => name.trim());
    if (members.length < 2 || members.length > 24 || members.some((name) => !name || name.length > 32)) {
      throw new Error('Enter 2 to 24 names, each up to 32 characters.');
    }
    const trip = await request('', 'POST', { name: data.get('name'), members });
    $('#trips').prepend(new Option(trip.name, trip.id));
    return trip;
  });
  input('Trip name', 'name', 'Mumbai weekend', 60);
  input('People, separated by commas', 'members', 'Aarav, Meera, Kabir', 820);
  editor.showModal();
};

$('#add').onclick = () => {
  openForm('Add expense', 'Save expense', (data, post) => {
    const participants = data.getAll('participant');
    if (!participants.length) throw new Error('Choose at least one person to split with.');
    const amountPaise = paise(data.get('rupees'));
    if (amountPaise > 100000000) throw new Error('The maximum expense is ₹10,00,000.');
    return post('/expenses', {
      label: data.get('label'),
      payer: data.get('payer'),
      amountPaise,
      participants,
    });
  });
  input('What was it for?', 'label', 'Cab to the station', 80);
  amount();
  const payer = field('Paid by', node('select'));
  payer.name = 'payer';
  const split = node('fieldset');
  split.append(node('legend', 'Split equally between'));
  current.members.forEach((name) => {
    payer.append(new Option(name, name));
    const box = node('input');
    Object.assign(box, { type: 'checkbox', name: 'participant', value: name, checked: true });
    const label = node('label', name);
    label.prepend(box);
    split.append(label);
  });
  $('#fields').append(split);
  editor.showModal();
};

function payment(t) {
  openForm('Record repayment', 'Record payment', (data, post) => {
    const amountPaise = paise(data.get('rupees'));
    if (amountPaise > t.amountPaise) throw new Error('Enter up to ' + money(t.amountPaise) + '.');
    return post('/repayments', { from: t.from, to: t.to, amountPaise });
  });
  $('#fields').append(
    node('p', t.from + ' → ' + t.to),
    node('small', 'Record money already paid outside TripLedger. You can enter a partial payment.'),
  );
  amount((t.amountPaise / 100).toFixed(2));
  editor.showModal();
}

$('#undo').onclick = () => {
  const item = current.entries[0];
  openForm('Undo latest entry?', 'Undo entry', () =>
    request('/' + current.id + '/entries/' + item.id, 'DELETE'),
  );
  $('#fields').append(
    node('p', item.label + ' · ' + money(item.amountPaise)),
    node('small', 'This removes the entry and recalculates the balances.'),
  );
  editor.showModal();
};

$('#close').onclick = () => editor.close();
editor.oncancel = (event) => {
  if ($('#submit').disabled) event.preventDefault();
};
$('#trips').onchange = (event) => load(event.target.value);
$('#filters').onclick = (event) => {
  if (event.target.tagName === 'BUTTON') showHistory(event.target.textContent);
};
$('#print').onclick = () => {
  showHistory('All');
  window.print();
};
load();
