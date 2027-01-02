import assert from 'node:assert/strict';
import {test} from 'node:test';
import {addressOfItem, readAddress} from '../../main/resources/dashboard/address.js';
import {tripOf, tripsOf} from '../../main/resources/dashboard/bosses.js';
import {barsOf, rangeOf} from '../../main/resources/dashboard/chart.js';
import {GroupedLayout, around, circlesOf, feelingsByPersonality, relationsOf, viewOf} from '../../main/resources/dashboard/graph.js';
import {askItem, dotsOver, inStepsOf, kindsOf, paidByHand, pricesOver, tradesOf, trendOf} from '../../main/resources/dashboard/item.js';
import {stepToAsk} from '../../main/resources/dashboard/market.js';
import {metersOf, stylesOf} from '../../main/resources/dashboard/pk.js';
import {search} from '../../main/resources/dashboard/words.js';

test('the skill of a player killer has a bar for each area', () => {
  assert.deepEqual(metersOf({areas: [{name: 'PRAYER', level: 0.644}, {name: 'SPECIALS', level: 1}]}), [
    {name: 'Prayer', value: 0.644, maximum: 1, text: '64%'},
    {name: 'Special attacks', value: 1, maximum: 1, text: '100%'},
  ]);
  assert.deepEqual(metersOf(undefined), []);
});

test('attack styles are told in words', () => {
  assert.deepEqual(['MELEE', 'RANGED_MAGIC', 'TRIBRID'].map(stylesOf), ['melee', 'ranged and magic', 'melee, ranged and magic']);
});

test('an item has an address', () => {
  const {view, asked} = readAddress(addressOfItem(453));
  assert.deepEqual([view, asked.get('id')], ['item', '453']);
});

test('a search takes every word and puts what starts with it first', () => {
  const items = ['Black rune', 'Rune arrow', 'Rune platebody', 'Coal'].map(name => ({name}));
  assert.deepEqual(search(items, ' RUNE ').map(({name}) => name), ['Rune arrow', 'Rune platebody', 'Black rune']);
  assert.deepEqual(search(items, 'plate rune').map(({name}) => name), ['Rune platebody']);
  assert.deepEqual(search(items, 'dragon'), []);
});

test('a price stays until it changes, and is unknown before the first', () => {
  const points = [{time: 15, price: 7}, {time: 31, price: 9}];
  assert.deepEqual(pricesOver(points, 5, 0, 0, 10, 5), [5, 7, 7, 9, 9]);
  assert.deepEqual(pricesOver(points, 5, 12, 0, 10, 5), [null, 7, 7, 9, 9]);
  assert.deepEqual(pricesOver([], 5, 0, 0, 10, 2), [5, 5]);
});

test('the trades of an hour are those of the exchange and the rest by hand', () => {
  const hour = {time: 5, trades: 5, amount: 90, exchangeTrades: 2, exchangeAmount: 60};
  assert.deepEqual(kindsOf([hour]),
      [{time: 5, exchange: {trades: 2, value: 60}, hand: {trades: 3, value: 30}}]);
});

test('the price paid by hand leaves the exchange out', () => {
  assert.equal(paidByHand({sold: 30, coins: 3500, exchangeAmount: 20, exchangeCoins: 2000}), 150);
  assert.equal(paidByHand({sold: 20, coins: 2000, exchangeAmount: 20, exchangeCoins: 2000}), undefined);
});

test('a price of an hour stands in its middle, and hours without one leave a gap', () => {
  const hour = 3_600_000;
  const prices = [{time: 0, price: 4}, {time: hour}, {time: 2 * hour, price: 6}, {time: 5 * hour, price: 9}];
  assert.deepEqual(dotsOver(prices, ({price}) => price, 0, hour / 2, 6, 5),
      [null, 4, null, null, 6, null]);
});

test('hours are summed up in longer steps, and a step without a trade stays empty', () => {
  const hour = (trades, value) => ({exchange: {trades, value}, hand: {trades: 0, value: 0}});
  const found = {from: 0, places: 5, entries: [hour(1, 2), hour(2, 3), undefined, undefined, hour(1, 9)], unrecorded: 3,
    handUnrecorded: 2};
  const {places, entries, unrecorded} = inStepsOf(found, 2);
  assert.deepEqual([places, unrecorded, entries.map(entry => entry?.exchange)],
      [3, 1, [{trades: 3, value: 5}, undefined, {trades: 1, value: 9}]]);
});

