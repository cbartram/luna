import assert from 'node:assert/strict';
import {test} from 'node:test';
import {
  TraderPanel, countedOf, lateSince, linesOf, profitOf, slotsOf, waitingOf,
} from '../../main/resources/dashboard/trader.js';

const DAY = 86_400_000;

test('the eight slots count from 1, and a slot without an offer is empty', () => {
  const slots = slotsOf([{slot: 0, id: 1}, {slot: 7, id: 2}]);
  assert.deepEqual(slots.map(({number}) => number), [1, 2, 3, 4, 5, 6, 7, 8]);
  assert.deepEqual(slots.map(({offer}) => offer?.id), [1, undefined, undefined, undefined, undefined, undefined,
    undefined, 2]);
  assert.equal(slotsOf([{slot: 9}]).length, 10);
});

test('what waits to be collected is added up by item, with the coins last', () => {
  const offer = (id, readyItems, readyCoins) => ({id, name: `Item ${id}`, readyItems, readyCoins});
  assert.deepEqual(waitingOf([offer(5, 3, 0), offer(6, 0, 40), offer(5, 2, 60), offer(7, 0, 0)]),
      [{id: 5, name: 'Item 5', amount: 5}, {id: 995, name: 'Coins', amount: 100}]);
  assert.deepEqual(waitingOf([]), []);
});

test('the records are late only where they begin after the start of the time', () => {
  assert.equal(lateSince({time: 10 * DAY, hours: 168, since: DAY}), undefined);
  assert.equal(lateSince({time: 10 * DAY, hours: 168, since: 3 * DAY + 1000}), undefined);
  assert.equal(lateSince({time: 10 * DAY, hours: 168, since: 9 * DAY}), 9 * DAY);
  assert.equal(lateSince({time: 10 * DAY, hours: 168}), undefined);
});

test('there is a profit only where something was bought and sold again', () => {
  const none = profitOf({items: [{resold: 0, sold: 3}], tax: 0});
  assert.equal(none.shown, false);
  assert.match(none.text, /Nothing that it sold in the last 7 days/);
  for (const items of [[], [{resold: 0, sold: 0}]]) {
    assert.match(profitOf({items, tax: 0}).text, /sold nothing yet/);
  }
  const some = profitOf({items: [{resold: 2, sold: 2}, {resold: 3, sold: 8}], tax: 4});
  assert.equal(some.shown, true);
  assert.match(some.text, /the 5 items .* after tax.* 5 of 10 sold count.*in the last 7 days/);
  assert.doesNotMatch(profitOf({items: [{resold: 1, sold: 1}], tax: 0}).text, /tax|sold count/);
});

test('an item says how many of the sold ones count, unless all or none do', () => {
  assert.equal(countedOf({resold: 60, sold: 65}), '60 of 65 sold count');
  assert.equal(countedOf({resold: 65, sold: 65}), '');
  assert.equal(countedOf({resold: 0, sold: 3}), '');
});

test('a bot that never used the exchange gets one line', () => {
  const unused = {used: false, offers: []};
  assert.equal(linesOf({...unused, enabled: true}, true).length, 1);
  assert.deepEqual(linesOf({...unused, enabled: false}, false), ['The Grand Exchange is off.']);
  assert.deepEqual(linesOf({used: true, enabled: true, offers: []}, false), []);
});

test('an offline bot is told whether its open offers go on or are paused', () => {
  const answer = paused => ({used: true, enabled: true, offers: [{state: 'OPEN', paused}]});
  assert.deepEqual(linesOf(answer(false), true), []);
  assert.match(linesOf(answer(false), false)[0], /go on/);
  assert.match(linesOf(answer(true), false)[0], /paused/);
  assert.deepEqual(linesOf({used: true, enabled: true, offers: [{state: 'FINISHED'}]}, false), []);
});

// Enough of a page for a panel of a bot that never used the exchange.
function element() {
  return {children: [], dataset: {}, classList: {toggle() {}}, textContent: '', addEventListener() {},
    append(...added) { this.children.push(...added); }, replaceChildren(...added) { this.children = added; }};
}

/**
 * Runs a test with a page, timers that pass by hand and a server that answers when told to.
 */
async function withPanel(context, run) {
  const real = {document: globalThis.document, fetch: globalThis.fetch};
  const waiting = [];
  globalThis.document = {createElement: element};
  globalThis.fetch = address => address === '/api/icons' ? Promise.resolve({ok: false})
      : new Promise(answer => waiting.push((body, status = 200) =>
          answer({ok: status === 200, status, json: async () => body})));
  context.mock.timers.enable({apis: ['setTimeout']});
  const parts = new Map();
  const find = id => parts.get(id) ?? parts.set(id, element()).get(id);
  const panel = new TraderPanel({getElementById: find}, 'Bob', () => {});
  const settle = () => new Promise(done => setImmediate(done));
  const lines = () => find('bot-exchange-lines').children.map(line => line.children.join(''));
  try {
    await run({panel, waiting, settle, lines});
  } finally {
    panel.close();
    Object.assign(globalThis, real);
  }
}

const unused = {time: DAY, hours: 168, enabled: true, used: false, offers: []};

test('the panel asks again a minute after an answer, and keeps what it has when that fails', context =>
    withPanel(context, async ({panel, waiting, settle, lines}) => {
      panel.open();
      await settle();
      assert.equal(waiting.length, 1);
      context.mock.timers.tick(120_000);
      assert.equal(waiting.length, 1, 'no second question while one is open');
      waiting[0](unused);
      await settle();
      assert.equal(lines().length, 1);
      context.mock.timers.tick(59_999);
      assert.equal(waiting.length, 1);
      context.mock.timers.tick(1);
      await settle();
      assert.equal(waiting.length, 2);
      waiting[1](undefined, 503);
      await settle();
      const [problem, line] = lines();
      assert.match(problem, /could not be read.*What is shown is from /);
      assert.match(line, /has not used/);
    }));

test('a closed panel shows no late answer and asks no more', context =>
    withPanel(context, async ({panel, waiting, settle, lines}) => {
      panel.open();
      await settle();
      panel.close();
      waiting[0](unused);
      await settle();
      assert.deepEqual(lines(), []);
      context.mock.timers.tick(600_000);
      await settle();
      assert.equal(waiting.length, 1);
    }));

test('closing also stops the next question', context =>
    withPanel(context, async ({panel, waiting, settle}) => {
      panel.open();
      await settle();
      waiting[0](unused);
      await settle();
      panel.close();
      context.mock.timers.tick(600_000);
      await settle();
      assert.equal(waiting.length, 1);
    }));
