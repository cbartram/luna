import {addressOfItem, writeAddress} from './address.js';
import {Choices} from './choices.js';
import {LiveList, create, setText} from './dom.js';
import {compact, number} from './format.js';
import {Grid} from './grid.js';
import {ItemIcon, NpcIcon} from './icons.js';
import {InsightPage} from './insight.js';
import {LootIndex, byBand, levelText} from './loot.js';
import {BANDS, Rarity, bandOf, colorBy, killsFor, oddsOf, percentOf, quantityOf, timesOf} from './rarity.js';

/**
 * The rates change when somebody multiplies them in the game.
 */
const REFRESH_SECONDS = 60;

/**
 * How many other monsters are named that drop the same unique item.
 */
const MOST_NAMED = 3;

/**
 * Which monsters the list can be about.
 */
const KINDS = [
  {name: '', title: 'All', accepts: () => true},
  {name: 'bosses', title: 'Bosses', accepts: ({boss}) => boss},
  {name: 'uniques', title: 'With uniques', accepts: ({uniques}) => uniques > 0},
];

const VIEWS = [{name: '', title: 'Icons'}, {name: 'table', title: 'Table'}];

const plural = (count, one, many = `${one}s`) => `${number(count)} ${count === 1 ? one : many}`;

/**
 * What every monster drops. The list on the left finds monsters by their name or by what they drop, and beside it is
 * one of them with its unique drops and its whole table.
 *
 * @author cbartram
 */
export class DropsPage extends InsightPage {

  /**
   * The chosen NPC, or undefined for the first monster of the list.
   */
  #npc;

  /**
   * The NPC that is shown, whether somebody chose it or not.
   */
  #shown;

  /**
   * The chosen item, whose monsters are listed, or undefined.
   */
  #item;

  #kind = '';

  #band = '';

  #view = '';

  #search = this.find('#drops-search');

  /**
   * What the last answer says, and that answer.
   */
  #index;

  #indexed;

  #kinds = new Choices(this.find('#drops-kinds'), KINDS, name => this.#choose(() => this.#kind = name));

  #views = new Choices(this.find('#drops-views'), VIEWS, name => this.#choose(() => this.#view = name));

  #bands = new Choices(this.find('#drops-bands'),
      [{name: '', title: 'All'}, ...BANDS.map(({name, title}) => ({name, title, band: name}))],
      name => this.#choose(() => this.#band = name === this.#band ? '' : name));

  #list = new LiveList(this.find('#drops-monsters'), ({monster}) => monster.key, () => new MonsterRow());

  #portrait = new NpcIcon();

  #forms = new LiveList(this.find('#drops-forms'), ({npc}) => npc, () => new FormLink());

  #uniques = new LiveList(this.find('#drops-uniques'), keyOf, () => new UniqueDrop(this.#pick));

  #own;

  #shared;

  #fighters;

  #chest;

