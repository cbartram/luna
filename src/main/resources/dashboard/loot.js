import {BANDS, bandOf, chanceOf} from './rarity.js';
import {compareText} from './dom.js';

/**
 * Knows what every monster drops, by monster and by item.
 *
 * @author cbartram
 */
export class LootIndex {

  #items;

  #shared;

  /**
   * Every monster with its `key`, which is the id of its first NPC.
   */
  monsters;

  #byNpc = new Map();

  /**
   * The names of the items by their ids, not by those of their bank notes.
   */
  #names;

  /**
   * By item, the monsters that have it in a table of their own and those that only roll on a shared table with it.
   */
  #sources = new Map();

  /**
   * @param answer What the route about drops answers.
   */
  constructor({items, shared, monsters}) {
    this.#items = items;
    this.#shared = shared;
    this.#names = new Map(Object.entries(items).map(([id, {name}]) => [this.plain(Number(id)), name]));
    this.monsters = monsters.map(monster => ({...monster, key: monster.forms[0].npcs[0],
      uniques: new Set(monster.forms.flatMap(({uniques}) => uniques.map(id => this.plain(id)))).size}));
    for (const monster of this.monsters) {
      for (const form of monster.forms) {
        form.npcs.forEach(npc => this.#byNpc.set(npc, {monster, form}));
        everyDrop(form).forEach(({item, chance}) => chance > 0 && this.#source(item).own.add(monster));
        form.shared.forEach(({table}) => shared[table].drops.forEach(({item}) => this.#source(item).rolling.add(monster)));
      }
    }
  }

  #source(item) {
    const id = this.plain(item);
    let source = this.#sources.get(id);
    if (source === undefined) {
      source = {own: new Set(), rolling: new Set()};
      this.#sources.set(id, source);
    }
    return source;
  }

  /**
   * The id of an item itself, for that of its bank note as well.
   */
  plain(id) {
    return this.#items[id]?.noteOf ?? id;
  }

  /**
   * The name of an item, or undefined if no monster drops it.
   */
  nameOf(id) {
    return this.#names.get(this.plain(id));
  }

  isNote(id) {
    return this.#items[id]?.noteOf !== undefined;
  }

  /**
   * Finds the `monster` and the `form` of it that an NPC is, or undefined if it has no drop table.
   */
  find(npc) {
    return this.#byNpc.get(npc);
  }

  /**
   * The other monsters that have an item in a table of their own, by name.
   */
  othersWith(item, monster) {
    return [...this.#sources.get(this.plain(item))?.own ?? []].filter(other => other !== monster).map(({name}) => name);
  }

  /**
   * Counts the monsters that can give an item in any way: all `sources`, and those `elsewhere` than one monster.
   */
  countSources(item, monster) {
    const {own, rolling} = this.#source(item);
    const all = new Set([...own, ...rolling]);
    return {sources: all.size, elsewhere: all.size - all.has(monster)};
  }

  /**
   * What a shared table gives for a kill, instead of for a roll on it.
   */
  dropsOfShared({table, chance}) {
    const {name, drops} = this.#shared[table];
    return {name, chance, drops: drops.map(drop => ({...drop, chance: drop.chance * chance, onTable: drop.chance}))};
  }

  /**
   * Finds monsters. Those whose names have every word of the search come first, with the strongest boss at the top. The
   * others drop an item whose name has them, and the most likely ones come first.
   *
   * @param text The search, or an empty string for every monster.
   * @param item The id of an item that they have to drop, or undefined.
   * @param accepts Whether a monster can be in the list at all.
   * @returns Each `monster` with the `form` to show, and for items the ids of those that were `found` and the `chance`
   *     that a kill gives any of them.
   */
  search(text, item, accepts = () => true) {
    const words = text.trim().toLowerCase().split(/\s+/).filter(word => word !== '');
    const has = name => words.every(word => name.toLowerCase().includes(word));
    const candidates = this.monsters.filter(accepts);
    const named = candidates.filter(({name}) => has(name));
    if (item !== undefined) {
      return this.#dropping(named, new Set([this.plain(item)]));
    }
    const byName = [...named].sort((a, b) => b.boss - a.boss || a.boss && highest(b) - highest(a) || compareText(a.name, b.name))
        .map(monster => ({monster, form: monster.forms[0]}));
    if (words.length === 0) {
      return byName;
    }
    const wanted = new Set([...this.#sources.keys()].filter(id => has(this.nameOf(id))));
    const rest = candidates.filter(monster => !named.includes(monster));
    return [...byName, ...wanted.size === 0 ? [] : this.#dropping(rest, wanted)];
  }

  /**
   * Finds every monster that can give an item, with the most likely one at the top. Of NPCs with one name it takes those
   * that give the item most often.
   *
   * @returns Each `monster` with its `form` and the `chance` that a kill gives the item, which is `normal` without any
   *     multiplier. One drop gives `min` to `max` of the item, as bank notes if it is `noted`. `table` names the shared
   *     table that it comes from, and is undefined if the monster has the item in a table of its own.
   */
  sourcesOf(item) {
    const wanted = this.plain(item);
    const gives = ({item, chance}) => chance > 0 && this.plain(item) === wanted;
    return this.#dropping(this.monsters, new Set([wanted])).map(({monster, form, chance}) => {
      const all = everyDrop(form);
      const own = all.filter(gives);
      const tables = form.shared.map(({table}) => this.#shared[table]).filter(({drops}) => drops.some(gives));
      const drops = [...own, ...tables.flatMap(({drops}) => drops.filter(gives))];
      const before = {...form, drops: all.map(drop => ({...drop, chance: drop.normal ?? drop.chance}))};
      return {
        monster,
        form,
        chance,
        normal: own.some(({normal}) => normal !== undefined)
            ? chanceOf(before, this.#shared, id => this.plain(id) === wanted) : chance,
        min: Math.min(...drops.map(({min}) => min)),
        max: Math.max(...drops.map(({max}) => max)),
        noted: drops.every(({item}) => this.isNote(item)),
        table: own.length === 0 ? tables[0].name : undefined,
      };
    });
  }

  #dropping(monsters, wanted) {
    const isWanted = id => wanted.has(this.plain(id));
    return monsters.map(monster => monster.forms
        .map(form => ({monster, form, found: this.#foundIn(form, isWanted),
          chance: chanceOf({...form, drops: everyDrop(form)}, this.#shared, isWanted)}))
        .reduce((best, other) => other.chance > best.chance ? other : best))
        .filter(({chance}) => chance > 0)
        .sort((a, b) => b.chance - a.chance || compareText(a.monster.name, b.monster.name));
  }

  /**
   * The wanted items that a form drops, with its own ones before those of shared tables.
   */
  #foundIn(form, isWanted) {
    const all = [...everyDrop(form).filter(({chance}) => chance > 0), ...form.shared.flatMap(({table}) => this.#shared[table].drops)];
    return [...new Set(all.map(({item}) => item).filter(isWanted).map(id => this.plain(id)))];
  }
}

/**
 * What a kill gives from the tables of its own, with what the chest gives that a key opens afterwards. The rolls of the
 * chest are others than those of the kill.
 */
function everyDrop({drops, chest = []}) {
  return [...drops, ...chest.map(drop => ({...drop, roll: `chest ${drop.roll}`}))];
}

function highest({forms}) {
  return Math.max(0, ...forms.flatMap(({levels}) => levels));
}

/**
 * Splits drops into bands with the most likely ones first. Bands without any are left out.
 *
 * @returns {{band: object, drops: object[]}[]}
 */
export function byBand(drops) {
  const sorted = [...drops].sort((a, b) => b.chance - a.chance);
  return BANDS.map(band => ({band, drops: sorted.filter(({chance}) => bandOf(chance) === band)}))
      .filter(({drops}) => drops.length > 0);
}

/**
 * Writes the levels of NPCs: Level 13, Levels 13, 14 and 16, or Levels 13 to 40 for more than three.
 */
export function levelText(levels) {
  if (levels.length === 0) {
    return 'No combat level';
  }
  if (levels.length === 1) {
    return `Level ${levels[0]}`;
  }
  return levels.length > 3 ? `Levels ${levels[0]} to ${levels.at(-1)}`
      : `Levels ${levels.slice(0, -1).join(', ')} and ${levels.at(-1)}`;
}