test('each trade is in the list once, whether it was by hand or on the exchange', () => {
  const coins = amount => [{id: 995, name: 'Coins', amount}];
  const logs = amount => [{id: 7, name: 'Logs', amount}];
  const trades = [{time: 3, trader: 'a', partner: 'b', gave: logs(4), got: coins(100), exchange: false},
    {time: 2, trader: 'c', gave: coins(50), got: logs(2), exchange: true},
    {time: 1, trader: 'a', partner: 'b', gave: [{id: 8, name: 'Axe', amount: 1}], got: logs(3), exchange: false}];
  const deals = [{time: 2, seller: undefined, buyer: 'c', quantity: 2, price: 25}];
  const list = tradesOf(7, deals, trades);
  assert.deepEqual(list.map(({time, seller, buyer, quantity, price, exchange}) =>
      [time, seller, buyer, quantity, price, exchange]),
  [[3, 'a', 'b', 4, 25, false], [2, undefined, 'c', 2, 25, true], [1, 'b', 'a', 3, undefined, false]]);
  assert.equal(list[2].other, '1 \u00d7 Axe');
  // Without an answer of the exchange, its trades are those of the other route.
  assert.deepEqual(tradesOf(7, undefined, trades).map(({exchange}) => exchange), [false, true, false]);
});

// Answers as the routes would, and notes what was asked.
function routes(answers) {
  const asked = [];
  return {asked, ask: async address => {
    asked.push(address);
    return answers(address);
  }};
}

test('offers that were asked for go once the answer about the item lists them', async () => {
  const chosen = {type: 'SELL', price: 9};
  const levels = [{price: 9, offers: 1}];
  const deep = {id: 7, offers: [], buyLevels: [], sellLevels: levels};
  const near = {...deep, offers: [{type: 'SELL', price: 9, quantity: 2}]};
  let market = deep;
  const {ask} = routes(address => ({answer: address.includes('economy') ? {time: 1, hours: 24}
      : address.includes('side=') ? {offers: [{type: 'SELL', price: 9, quantity: 5}]} : market}));
  const missing = exchange => stepToAsk(exchange, chosen);
  const first = await askItem({id: '7', hours: '24', missing, ask});
  assert.equal(first.answer.step.offers[0].quantity, 5);
  market = near;
  const second = await askItem({id: '7', hours: '24', before: first.answer, missing, ask});
  assert.equal(second.answer.step, undefined);
});

test('the number found for a bank note stays while the exchange cannot be read', async () => {
  let failing = false;
  const {asked, ask} = routes(address => address.includes('exchange')
      ? failing ? {status: 503, problem: 'The game is not answering.'} : {answer: {id: 7, time: 1, hours: 24}}
      : address.includes('/7?') ? {answer: {id: 7, time: 1, hours: 24}} : {status: 404});
  const missing = () => undefined;
  const first = await askItem({id: '8', hours: '24', missing, ask});
  assert.deepEqual([first.found, first.answer.unpriced], ['7', false]);
  failing = true;
  asked.length = 0;
  const second = await askItem({id: '8', found: first.found, hours: '24', before: first.answer, missing, ask});
  assert.deepEqual([second.found, second.answer.unpriced, second.answer.item.id, second.problem],
      ['7', false, 7, 'The game is not answering.']);
  assert.deepEqual(asked, ['/api/economy/items/7?hours=24', '/api/exchange/items/8?hours=24']);
});

test('what is not a number in the address asks no route', async () => {
  const {asked, ask} = routes(() => assert.fail());
  for (const id of ['', '..', '7/..', '-1', '1e3', 'coal']) {
    assert.equal((await askItem({id, hours: '24', ask})).problem, 'There is no item with this number.');
  }
  assert.deepEqual(asked, []);
});

test('small changes of a price are no trend', () => {
  assert.deepEqual([trendOf(1005, 1000), trendOf(1020, 1000), trendOf(900, 1000)], ['Steady', 'Rising', 'Falling']);
});

test('a scale that begins above 0 holds every value in four whole steps', () => {
  for (const values of [[150, 152], [150, 150], [1_500_000, 1_430_200], [98, 101, 107], [20, 24], [1, 2], [], [5, 5]]) {
    const {bottom, top} = rangeOf(values);
    assert.ok(values.every(value => value >= bottom && value <= top) && bottom >= 0 && top > bottom, `${values}: ${bottom} ${top}`);
    assert.ok((top - bottom) % 4 === 0 || bottom > 0 && Number.isInteger((top - bottom) / 4), `${values}: ${bottom} ${top}`);
  }
  assert.ok(rangeOf([1000, 1010]).bottom > 900);
  assert.equal(rangeOf([10, 1000]).bottom, 0);
});

test('only values above 0 have a bar', () => {
  assert.equal(barsOf([0, null, 5], 10), 'M1.6 100V50h0.8V100Z');
});

