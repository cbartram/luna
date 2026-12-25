import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import {RATES, crowdOf, loopsByBot, placeAround, placeBetween, plainly, rateOf, rateStep, scriptTitle, share, startOf,
  tilesOf, timesUsual, trendText} from '../../main/resources/dashboard/trouble.js';

const HOUR = 3_600_000;

const styles = readFileSync(new URL('../../main/resources/dashboard/style.css', import.meta.url), 'utf8');

test('a bot counts once, by the worst that is wrong with it', () => {
  const standing = [{bot: 'a', waiting: false}, {bot: 'b', waiting: true}, {bot: 'c', waiting: true}];
  const loops = [{bot: 'a', script: 'X', starts: 12}, {bot: 'b', script: 'X', starts: 11}, {bot: 'd', script: 'X', starts: 10}];
  const crowd = crowdOf({bots: 10, standing, standingInAll: 1, waitingInAll: 2, loops});
  assert.deepEqual([crowd.stuck, crowd.looping, crowd.waiting].map(bots => bots.map(({bot}) => bot)),
      [['a'], ['b', 'd'], ['c']]);
  assert.deepEqual(crowd.counts, {stuck: 1, looping: 2, waiting: 1, busy: 6});
});

test('bots that the server only counts are in the counts', () => {
  const {stuck, counts} = crowdOf({bots: 100, standing: [{bot: 'a', waiting: false}], standingInAll: 60, waitingInAll: 5,
    loops: []});
  assert.equal(stuck.length, 1);
  assert.deepEqual(counts, {stuck: 60, looping: 0, waiting: 5, busy: 35});
});

test('the scripts of a bot are together', () => {
  assert.deepEqual(loopsByBot([{bot: 'a', script: 'X', starts: 21}, {bot: 'b', script: 'X', starts: 20},
    {bot: 'a', script: 'Y', starts: 13}]), [
    {bot: 'a', starts: 21, scripts: [{script: 'X', starts: 21}, {script: 'Y', starts: 13}]},
    {bot: 'b', starts: 20, scripts: [{script: 'X', starts: 20}]},
  ]);
});

test('only everybody is 100 percent', () => {
  assert.deepEqual([share(500, 500), share(4999, 5000), share(482, 500), share(1, 5000), share(0, 5)],
      ['100%', '99.9%', '96.4%', '< 0.1%', '0%']);
});

test('the last hour is compared with the hours before it', () => {
  assert.equal(timesUsual({day: 90, hour: 30}, 4 * HOUR), 1.5);
  // The server counts back one day at most.
  assert.equal(timesUsual({day: 240, hour: 10}, 100 * HOUR), 1);
  assert.equal(timesUsual({day: 40, hour: 0}, 5 * HOUR), 0);
});

test('nothing is compared with too little', () => {
  assert.equal(timesUsual({day: 90, hour: 30}, 2.9 * HOUR), undefined);
  assert.equal(timesUsual({day: 30, hour: 30}, 5 * HOUR), undefined);
  assert.equal(timesUsual({day: 8, hour: 4}, 5 * HOUR), undefined);
});

test('a trend is only told when there is one', () => {
  assert.deepEqual([undefined, 1, 2.04, 0.5, 0.001, 0].map(trendText),
      [undefined, 'about as many as usual', '2.0 times the usual', '50% of the usual', '1% of the usual', 'fewer than usual']);
});

test('trouble per hour needs a script that ran', () => {
  assert.equal(rateOf({day: 50, hours: 10}), 5);
  assert.equal(rateOf({day: 50, hours: 0.01}), undefined);
  assert.deepEqual([0, 3, 29.9, 30, 1000].map(rateStep), [0, 1, 2, 3, RATES.length]);
});

test('every step has a color', () => {
  for (let step = 0; step <= RATES.length; step++) {
    assert.match(styles, new RegExp(`\\[data-step='${step}'] \\{\\s+--tile: #`));
  }
});

test('the names of scripts are readable', () => {
  assert.deepEqual(['SellToStoreBotScript', 'NpcCombatScript', 'GeneralProfitCoordinator', 'ObtainSupplies', 'None', 'Script']
      .map(scriptTitle), ['Sell To Store', 'Npc Combat', 'General Profit', 'Obtain Supplies', 'No script', 'Script']);
});

test('a reason tells where the trip got stuck', () => {
  const reason = 'Leg 2 of 2 (WALK to Position{x=3239, y=3619, z=0}) failed: could not walk to '
      + 'Position{x=3239, y=3619, z=0} from Position{x=3226, y=3570, z=1} (DIDNT_REACH)';
  assert.deepEqual(startOf(reason), {x: 3226, y: 3570, plane: 1});
  assert.equal(startOf('Leg 1 of 4 (CROSSING to Position{x=1, y=2, z=0}) failed: the guard did not offer the toll'), undefined);
  assert.equal(plainly(reason),
      'Leg 2 of 2 (WALK to (3239, 3619)) failed: could not walk to (3239, 3619) from (3226, 3570, 1) (DIDNT_REACH)');
});

test('a map shows all the tiles, but not too close', () => {
  const {x, y, zoom} = placeAround([{x: 100, y: 200}, {x: 299, y: 249}], 400, 400, 8);
  assert.deepEqual([x, y], [200, 225]);
  assert.ok(200 * zoom < 400 && 200 * zoom > 300);
  assert.deepEqual(placeAround([{x: 10, y: 20}], 400, 400, 5), {x: 10.5, y: 20.5, zoom: 5});
});

test('a flight begins and ends where it should', () => {
  const [near, far] = [{x: 10, y: 20, zoom: 8}, {x: 500, y: 100, zoom: 0.5}];
  for (const [from, to] of [[near, far], [far, near], [near, {...near, x: 40}]]) {
    assert.deepEqual(placeBetween(from, to, 0), from);
    assert.deepEqual(placeBetween(from, to, 1), to);
    const xs = [0, 0.25, 0.5, 0.75, 1].map(part => placeBetween(from, to, part).x);
    assert.deepEqual(xs, [...xs].sort((a, b) => from.x < to.x ? a - b : b - a));
  }
});

test('tiles fill the rectangle in proportion and do not overlap', () => {
  const values = [13107, 12064, 7864, 3560, 3528, 2291, 900, 300, 80, 32, 32, 1];
  const tiles = tilesOf(values, 900, 400);
  const total = values.reduce((sum, value) => sum + value, 0);
  tiles.forEach(({x, y, width, height}, index) => {
    assert.ok(Math.abs(width * height - 360_000 * values[index] / total) < 1e-6);
    assert.ok(x >= -1e-6 && y >= -1e-6 && x + width <= 900 + 1e-6 && y + height <= 400 + 1e-6);
    for (const other of tiles.slice(index + 1)) {
      const wide = Math.min(x + width, other.x + other.width) - Math.max(x, other.x);
      const high = Math.min(y + height, other.y + other.height) - Math.max(y, other.y);
      assert.ok(wide < 1e-6 || high < 1e-6);
    }
  });
  assert.ok(tiles.slice(0, 6).every(({width, height}) => Math.max(width / height, height / width) < 3));
  assert.deepEqual(tilesOf([], 900, 400), []);
});
