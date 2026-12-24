import assert from 'node:assert/strict';
import {test} from 'node:test';
import {barsOf} from '../../main/resources/dashboard/chart.js';
import {ExchangeView, changeText, hoursOf, latestOf, valuesOf} from '../../main/resources/dashboard/exchange.js';
import {Grid, sortedBy} from '../../main/resources/dashboard/grid.js';
import {SpanChoice} from '../../main/resources/dashboard/spans.js';
import {search} from '../../main/resources/dashboard/words.js';

const HOUR = 3_600_000;

test('every hour of the chosen time has a place, with the one it starts in', () => {
  const time = 100 * HOUR + 1000;
  const {from, places, entries} = hoursOf([{time: 76 * HOUR}, {time: 100 * HOUR}], time, 24);
  assert.equal(from, 76 * HOUR);
  assert.equal(places, 25);
  assert.deepEqual([entries[0].time, entries[24].time, entries.filter(Boolean).length], [76 * HOUR, 100 * HOUR, 2]);
});

test('the latest trades are those of the exchange and those by hand, with the newest first', () => {
  const list = latestOf([{time: 5}, {time: 2}], [{time: 4, exchange: false}, {time: 3, exchange: true}], 3);
  assert.deepEqual(list.map(({time, deal}) => [time, deal === true]), [[5, true], [4, false], [2, true]]);
});

test('a change is only said where there is an earlier value', () => {
  assert.equal(changeText(undefined, 5), '');
  assert.equal(changeText(5, undefined), '');
  assert.equal(changeText(100, 100), 'Same as before');
  assert.equal(changeText(100, 150), '\u25b2 +50% from 100');
  assert.equal(changeText(0, 3), '\u25b2 from 0');
  assert.equal(changeText(0.5, 0.25, share => `${100 * share}%`), '\u25bc from 50%');
});

test('values that are written alike have not changed', () => {
  assert.equal(changeText(0.634, 0.626, share => `${Math.round(100 * share)}%`), 'Same as before');
  assert.equal(changeText(1_200_100, 1_200_900), 'Same as before');
});

test('an hour that ended before the records is not one without a trade', () => {
  const amounts = (trades, value) => ({trades, value});
  const hourly = [{time: 77 * HOUR, exchange: amounts(0, 0), hand: amounts(1, 9)}];
  const found = hoursOf(hourly, 100 * HOUR + 1000, 24, 79 * HOUR + 1000);
  assert.equal(found.unrecorded, 3);
  assert.deepEqual(valuesOf(found, 'exchange').slice(0, 4), [null, null, null, 0]);
  // Trades by hand have records of their own, so a quiet hour of theirs is 0.
  assert.deepEqual(valuesOf(found, 'hand').slice(0, 4), [0, 9, 0, 0]);
  assert.equal(hoursOf([], 100 * HOUR + 1000, 24, 76 * HOUR + 1000).unrecorded, 0);
  assert.equal(hoursOf([], 100 * HOUR, 24, undefined).unrecorded, 0);
});

test('a quiet hour of trades by hand is unknown before guide prices were recorded', () => {
  const amounts = (trades, value) => ({trades, value});
  const hourly = [{time: 77 * HOUR, exchange: amounts(0, 0), hand: amounts(1, 9)}];
  const found = hoursOf(hourly, 100 * HOUR + 1000, 24, undefined, 79 * HOUR + 1000);
  assert.deepEqual([found.unrecorded, found.handUnrecorded], [0, 3]);
  assert.deepEqual(valuesOf(found, 'hand').slice(0, 4), [null, 9, null, 0]);
  assert.deepEqual(valuesOf(found, 'exchange').slice(0, 4), [0, 0, 0, 0]);
});

// Enough of a page for the parts that only build elements.
function element() {
  return {children: [], dataset: {}, style: {}, classList: {add() {}, toggle() {}}, value: '',
    append(...added) { this.children.push(...added); }, addEventListener() {}, setAttribute() {},
    replaceChildren(...added) { this.children = added; }};
}

globalThis.document = {createElement: element, createElementNS: element};

test('a wrong order in the address leaves the one that the table begins with', () => {
  const columns = [{sort: 'name', title: 'Item', value: ({n}) => n}, {sort: 'value', title: 'Value', value: ({v}) => v}];
  const grid = new Grid(element(), ({n}) => n, columns, 'None.', {column: 'value', descending: true});
  const names = () => grid.sorted([{n: 'a', v: 1}, {n: 'b', v: 2}]).map(({n}) => n);
  for (const order of ['', 'nothing', '-nothing', '--name', 'NAME']) {
    grid.order = order;
    assert.deepEqual([grid.order, names()], ['', ['b', 'a']], order);
  }
  grid.order = 'name';
  assert.deepEqual([grid.order, names()], ['name', ['a', 'b']]);
});

test('a wrong time in the address is the last day, and a search takes any text', () => {
  const span = new SpanChoice(element(), () => {});
  for (const hours of ['999', '-1', '', undefined, '168x']) {
    span.hours = hours;
    assert.deepEqual([span.hours, span.asked], ['24', undefined]);
  }
  assert.deepEqual(search([{name: 'Coal'}], '(.*[<b>'), []);
  assert.deepEqual(search([{name: 'Coal'}], '   '), [{name: 'Coal'}]);
});

test('an answer to an older question is dropped, also about the same time', async () => {
  const waiting = [];
  const real = globalThis.fetch;
  globalThis.fetch = () => new Promise(answer => waiting.push(body => answer({ok: true, json: async () => body})));
  try {
    const view = new ExchangeView(() => element(), () => {});
    const asked = [view.load('24'), view.load('168'), view.load('24')];
    // Each question asks two routes. The newest is answered first.
    for (const [question, mark] of [[2, 'newest'], [0, 'oldest'], [1, 'week']]) {
      waiting[2 * question]({mark, items: []});
      waiting[2 * question + 1]({mark, items: []});
      await asked[question];
    }
    assert.equal(view.market.mark, 'newest');
  } finally {
    globalThis.fetch = real;
  }
});

test('entries without a value come last in both directions', () => {
  const entries = [{n: 2}, {}, {n: 10}, {n: 1}];
  const values = descending => sortedBy(entries, ({n}) => n, descending).map(({n}) => n);
  assert.deepEqual(values(false), [1, 2, 10, undefined]);
  assert.deepEqual(values(true), [10, 2, 1, undefined]);
});

test('a stacked bar stands on the one below it', () => {
  assert.equal(barsOf([0, 8], 10, [0, 5]), 'M0.6 50V20h0.8V50Z');
});