  /**
   * Chooses an item, or none if it is the chosen one.
   */
  #pick = item => this.#choose(() => {
    this.#item = item === this.#item ? undefined : item;
    // The list is about to change, and its first monster with it.
    this.#npc ??= this.#shown;
    // The search may have been for this item, and no monster has its name.
    this.#search.value = '';
  });

  constructor(signedOut) {
    super('drops', REFRESH_SECONDS, signedOut);
    this.find('#drops-head .portrait').append(this.#portrait.element);
    this.#own = new DropTable(this.#pick, () => this.refresh());
    this.find('#drops-own').append(this.#own.element);
    this.#fighters = new DropTable(this.#pick, () => this.refresh());
    this.find('#drops-fighters').append(this.#fighters.element);
    this.#chest = new DropTable(this.#pick, () => this.refresh());
    this.find('#drops-chest').append(this.#chest.element);
    this.#shared = new LiveList(this.find('#drops-shared'), ({name}) => name, () => new SharedTable(this.#pick));
    this.#search.addEventListener('input', () => this.refresh());
    this.find('#drops-any-item').addEventListener('click', () => this.#choose(() => this.#item = undefined));
    this.find('#drops-monsters').addEventListener('click', event => {
      if (event.target.closest('a') && !event.ctrlKey && !event.metaKey && !event.shiftKey) {
        // Where the monster is below the list, it is out of sight.
        requestAnimationFrame(() => this.find('#drops-head').scrollIntoView({block: 'nearest'}));
      }
    });
  }

  get route() {
    return '/api/drops';
  }

  get state() {
    // The address also names a monster that nobody chose, so that a step back in the history finds it again.
    return {npc: (this.#npc ?? this.#shown)?.toString(), item: this.#item?.toString(), search: this.#search.value.trim(), show: this.#kind,
      rarity: this.#band, view: this.#view, sort: this.#own.order};
  }

  set state({npc, item, search = '', show, rarity, view, sort = ''}) {
    this.#npc = idIn(npc);
    this.#item = idIn(item);
    if (search !== this.#search.value.trim()) {
      this.#search.value = search;
    }
    this.#kind = nameIn(KINDS, show);
    this.#band = nameIn(BANDS, rarity);
    this.#view = nameIn(VIEWS, view);
    this.#own.order = sort;
  }

  #choose(change) {
    change();
    this.refresh();
  }

  render() {
    if (this.#indexed !== this.answer) {
      this.#indexed = this.answer;
      this.#index = new LootIndex(this.answer);
    }
    const index = this.#index;
    if (index.find(this.#npc) === undefined) {
      this.#npc = undefined;
    }
    const entries = this.#showList(index);
    const first = entries[0] ?? {monster: index.monsters[0], form: index.monsters[0]?.forms[0]};
    const found = index.find(this.#npc) ?? first;
    this.find('#drops-monster').hidden = found.monster === undefined;
    if (found.monster) {
      this.#list.show(entries.map(entry => ({...entry, chosen: entry.monster === found.monster, index, state: this.state})));
      this.#showMonster(index, found);
    }
  }

  /**
   * Says which monsters are listed.
   *
   * @returns The monsters.
   */
  #showList(index) {
    setText(this.find('#drops-summary'), `Drops of ${plural(index.monsters.length, 'monster')}`);
    setText(this.find('#drops-everywhere'), `Unique drops at ${timesOf(this.answer.multiplier)}`);
    this.#kinds.show(this.#kind, new Map(KINDS.map(({name, accepts}) => [name, index.monsters.filter(accepts).length])));
    const {accepts} = KINDS.find(({name}) => name === this.#kind);
    const entries = index.search(this.#search.value, this.#item, accepts);
    const item = this.#item;
    this.find('#drops-item').hidden = item === undefined;
    if (item !== undefined) {
      setText(this.find('#drops-item-name'), index.nameOf(item) ?? `Item ${item}`);
    }
    setText(this.find('#drops-found'), item !== undefined
        ? entries.length === 0 ? 'None of these monsters drops it.' : `${plural(entries.length, 'monster drops', 'monsters drop')} it, the likeliest first.`
        : entries.length === 0 ? 'No monster and no item has such a name.'
            : this.#search.value.trim() === '' ? 'The strongest bosses first, then all others by name.'
                : `${plural(entries.length, 'monster')} with such a name or drop.`);
    return entries;
  }

  #showMonster(index, {monster, form}) {
    const {name, boss, forms} = monster;
    const {npcs, levels, uniques, listed, multiplier, drops, shared, fighters, chest = []} = form;
    [this.#shown] = npcs;
    this.#portrait.show(npcs[0]);
    setText(this.find('#drops-name'), name);
    this.find('#drops-boss').hidden = !boss;
    const tables = shared.map(roll => index.dropsOfShared(roll));
    setText(this.find('#drops-facts'), [levelText(levels), plural(drops.length, 'drop'),
      ...tables.map(table => `${table.name.toLowerCase()} ${oddsOf(table.chance)}`)].join(', '));
    setText(this.find('#drops-ids'), `NPC ${npcs.slice(0, 8).join(', ')}${npcs.length > 8 ? ` and ${npcs.length - 8} more` : ''}`);
    this.find('#drops-forms').hidden = forms.length === 1;
    this.#forms.show(forms.length === 1 ? [] : forms.map(other => ({npc: other.npcs[0], chosen: other === form,
      text: titleOf(other, forms), state: this.state})));

    const describe = drop => ({...drop, name: index.nameOf(drop.item), note: index.isNote(drop.item),
      plain: index.plain(drop.item), chosen: this.#item !== undefined && index.plain(drop.item) === index.plain(this.#item),
      unique: uniques.includes(drop.item), others: index.othersWith(drop.item, monster), ...index.countSources(drop.item, monster)});
    const own = keyed(drops.map(describe));
    const inChest = keyed(chest.map(describe));
    // The same item can be in both, which needs two keys.
    const unique = keyed([...drops, ...chest].map(describe)).filter(drop => drop.unique && (drop.normal ?? drop.chance) > 0).sort((a, b) => a.chance - b.chance);
    setText(this.find('#drops-uniques-count'), unique.length === 0 ? '' : number(unique.length));
    setText(this.find('#drops-uniques-note'), unique.length === 0 ? 'It has no unique drops.'
        : `${listed ? 'What it is known for, the rarest first.' : 'No other monster drops these. The rarest come first.'}${
            multiplier === 1 ? '' : ` They are set to come ${timesOf(multiplier)} as often as normal.`}`);
    const rate = this.find('#drops-multiplier');
    rate.hidden = unique.length === 0;
    setText(rate, `Rate ${timesOf(multiplier)}`);
    this.#uniques.show(unique);
    this.#showTables(own, tables.map(table => ({...table, drops: keyed(table.drops.map(describe))})));
    this.find('#drops-fighters-panel').hidden = fighters.length === 0;
    this.#fighters.show(keyed(fighters.map(describe)), this.#view === 'table');
    this.find('#drops-chest-panel').hidden = chest.length === 0;
    this.#chest.show(inChest, this.#view === 'table');
  }

  /**
   * Shows its own drops of the chosen rarity, and the shared tables as they are.
   */
  #showTables(own, tables) {
    const counts = new Map([['', own.length]]);
    own.forEach(({chance}) => counts.set(bandOf(chance).name, (counts.get(bandOf(chance).name) ?? 0) + 1));
    this.#bands.show(this.#band, counts);
    BANDS.forEach(({name}) => this.#bands.hide(name, !counts.has(name) && this.#band !== name));
    this.#views.show(this.#view);
    const accepts = ({chance}) => this.#band === '' || bandOf(chance).name === this.#band;
    const mine = own.filter(accepts);
    const asTable = this.#view === 'table';
    this.#own.show(mine, asTable);
    this.#own.element.hidden = mine.length === 0;
    this.#shared.show(tables.map(table => ({...table, asTable})));
    const none = this.find('#drops-none');
    none.hidden = mine.length > 0;
    setText(none, own.length === 0 ? 'It has no drops of its own.' : 'None of its own drops is that rare.');
  }
}

/**
 * Reads an id from the address, where anything can be.
 */
function idIn(text) {
  return /^\d{1,5}$/.test(text ?? '') ? Number(text) : undefined;
}

function nameIn(choices, name) {
  return choices.some(choice => choice.name === name) ? name : '';
}

/**
 * Tells drops apart. The same item can be in a table several times in other amounts or at other odds.
 */
function keyOf({key}) {
  return key;
}

function keyed(drops) {
  const seen = new Map();
  return drops.map(drop => {
    const key = `${drop.item} ${drop.min} ${drop.max}`;
    const count = seen.get(key) ?? 0;
    seen.set(key, count + 1);
    return {...drop, key: `${key} ${count}`};
  });
}

/**
 * Names NPCs by their levels, and by an id where others have the same ones.
 */
function titleOf(form, forms) {
  const text = levelText(form.levels);
  return forms.some(other => other !== form && levelText(other.levels) === text) ? `${text} (NPC ${form.npcs[0]})` : text;
}

/**
 * Says everything about a drop for the pointer.
 */
function hintOf({name, note, min, max, chance, normal, onTable, elsewhere}) {
  const lines = [`${name}${note ? ' (noted)' : ''}${max > 1 ? ` \u00d7 ${quantityOf({min, max}, number)}` : ''}`];
  if (chance > 0 && chance < 1) {
    lines.push(`${oddsOf(chance)} a kill, which is ${percentOf(chance)}`);
    lines.push(`Half of all players have it after ${plural(killsFor(chance), 'kill')}`);
  } else {
    lines.push(chance > 0 ? 'Every kill' : 'Turned off, its rate is 0');
  }
  if (normal !== undefined) {
    lines.push(`Normally ${oddsOf(normal)}, now ${timesOf(chance / normal)} as often`);
  }
  if (onTable !== undefined) {
    lines.push(`${oddsOf(onTable)} once the shared table is rolled`);
  }
  lines.push(elsewhere === 0 ? 'No other monster drops it' : `${plural(elsewhere, 'other monster')} can drop it`);
  return lines.join('\n');
}

/**
 * A monster in the list. If the list is about items, it says how likely the monster drops them.
 */
class MonsterRow {

  #portrait = new NpcIcon();

  #name = create('span', {className: 'name'});

  #boss = create('span', {className: 'badge'}, 'Boss');

  #facts = create('span', {className: 'facts soft'});

  #item = new ItemIcon();

  #odds = create('span', {className: 'odds'});

  #found = create('span', {className: 'found'}, this.#item.element, this.#odds);

  #link = create('a', {}, create('span', {className: 'portrait'}, this.#portrait.element), this.#name, this.#boss,
      this.#facts, this.#found);

  element = create('li', {}, this.#link);

  update({monster, form, chance, found, chosen, index, state}) {
    const {name, boss, uniques, forms} = monster;
    this.#portrait.show(form.npcs[0]);
    setText(this.#name, name);
    this.#boss.hidden = !boss;
    this.#found.hidden = found === undefined;
    let facts = forms.length === 1 || found ? levelText(form.levels) : `${forms.length} kinds`;
    if (found === undefined) {
      facts += uniques === 0 ? '' : `, ${plural(uniques, 'unique')}`;
    } else {
      this.#item.show({id: found[0], amount: 1}, index.nameOf(found[0]));
      setText(this.#odds, oddsOf(chance));
      colorBy(this.#odds, chance);
      facts = state.item === undefined
          ? `${index.nameOf(found[0])}${found.length > 1 ? ` and ${found.length - 1} more` : ''}` : facts;
    }
    setText(this.#facts, facts);
    this.#link.href = writeAddress('drops', {...state, npc: String(form.npcs[0])});
    this.#link.ariaCurrent = chosen ? 'true' : null;
  }
}

/**
 * Leads to the NPCs of the same name that drop something else.
 */
class FormLink {

  #link = create('a');

  element = create('li', {}, this.#link);

  update({npc, text, chosen, state}) {
    setText(this.#link, text);
    this.#link.href = writeAddress('drops', {...state, npc: String(npc)});
    this.#link.ariaCurrent = chosen ? 'true' : null;
  }
}

/**
 * Something to click for an item.
 */
class DropButton {

  #drop;

  icon = new ItemIcon();

  element;

  constructor(pick, ...parts) {
    this.element = create('button', {type: 'button'}, this.icon.element, ...parts);
    this.element.addEventListener('click', () => pick(this.#drop.plain));
  }

  update(drop, name = '') {
    this.#drop = drop;
    this.icon.show({id: drop.item, amount: drop.max}, name);
    this.element.ariaPressed = drop.chosen;
    this.element.dataset.hint = hintOf(drop);
    colorBy(this.element, drop.chance);
  }
}

/**
 * A unique drop with its name, its odds and who else has it.
 */
class UniqueDrop {

  #name = create('span', {className: 'name'});

  #odds = create('span', {className: 'odds'});

  #normal = create('span', {className: 'normal'});

  #others = create('span', {className: 'soft'});

  #button;

  element;

  constructor(pick) {
    this.#button = new DropButton(pick, this.#name, this.#odds, this.#normal, this.#others);
    this.element = create('li', {}, this.#button.element);
  }

  update(drop) {
    this.#button.update(drop);
    const {name, min, max, chance, normal, others, elsewhere} = drop;
    setText(this.#name, `${name}${max > 1 ? ` \u00d7 ${quantityOf({min, max}, compact)}` : ''}`);
    setText(this.#odds, oddsOf(chance));
    this.#normal.hidden = normal === undefined;
    setText(this.#normal, normal === undefined ? '' : `${timesOf(chance / normal)}, normally ${oddsOf(normal)}`);
    setText(this.#others, others.length === 0 ? elsewhere > 0 ? 'Also on a shared table' : 'Only here' : others.length > MOST_NAMED
        ? `Also from ${others.length} others` : `Also from ${others.join(', ')}`);
  }
}

/**
 * A drop as the icon of its item with the amount, as in the game, and its odds below. Its name stands in for an icon
 * that is not there.
 */
class DropTile {

  #name = create('span', {className: 'name'});

  #amount = create('span', {className: 'amount'});

  #odds = create('span', {className: 'odds'});

  #button;

  element;

  constructor(pick) {
    this.#button = new DropButton(pick, this.#name, this.#amount, this.#odds);
    this.element = create('li', {}, this.#button.element);
  }

  update(drop) {
    this.#button.update(drop, drop.name);
    this.#button.element.classList.toggle('noted', drop.note);
    setText(this.#name, drop.name);
    setText(this.#amount, drop.max > 1 ? quantityOf(drop, compact) : '');
    setText(this.#odds, oddsOf(drop.chance));
  }
}

/**
 * The tiles of one rarity.
 */
class Lane {

  #title = create('span', {className: 'name'});

  #range = create('span', {className: 'soft'});

  #tiles = create('ul', {className: 'drop-tiles'});

  #heading = create('h4', {}, this.#title, this.#range);

  #list;

  element = create('section', {}, this.#heading, this.#tiles);

  constructor(pick) {
    this.#list = new LiveList(this.#tiles, keyOf, () => new DropTile(pick));
  }

  update({band: {name, title, range}, drops}) {
    this.#heading.dataset.band = name;
    setText(this.#title, title);
    setText(this.#range, `${range}, ${plural(drops.length, 'drop')}`);
    this.#list.show(drops);
  }
}

/**
 * The item of a row in the table, which leads to its own page.
 */
class DropName {

  #icon = new ItemIcon();

  #name = create('a');

  #note = create('span', {className: 'soft'}, 'noted');

  #unique = create('span', {className: 'badge'}, 'Unique');

  element = create('span', {className: 'item-name'}, this.#icon.element, this.#name, this.#note, this.#unique);

  update({item, plain, name, note, max, unique}) {
    this.#icon.show({id: item, amount: max});
    setText(this.#name, name);
    this.#name.href = addressOfItem(plain);
    this.#note.hidden = !note;
    this.#unique.hidden = !unique;
  }
}

/**
 * How many monsters drop the item of a row, which lists them.
 */
class Sources {

  #item;

  element = create('button', {type: 'button', className: 'plain'});

  constructor(pick) {
    this.element.addEventListener('click', () => pick(this.#item));
  }

  update({plain, sources, elsewhere, chosen}) {
    this.#item = plain;
    setText(this.element, sources === 0 ? 'No monster' : elsewhere === 0 ? 'Only here' : plural(sources, 'monster'));
    this.element.ariaPressed = chosen;
  }
}

/**
 * Drops as tiles by their rarity, or as a table.
 */
class DropTable {

  #lanes = create('div', {className: 'drop-lanes'});

  #list;

  #rows = create('div');

  #grid;

  element = create('div', {}, this.#lanes, this.#rows);

  /**
   * @param pick Called with the id of an item that somebody chose.
   * @param sorted Called after somebody sorted the table. Without it the likeliest drops stay first.
   */
  constructor(pick, sorted) {
    this.#list = new LiveList(this.#lanes, ({band}) => band.name, () => new Lane(pick));
    this.#grid = new Grid(this.#rows, keyOf, [
      {title: 'Item', named: true, sort: 'item', value: ({name}) => name, make: () => new DropName()},
      {title: 'Amount', number: true, sort: 'amount', value: ({max}) => max, text: drop => quantityOf(drop, number)},
      {title: 'Rarity', number: true, sort: 'rarity', value: ({chance}) => chance, make: () => new Rarity(),
        hint: hintOf},
      {title: 'Chance', number: true, text: ({chance, normal}) => `${percentOf(chance)}${
          normal === undefined ? '' : `, normally ${percentOf(normal)}`}`},
      {title: 'Dropped by', sort: 'monsters', number: true, value: ({sources}) => sources, make: () => new Sources(pick)},
    ], '', {column: 'rarity', descending: true, sorted: sorted ?? (() => {})});
  }

  get order() {
    return this.#grid.order;
  }

  set order(order) {
    this.#grid.order = order;
  }

  show(drops, asTable) {
    this.#lanes.hidden = asTable;
    this.#rows.hidden = !asTable;
    if (asTable) {
      this.#grid.show(this.#grid.sorted(drops));
    } else {
      this.#list.show(byBand(drops));
    }
  }
}

/**
 * A table that many monsters have in common, which opens on a click.
 */
class SharedTable {

  #name = create('span', {className: 'name'});

  #odds = create('span', {className: 'soft'});

  #drops;

  #shown;

  element;

  constructor(pick) {
    this.#drops = new DropTable(pick, () => this.update(this.#shown));
    this.element = create('details', {className: 'shared-drops'}, create('summary', {}, this.#name, this.#odds),
        this.#drops.element);
  }

  update(table) {
    this.#shown = table;
    const {name, chance, drops, asTable} = table;
    setText(this.#name, name);
    setText(this.#odds, `${oddsOf(chance)} to roll on it. The odds of its ${plural(drops.length, 'drop')} are for each kill.`);
    this.#drops.show(drops, asTable);
  }
}
