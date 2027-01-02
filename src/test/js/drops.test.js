import assert from 'node:assert/strict';
import {test} from 'node:test';
import {addressOfDrop} from '../../main/resources/dashboard/address.js';
import {LootIndex, byBand, levelText} from '../../main/resources/dashboard/loot.js';
import {KILLS, likelihoodOf, stacksOf, stepOf, summaryOf} from '../../main/resources/dashboard/sources.js';
import {bandOf, chanceAfter, chanceOf, fillOf, killsFor, oddsOf, percentOf, quantityOf, timesOf} from '../../main/resources/dashboard/rarity.js';

const drop = (item, chance, roll = 0, min = 1, max = min) => ({item, min, max, chance, roll});

const form = (npc, drops, shared = [], uniques = []) => ({npcs: [npc], levels: [npc], uniques, listed: false, drops, shared});

// Bones are 1, a dragon axe 2, logs 3 with the note 4, and a sapphire 5.
const answer = {
  items: {1: {name: 'Bones'}, 2: {name: 'Dragon axe'}, 4: {name: 'Logs', noteOf: 3}, 5: {name: 'Uncut sapphire'}},
  shared: [{name: 'Gem drop table', drops: [drop(5, 0.25)]}],
  monsters: [
    {name: 'Axe man', boss: false, forms: [form(10, [drop(1, 1)])]},
    {name: 'Dagannoth Rex', boss: true, forms: [form(20, [drop(1, 1), drop(2, 1 / 128)], [{table: 0, chance: 0.5}], [2])]},
    {name: 'Guard', boss: false, forms: [form(30, [drop(4, 0.1, 0, 5, 9)]), form(31, [drop(4, 0.5), drop(2, 0)])]},
  ],
};

const names = entries => entries.map(({monster}) => monster.name);

test('rarities begin at their least chance', () => {
  assert.deepEqual([1, 0.95, 1 / 25, 1 / 25.1, 1 / 100, 1 / 101, 1 / 1000, 1 / 1001, 0].map(chance => bandOf(chance).name),
      ['always', 'common', 'common', 'uncommon', 'uncommon', 'rare', 'rare', 'very-rare', 'off']);
});

test('odds have a tenth where it says something', () => {
  assert.deepEqual([1, 0.0390625, 0.5, 1 / 128, 1 / 2986.7, 0].map(oddsOf),
      ['Always', '1/25.6', '1/2', '1/128', '1/2,987', 'Never']);
  assert.equal(percentOf(1 / 128), '0.781%');
});

test('a multiplier has at most three digits', () => {
  assert.deepEqual([1, 5, 10, 2.5, 0.96774, 0, 1000].map(timesOf), ['1×', '5×', '10×', '2.5×', '0.968×', '0×', '1,000×']);
});

test('half of all players have a drop of 1/128 after 89 kills', () => {
  assert.deepEqual([killsFor(1 / 128), killsFor(0.5), killsFor(1), killsFor(0.4)], [89, 1, 1, 2]);
});

test('the bar of a drop goes from always to 1/100,000', () => {
  assert.deepEqual([1, 0.1, 0.00001, 0.000001, 0].map(chance => Math.round(100 * fillOf(chance))), [100, 80, 0, 0, 0]);
});

test('an item twice in one roll adds up, and in two rolls it can drop twice', () => {
  const wanted = item => item === 1;
  assert.equal(chanceOf({drops: [drop(1, 0.25), drop(1, 0.25), drop(2, 0.5)], shared: []}, [], wanted), 0.5);
  assert.equal(chanceOf({drops: [drop(1, 0.5, 0), drop(1, 0.5, 1)], shared: []}, [], wanted), 0.75);
  assert.equal(chanceOf({drops: [], shared: [{table: 0, chance: 0.5}]}, [{drops: [drop(1, 0.5)]}], wanted), 0.25);
  assert.equal(chanceOf({drops: [drop(1, 1), drop(1, 0.5)], shared: []}, [], wanted), 1);
});

test('amounts are one number or a range', () => {
  assert.equal(quantityOf({min: 3, max: 3}, String), '3');
  assert.equal(quantityOf({min: 25, max: 50}, String), '25-50');
});

