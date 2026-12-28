import {addressOfDrop} from './address.js';
import {Choices} from './choices.js';
import {LiveList, create, setText} from './dom.js';
import {compact, number} from './format.js';
import {NpcIcon} from './icons.js';
import {ask} from './insight.js';
import {LootIndex, levelText} from './loot.js';
import {BANDS, bandOf, chanceAfter, colorBy, fillOf, killsFor, oddsOf, percentOf, quantityOf, timesOf} from './rarity.js';

/**
 * How long the drops of all monsters are kept. They only change when somebody multiplies them in the game.
 */
const FRESH_MILLIS = 5 * 60_000;

/**
 * How many monsters are listed until somebody asks for all of them.
 */
const MOST_LISTED = 8;

/**
 * How many portraits stand on top of each other at the same odds.
 */
const MOST_STACKED = 3;

/**
 * How many monsters the hint of a stack names.
 */
const MOST_NAMED = 10;

/**
 * The room for a portrait on the line, in pixels.
 */
const PORTRAIT_WIDTH = 44;

const DEFAULT_KILLS = 100;

const MOST_KILLS = 10_000;

/**
 * The kills that the steps of the slider stand for. Each is more than the one before by about the same factor.
 */
export const KILLS = [1, 2, 3, 4, 5, 6, 8,
  ...[10, 100, 1000].flatMap(ten => [1, 1.2, 1.5, 2, 2.5, 3, 4, 5, 6, 8].map(part => Math.round(part * ten))), MOST_KILLS];

/**
 * The odds that are written below the line.
 */
const TICKS = [1, 10, 100, 1000, 10_000, 100_000];

/**
 * The rarities of what can drop at all.
 */
const RARITIES = BANDS.filter(({name}) => name !== 'off');

const plural = (count, one) => `${number(count)} ${one}${count === 1 ? '' : 's'}`;

/**
 * The step of the slider that is closest to a number of kills, which can be any in the address.
 */
export function stepOf(kills) {
  const distance = step => Math.abs(Math.log(KILLS[step] / kills));
  return KILLS.reduce((best, _, step) => distance(step) < distance(best) ? step : best, 0);
}

/**
 * Writes how likely something has happened by now. Only what is certain is 100%.
 */
export function likelihoodOf(chance) {
  return chance < 1 && chance > 0.999 ? 'over 99.9%' : percentOf(chance);
}

/**
 * Groups monsters by where they stand on a line from what always drops to the longest odds.
 *
 * @param sources Monsters with their `chance`, with the most likely one first.
 * @param columns How many of them fit beside each other.
 * @returns {{column: number, sources: object[]}[]} The columns with any, from the left.
 */
export function stacksOf(sources, columns) {
  const stacks = new Map();
  for (const source of sources) {
    const column = Math.min(columns - 1, Math.floor((1 - fillOf(source.chance)) * columns));
    stacks.set(column, [...stacks.get(column) ?? [], source]);
  }
  return [...stacks].map(([column, sources]) => ({column, sources}));
}

/**
 * Says how many monsters drop an item, and which of them does most often.
 *
 * @param sources The monsters, with the most likely one first.
 */
export function summaryOf(sources) {
  if (sources.length === 0) {
    return 'No monster drops it.';
  }
  const [{monster, chance}] = sources;
  const odds = oddsOf(chance);
  const always = bandOf(chance).name === 'always';
  if (sources.length === 1) {
    return `Only ${monster.name} drops it, ${always ? 'with every kill' : `${odds} a kill`}.`;
  }
  const others = sources.filter(source => oddsOf(source.chance) === odds).length - 1;
  const who = others === 0 ? `${monster.name} gives` : `${monster.name} and ${plural(others, 'other')} give`;
  return `${number(sources.length)} monsters drop it. ${who} it ${always ? 'with every kill' : `most often, ${odds} a kill`}.`;
}

/**
 * Says everything about a monster and the item for the pointer.
 */
function hintOf({monster, chance, normal, table}) {
  const lines = [monster.name];
  if (bandOf(chance).name === 'always') {
    lines.push('Every kill');
  } else {
    lines.push(`${oddsOf(chance)} a kill, which is ${percentOf(chance)}`,
        `Half of all players have it after ${plural(killsFor(chance), 'kill')}`);
  }
  if (normal !== chance) {
    lines.push(`Normally ${oddsOf(normal)}, now ${timesOf(chance / normal)} as often`);
  }
  if (table !== undefined) {
    lines.push(`From the ${table.toLowerCase()}`);
  }
  return lines.join('\n');
}

/**
 * Which monsters drop an item and how often: on a line by their odds, and in a list with the chance to have the item
 * after some kills.
 *
 * @author cbartram
 */
export class ItemSources {

  #find;

  #refresh;

  /**
   * What every monster drops, or undefined before it was read.
   */
  #index;

  #readAt = 0;

  #reading;

  #problem;

  /**
   * The item, and the monsters that `index` had for it.
   */
  #shown = {};

  #rarity = '';

