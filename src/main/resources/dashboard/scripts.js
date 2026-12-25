import {Choices} from './choices.js';
import {LiveList, addressOf, create, setText} from './dom.js';
import {duration, number} from './format.js';
import {Grid, botColumn} from './grid.js';
import {RATES, plainly, rateOf, rateStep, scriptTitle, tilesOf, timesUsual, trendText} from './trouble.js';

/**
 * What the size of a tile can stand for.
 */
const SIZES = [{name: 'day', title: 'Last 24 hours'}, {name: 'hour', title: 'Last hour'}];

/**
 * From how many times the usual on a tile says that there is more or less trouble than before.
 */
const MORE = 1.5;
const LESS = 0.67;

/**
 * The scripts that have trouble as tiles. The size of a tile is how many lines tell about it, and its color how many
 * there are for each hour that the script ran. The chosen one is described beside them.
 */
export class Scripts {

  #find;

  #tiles;

  /**
   * The tiles by the name of their script. They keep their place among the elements, so that they can glide.
   */
  #shown = new Map();

  #sizes;

  #size = 'day';

  /**
   * The name of the script that somebody chose, or undefined for the one with the most trouble.
   */
  #chosen;

  #changed;

  #health;

  #standing;

  #table;

  /**
   * @param find Finds an element of the page.
   * @param changed Called after somebody chose something here.
   * @param located Called with the name of a bot that stands still to show it on the map.
   */
  constructor(find, changed, located) {
    this.#find = find;
    this.#changed = changed;
    this.#tiles = find('#script-tiles');
    this.#sizes = new Choices(find('#script-sizes'), SIZES, size => {
      this.#size = size;
      changed();
    });
    find('#script-rates').append(...[...RATES, undefined].map((below, step) => {
      const swatch = create('span', {className: 'swatch-step'});
      swatch.dataset.step = String(step);
      return create('li', {}, swatch, below === undefined ? `${RATES.at(-1)} and more` : `under ${below}`);
    }));
    this.#standing = new LiveList(find('#script-standing'), ({bot}) => bot, () => {
      const button = create('button', {type: 'button', className: 'plain'});
      const time = create('span', {className: 'time'});
      button.addEventListener('click', () => located(button.textContent));
      return {
        element: create('li', {}, button, time),
        update({bot, since}, now) {
          setText(button, bot);
          setText(time, duration(now - since));
        },
      };
    });
    this.#table = new Grid(find('#script-trouble'), ({script}) => script, [
      {title: 'Script', text: ({script}) => script},
      {title: 'Lines', number: true, text: ({day}) => number(day)},
      {title: 'Last hour', number: true, text: ({hour}) => number(hour)},
      {title: 'Per hour it ran', number: true, text: entry => rateText(entry)},
      {title: 'Hours it ran', number: true, text: ({hours}) => hours.toFixed(1)},
      {title: 'Starts', number: true, text: ({starts}) => number(starts)},
      botColumn('Last by', ({bot}) => bot),
      {title: 'Last line', wide: true, text: ({text}) => plainly(text)},
    ], 'No bot reported trouble.');
    new ResizeObserver(() => this.#health && this.#showTiles()).observe(this.#tiles);
  }

  /**
   * What somebody chose, as short texts. Each is undefined while it is what the page starts with.
   */
  get state() {
    return {size: this.#size === 'day' ? undefined : this.#size, script: this.#chosen};
  }

  /**
   * Goes to a {@link state}. What makes no sense is left out.
   */
  set state({size, script}) {
    this.#size = SIZES.some(({name}) => name === size) ? size : 'day';
    this.#chosen = script;
  }

  show(health) {
    const fresh = health !== this.#health;
    this.#health = health;
    const {scripts} = health;
    // What an answer from before the page was opened does not have can still be in the next one.
    if (fresh && !scripts.some(({script}) => script === this.#chosen)) {
      this.#chosen = undefined;
    }
    this.#sizes.show(this.#size);
    this.#showTiles();
    this.#showChosen();
    this.#table.show(scripts);
    this.#find('#script-parts').hidden = scripts.length === 0;
    this.#find('#script-table').hidden = scripts.length === 0;
    this.#find('#script-none').hidden = scripts.length > 0;
  }

  /**
   * The script to describe, or undefined if none has trouble.
   */
  get #described() {
    const {scripts} = this.#health;
    return scripts.find(({script}) => script === this.#chosen) ?? scripts[0];
  }

  #showTiles() {
    const {clientWidth, clientHeight} = this.#tiles;
    if (clientWidth === 0 || clientHeight === 0) {
      return;
    }
    const entries = this.#health.scripts.filter(entry => entry[this.#size] > 0)
        .sort((a, b) => b[this.#size] - a[this.#size]);
    const places = tilesOf(entries.map(entry => entry[this.#size]), clientWidth, clientHeight);
    const shown = new Map(entries.map((entry, index) => {
      const tile = this.#shown.get(entry.script) ?? this.#makeTile(entry.script);
      this.#update(tile, entry, places[index]);
      return [entry.script, tile];
    }));
    for (const [script, {element}] of this.#shown) {
      if (!shown.has(script)) {
        element.remove();
      }
    }
    this.#shown = shown;
    this.#find('#script-calm').hidden = entries.length > 0;
  }

  #makeTile(script) {
    const name = create('span', {className: 'name'}, scriptTitle(script));
    const count = create('span', {className: 'count'});
    const trend = create('span', {className: 'trend'});
    const element = create('button', {type: 'button', className: 'tile'}, create('span', {className: 'inside'},
        name, count, trend));
    element.addEventListener('click', () => {
      this.#chosen = script;
      this.#changed();
    });
    this.#tiles.append(element);
    return {element, count, trend};
  }

  #update({element, count, trend}, entry, {x, y, width, height}) {
    Object.assign(element.style, {left: `${x}px`, top: `${y}px`, width: `${width}px`, height: `${height}px`});
    const rate = rateOf(entry);
    element.dataset.step = rate === undefined ? 'none' : String(rateStep(rate));
    element.ariaPressed = String(entry === this.#described);
    setText(count, number(entry[this.#size]));
    // A small tile has no room for its texts.
    element.ariaLabel = `${scriptTitle(entry.script)}, ${count.textContent} lines`;
    const times = timesUsual(entry, this.#counted);
    setText(trend, times >= MORE ? `\u25b2 ${times.toFixed(1)}\u00d7` : times <= LESS ? `\u25bc ${times.toFixed(1)}\u00d7` : '');
    element.dataset.hint = [scriptTitle(entry.script), `${number(entry.day)} lines, ${number(entry.hour)} in the last hour`,
      rate === undefined ? 'Hardly ran' : `${rateText(entry)} for each hour it ran`, trendText(times)]
        .filter(Boolean).join('\n');
  }

  get #counted() {
    return this.#health.time - this.#health.since;
  }

  #showChosen() {
    const entry = this.#described;
    if (entry === undefined) {
      return;
    }
    const {script, day, hour, starts, hours, bot, text} = entry;
    const trend = trendText(timesUsual(entry, this.#counted));
    const texts = {
      '#script-name': scriptTitle(script),
      '#script-class': script,
      '#script-day': number(day),
      '#script-hour': number(hour),
      '#script-rate': rateText(entry) || 'Hardly ran',
      '#script-starts': number(starts),
      '#script-ran': [`Bots ran it for ${number(Math.round(10 * hours) / 10)} hours in all.`,
        trend && `The last hour had ${trend}.`].filter(Boolean).join(' '),
      '#script-line': plainly(text),
      '#script-bot': bot,
    };
    Object.entries(texts).forEach(([selector, value]) => setText(this.#find(selector), value));
    this.#find('#script-bot').href = addressOf(bot);
    const {standing, time} = this.#health;
    this.#standing.show(standing.filter(found => found.script === script), time);
  }
}

function rateText(entry) {
  const rate = rateOf(entry);
  return rate === undefined ? '' : rate < 10 ? rate.toFixed(1) : number(Math.round(rate));
}