test('levels are named one by one up to three', () => {
  assert.deepEqual([[], [13], [13, 14], [13, 14, 16], [2, 5, 9, 40]].map(levelText),
      ['No combat level', 'Level 13', 'Levels 13 and 14', 'Levels 13, 14 and 16', 'Levels 2 to 40']);
});

test('bosses come first, and a name comes before an item with that name', () => {
  const index = new LootIndex(answer);
  assert.deepEqual(names(index.search('', undefined)), ['Dagannoth Rex', 'Axe man', 'Guard']);
  assert.deepEqual(names(index.search('axe', undefined)), ['Axe man', 'Dagannoth Rex']);
  assert.deepEqual(names(index.search('', undefined, ({uniques}) => uniques > 0)), ['Dagannoth Rex']);
  assert.deepEqual(index.search('shark', undefined), []);
});

test('the strongest boss is at the top, whatever its name', () => {
  const boss = (name, npc) => ({name, boss: true, forms: [form(npc, [drop(1, 1)])]});
  const index = new LootIndex({...answer, monsters: [boss('Ahrim', 98), boss('Kalphite Queen', 333), ...answer.monsters]});
  assert.deepEqual(names(index.search('', undefined)), ['Kalphite Queen', 'Ahrim', 'Dagannoth Rex', 'Axe man', 'Guard']);
});

test('an item finds its monsters, also in a shared table and as a bank note', () => {
  const index = new LootIndex(answer);
  const [sapphire] = index.search('', 5);
  assert.deepEqual([sapphire.monster.name, sapphire.chance, sapphire.found], ['Dagannoth Rex', 0.125, [5]]);
  for (const logs of [3, 4]) {
    const [guard] = index.search('', logs);
    // The kind of guard that drops them the most stands for all.
    assert.deepEqual([guard.form.npcs, guard.chance, guard.found, index.nameOf(logs)], [[31], 0.5, [3], 'Logs']);
  }
  assert.deepEqual(names(index.search('rex', 1)), ['Dagannoth Rex']);
  assert.deepEqual(index.search('', 999), []);
});

test('an item in the chest of a monster leads to that monster', () => {
  const obor = {...form(40, [drop(1, 1), drop(6, 0.25)], [], [7]), chest: [drop(7, 0.5), drop(6, 0.5), drop(6, 0.5, 1)]};
  const index = new LootIndex({...answer, items: {...answer.items, 6: {name: 'Giant key'}, 7: {name: 'Hill giant club'}},
    monsters: [...answer.monsters, {name: 'Obor', boss: true, forms: [obor]}]});
  const [club] = index.search('club');
  assert.deepEqual([club.monster.name, club.chance, club.found], ['Obor', 0.5, [7]]);
  // The kill and the two rolls of the chest are three chances of a key.
  assert.equal(index.search('', 6)[0].chance, 1 - 0.75 * 0.5 * 0.5);
  assert.deepEqual(index.find(40).form.drops.map(({item}) => item), [1, 6]);
  assert.equal(index.sourcesOf(7)[0].monster.name, 'Obor');
});

test('what is turned off is no source of an item', () => {
  const index = new LootIndex(answer);
  const {monster} = index.find(20);
  assert.deepEqual([index.othersWith(2, monster), index.othersWith(1, monster)], [[], ['Axe man']]);
  assert.deepEqual(index.countSources(2, monster), {sources: 1, elsewhere: 0});
  // The guard has the axe in its table with a rate of 0, so all of its sources are elsewhere.
  assert.deepEqual(index.countSources(2, index.find(31).monster), {sources: 1, elsewhere: 1});
  assert.deepEqual(index.countSources(5, index.find(10).monster), {sources: 1, elsewhere: 1});
  assert.equal(index.find(31).form.npcs[0], 31);
  assert.equal(index.find(999), undefined);
});

test('drops of a shared table have the odds of a kill', () => {
  const [found] = new LootIndex(answer).dropsOfShared({table: 0, chance: 0.5}).drops;
  assert.deepEqual([found.chance, found.onTable], [0.125, 0.25]);
});