  #kills = DEFAULT_KILLS;

  /**
   * Whether all monsters are listed.
   */
  #all = false;

  /**
   * How many columns the line was drawn with.
   */
  #drawn;

  #slider;

  #choices;

  #stacks;

  #list;

  /**
   * @param find Finds an element of the page.
   * @param refresh Shows the page again, and puts what was chosen into the address.
   */
  constructor(find, refresh) {
    this.#find = find;
    this.#refresh = refresh;
    this.#stacks = new LiveList(find('#item-sources-stacks'), ({column}) => column, () => new Stack());
    this.#list = new LiveList(find('#item-sources-list'), ({monster}) => monster.key, () => new SourceRow());
    this.#choices = new Choices(find('#item-sources-rarities'),
        [{name: '', title: 'All'}, ...RARITIES.map(({name, title}) => ({name, title, band: name}))], name => {
          this.#rarity = name === this.#rarity ? '' : name;
          refresh();
        });
    this.#slider = find('#item-sources-slider');
    Object.assign(this.#slider, {min: 0, max: KILLS.length - 1, step: 1});
    this.#slider.addEventListener('input', () => {
      this.#kills = KILLS[Number(this.#slider.value)];
      this.#render();
    });
    // Browsers limit how often the address can change, which dragging would exceed.
    this.#slider.addEventListener('change', refresh);
    find('#item-sources-all').addEventListener('click', () => {
      this.#all = !this.#all;
      refresh();
    });
    this.#drawAxis();
    const panel = find('#item-sources');
    panel.addEventListener('pointerover', ({target}) => this.#point(target.closest('[data-source]')?.dataset.source));
    panel.addEventListener('pointerleave', () => this.#point(undefined));
    new ResizeObserver(() => this.#columns !== this.#drawn && this.#render()).observe(find('#item-sources-stacks'));
  }

  /**
   * How many portraits fit beside each other.
   */
  get #columns() {
    return Math.max(1, Math.floor(this.#find('#item-sources-stacks').clientWidth / PORTRAIT_WIDTH));
  }

  get state() {
    return {rarity: this.#rarity, kills: this.#kills === DEFAULT_KILLS ? undefined : String(this.#kills)};
  }

  set state({rarity, kills}) {
    this.#rarity = RARITIES.some(({name}) => name === rarity) ? rarity : '';
    const asked = /^\d{1,5}$/.test(kills ?? '') ? Number(kills) : DEFAULT_KILLS;
    this.#kills = Math.min(MOST_KILLS, Math.max(1, asked));
  }

  /**
   * Reads what all monsters drop, unless that is known already.
   */
  async load() {
    if (this.#reading || this.#index && Date.now() - this.#readAt < FRESH_MILLIS) {
      return;
    }
    this.#reading = true;
    const {answer, problem} = await ask('/api/drops');
    this.#reading = false;
    this.#problem = problem;
    if (answer) {
      this.#index = new LootIndex(answer);
      this.#readAt = Date.now();
    }
    this.#refresh();
  }

  /**
   * Forgets the item, because another one is about to be shown.
   */
  clear() {
    this.#shown = {};
    this.#all = false;
  }

  /**
   * @param item The id of the item.
   */
  show(item) {
    if (this.#shown.item !== item || this.#shown.index !== this.#index) {
      this.#shown = {item, index: this.#index, sources: this.#index?.sourcesOf(item)};
    }
    this.#render();
  }

  #render() {
    const {item, sources} = this.#shown;
    if (item === undefined) {
      return;
    }
    this.#find('#item-sources-body').hidden = !sources?.length;
    setText(this.#find('#item-sources-count'), sources?.length ? number(sources.length) : '');
    setText(this.#find('#item-sources-note'), sources ? summaryOf(sources)
        : this.#problem ? 'What drops it could not be read.' : 'Looking for monsters that drop it.');
    if (!sources?.length) {
      return;
    }
    const counts = new Map([['', sources.length]]);
    sources.forEach(({chance}) => counts.set(bandOf(chance).name, (counts.get(bandOf(chance).name) ?? 0) + 1));
    // The address can ask for a rarity that the item does not have.
    const rarity = counts.has(this.#rarity) ? this.#rarity : '';
    const accepts = ({chance}) => rarity === '' || bandOf(chance).name === rarity;
    this.#find('#item-sources-rarities').hidden = counts.size < 3;
    this.#choices.show(rarity, counts);
    RARITIES.forEach(({name}) => this.#choices.hide(name, !counts.has(name)));

    const line = this.#find('#item-sources-stacks');
    const columns = this.#columns;
    this.#drawn = columns;
    line.style.setProperty('--columns', columns);
    this.#stacks.show(stacksOf(sources, columns).map(stack => ({...stack, item, accepts})));

    this.#slider.value = stepOf(this.#kills);
    this.#slider.ariaValueText = plural(this.#kills, 'kill');
    setText(this.#find('#item-sources-kills'), plural(this.#kills, 'kill'));
    const listed = sources.filter(accepts);
    this.#list.show((this.#all ? listed : listed.slice(0, MOST_LISTED)).map(source => ({...source, item, kills: this.#kills})));
    const more = this.#find('#item-sources-all');
    more.hidden = listed.length <= MOST_LISTED;
    setText(more, this.#all ? `Show the first ${MOST_LISTED}` : `Show all ${number(listed.length)}`);
  }

  /**
   * Draws the rarities as parts of the line, and the odds below it.
   */
  #drawAxis() {
    const parts = RARITIES.filter(({name}) => name !== 'always').map(({name, from}, place, all) => {
      const start = place === 0 ? 0 : 1 - fillOf(all[place - 1].from);
      const part = create('span');
      part.dataset.band = name;
      part.style.flexGrow = 1 - fillOf(from) - start;
      return part;
    });
    this.#find('#item-sources-bands').append(...parts);
    this.#find('#item-sources-ticks').append(...TICKS.map(odds =>
        create('li', {}, odds === 1 ? 'Always' : `1/${number(odds)}`)));
  }

  /**
   * Marks a monster on the line and in the list.
   */
  #point(key) {
    for (const element of this.#find('#item-sources').querySelectorAll('[data-source]')) {
      element.classList.toggle('pointed', element.dataset.source === key);
    }
  }
}

/**
 * The monsters at about the same odds on the line, with the most likely one at the bottom.
 */
class Stack {

  #tokens = create('ul');

  #more = create('span', {className: 'more'});

  #list = new LiveList(this.#tokens, ({monster}) => monster.key, () => new Token());

  element = create('li', {}, this.#more, this.#tokens);

  update({column, sources, item, accepts}) {
    // What was filtered out makes room for the others.
    const sorted = [...sources.filter(accepts), ...sources.filter(source => !accepts(source))];
    const hidden = sorted.slice(MOST_STACKED);
    this.element.style.gridColumn = column + 1;
    this.element.classList.toggle('faded', !sources.some(accepts));
    this.#list.show(sorted.slice(0, MOST_STACKED).map(source => ({...source, item, faded: !accepts(source)})));
    this.#more.hidden = hidden.length === 0;
    setText(this.#more, `+${number(hidden.length)}`);
    this.#more.dataset.hint = [...hidden.slice(0, MOST_NAMED).map(({monster, chance}) => `${monster.name}, ${oddsOf(chance)}`),
      ...hidden.length > MOST_NAMED ? [`and ${number(hidden.length - MOST_NAMED)} more`] : []].join('\n');
  }
}

/**
 * A monster on the line. The list has the same link for the keyboard.
 */
class Token {

  #portrait = new NpcIcon();

  #initial = create('span', {className: 'initial'});

  #link = create('a', {tabIndex: -1}, this.#portrait.element, this.#initial);

  element = create('li', {}, this.#link);

  update(source) {
    const {monster, form, chance, item, faded} = source;
    this.#portrait.show(form.npcs[0]);
    setText(this.#initial, monster.name[0]);
    this.#link.href = addressOfDrop(form.npcs[0], item);
    this.#link.dataset.source = monster.key;
    this.#link.dataset.hint = hintOf(source);
    this.#link.classList.toggle('faded', faded);
    colorBy(this.#link, chance);
  }
}

/**
 * A monster in the list, with a bar for the chance to have the item after the chosen kills.
 */
class SourceRow {

  #portrait = new NpcIcon();

  #name = create('span', {className: 'name'});

  #boss = create('span', {className: 'badge'}, 'Boss');

  #boost = create('span', {className: 'badge'});

  #odds = create('span', {className: 'odds'});

  #about = create('span', {className: 'about soft'});

  #chance = create('span', {className: 'likelihood'});

  #fill = create('span', {className: 'fill'});

  #link = create('a', {}, create('span', {className: 'portrait'}, this.#portrait.element),
      create('span', {className: 'title'}, this.#name, this.#boss, this.#boost), this.#odds, this.#about, this.#chance,
      create('span', {className: 'track'}, this.#fill));

  element = create('li', {}, this.#link);

  update(source) {
    const {monster, form, chance, normal, max, noted, table, item, kills} = source;
    this.#portrait.show(form.npcs[0]);
    setText(this.#name, monster.name);
    this.#boss.hidden = !monster.boss;
    this.#boost.hidden = chance <= normal;
    setText(this.#boost, timesOf(chance / normal));
    setText(this.#odds, oddsOf(chance));
    setText(this.#about, [levelText(form.levels), ...max > 1 ? [`${quantityOf(source, compact)} at once`] : [],
      ...noted ? ['noted'] : [], ...table === undefined ? [] : [table.toLowerCase()]].join(', '));
    const now = chanceAfter(chance, kills);
    setText(this.#chance, likelihoodOf(now));
    this.#fill.style.width = `${100 * now}%`;
    this.#link.href = addressOfDrop(form.npcs[0], item);
    this.#link.dataset.source = monster.key;
    this.#link.dataset.hint = hintOf(source);
    colorBy(this.#link, chance);
  }
}