test('bosses belong to trips, whatever their capital letters', () => {
  assert.equal(tripOf('King black dragon').name, 'King Black Dragon');
  assert.equal(tripOf('Verac the Defiled').name, 'Barrows brothers');
  assert.equal(tripOf('Elvarg').name, 'Elvarg');
  const trips = tripsOf([{name: 'Dharok the Wretched', kills: 2}, {name: 'Ahrim the Blighted', kills: 3},
    {name: 'Elvarg', kills: 1}], [{boss: 'King black dragon', members: [{}, {}]}]);
  const of = name => trips.find(trip => trip.name === name);
  assert.deepEqual([of('Barrows brothers').kills, of('King Black Dragon').bots, of('Elvarg').kills], [5, 2, 1]);
  assert.equal(trips.length, 16);
});

const grudge = (from, to, strength = 0.5) => ({from, to, grudge: strength, liking: 0});
const liking = (from, to) => ({from, to, grudge: 0, liking: 0.3});
const people = Array.from({length: 14}, (_, place) => ({name: `p${place}`, personality: place < 2 ? 'PKER' : 'NONE',
  online: place < 3}));

test('a view keeps only the ties that answer its question', () => {
  const ties = [grudge(1, 0), grudge(2, 0), grudge(0, 1), liking(3, 1), liking(4, 5), liking(5, 4), grudge(6, 7), liking(7, 6)];
  assert.deepEqual(viewOf(people, ties, 'resented').hubs, [0, 1, 7]);
  assert.equal(viewOf(people, ties, 'resented').ties.length, 4);
  assert.deepEqual(viewOf(people, ties, 'liked').hubs, [1, 4, 5, 6]);
  assert.deepEqual(viewOf(people, ties, 'mutual').ties.map(({from, to}) => [from, to]), [[1, 0], [0, 1], [4, 5], [5, 4]]);
  assert.equal(viewOf(people, ties, 'online').ties.length, 3);
  assert.equal(viewOf(people, ties, 'all').ties.length, ties.length);
});

test('only some people stand in the middle', () => {
  const ties = Array.from({length: 13}, (_, place) => grudge(place, place + 1));
  assert.equal(viewOf(people, ties, 'resented').hubs.length, 8);
});

test('around somebody are their ties and those between the others', () => {
  const ties = [grudge(0, 1), liking(2, 0), grudge(1, 2), grudge(2, 3)];
  assert.deepEqual(around(ties, 0), ties.slice(0, 3));
  assert.deepEqual(around(ties, 9), []);
});

test('personalities are compared for one of their bots', () => {
  const relations = relationsOf(people.slice(0, 4), [grudge(2, 0), grudge(3, 0), grudge(3, 1), liking(0, 2)]);
  const [pker, none] = feelingsByPersonality(relations);
  assert.deepEqual([pker.personality, pker.resented, pker.likes], ['PKER', 1.5, 0.5]);
  assert.deepEqual([none.resents, none.liked], [1.5, 0.5]);
});

test('groups lie beside each other and never over each other', () => {
  const links = [[0, 1], [1, 2], [3, 4], [5, 6], [6, 7], [7, 5], [8, 9]];
  const settle = before => {
    const layout = new GroupedLayout(10, links, before);
    let steps = 0;
    while (!layout.resting) {
      layout.step();
      steps++;
    }
    return {layout, steps};
  };
  const {layout, steps} = settle();
  const boxes = [[0, 1, 2], [3, 4], [5, 6, 7], [8, 9]].map(group => [layout.x, layout.y].map(values =>
      [Math.min(...group.map(place => values[place])), Math.max(...group.map(place => values[place]))]));
  boxes.forEach((one, index) => boxes.slice(index + 1).forEach(other =>
      assert.ok([0, 1].some(axis => one[axis][1] < other[axis][0] || other[axis][1] < one[axis][0]))));
  const {minX, minY, maxX, maxY} = layout.bounds;
  assert.ok(layout.x.every(x => x > minX && x < maxX) && layout.y.every(y => y > minY && y < maxY));
  assert.ok(settle(layout.positions).steps < steps, 'It did not go on from where everybody was.');
});

test('a layout without anybody rests', () => {
  const layout = new GroupedLayout(0, []);
  layout.step();
  assert.ok(layout.resting);
});

test('the view of the circles leaves out grudges and friends in other circles', () => {
  const members = [0, 0, 0, 1, undefined].map((circle, place) => ({name: `p${place}`, circle}));
  assert.deepEqual(circlesOf(members), [[0, 1, 2], [3]]);
  const ties = [liking(0, 1), grudge(1, 2), liking(2, 3), liking(4, 4)];
  assert.deepEqual(viewOf(members, ties, 'circles').ties, [liking(0, 1)]);
});