test('drops are in bands with the likeliest first', () => {
  const bands = byBand([drop(1, 0.001), drop(2, 1), drop(3, 0.005), drop(4, 0)]);
  assert.deepEqual(bands.map(({band, drops}) => [band.name, drops.map(({item}) => item)]),
      [['always', [2]], ['rare', [3, 1]], ['off', [4]]]);
});

const sourcesOf = item => new LootIndex(answer).sourcesOf(item);

test('the sources of an item are the likeliest forms that drop it', () => {
  const [source, ...others] = sourcesOf(3);
  assert.equal(others.length, 0);
  assert.equal(source.monster.name, 'Guard');
  assert.deepEqual(source.form.npcs, [31]);
  assert.deepEqual([source.chance, source.min, source.max, source.noted, source.table], [0.5, 1, 1, true, undefined]);
  assert.deepEqual(sourcesOf(4), sourcesOf(3));
});

test('what is turned off is no source, and neither is an item that nothing drops', () => {
  assert.deepEqual(names(sourcesOf(2)), ['Dagannoth Rex']);
  assert.deepEqual(sourcesOf(99), []);
});

test('a source names the shared table that an item only comes from', () => {
  const [rex] = sourcesOf(5);
  assert.equal(rex.chance, 0.125);
  assert.equal(rex.table, 'Gem drop table');
});

test('a source knows the chance without a multiplier', () => {
  const index = new LootIndex({items: {2: {name: 'Dragon axe'}}, shared: [],
    monsters: [{name: 'Rex', boss: true, forms: [form(20, [{...drop(2, 5 / 128), normal: 1 / 128}])]}]});
  const [{chance, normal}] = index.sourcesOf(2);
  assert.ok(Math.abs(chance - 5 / 128) < 1e-12);
  assert.ok(Math.abs(normal - 1 / 128) < 1e-12);
});

test('the chance after some kills is that of at least one drop', () => {
  assert.equal(chanceAfter(1, 1), 1);
  assert.ok(Math.abs(chanceAfter(0.5, 2) - 0.75) < 1e-12);
  assert.ok(chanceAfter(1 / 128, killsFor(1 / 128)) >= 0.5);
  assert.equal(chanceAfter(0, 1000), 0);
});

test('only what is certain is 100%', () => {
  assert.deepEqual([1, 0.99999, 0.5, 0.00781].map(likelihoodOf), ['100%', 'over 99.9%', '50%', '0.781%']);
});

test('every step of the slider is a whole number of kills above the last', () => {
  assert.deepEqual([KILLS[0], KILLS.at(-1)], [1, 10_000]);
  assert.ok(KILLS.every((kills, step) => Number.isInteger(kills) && (step === 0 || kills > KILLS[step - 1])));
  assert.deepEqual(KILLS.map(stepOf), KILLS.map((_, step) => step));
});

test('kills between two steps are at the closest one', () => {
  assert.deepEqual([7, 137, 9999].map(kills => KILLS[stepOf(kills)]), [8, 150, 10_000]);
});

test('monsters at the same odds share a stack', () => {
  const at = chance => ({chance});
  const stacks = stacksOf([at(1), at(1), at(1 / 100), at(1 / 100_000), at(1e-9)], 10);
  assert.deepEqual(stacks.map(({column, sources}) => [column, sources.length]), [[0, 2], [4, 1], [9, 2]]);
});

test('the summary names who drops an item most often', () => {
  const from = (name, chance) => ({monster: {name}, chance});
  assert.equal(summaryOf([]), 'No monster drops it.');
  assert.equal(summaryOf([from('Rex', 1 / 128)]), 'Only Rex drops it, 1/128 a kill.');
  assert.equal(summaryOf([from('Rex', 1 / 128), from('Imp', 1 / 500)]),
      '2 monsters drop it. Rex gives it most often, 1/128 a kill.');
  assert.equal(summaryOf([from('Cow', 1), from('Imp', 1), from('Rat', 1), from('Rex', 0.1)]),
      '4 monsters drop it. Cow and 2 others give it with every kill.');
});

test('a source leads to the drops of its monster with the item chosen', () => {
  assert.equal(addressOfDrop(20, 2), '#/drops?npc=20&item=2');
});
