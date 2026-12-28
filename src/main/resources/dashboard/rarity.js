import {create, setText} from './dom.js';

/**
 * How rare a drop is, from what always drops to what never does. `from` is the least chance of a kill to give it. The
 * colors in `style.css` go by the names.
 */
export const BANDS = [
  {name: 'always', title: 'Always', from: 0.9999, range: 'every kill'},
  {name: 'common', title: 'Common', from: 1 / 25, range: '1/25 or better'},
  {name: 'uncommon', title: 'Uncommon', from: 1 / 100, range: '1/25 to 1/100'},
  {name: 'rare', title: 'Rare', from: 1 / 1000, range: '1/100 to 1/1,000'},
  {name: 'very-rare', title: 'Very rare', from: Number.MIN_VALUE, range: 'less than 1/1,000'},
  {name: 'off', title: 'Turned off', from: 0, range: 'in the table with a rate of 0'},
];

/**
 * The odds at which the bar of a drop is empty.
 */
const LONGEST_ODDS = 100_000;

const whole = new Intl.NumberFormat('en', {maximumFractionDigits: 0});

const tenths = new Intl.NumberFormat('en', {maximumFractionDigits: 1});

const factors = new Intl.NumberFormat('en', {maximumSignificantDigits: 3});

const percents = new Intl.NumberFormat('en', {style: 'percent', maximumSignificantDigits: 3});

/**
 * Finds the band of a chance from 0 to 1.
 */
export function bandOf(chance) {
  return BANDS.find(({from}) => chance >= from);
}

/**
 * Writes a chance as odds: 1/128, or 1/25.6 where a tenth still says something.
 */
export function oddsOf(chance) {
  const {name} = bandOf(chance);
  if (name === 'always' || name === 'off') {
    return name === 'always' ? 'Always' : 'Never';
  }
  return `1/${(chance > 0.01 ? tenths : whole).format(1 / chance)}`;
}

/**
 * Writes a chance as a part of a hundred: 0.781%.
 */
export function percentOf(chance) {
  return percents.format(chance);
}

/**
 * Writes how many times as often something comes: 5x, or 0.97x, with a real multiplication sign.
 */
export function timesOf(factor) {
  return `${factors.format(factor)}\u00d7`;
}

/**
 * How many kills it takes until having seen a drop is as likely as not.
 */
export function killsFor(chance) {
  return chance >= 0.5 ? 1 : Math.ceil(Math.log(0.5) / Math.log1p(-chance));
}

/**
 * The chance to have seen a drop at least once after some kills.
 */
export function chanceAfter(chance, kills) {
  return chance >= 1 ? 1 : -Math.expm1(kills * Math.log1p(-chance));
}

/**
 * The part of its bar that a chance fills. Each step to odds ten times as long takes the same length off.
 */
export function fillOf(chance) {
  return chance <= 0 ? 0 : Math.max(0, 1 + Math.log10(chance) / Math.log10(LONGEST_ODDS));
}

/**
 * The chance that a kill gives at least one of some items.
 *
 * @param form The NPCs that are killed, with their `drops` and rolls on `shared` tables.
 * @param shared Every shared table.
 * @param wanted Tells by its id whether an item is one of them.
 */
export function chanceOf(form, shared, wanted) {
  // A roll gives one item at most, and one roll knows nothing of another. Only the zombies of the random event give
  // several items for one roll, so what is said about them can be a little too high.
  const rolls = new Map();
  for (const {item, chance, roll} of form.drops) {
    if (wanted(item)) {
      rolls.set(roll, (rolls.get(roll) ?? 0) + chance);
    }
  }
  const tables = form.shared.map(({table, chance}) =>
      chance * shared[table].drops.reduce((sum, drop) => sum + (wanted(drop.item) ? drop.chance : 0), 0));
  return 1 - [...rolls.values(), ...tables].reduce((none, chance) => none * (1 - Math.min(1, chance)), 1);
}

/**
 * Writes how many of an item drop: 3, or 300-500.
 */
export function quantityOf({min, max}, write) {
  return min === max ? write(min) : `${write(min)}-${write(max)}`;
}

/**
 * Colors an element by how rare something is.
 */
export function colorBy(element, chance) {
  element.dataset.band = bandOf(chance).name;
}

/**
 * The odds of a drop with a bar in the color of its band.
 *
 * @author cbartram
 */
export class Rarity {

  #fill = create('span', {className: 'fill'});

  #odds = create('span', {className: 'odds'});

  element = create('span', {className: 'rarity'}, create('span', {className: 'track'}, this.#fill), this.#odds);

  update({chance}) {
    colorBy(this.element, chance);
    this.#fill.style.width = `${100 * fillOf(chance)}%`;
    setText(this.#odds, oddsOf(chance));
  }
}
